package com.lyne.adas.lab

// Each interval ends at detector completion. The first starts at the last warm-up completion.
class FrameWindow {
    private val intervals = LongArray(30)
    private val detections = LongArray(30)
    private val conversions = LongArray(30)
    private var next = 0
    private var size = 0

    fun clear() {
        next = 0
        size = 0
    }

    fun add(intervalNs: Long, detectNs: Long, conversionNs: Long) {
        intervals[next] = intervalNs
        detections[next] = detectNs
        conversions[next] = conversionNs
        next = (next + 1) % intervals.size
        if (size < intervals.size) size++
    }

    fun snapshot(): Summary {
        check(size == intervals.size)
        val sorted = detections.sortedArray()
        return Summary(size * 1e9 / intervals.sum(), (sorted[14] + sorted[15]) / 2e6,
            sorted[28] / 1e6, conversions.average() / 1e6)
    }

    data class Summary(val fps: Double, val medianMs: Double, val p95Ms: Double, val conversionMs: Double)
}
