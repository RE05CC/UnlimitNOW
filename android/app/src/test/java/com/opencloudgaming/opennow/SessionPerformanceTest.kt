package com.opencloudgaming.opennow

import org.junit.Assert.*
import org.junit.Test

class SessionPerformanceTest {
    private val base = InboundVideoCounters("rtp", 1000.0, 100, 10, 10, 0.1, 0, 40, 1, 0, 0.8, 0.4, 10, 8, null)

    @Test fun measuresOnlyComparableCountersAndPreservesSlowDecodeAndZeroProgress() {
        val next = base.copy(atMs = 2000.0, bytes = 125100, decoded = 11, decodeSeconds = 0.19,
            interFrameSeconds = 0.92, rendered = 10, bufferSeconds = 0.408, emitted = 12, dropped = 4, freezes = 1)
        val stats = next.interval(base)
        assertEquals(1000, stats.bitrateKbps)
        assertEquals(0, stats.receivedFps)
        assertEquals(90.0, stats.decodeMs!!, 0.001)
        assertEquals(60.0, stats.interFrameMs!!, 0.001)
        assertEquals(4.0, stats.jitterBufferMs!!, 0.001)
        assertEquals(3L, stats.droppedFramesDelta)
        assertEquals(1L, stats.freezeCountDelta)
        assertEquals(1L, stats.decodedFramesDelta)
        assertEquals(2, stats.renderedFps)
        assertNull(next.copy(id = "other").interval(base).decodedFps)
        assertNull(next.copy(bytes = 1).interval(base).bitrateKbps)
        assertNull(next.interval(base.copy(bytes = null)).bitrateKbps)
        assertNull(next.copy(decodeSeconds = null).interval(base).decodeMs)
        assertNull(next.copy(lostPackets = null).interval(base).packetsReceivedDelta)
        assertNull(next.copy(atMs = base.atMs).interval(base).bitrateKbps)
    }

    @Test fun videoBitrateWeightsValidIntervalsAndKeepsConfirmedOutageZeros() {
        val session = SessionPerformanceCollector("fixture", StreamSettings(), null, "test", 0, 1000)
        val normal = StreamRuntimeStats(transport = PerformanceTransport.WebRTC, receivedVideoBytesDelta = 125_000L,
            videoIntervalMs = 500.0, processCpuPercent = 145.0, decodedFramesDelta = 45)
        session.record(1_001, normal) // pre-session time
        session.record(1_500, normal)
        session.record(3_000, normal.copy(videoIntervalMs = 1_500.0, decodedFramesDelta = 90))
        session.record(4_000, normal.copy(videoIntervalMs = 1_000.0, decodedFramesDelta = 0,
            receivedVideoBytesDelta = 0L, icePathDownForVideoInterval = true))
        session.record(5_000, normal.copy(receivedVideoBytesDelta = null, decodedFramesDelta = null))
        session.record(9_000, normal.copy(videoIntervalMs = 4_000.0))
        val report = PerformanceHistorySummary(session.snapshotIfDue(9_001, "stopped")!!)
        assertEquals(67.5, report.activeDecodedFps!!, 0.001)
        assertEquals(3_000L, report.session.videoTiming!!.observedBitrateMs)
        assertEquals(250_000L, report.session.videoTiming!!.receivedVideoBytes)
        assertEquals(2000.0 / 3, report.measuredVideoKbps!!, 0.001)
        assertEquals(145.0, report.range(PerformanceMetric.ProcessCpuPercent)!!.average, 0.001)
        val old = report.session.copy(videoTiming = null)
        assertNull(PerformanceHistorySummary(old).measuredVideoKbps)
    }

