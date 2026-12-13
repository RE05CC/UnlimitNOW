package com.opencloudgaming.opennow

import kotlin.math.sqrt

/** Local decoder callbacks, not display presentations or server timestamps. */
internal class NvstDecodeWindow {
    data class Sample(
        val frames: Int,
        val meanDecodeMs: Double?,
        val meanIntervalMs: Double?,
        val intervalDeviationMs: Double?,
        val longestIntervalMs: Double?,
    )

    private var lastNs = Long.MIN_VALUE
    private var frames = 0
    private var timedFrames = 0
    private var decodeTotalMs = 0L
    private var intervals = 0
    private var meanMs = 0.0
    private var squaredDistances = 0.0
    private var longestMs = 0.0

    // Callbacks can run on a codec thread. Keep the hot path allocation free.
    @Synchronized
    fun decoded(nowNs: Long, decodeMs: Int?) {
        frames++
        if (decodeMs != null && decodeMs >= 0) {
            decodeTotalMs += decodeMs
            timedFrames++
        }
        if (lastNs != Long.MIN_VALUE && nowNs >= lastNs) {
            val interval = (nowNs - lastNs) / 1_000_000.0
            val delta = interval - meanMs
            intervals++
            meanMs += delta / intervals
            squaredDistances += delta * (interval - meanMs)
            longestMs = maxOf(longestMs, interval)
        }
        lastNs = nowNs
    }

    @Synchronized
    fun drain(): Sample {
        val sample = Sample(
            frames,
            if (timedFrames > 0) decodeTotalMs.toDouble() / timedFrames else null,
            if (intervals > 0) meanMs else null,
            if (intervals > 1) sqrt((squaredDistances / intervals).coerceAtLeast(0.0)) else null,
            if (intervals > 0) longestMs else null,
        )
        frames = 0
        timedFrames = 0
        decodeTotalMs = 0
        intervals = 0
        meanMs = 0.0
        squaredDistances = 0.0
        longestMs = 0.0
        // Keep lastNs so that a stall across a poll boundary remains visible.
        return sample
    }
}
