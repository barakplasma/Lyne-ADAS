package com.lyne.adas.lab

import android.Manifest
import android.app.AlertDialog
import io.sentry.Sentry
import io.sentry.SpanStatus
import android.graphics.*
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import com.lyne.adas.l1.inference.*
import java.util.Locale
import java.util.concurrent.Executors

class LabActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var preview: ImageView
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) startCamera() else status.text = "Camera permission required"
    }
    @Volatile private var selected = Model.G5_320

    // All fields below are confined to the analyzer thread.
    private val telemetry = DetectorTelemetry()
    private var current: Model? = null
    private var detector: Detector<List<Detection>>? = null
    private var fallback = ""
    private var count = 0
    private val window = FrameWindow()
    private var previous = 0L
    private var recent = ""
    private var start = 0L
    private var elapsed = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.CYAN
        strokeWidth = 3f
        textSize = 20f
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val models = Model.entries.filter { it != Model.INT8 || assets.list("")!!.contains(it.asset) }
        selected = models.find { it.name == intent.getStringExtra("model") } ?: models.first()
        status = TextView(this).apply { textSize = 17f; text = "Starting camera…" }
        preview = ImageView(this)
        val picker = Spinner(this).apply {
            adapter = ArrayAdapter(this@LabActivity, android.R.layout.simple_spinner_dropdown_item,
                models.map { it.title })
            setSelection(models.indexOf(selected))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>) {}
                override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                    selected = models[position]
                }
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 0, 24, 0)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                view.setPadding(24 + bars.left, bars.top, 24 + bars.right, bars.bottom)
                insets
            }
            addView(TextView(context).apply { text = "LYNE   /   DETECTOR LAB     •     No safety warnings" })
            addView(LinearLayout(context).apply {
                addView(picker, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Button(context).apply {
                    updateReportingLabel()
                    setOnClickListener { configureReporting(this) }
                })
            })
            addView(status)
            addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        permission.launch(Manifest.permission.CAMERA)
    }

    private fun Button.updateReportingLabel() {
        text = if (Sentry.isEnabled()) "Rustrak on" else "Rustrak off"
    }

    private fun configureReporting(button: Button) {
        val app = application as LabApplication
        val field = EditText(this).apply {
            hint = "https://publicKey@host/project"
            setSingleLine()
            setText(app.dsn)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Rustrak diagnostics")
            .setMessage("Send errors, device details and sampled detector timings to this project. No camera images. Use only a public HTTPS DSN.")
            .setView(field)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Turn off") { _, _ ->
                app.configure("")
                button.updateReportingLabel()
            }
            .setPositiveButton("Enable & test", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = field.text.toString().trim()
            if (value.isEmpty() || !app.configure(value)) {
                field.error = "Check the HTTPS project DSN"
            } else {
                val id = Sentry.captureMessage("Lyne Detector Lab connection test")
                Toast.makeText(this, "Test queued · $id", Toast.LENGTH_LONG).show()
                dialog.dismiss()
            }
            button.updateReportingLabel()
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isDestroyed) return@addListener
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(worker) { proxy ->
                try { analyze(proxy) } finally { proxy.close() }
            }
            future.get().bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
        }, mainExecutor)
    }

    private fun analyze(proxy: ImageProxy) {
        val requested = selected
        if (current != requested) {
            current = requested
            resetTiming()
            Sentry.setTag("requested_model", requested.name)
            detector?.close()
            detector = null
            fallback = ""
            runOnUiThread { status.text = "Loading ${requested.title}…"; preview.setImageDrawable(null) }
        }
        if (count < 0) return
        val model = if (fallback.isEmpty()) requested else
            if (requested.size == 320) Model.CPU_320 else Model.CPU_384
        var stage = "conversion"
        try {
            val conversionStart = System.nanoTime()
            val bitmap = uprightBitmap(proxy)
            val conversionNs = System.nanoTime() - conversionStart
            stage = "initialization"
            if (detector == null) {
                Sentry.setTag("model", model.name)
                Sentry.setTag("backend", "initializing")
                Sentry.setTag("fallback", (model != requested).toString())
            }
            val engine = detector ?: (if (model == Model.INT8) YoloTiming(this)
                else RfDetector(this, model)).also { detector = it }
            stage = "telemetry"
            val trace = if (count >= 32) telemetry.begin(requested, model, engine.backend, System.nanoTime()) else null
            stage = "inference"
            val before = System.nanoTime()
            val hits = try {
                engine.detect(CameraFrame(bitmap, proxy.imageInfo.timestamp))
            } catch (error: Throwable) {
                trace?.finish(SpanStatus.INTERNAL_ERROR)
                throw error
            }
            val after = System.nanoTime()
            stage = "telemetry"
            if (count == 0) Sentry.setTag("backend", engine.backend.name)
            if (count >= 3) {
                window.add(after - previous, after - before, conversionNs)
                if (trace != null || (count - 2) % 30 == 0) {
                    val summary = window.snapshot()
                    if (trace != null) telemetry.finish(trace, count - 2, before, after, start, elapsed, summary)
                    recent = String.format(Locale.US,
                        "\nLast 30 · %.1f FPS · median %.1f · p95 %.1f ms · conversion %.1f ms",
                        summary.fps, summary.medianMs, summary.p95Ms, summary.conversionMs)
                }
            }
            previous = after
            stage = "overlay"
            val canvas = Canvas(bitmap)
            for ((cls, score, box) in hits) {
                val x = box.left * bitmap.width
                val y = box.top * bitmap.height
                paint.style = Paint.Style.STROKE
                canvas.drawRect(x, y, box.right * bitmap.width, box.bottom * bitmap.height, paint)
                paint.style = Paint.Style.FILL
                canvas.drawText("$cls ${(100 * score).toInt()}%", x, maxOf(22f, y), paint)
            }
            // Only report G5 after a successful invoke of the dispatch-only graph.
            if (count == 0) Log.i(TAG, "invoke OK model=$model backend=${engine.backend}")
            count++
            if (count <= 3) start = after else elapsed += after - before
            val n = count - 3
            val metrics = if (n <= 0) "Warm-up $count/3" else String.format(Locale.US,
                "%.1f ms mean · %.1f FPS · n=%d", elapsed / 1e6 / n, n * 1e9 / (after - start), n)
            if (n > 0 && n % 30 == 0) {
                Log.i(TAG, "model=$model ${engine.backend} ${recent.trim()} · $metrics")
            }
            val label = "$fallback${engine.name} · ${engine.backend}\n$metrics$recent"
            runOnUiThread {
                if (requested == selected && !isDestroyed) {
                    status.text = label
                    preview.setImageBitmap(bitmap)
                }
            }
        } catch (error: Throwable) {
            if (error !is Exception && error !is LinkageError) throw error
            val canFallback = model.g5 && (stage == "initialization" || stage == "inference")
            Sentry.captureException(error) { scope ->
                scope.setTag("model", model.name)
                scope.setTag("backend", detector?.backend?.name ?: "initializing")
                scope.setTag("fallback", (model != requested).toString())
                scope.setTag("stage", stage)
                scope.setTag("will_fallback", canFallback.toString())
            }
            resetTiming()
            Log.e(TAG, "$requested ${fallback}failed", error)
            detector?.close()
            detector = null
            if (canFallback) {
                fallback = "G5 failed · CPU fallback\n"
            } else count = -1
            runOnUiThread { status.text = "Failed $requested · ${error.message}" }
        }
    }

    private fun uprightBitmap(proxy: ImageProxy): Bitmap {
        val src = proxy.toBitmap()
        val degrees = proxy.imageInfo.rotationDegrees
        if (degrees == 0 && src.isMutable) return src
        val swap = degrees == 90 || degrees == 270
        val result = Bitmap.createBitmap(if (swap) src.height else src.width,
            if (swap) src.width else src.height, Bitmap.Config.ARGB_8888)
        Canvas(result).apply {
            translate(result.width / 2f, result.height / 2f)
            rotate(degrees.toFloat())
            drawBitmap(src, -src.width / 2f, -src.height / 2f, null)
        }
        return result
    }

    private fun resetTiming() {
        telemetry.reset()
        window.clear()
        recent = ""
        count = 0
        elapsed = 0
    }

    override fun onStop() {
        super.onStop()
        // Queue behind any in-flight frame. Keep the active backend and terminal errors.
        worker.execute { if (count >= 0) resetTiming() }
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.execute { detector?.close() }
        worker.shutdown()
    }

    companion object { private const val TAG = "LyneLab" }
}