    @Test fun longSessionsRetainExtremaCountsAndMissingDataInBoundedSpace() {
        val collector = SessionPerformanceCollector("fixture", StreamSettings(), "zone", "test", 900L, 100L)
        val normal = StreamRuntimeStats(transport = PerformanceTransport.WebRTC, decodedFramesDelta = 60, videoIntervalMs = 1_000.0)
        for (i in 1..36_000) collector.record(100L + 1000L * i,
            if (i == 18_000) normal.copy(decodedFramesDelta = 0, pingMs = 175) else normal)
        val report = collector.snapshotIfDue(36_000_100L, "stopped")!!
        assertEquals(36_000_000L, report.elapsedMs)
        assertTrue(report.buckets.size <= SessionPerformanceCollector.MAX_BUCKETS)
        val fps = report.buckets.mapNotNull { it.metrics[PerformanceMetric.StreamFps] }
        assertEquals(36_000L, fps.sumOf { it.count })
        assertEquals(35_999 * 60.0, fps.sumOf { it.total }, 0.0)
        assertEquals(0.0, fps.minOf { it.minimum }, 0.0)
        assertEquals(60.0, fps.maxOf { it.maximum }, 0.0)
        assertEquals(1L, report.buckets.mapNotNull { it.metrics[PerformanceMetric.HighRttSamples] }.sumOf { it.count })
        assertTrue(report.buckets.all { PerformanceMetric.DroppedFrames !in it.metrics })
        assertNull(report.firstBatteryPercent)
        assertNull(report.worstThermal)
        assertEquals(report, OpenNowJson.decodeFromString<SessionPerformance>(OpenNowJson.encodeToString(report)))
    }

