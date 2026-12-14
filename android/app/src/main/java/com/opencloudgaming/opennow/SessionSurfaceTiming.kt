package com.opencloudgaming.opennow

import kotlinx.serialization.Serializable

/**
 * Only the MediaCodec output intervals Android actually reported. Missing
 * windows, recovery time and display scanout cannot be inferred from them.
 * Ranks are upper bin edges at 0.1 ms. Null ranks fall in the overflow tail.
 */
@Serializable
internal data class SessionSurfaceTiming(
    val intervals: Long,
    val observedNs: Long,
    val medianMs: Double?,
    val p95Ms: Double?,
    val p99Ms: Double?,
    val longestNs: Long,
    val over250Ms: Long,
    val slowIntervals: Long?,
) {
    val meanMs get() = observedNs / 1_000_000.0 / intervals
    val averageFps get() = intervals * 1_000_000_000.0 / observedNs
}

/**
 * Collected once per drained batch, outside the frame callback. Memory is
 * bounded at about 20 KiB and allocated only if direct timing is available.
 * Count each interval once regardless of callback batching or bucket merges.
 */
internal class SessionSurfaceHistogram(targetFps: Int) {
    private var bins: LongArray? = null
    private var count = 0L
    private var totalNs = 0L
    private var longestNs = 0L
    private var overflow = 0L
    private var slow = 0L
    private val slowAboveNs = if (targetFps > 0) 1_500_000_000L / targetFps else Long.MAX_VALUE

    fun observe(intervalsNs: LongArray) {
        val counts = bins ?: LongArray(MAX_BIN + 1).also { bins = it }
        for (ns in intervalsNs) {
            if (ns <= 0L || ns > Long.MAX_VALUE - totalNs) continue
            totalNs += ns
            count++
            if (ns > longestNs) longestNs = ns
            if (ns > slowAboveNs) slow++
            if (ns > MAX_BIN * STEP_NS) overflow++
            else counts[((ns + STEP_NS - 1) / STEP_NS).toInt()]++
        }
    }

    fun snapshot(): SessionSurfaceTiming? {
        val counts = bins ?: return null
        if (count == 0L) return null
        fun percentile(percent: Int): Double? {
            val rank = (count * percent + 99L) / 100L
            if (rank > count - overflow) return null
            var cumulative = 0L
            for (i in counts.indices) {
                cumulative += counts[i]
                if (cumulative >= rank) return i / 10.0
            }
            return null
        }
        return SessionSurfaceTiming(
            count, totalNs, percentile(50), percentile(95), percentile(99),
            longestNs, overflow, slow.takeUnless { slowAboveNs == Long.MAX_VALUE },
        )
    }

    private companion object {
        const val MAX_BIN = 2500
        const val STEP_NS = 100_000L
    }
}
