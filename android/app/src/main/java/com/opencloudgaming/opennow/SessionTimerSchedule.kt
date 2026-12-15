package com.opencloudgaming.opennow

private const val CLOCK_RECHECK_MS = 60_000L

/**
 * A visible clock follows elapsed whole seconds, even after a delayed frame. When only warnings
 * are enabled, wake at the next threshold. Recheck wall time at least once a minute to handle
 * clock changes without running a per-second ticker during play.
 */
internal fun sessionTimerDelayMs(
    elapsedMs: Long,
    remainingSeconds: Int,
    visible: Boolean,
): Long {
    val fractionMs = elapsedMs.coerceAtLeast(0L) % 1_000L
    if (visible) return 1_000L - fractionMs
    val nextWarning = SESSION_WARNING_THRESHOLDS_SECONDS.firstOrNull { it < remainingSeconds }
        ?: return CLOCK_RECHECK_MS
    return ((remainingSeconds - nextWarning) * 1_000L - fractionMs).coerceAtMost(CLOCK_RECHECK_MS)
}

/** Keep this across visibility changes so opening the menu cannot drop or replay a warning. */
internal class SessionTimerWarnings {
    private var previous: Int? = null
    private var lastSent = Int.MAX_VALUE

    fun advance(remainingSeconds: Int): Int? {
        val crossed = sessionWarningThresholdCrossed(previous, remainingSeconds)
        previous = remainingSeconds
        if (crossed == null || crossed >= lastSent || remainingSeconds <= 0) return null
        lastSent = crossed
        return crossed
    }
}
