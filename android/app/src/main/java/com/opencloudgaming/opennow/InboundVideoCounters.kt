package com.opencloudgaming.opennow

import kotlin.math.roundToInt

/** Two adjacent samples of the same inbound RTP stream. Missing or reset counters break the interval. */
internal data class InboundVideoCounters(
    val id: String?,
    val atMs: Double,
    val bytes: Long?,
    val received: Long?,
    val decoded: Long?,
    val decodeSeconds: Double?,
    val lostPackets: Long?,
    val receivedPackets: Long?,
    val dropped: Long?,
    val freezes: Long?,
    val interFrameSeconds: Double?,
    val bufferSeconds: Double?,
    val emitted: Long?,
) {
    fun interval(previous: InboundVideoCounters?): StreamRuntimeStats {
        if (previous == null || id == null || id != previous.id || !isNewerStreamStatsSample(atMs, previous.atMs)) {
            return StreamRuntimeStats()
        }
        val seconds = (atMs - previous.atMs) / 1000.0
        val frames = delta(decoded, previous.decoded)
        val packets = if (lostPackets != null && receivedPackets != null &&
            previous.lostPackets != null && previous.receivedPackets != null
        ) streamPacketDelta(lostPackets, receivedPackets, previous.lostPackets, previous.receivedPackets) else null
        return StreamRuntimeStats(
            bitrateKbps = delta(bytes, previous.bytes)?.let { (it * 0.008 / seconds).roundToInt() },
            receivedFps = delta(received, previous.received)?.let { (it / seconds).roundToInt() },
            decodedFps = frames?.let { (it / seconds).roundToInt() },
            decodeMs = averageMs(decodeSeconds, previous.decodeSeconds, frames),
            // The first decoded frame has no preceding frame in this RTP stream.
            interFrameMs = if ((previous.decoded ?: 0) > 0) averageMs(interFrameSeconds, previous.interFrameSeconds, frames) else null,
            jitterBufferMs = averageMs(bufferSeconds, previous.bufferSeconds, delta(emitted, previous.emitted)),
            packetsLostDelta = packets?.lost,
            packetsReceivedDelta = packets?.received,
            droppedFramesDelta = delta(dropped, previous.dropped),
            freezeCountDelta = delta(freezes, previous.freezes),
        )
    }

    private fun delta(now: Long?, before: Long?): Long? =
        if (now != null && before != null && before >= 0 && now >= before) now - before else null

    private fun averageMs(now: Double?, before: Double?, count: Long?): Double? =
        if (now != null && before != null && before >= 0 && now >= before && count != null && count > 0)
            ((now - before) * 1000.0 / count).takeIf(Double::isFinite) else null
}
