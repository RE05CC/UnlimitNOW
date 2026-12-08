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
    val rendered: Long?,
    val squaredInterFrameSeconds: Double?,
) {
    fun interval(previous: InboundVideoCounters?): StreamRuntimeStats {
        if (previous == null || id == null || id != previous.id || !isNewerStreamStatsSample(atMs, previous.atMs)) {
            return StreamRuntimeStats()
        }
        val seconds = (atMs - previous.atMs) / 1000.0
        val frames = delta(decoded, previous.decoded)
        val videoBytes = delta(bytes, previous.bytes)
        val packets = if (lostPackets != null && receivedPackets != null &&
            previous.lostPackets != null && previous.receivedPackets != null
        ) streamPacketDelta(lostPackets, receivedPackets, previous.lostPackets, previous.receivedPackets) else null
        val renderedFrames = delta(rendered, previous.rendered)?.takeIf { (previous.rendered ?: 0) > 0 }
        val interFrameMs = averageMs(interFrameSeconds, previous.interFrameSeconds, renderedFrames)
        val meanSquaredMs = averageMs(squaredInterFrameSeconds, previous.squaredInterFrameSeconds, renderedFrames)?.times(1000.0)
        return StreamRuntimeStats(
            bitrateKbps = videoBytes?.let { (it * 0.008 / seconds).roundToInt() },
            receivedFps = delta(received, previous.received)?.let { (it / seconds).roundToInt() },
            decodedFps = frames?.let { (it / seconds).roundToInt() },
            decodeMs = averageMs(decodeSeconds, previous.decodeSeconds, frames),
            interFrameMs = interFrameMs,
            interFrameDeviationMs = if (meanSquaredMs != null && interFrameMs != null)
                kotlin.math.sqrt((meanSquaredMs - interFrameMs * interFrameMs).coerceAtLeast(0.0)) else null,
            jitterBufferMs = averageMs(bufferSeconds, previous.bufferSeconds, delta(emitted, previous.emitted)),
            packetsLostDelta = packets?.lost,
            packetsReceivedDelta = packets?.received,
            droppedFramesDelta = delta(dropped, previous.dropped),
            freezeCountDelta = delta(freezes, previous.freezes),
            videoIntervalMs = atMs - previous.atMs,
            decodedFramesDelta = frames,
            receivedVideoBytesDelta = videoBytes,
            renderedFps = renderedFrames?.let { (it / seconds).roundToInt() },
        )
    }

    private fun delta(now: Long?, before: Long?): Long? =
        if (now != null && before != null && before >= 0 && now >= before) now - before else null

    private fun averageMs(now: Double?, before: Double?, count: Long?): Double? =
        if (now != null && before != null && before >= 0 && now >= before && count != null && count > 0)
            ((now - before) * 1000.0 / count).takeIf(Double::isFinite) else null
}
