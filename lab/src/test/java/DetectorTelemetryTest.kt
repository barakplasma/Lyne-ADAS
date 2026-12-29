package com.lyne.adas.lab

import com.lyne.adas.l1.inference.Backend
import com.lyne.adas.l1.inference.Model
import io.sentry.Sentry
import io.sentry.SentryOptions
import io.sentry.protocol.SentryTransaction
import org.junit.Assert.*
import org.junit.Test

class DetectorTelemetryTest {
    @Test fun rollingWindowEvictsOldestAndClearsBetweenRuns() {
        val window = FrameWindow()
        window.add(999_000_000, 999_000_000, 999_000_000)
        for (i in 1..30) window.add(50_000_000, i * 1_000_000L, 2_000_000)
        assertEquals(FrameWindow.Summary(20.0, 15.5, 29.0, 2.0), window.snapshot())
        window.clear()
        repeat(30) { window.add(100_000_000, 1_000_000, 0) }
        assertEquals(FrameWindow.Summary(10.0, 1.0, 1.0, 0.0), window.snapshot())
    }

    @Test fun recordsSampledFallbackTimingWithoutSending() {
        var captured: SentryTransaction? = null
        Sentry.init { options: SentryOptions ->
            options.dsn = "https://public@example.invalid/1"
            options.tracesSampleRate = 1.0
            options.setBeforeSendTransaction { event, _ ->
                captured = event
                null
            }
        }
        try {
            val telemetry = DetectorTelemetry()
            fun sample(time: Long) = telemetry.begin(Model.G5_320, Model.CPU_320, Backend.CPU, time)
            val trace = requireNotNull(sample(1))
            telemetry.finish(trace, 60, 2_965_000_000, 3_000_000_000, 0, 2_065_000_000,
                FrameWindow.Summary(19.0, 32.0, 48.0, 4.5))
            val event = requireNotNull(captured)
            assertEquals("true", event.getTag("fallback"))
            assertEquals("CPU_320", event.getTag("model"))
            assertEquals("CPU", event.getTag("backend"))
            assertEquals(35.0, event.measurements.getValue("detect_ms").value.toDouble(), 0.01)
            assertEquals(35.0, event.measurements.getValue("mean_detect_ms").value.toDouble(), 0.01)
            assertEquals(20.0, event.measurements.getValue("camera_fps").value.toDouble(), 0.01)
            for ((key, value) in mapOf("rolling_fps" to 19.0, "median_detect_ms" to 32.0,
                "p95_detect_ms" to 48.0, "mean_conversion_ms" to 4.5)) {
                assertEquals(value, event.measurements.getValue(key).value.toDouble(), 0.01)
            }
            assertNull(sample(29_000_000_000))
            assertNotNull(sample(31_000_000_000)?.also { it.finish() })
        } finally {
            Sentry.close()
        }
    }
}
