package com.opencloudgaming.opennow

import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Serializable enum class PerformanceTransport { WebRTC, NVST }

@Serializable
internal enum class PerformanceMetric {
    StreamFps, ReceivedFps, DecodedFps, RttMs, NvstAttachmentRttMs, VideoKbps, DecodeMs, JitterMs, BufferMs, InterFrameMs, InterFrameDeviationMs,
    LossPercent, NvstCumulativeLossPercent, HighRttSamples, LostPackets, ReceivedPackets, DroppedFrames, Freezes, BatteryPercent, BatteryC,
    RenderedFps,
    NvstProbeRttMs, NvstInputQueueMs, NvstAssemblyMs, NvstSubmissionMs, NvstIntervalLossPercent, LongestDecodeIntervalMs,
    SurfaceFps, SurfaceIntervalMs, SurfaceP95Ms, SurfaceP99Ms, SurfaceLongestMs,
    ProcessCpuPercent,
}

/** Across observation intervals, with independent coverage for each metric. */
@Serializable
internal data class PerformanceRange(
    val count: Long, val total: Double, val minimum: Double, val maximum: Double, val last: Double? = null,
) {
    val average: Double get() = total / count
}

private class RangeBuilder {
    var count = 0L
    var sum = 0.0
    var minimum = Double.POSITIVE_INFINITY
    var maximum = Double.NEGATIVE_INFINITY
    var last = 0.0

    fun add(value: Double) {
        count++
        sum += value
        last = value
        minimum = minOf(minimum, value)
        maximum = maxOf(maximum, value)
    }

    fun merge(other: RangeBuilder) {
        count += other.count
        sum += other.sum
        last = other.last
        minimum = minOf(minimum, other.minimum)
        maximum = maxOf(maximum, other.maximum)
    }

    fun snapshot() = PerformanceRange(count, sum, minimum, maximum, last)
}

@Serializable
internal data class PerformanceBucket(val offsetMs: Long, val metrics: Map<PerformanceMetric, PerformanceRange>)

@Serializable
internal data class SessionVideoTiming(
    val startupToVideoMs: Long?,
    val targetFps: Int,
    val observedFpsMs: Long,
    val decodedFrameCount: Long,
    val belowTargetMs: Long,
    val observedIceOutageMs: Long?,
    val completedRecoveries: Int,
    val completedRecoveryMs: Long,
    val longestRecoveryMs: Long?,
    val unfinishedRecoveryMs: Long?,
    val observedBitrateMs: Long? = null,
    val receivedVideoBytes: Long? = null,
)

@Serializable
internal data class SampledRttDistribution(
    val samples: Long, val medianMs: Int, val p95Ms: Int, val p99Ms: Int, val severeEpisodes: Int,
) {
    companion object {
        const val OVERFLOW_MS = 4_001
        const val SEVERE_RTT_MS = 250
    }
}

/** Exact nearest ranks for integer-ms readings up to 4 s, with one bucket for the tail. */
private class RttHistogram {
    private val bins = IntArray(SampledRttDistribution.OVERFLOW_MS + 1)
    private var count = 0L
    private var severe = false
    private var severeEpisodes = 0

    fun observe(rttMs: Int?) {
        if (rttMs == null || rttMs < 0) return
        bins[rttMs.coerceAtMost(SampledRttDistribution.OVERFLOW_MS)]++
        count++
        val overThreshold = rttMs >= SampledRttDistribution.SEVERE_RTT_MS
        if (overThreshold && !severe) severeEpisodes++
        severe = overThreshold
    }

    fun snapshot(): SampledRttDistribution? {
        if (count == 0L) return null
        return SampledRttDistribution(count, percentile(50), percentile(95), percentile(99), severeEpisodes)
    }

    private fun percentile(percent: Int): Int {
        val rank = (count * percent + 99) / 100
        var accumulated = 0L
        for (index in bins.indices) {
            accumulated += bins[index]
            if (accumulated >= rank) return index
        }
        return SampledRttDistribution.OVERFLOW_MS
    }
}

