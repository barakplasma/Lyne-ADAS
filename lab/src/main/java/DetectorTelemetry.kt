package com.lyne.adas.lab

import com.lyne.adas.l1.inference.Backend
import com.lyne.adas.l1.inference.Model
import io.sentry.Sentry
import io.sentry.ITransaction
import io.sentry.MeasurementUnit

// Time one real detector call at the 30th measured frame and at most once per 30 seconds thereafter.
class DetectorTelemetry {
    private var nextNs = 0L

    fun begin(requested: Model, model: Model, backend: Backend, nowNs: Long) =
        if (nowNs < nextNs || !Sentry.isEnabled()) null else {
            nextNs = nowNs + 30_000_000_000L
            Sentry.startTransaction("detector.detect", "ml.inference").apply {
                setTag("requested_model", requested.name)
                setTag("model", model.name)
                setTag("backend", backend.name)
                setTag("fallback", (requested != model).toString())
            }
        }

    fun finish(trace: ITransaction, frames: Int, before: Long, after: Long, start: Long, elapsed: Long,
               window: FrameWindow.Summary) {
        trace.apply {
            setMeasurement("detect_ms", (after - before) / 1e6, MeasurementUnit.Duration.MILLISECOND)
            setMeasurement("mean_detect_ms", (elapsed + after - before) / 1e6 / frames,
                MeasurementUnit.Duration.MILLISECOND)
            if (frames >= 30) setMeasurement("camera_fps", frames * 1e9 / (after - start))
            setMeasurement("frames", frames)
            setMeasurement("rolling_fps", window.fps)
            setMeasurement("median_detect_ms", window.medianMs, MeasurementUnit.Duration.MILLISECOND)
            setMeasurement("p95_detect_ms", window.p95Ms, MeasurementUnit.Duration.MILLISECOND)
            setMeasurement("mean_conversion_ms", window.conversionMs, MeasurementUnit.Duration.MILLISECOND)
            finish()
        }
    }

    fun reset() { nextNs = 0L }
}