    @Test fun checkpointsKeepIdentityAndSeparateDeviceReadingsFromMedia() {
        val collector = SessionPerformanceCollector("game", StreamSettings(), null, "2.7", 1_000L, 0L)
        val first = collector.snapshotIfDue(1L)!!
        assertNull(collector.snapshotIfDue(119_999L))
        collector.record(120_000L, StreamRuntimeStats(transport = PerformanceTransport.NVST, packetLossPct = 2.5, pingMs = 40, nvstAttachmentRttMs = 40))
        collector.device(120_000L, AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 90, batteryTemperatureC = 33f))
        collector.device(150_000L, AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 88, thermalStatus = AndroidThermalStatus.Light))
        collector.recoveryAttempt(150_000L)
        val last = collector.snapshotIfDue(151_000L, "stream error")!!
        assertEquals(first.id, last.id)
        assertTrue(last.revision > first.revision)
        assertEquals(1, last.observedRecoveryAttempts)
        assertEquals(90, last.firstBatteryPercent)
        assertEquals(88, last.lastBatteryPercent)
        assertEquals(false, last.observedCharging)
        assertEquals(AndroidThermalStatus.Light, last.worstThermal)
        assertTrue(last.buckets.any { PerformanceMetric.NvstCumulativeLossPercent in it.metrics })
        assertTrue(last.buckets.all { PerformanceMetric.LostPackets !in it.metrics })
        assertNull(PerformanceHistorySummary(last).range(PerformanceMetric.RttMs))
        assertEquals(40.0, PerformanceHistorySummary(last).range(PerformanceMetric.NvstAttachmentRttMs)!!.average, 0.0)
    }

    @Test fun graphSummaryRetainsPacketTotalsAndBatteryUncertainty() {
        val collector = SessionPerformanceCollector("fixture", StreamSettings(), null, "test", 1, 0)
        collector.record(1000, StreamRuntimeStats(transport = PerformanceTransport.WebRTC, packetsLostDelta = 2, packetsReceivedDelta = 8))
        collector.record(11000, StreamRuntimeStats(transport = PerformanceTransport.WebRTC, packetsLostDelta = 8, packetsReceivedDelta = 82))
        collector.device(12000, AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 84))
        assertNull(PerformanceHistorySummary(collector.snapshotIfDue(13000)!!).batteryDropPoints)
        collector.device(42000, AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 80, batteryCharging = true))
        val summary = PerformanceHistorySummary(collector.snapshotIfDue(45000, "stopped")!!)
        assertEquals(10.0, summary.webRtcLossPercent!!, 0.0)
        assertNull(summary.batteryDropPoints)
    }

    @Test fun activeCoverageExcludesWarmupAndRecoveryButKeepsMeasuredZeroAndCatchUp() {
        val collector = SessionPerformanceCollector("fixture", StreamSettings(fps = 120), null, "2.8", 900L, 1_000L,
            startupToVideoMs = 2_100L)
        val sample = StreamRuntimeStats(transport = PerformanceTransport.WebRTC, fps = 120,
            videoIntervalMs = 1_000.0, decodedFramesDelta = 129, receivedVideoBytesDelta = 10_000)
        collector.record(1_500L, sample.copy(decodedFramesDelta = 0))
        collector.record(2_500L, sample)
        collector.record(3_500L, sample.copy(decodedFramesDelta = 0))
        collector.record(4_500L, sample.copy(decodedFramesDelta = 0, receivedVideoBytesDelta = 0, icePathDownForVideoInterval = true))
        collector.recoveryAttempt(4_500L)
        collector.record(5_500L, sample.copy(decodedFramesDelta = 0))
        collector.record(6_500L, sample.copy(decodedFramesDelta = 12))
        collector.record(7_500L, sample.copy(decodedFramesDelta = 114))
        collector.record(8_500L, sample.copy(decodedFramesDelta = null))
        collector.recoveryStarted(9_000L)
        val report = collector.snapshotIfDue(9_800L, "stopped")!!
        val timing = report.videoTiming!!
        val fps = PerformanceHistorySummary(report).range(PerformanceMetric.StreamFps)!!
        assertEquals(3L, fps.count)
        assertEquals(129.0, fps.maximum, 0.0)
        assertEquals(0.0, fps.minimum, 0.0)
        assertEquals(3_000L, timing.observedFpsMs)
        assertEquals(243L, timing.decodedFrameCount)
        assertEquals(2_000L, timing.belowTargetMs)
        assertEquals(1_000L, timing.observedIceOutageMs)
        assertEquals(2_100L, timing.startupToVideoMs)
        assertEquals(1, timing.completedRecoveries)
        assertEquals(2_000L, timing.longestRecoveryMs)
        assertEquals(800L, timing.unfinishedRecoveryMs)
    }

    @Test fun sampledRttHasPercentilesAndCountsEpisodesAcrossConsecutiveHighReadings() {
        val collector = SessionPerformanceCollector("fixture", StreamSettings(), null, "2.8", 900L, 0L)
        val trace = List(95) { 20 } + listOf(47, 1456, 800, 21, 5000)
        trace.forEachIndexed { index, rtt ->
            collector.record(index * 1000L, StreamRuntimeStats(transport = PerformanceTransport.WebRTC, pingMs = rtt))
        }
        val rtt = collector.snapshotIfDue(101_000L)?.rttDistribution!!
        assertEquals(SampledRttDistribution(100, 20, 20, 1456, 2), rtt)
    }

    @Test fun legacyReportDeserializesWithOriginalFpsAndMissingNewFields() {
        val legacy = """
            {"id":"2.7-report","startedAtEpochMs":0,"elapsedMs":10000,"revision":1,"end":"stopped",
            "game":"game","appVersion":"2.7.0","zone":null,"configuredResolution":"1920x1080","configuredFps":120,
            "configuredBitrateMbps":40,"configuredCodec":"H264","transports":["WebRTC"],"codecs":[],"resolutions":[],
            "bucketWidthMs":10000,"buckets":[{"offsetMs":0,"metrics":{"StreamFps":{"count":2,"total":129,"minimum":0,"maximum":129}}}],
            "observedRecoveryAttempts":0,"firstBatteryPercent":null,"lastBatteryPercent":null,"observedCharging":null,"worstThermal":null}
        """.trimIndent()
        val report = OpenNowJson.decodeFromString<SessionPerformance>(legacy)
        assertNull(report.videoTiming)
        assertNull(report.rttDistribution)
        assertEquals(64.5, PerformanceHistorySummary(report).range(PerformanceMetric.StreamFps)!!.average, 0.0)
    }

    @Test fun partialReportKeepsMissingCodecResolutionAndQualityUnknown() {
        val settings = StreamSettings()
        val acc = StreamSessionReportAccumulator(StreamReportLaunchProfile("game", settings, settings, settings), 0)
        acc.record(StreamRuntimeStats(bitrateKbps = 7_000))
        val report = acc.finish(1_000)!!
        assertNull(report.score)
        assertNull(report.deliveredCodec)
        assertNull(report.deliveredResolution)
    }
}
