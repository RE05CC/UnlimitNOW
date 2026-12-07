package com.opencloudgaming.opennow

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable enum class PerformanceTransport { WebRTC, NVST }

@Serializable
internal enum class PerformanceMetric {
    StreamFps, ReceivedFps, DecodedFps, RttMs, NvstAttachmentRttMs, VideoKbps, DecodeMs, JitterMs, BufferMs, InterFrameMs, InterFrameDeviationMs,
    LossPercent, NvstCumulativeLossPercent, HighRttSamples, LostPackets, ReceivedPackets, DroppedFrames, Freezes, BatteryPercent, BatteryC,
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
internal data class SessionPerformance(
    val id: String, val startedAtEpochMs: Long, val elapsedMs: Long, val revision: Long,
    val end: String?, val game: String, val appVersion: String, val zone: String?,
    val configuredResolution: String, val configuredFps: Int, val configuredBitrateMbps: Int,
    val configuredCodec: VideoCodec, val transports: Set<PerformanceTransport>, val codecs: Set<String>,
    val resolutions: Set<String>, val bucketWidthMs: Long, val buckets: List<PerformanceBucket>,
    val observedRecoveryAttempts: Int, val firstBatteryPercent: Int?, val lastBatteryPercent: Int?,
    val observedCharging: Boolean?, val worstThermal: AndroidThermalStatus?,
)

/** Main-thread session owner. No frame callbacks, polling, network or disk operations. */
internal class SessionPerformanceCollector(
    private val game: String,
    private val settings: StreamSettings,
    private val zone: String?,
    private val version: String,
    private val wallStart: Long,
    private val elapsedStart: Long,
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
        with(bucket(now)) {
            observe(PerformanceMetric.StreamFps, stats.fps)
            observe(PerformanceMetric.ReceivedFps, stats.receivedFps)
            observe(PerformanceMetric.DecodedFps, stats.decodedFps)
            if (stats.transport == PerformanceTransport.WebRTC) {
                observe(PerformanceMetric.RttMs, stats.pingMs)
                stats.pingMs?.takeIf { it >= 0 }?.let { observe(PerformanceMetric.HighRttSamples, if (it >= 100) 1 else 0) }
            }
            observe(PerformanceMetric.NvstAttachmentRttMs, stats.nvstAttachmentRttMs)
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

    fun recoveryAttempt() { recoveryAttempts++ }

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
        )
    }

    companion object {
        const val MAX_BUCKETS = 180
        const val CHECKPOINT_MS = 120_000L
    }
}
