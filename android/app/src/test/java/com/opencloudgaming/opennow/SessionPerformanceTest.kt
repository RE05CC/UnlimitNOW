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
        assertNull(next.copy(id = "other").interval(base).decodedFps)
        assertNull(next.copy(bytes = 1).interval(base).bitrateKbps)
        assertNull(next.interval(base.copy(bytes = null)).bitrateKbps)
        assertNull(next.copy(decodeSeconds = null).interval(base).decodeMs)
        assertNull(next.copy(lostPackets = null).interval(base).packetsReceivedDelta)
        assertNull(next.copy(atMs = base.atMs).interval(base).bitrateKbps)
    }

    @Test fun longSessionsRetainExtremaCountsAndMissingDataInBoundedSpace() {
        val collector = SessionPerformanceCollector("fixture", StreamSettings(), "zone", "test", 900L, 100L)
        val normal = StreamRuntimeStats(fps = 60, transport = PerformanceTransport.WebRTC)
        for (i in 0 until 36_000) collector.record(100L + 1000L * i, if (i == 18_000) normal.copy(fps = 0, pingMs = 175) else normal)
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
        collector.recoveryAttempt()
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
