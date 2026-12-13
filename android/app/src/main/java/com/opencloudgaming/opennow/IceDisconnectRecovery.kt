package com.opencloudgaming.opennow

/** Track ICE's soft disconnect separately from a hard failure or signaling retry. Main-thread only. */
internal class IceDisconnectRecovery(private val startedAtMs: Long) {
    private var lastMediaProgressAtMs = startedAtMs
    val hasProgress get() = lastMediaProgressAtMs > startedAtMs

    fun observe(sampledAtMs: Long, stats: StreamRuntimeStats) {
        val intervalMs = stats.videoIntervalMs ?: return
        // Do not extend the deadline using buffered output alone, counter resets, or a stats
        // window that could contain only pre-disconnect activity.
        if (intervalMs > 0 && sampledAtMs - intervalMs >= startedAtMs &&
            (stats.decodedFramesDelta ?: 0) > 0 && (stats.receivedVideoBytesDelta ?: 0) > 0
        ) {
            lastMediaProgressAtMs = maxOf(sampledAtMs, lastMediaProgressAtMs)
        }
    }

    fun remainingMs(nowMs: Long): Long =
        (lastMediaProgressAtMs + ICE_DISCONNECTED_GRACE_MS - nowMs).coerceAtLeast(0)
}