@Serializable
internal data class SessionPerformance(
    val id: String, val startedAtEpochMs: Long, val elapsedMs: Long, val revision: Long,
    val end: String?, val game: String, val appVersion: String, val zone: String?,
    val configuredResolution: String, val configuredFps: Int, val configuredBitrateMbps: Int,
    val configuredCodec: VideoCodec, val transports: Set<PerformanceTransport>, val codecs: Set<String>,
    val resolutions: Set<String>, val bucketWidthMs: Long, val buckets: List<PerformanceBucket>,
    val observedRecoveryAttempts: Int, val firstBatteryPercent: Int?, val lastBatteryPercent: Int?,
    val observedCharging: Boolean?, val worstThermal: AndroidThermalStatus?,
    val videoTiming: SessionVideoTiming? = null,
    val rttDistribution: SampledRttDistribution? = null,
    val nvstRttDistribution: SampledRttDistribution? = null,
    val surfaceTiming: SessionSurfaceTiming? = null,
)

/** Main-thread session owner. No frame callbacks, polling, network or disk operations. */
internal class SessionPerformanceCollector(
    private val game: String,
    private val settings: StreamSettings,
    private val zone: String?,
    private val version: String,
    private val wallStart: Long,
    private val elapsedStart: Long,
    private val startupToVideoMs: Long? = null,
    private val targetFps: Int = settings.fps,
) {
    private val id = UUID.randomUUID().toString()
    private var width = 10_000L
    private var revision = 0L
    private var lastWrite: Long? = null
    private var lastElapsed = elapsedStart
    private var buckets = sortedMapOf<Long, MutableMap<PerformanceMetric, RangeBuilder>>()
    private val transports = mutableSetOf<PerformanceTransport>()
    private val codecs = linkedSetOf<String>()
    private val resolutions = linkedSetOf<String>()
    private var firstBattery: Int? = null
    private var lastBattery: Int? = null
    private var charging: Boolean? = null
    private var worstThermal: AndroidThermalStatus? = null
    private var recoveryAttempts = 0
    private var activeSinceMs = elapsedStart
    private var recoveringSinceMs: Long? = null
    private var completedRecoveries = 0
    private var completedRecoveryMs = 0L
    private var longestRecoveryMs: Long? = null
    private var observedFpsMs = 0.0
    private var decodedFrameCount = 0L
    private var observedBitrateMs = 0.0
    private var receivedVideoBytes = 0L
    private var belowTargetMs = 0.0
    private var observedIceOutageMs: Double? = null
    private val surfaceHistogram = SessionSurfaceHistogram(targetFps)
    private val rttHistogram = RttHistogram()
    private var nvstHistogram: RttHistogram? = null

    private fun bucket(now: Long): MutableMap<PerformanceMetric, RangeBuilder> {
        lastElapsed = maxOf(now, lastElapsed)
        val offset = lastElapsed - elapsedStart
        while (offset / width >= MAX_BUCKETS) {
            val merged = sortedMapOf<Long, MutableMap<PerformanceMetric, RangeBuilder>>()
            for ((index, metrics) in buckets) {
                val target = merged.getOrPut(index / 2) { mutableMapOf() }
                for ((metric, range) in metrics) target.getOrPut(metric, ::RangeBuilder).merge(range)
            }
            buckets = merged
            width *= 2
        }
        return buckets.getOrPut(offset / width) { mutableMapOf() }
    }

    private fun MutableMap<PerformanceMetric, RangeBuilder>.observe(metric: PerformanceMetric, number: Number?) {
        val value = number?.toDouble()?.takeIf { it.isFinite() && (it >= 0 || metric == PerformanceMetric.BatteryC) }
            ?: return
        getOrPut(metric, ::RangeBuilder).add(value)
    }

    fun record(now: Long, stats: StreamRuntimeStats) {
        stats.transport?.let(transports::add)
        stats.resolution?.takeIf { resolutions.size < 16 && parseResolutionPixelsOrNull(it) != null }
            ?.let { resolutions.add(it.take(32)) }
        stats.codec?.takeIf { codecs.size < 16 && it.isNotBlank() }?.let { codecs.add(it.take(64)) }
        val videoIntervalMs = stats.videoIntervalMs?.takeIf { it > 0 && it <= MAX_VIDEO_INTERVAL_MS }
        val decoded = stats.decodedFramesDelta?.takeIf { it >= 0 }
        val confirmedIceOutage = stats.icePathDownForVideoInterval == true && decoded == 0L && stats.receivedVideoBytesDelta == 0L
        if (videoIntervalMs != null && confirmedIceOutage) {
            observedIceOutageMs = (observedIceOutageMs ?: 0.0) + videoIntervalMs
        }
        if (decoded != null && decoded > 0) videoResumed(now)
        val videoBytes = stats.receivedVideoBytesDelta
        if (videoIntervalMs != null && videoBytes != null && videoBytes >= 0 &&
            now - videoIntervalMs >= elapsedStart && videoBytes <= Long.MAX_VALUE - receivedVideoBytes
        ) {
            // Keep measured zero throughput during an outage. A counter gap
            // or a partial pre-session window contributes neither bytes nor time.
            observedBitrateMs += videoIntervalMs
            receivedVideoBytes += videoBytes
        }
        val activeVideoWindow = !confirmedIceOutage && recoveringSinceMs == null &&
            videoIntervalMs != null && now - videoIntervalMs >= activeSinceMs
        with(bucket(now)) {
            if (activeVideoWindow && videoIntervalMs != null) {
                if (decoded != null) {
                    val fps = (decoded * 1000.0 / videoIntervalMs).roundToInt()
                    observedFpsMs += videoIntervalMs
                    decodedFrameCount += decoded
                    if (fps < targetFps) belowTargetMs += videoIntervalMs
                    observe(PerformanceMetric.StreamFps, fps)
                }
                observe(PerformanceMetric.ReceivedFps, stats.receivedFps)
                observe(PerformanceMetric.RenderedFps, stats.renderedFps)
            }
            if (stats.transport == PerformanceTransport.WebRTC) {
                rttHistogram.observe(stats.pingMs)
                observe(PerformanceMetric.RttMs, stats.pingMs)
                stats.pingMs?.takeIf { it >= 0 }?.let { observe(PerformanceMetric.HighRttSamples, if (it >= 100) 1 else 0) }
            }
            observe(PerformanceMetric.NvstAttachmentRttMs, stats.nvstAttachmentRttMs)
            stats.nvstReceiver?.let { sample ->
                sample.probeRttMs?.let { rtt ->
                    val histogram = nvstHistogram ?: RttHistogram().also { nvstHistogram = it }
                    histogram.observe(rtt)
                    observe(PerformanceMetric.NvstProbeRttMs, rtt)
                }
                observe(PerformanceMetric.NvstInputQueueMs, sample.peakInputQueueMs)
                observe(PerformanceMetric.NvstAssemblyMs, sample.peakAssemblyMs)
                observe(PerformanceMetric.NvstSubmissionMs, sample.peakSubmissionMs)
                observe(PerformanceMetric.NvstIntervalLossPercent, sample.recentLossPct)
            }
            observe(PerformanceMetric.LongestDecodeIntervalMs, stats.longestDecodeIntervalMs)
            stats.surfaceRender?.let { surface ->
                surface.contributeTo(surfaceHistogram)
                observe(PerformanceMetric.SurfaceFps, surface.fps)
                observe(PerformanceMetric.SurfaceIntervalMs, surface.meanMs)
                observe(PerformanceMetric.SurfaceP95Ms, surface.p95Ms)
                observe(PerformanceMetric.SurfaceP99Ms, surface.p99Ms)
                observe(PerformanceMetric.SurfaceLongestMs, surface.longestMs)
            }
            observe(PerformanceMetric.ProcessCpuPercent, stats.processCpuPercent)
            observe(PerformanceMetric.VideoKbps, stats.bitrateKbps)
            observe(PerformanceMetric.DecodeMs, stats.decodeMs)
            observe(PerformanceMetric.JitterMs, stats.jitterMs)
            observe(PerformanceMetric.BufferMs, stats.jitterBufferMs)
            observe(PerformanceMetric.InterFrameMs, stats.interFrameMs)
            observe(PerformanceMetric.InterFrameDeviationMs, stats.interFrameDeviationMs)
            val lossMetric = if (stats.transport == PerformanceTransport.NVST)
                PerformanceMetric.NvstCumulativeLossPercent else PerformanceMetric.LossPercent
            observe(lossMetric, stats.packetLossPct)
            observe(PerformanceMetric.LostPackets, stats.packetsLostDelta)
            observe(PerformanceMetric.ReceivedPackets, stats.packetsReceivedDelta)
            observe(PerformanceMetric.DroppedFrames, stats.droppedFramesDelta)
            observe(PerformanceMetric.Freezes, stats.freezeCountDelta)
        }
    }

    fun device(now: Long, snapshot: AndroidRuntimeDiagnosticsSnapshot) {
        val metrics = bucket(now)
        snapshot.batteryPercent?.takeIf { it in 0..100 }?.let {
            if (firstBattery == null) firstBattery = it
            lastBattery = it
            charging = charging == true || snapshot.batteryCharging
            metrics.observe(PerformanceMetric.BatteryPercent, it)
        }
        metrics.observe(PerformanceMetric.BatteryC, snapshot.batteryTemperatureC)
        snapshot.thermalStatus.takeUnless { it == AndroidThermalStatus.Unknown }?.let {
            worstThermal = maxOf(worstThermal ?: it, it)
        }
    }

    fun recoveryStarted(now: Long) {
        if (recoveringSinceMs == null) recoveringSinceMs = now
    }

    fun recoveryAttempt(now: Long) {
        recoveryAttempts++
        recoveryStarted(now)
    }

    fun videoResumed(now: Long) {
        val started = recoveringSinceMs ?: return
        recoveringSinceMs = null
        activeSinceMs = maxOf(activeSinceMs, now)
        val duration = (now - started).coerceAtLeast(0)
        completedRecoveries++
        completedRecoveryMs += duration
        longestRecoveryMs = maxOf(longestRecoveryMs ?: 0, duration)
    }

    /** An unfinished checkpoint survives process death. The unobserved tail has unknown duration. */
    fun snapshotIfDue(now: Long, end: String? = null): SessionPerformance? {
        if (end == null && lastWrite?.let { now - it < CHECKPOINT_MS } == true) return null
        lastWrite = now
        return SessionPerformance(
            id, wallStart, (maxOf(now, lastElapsed) - elapsedStart).coerceAtLeast(0), ++revision, end,
            game.take(200), version, zone?.take(80), streamResolutionPixels(settings).let { "${it.first}x${it.second}" },
            settings.fps, settings.maxBitrateMbps, settings.codec, transports.toSet(), codecs.toSet(),
            resolutions.toSet(), width, buckets.map { (index, metrics) ->
                PerformanceBucket(index * width, metrics.mapValues { it.value.snapshot() })
            }, recoveryAttempts, firstBattery, lastBattery, charging, worstThermal,
            SessionVideoTiming(
                startupToVideoMs, targetFps, observedFpsMs.roundToLong(), decodedFrameCount, belowTargetMs.roundToLong(),
                observedIceOutageMs?.roundToLong(), completedRecoveries, completedRecoveryMs, longestRecoveryMs,
                recoveringSinceMs?.let { (now - it).coerceAtLeast(0) },
                observedBitrateMs.roundToLong().takeIf { it > 0 },
                receivedVideoBytes.takeIf { observedBitrateMs >= 0.5 },
            ), rttHistogram.snapshot(), nvstHistogram?.snapshot(), surfaceHistogram.snapshot(),
        )
    }

    companion object {
        const val MAX_BUCKETS = 180
        const val CHECKPOINT_MS = 120_000L
        private const val MAX_VIDEO_INTERVAL_MS = 3_000.0
    }
}
