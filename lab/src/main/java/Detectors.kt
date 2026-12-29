package com.lyne.adas.l1.inference

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

// The production DelegateFactory and warning pipeline are excluded from this APK.
enum class Backend { G5_TPU, CPU, XNNPACK_CPU }

enum class Model(val title: String, val size: Int, val g5: Boolean = false) {
    G5_320("RF-DETR Nano 320 · Tensor G5", 320, true),
    G5_384("RF-DETR Nano 384 · Tensor G5", 384, true),
    CPU_320("RF-DETR Nano 320 · portable", 320),
    CPU_384("RF-DETR Nano 384 · portable", 384),
    INT8("YOLO26n INT8 640 · timing only", 640);

    val asset get() = when {
        g5 -> "rfdetr_nano_tpu_tensor_g5_${size}_q100.tflite"
        this == INT8 -> "yolo26n_w8a8.tflite"
        else -> "rfdetr_nano_gpu_${size}_q100_fp16.tflite"
    }
}

class RfDetector(context: Context, model: Model) : Detector<List<Detection>> {
    override val name = model.title
    override val isStub = false
    override val backend = if (model.g5) Backend.G5_TPU else Backend.CPU
    private val task: ObjectDetector

    init {
        val base = BaseOptions.builder().setModelAssetPath(model.asset)
        if (model.g5) {
            val dir = context.applicationInfo.nativeLibraryDir
            check(File(dir, "libLiteRtDispatch_GoogleTensor.so").isFile) { "Missing Tensor dispatch" }
            base.setDelegate(Delegate.NPU).setDelegateOptions(
                BaseOptions.DelegateOptions.NpuOptions.builder()
                    .setDispatchLibraryDirectory(dir).build()
            )
        } else base.setDelegate(Delegate.CPU)
        val options = ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(base.build()).setRunningMode(RunningMode.IMAGE)
            .setScoreThreshold(.45f).setMaxResults(20).build()
        task = ObjectDetector.createFromOptions(context, options)
    }

    override fun detect(frame: CameraFrame): List<Detection> {
        // MPImage owns its bitmap and may recycle it on close.
        val image = BitmapImageBuilder(frame.bitmap.copy(Bitmap.Config.ARGB_8888, false)).build()
        try {
            val w = frame.bitmap.width
            val h = frame.bitmap.height
            return task.detect(image).detections().mapNotNull { hit ->
                val category = hit.categories().maxByOrNull { it.score() } ?: return@mapNotNull null
                val cls = when (category.categoryName()) {
                    "person" -> ObjectClass.PEDESTRIAN
                    "car" -> ObjectClass.CAR
                    "truck" -> ObjectClass.TRUCK
                    "bus" -> ObjectClass.BUS
                    "motorcycle" -> ObjectClass.MOTORCYCLE
                    "bicycle" -> ObjectClass.BICYCLE
                    "stop sign" -> ObjectClass.STOP_SIGN
                    else -> ObjectClass.UNKNOWN
                }
                val b = hit.boundingBox()
                val box = BBox((b.left/w).coerceIn(0f,1f), (b.top/h).coerceIn(0f,1f),
                    (b.right/w).coerceIn(0f,1f), (b.bottom/h).coerceIn(0f,1f))
                if (box.area > 0) Detection(cls, category.score(), box) else null
            }
        } finally {
            image.close()
        }
    }

    override fun close() = task.close()
}

// Split FP32 boundaries with W8A8 internals. Time through output transfer, without NMS.
class YoloTiming(context: Context) : Detector<List<Detection>> {
    override val name = Model.INT8.title
    override val isStub = false
    override val backend = Backend.XNNPACK_CPU
    private fun buffer(n: Int) = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
    private val pixels = IntArray(640 * 640)
    private val input = buffer(pixels.size * 12)
    private val interpreter = context.assets.open(Model.INT8.asset).use {
        val bytes = it.readBytes()
        Interpreter(buffer(bytes.size).apply { put(bytes); rewind() },
            Interpreter.Options().setNumThreads(4).setUseXNNPACK(true))
    }
    private val outputs = (0 until interpreter.outputTensorCount).associateWith {
        buffer(interpreter.getOutputTensor(it).numBytes()) as Any
    }

    override fun detect(frame: CameraFrame): List<Detection> {
        val scaled = Bitmap.createScaledBitmap(frame.bitmap, 640, 640, true)
        scaled.getPixels(pixels, 0, 640, 0, 0, 640, 640)
        if (scaled !== frame.bitmap) scaled.recycle()
        input.clear()
        for (p in pixels) {
            input.putFloat(((p shr 16) and 255) / 255f)
            input.putFloat(((p shr 8) and 255) / 255f)
            input.putFloat((p and 255) / 255f)
        }
        input.rewind()
        outputs.values.forEach { (it as ByteBuffer).clear() }
        interpreter.runForMultipleInputsOutputs(arrayOf(input), outputs)
        return emptyList()
    }

    override fun close() = interpreter.close()
}
