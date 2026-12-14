package com.opencloudgaming.opennow

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Android MediaCodec output-surface timestamps. No display scanout or game-engine claims. */
@Serializable
data class SurfaceRenderSample(
    val fps: Int,
    val intervals: Int,
    val meanMs: Double,
    val p95Ms: Double,
    val p99Ms: Double,
    val longestMs: Double,
) {
    // One already-sorted batch, handed off with the reading. Exclude it from
    // serialization, data-class copy/equality and the diagnostics ring.
    @Transient
    private var observedNs: LongArray? = null

    internal constructor(sortedNs: LongArray, elapsedNs: Double) : this(
        fps = (sortedNs.size * 1_000_000_000.0 / elapsedNs).roundToInt(),
        intervals = sortedNs.size,
        meanMs = elapsedNs / sortedNs.size / 1_000_000.0,
        p95Ms = sortedNs.nearestRankMs(0.95),
        p99Ms = sortedNs.nearestRankMs(0.99),
        longestMs = sortedNs.last() / 1_000_000.0,
    ) {
        observedNs = sortedNs
    }

    internal fun contributeTo(timing: SessionSurfaceHistogram) {
        observedNs?.let(timing::observe)
    }
}

private fun LongArray.nearestRankMs(fraction: Double): Double =
    this[ceil(fraction * size).toInt() - 1] / 1_000_000.0

/** One owner per codec instance. A delayed callback from an old surface cannot reach the new one. */
internal class SurfaceRenderWindow {
    private var previousNs = Long.MIN_VALUE
    private val intervalsNs = LongArray(1024)
    private var count = 0
    private var incomplete = false

    // MediaCodec can batch its notifications. Only use the timestamp supplied
    // by Android. No allocations, sorting, logging or Compose writes here.
    @Synchronized
    fun rendered(atNs: Long) {
        if (previousNs != Long.MIN_VALUE) {
            val delta = atNs - previousNs
            if (delta <= 0 || count == intervalsNs.size) incomplete = true
            else intervalsNs[count++] = delta
        }
        previousNs = atNs
    }

    fun drain(nowNs: Long): SurfaceRenderSample? {
        val intervals = synchronized(this) {
            // Do not turn an absent listener, a truncated batch or excessively
            // stale notifications into a guessed FPS or a false zero.
            val valid = !incomplete && count > 0 && nowNs - previousNs in 0..2_000_000_000L
            val values = if (valid) intervalsNs.copyOf(count) else null
            if (incomplete || nowNs - previousNs !in 0..2_000_000_000L) previousNs = Long.MIN_VALUE
            count = 0
            incomplete = false
            values
        } ?: return null
        val elapsedNs = intervals.sumOf { it.toDouble() }
        // Avoid extrapolating a short burst into a one-second reading.
        if (elapsedNs < 100_000_000.0) return null
        intervals.sort()
        return SurfaceRenderSample(intervals, elapsedNs)
    }
}
