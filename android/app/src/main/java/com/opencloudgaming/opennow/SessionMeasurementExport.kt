package com.opencloudgaming.opennow

import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private val publicVersion = Regex("""[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}(?:-dev|-rc[0-9]{1,2})?""")

/** No general session serializer here. New history fields stay private by default. */
internal fun exportSessionMeasurements(reports: List<PerformanceHistorySummary>): String {
    require(reports.size in 1..2)
    return buildJsonObject {
        put("schema", "unlimitnow.measurements/1")
        putJsonArray("sessions") { reports.forEach { add(it.measurements()) } }
    }.toString()
}

private fun PerformanceHistorySummary.measurements() = buildJsonObject {
    val report = this@measurements
    put("version", session.appVersion.takeIf(publicVersion::matches))
    put("outcome", when (session.end) {
        null -> "partial"
        "stopped" -> "stopped"
        "stream error" -> "stream_error"
        "recovery failed" -> "recovery_failed"
        else -> "disconnected"
    })
    put("elapsed_ms", session.elapsedMs)
    putJsonObject("requested") {
        put("size", measuredVideoResolution(session.configuredResolution))
        put("fps", session.configuredFps)
        put("ceiling_mbps", session.configuredBitrateMbps)
        put("codec", session.configuredCodec.name)
    }
    putJsonObject("observed") {
        putJsonArray("transports") { session.transports.forEach { add(it.name) } }
        putJsonArray("sizes") {
            session.resolutions.mapNotNull(::measuredVideoResolution).distinct().take(16).forEach { add(it) }
        }
        putJsonArray("codecs") {
            session.codecs.mapNotNull { name ->
                when (name.uppercase()) {
                    "H264", "H.264", "AVC" -> "H264"
                    "H265", "H.265", "HEVC" -> "H265"
                    "AV1", "AV01" -> "AV1"
                    else -> null
                }
            }.distinct().forEach { add(it) }
        }
    }
    put("recovery_attempts", session.observedRecoveryAttempts)
    session.videoTiming?.let { timing ->
        putJsonObject("video") {
            put("startup_to_video_ms", timing.startupToVideoMs)
            put("initial_target_fps", timing.targetFps)
            put("active_decoded_fps", report.activeDecodedFps)
            put("decode_coverage_ms", timing.observedFpsMs)
            put("below_target_ms", timing.belowTargetMs.takeIf { timing.observedFpsMs > 0 })
            put("received_kbps", report.measuredVideoKbps)
            put("bitrate_coverage_ms", timing.observedBitrateMs)
            put("observed_ice_outage_ms", timing.observedIceOutageMs)
            put("completed_recoveries", timing.completedRecoveries)
            put("completed_recovery_ms", timing.completedRecoveryMs)
            put("longest_recovery_ms", timing.longestRecoveryMs)
            put("unfinished_recovery_ms", timing.unfinishedRecoveryMs)
        }
    }
    session.surfaceTiming?.let { timing ->
        putJsonObject("media_codec_surface") {
            put("intervals", timing.intervals)
            put("observed_ns", timing.observedNs)
            put("average_fps", timing.averageFps)
            put("mean_ms", timing.meanMs)
            put("median_upper_ms", timing.medianMs)
            put("p95_upper_ms", timing.p95Ms)
            put("p99_upper_ms", timing.p99Ms)
            put("longest_ns", timing.longestNs)
            put("over_250_ms", timing.over250Ms)
            put("over_1_5_periods", timing.slowIntervals)
        }
    }
    session.rttDistribution?.let { rtt("webrtc_rtt", it, range(PerformanceMetric.RttMs)) }
    session.nvstRttDistribution?.let { rtt("nvst_probe_rtt", it, range(PerformanceMetric.NvstProbeRttMs)) }
    put("webrtc_packet_loss_pct", webRtcLossPercent)
    put("webrtc_packets_received", range(PerformanceMetric.ReceivedPackets)?.total?.toLong())
    put("webrtc_packets_lost", range(PerformanceMetric.LostPackets)?.total?.toLong())
    put("receiver_dropped_frames", range(PerformanceMetric.DroppedFrames)?.total?.toLong())
    put("receiver_freezes", range(PerformanceMetric.Freezes)?.total?.toLong())
    put("battery_drop_points", batteryDropPoints)
    put("charging_observed", session.observedCharging)
    put("worst_thermal", session.worstThermal?.logValue)
    putJsonObject("samples") {
        fun addSeries(key: String, metric: PerformanceMetric) {
            val series = report.range(metric)?.takeIf { it.count > 0 } ?: return
            putJsonObject(key) {
                put("count", series.count)
                put("mean", series.average)
                put("min", series.minimum)
                put("max", series.maximum)
            }
        }
        addSeries("received_fps", PerformanceMetric.ReceivedFps)
        addSeries("receiver_rendered_fps", PerformanceMetric.RenderedFps)
        addSeries("decode_ms", PerformanceMetric.DecodeMs)
        addSeries("jitter_ms", PerformanceMetric.JitterMs)
        addSeries("jitter_buffer_ms", PerformanceMetric.BufferMs)
        addSeries("receiver_interval_ms", PerformanceMetric.InterFrameMs)
        addSeries("nvst_interval_loss_pct", PerformanceMetric.NvstIntervalLossPercent)
        addSeries("nvst_peak_input_queue_ms", PerformanceMetric.NvstInputQueueMs)
        addSeries("nvst_peak_assembly_ms", PerformanceMetric.NvstAssemblyMs)
        addSeries("nvst_peak_submission_ms", PerformanceMetric.NvstSubmissionMs)
        addSeries("battery_percent", PerformanceMetric.BatteryPercent)
        addSeries("battery_c", PerformanceMetric.BatteryC)
        addSeries("process_cpu_percent", PerformanceMetric.ProcessCpuPercent)
    }
}

private fun JsonObjectBuilder.rtt(key: String, rtt: SampledRttDistribution, range: PerformanceRange?) {
    fun Int.inRange() = takeIf { it in 0 until SampledRttDistribution.OVERFLOW_MS }
    putJsonObject(key) {
        put("samples", rtt.samples)
        put("mean_ms", range?.takeIf { it.count > 0 }?.average)
        put("median_ms", rtt.medianMs.inRange())
        put("p95_ms", rtt.p95Ms.inRange())
        put("p99_ms", rtt.p99Ms.inRange())
        put("overflow_above_ms", SampledRttDistribution.OVERFLOW_MS - 1)
        put("severe_threshold_ms", SampledRttDistribution.SEVERE_RTT_MS)
        put("severe_episodes", rtt.severeEpisodes)
    }
}
