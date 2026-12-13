package com.opencloudgaming.opennow

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class NvstReceiverSampleTest {
    @Test fun nativeFieldsPreserveZeroesAndRejectInvalidOrMissingSamples() {
        val parsed = parseNvstNetworkMetrics("2,1,24,2,1.75,6,18,4")
        assertEquals(NvstReceiverSample(24, 1.75, 6.0, 18.0, 4.0), parsed.receiver)
        assertEquals(1.0, parsed.lossPct!!, 0.0)
        assertEquals(NvstReceiverSample(), parseNvstNetworkMetrics(",,,2,,,,").receiver)
        assertEquals(NvstReceiverSample(), parseNvstNetworkMetrics(",,Infinity,1,-1,NaN,-Infinity,101").receiver)
        assertEquals(NvstReceiverSample(0, 0.0, 0.0, 0.0, 0.0), parseNvstNetworkMetrics("0,0,0,0,0,0,0,0").receiver)
        assertNull(parseNvstNetworkMetrics("0,0,0,0").receiver)
    }

    @Test fun recentLossUsesOnlyNewTrafficAndDoesNotReplayCumulativeLossAfterRecovery() {
        val previous = StreamRuntimeStats(transport = PerformanceTransport.NVST, packetLossPct = 8.0)
        assertNull(previous.currentLossPct)
        assertNull(streamNetworkWarning(previous))
        val current = previous.copy(nvstReceiver = NvstReceiverSample(recentLossPct = 5.0))
        assertEquals("loss", streamNetworkWarning(current)?.key)
        assertNull(streamNetworkWarning(current.copy(nvstReceiver = NvstReceiverSample(recentLossPct = 0.0))))
    }

    @Test fun attachmentAndFreshProbesRemainSeparateInMixedTransportReports() {
        val collector = SessionPerformanceCollector("fixture", StreamSettings(), null, "test", 0L, 0L)
        collector.record(1000, StreamRuntimeStats(transport = PerformanceTransport.WebRTC, pingMs = 100))
        val base = StreamRuntimeStats(transport = PerformanceTransport.NVST, packetLossPct = 1.0)
        collector.record(2000, base.copy(pingMs = 30, nvstAttachmentRttMs = 30,
            nvstReceiver = NvstReceiverSample(30, 1.75, 6.0, 18.0, 4.0)))
        collector.record(3000, base.copy(nvstReceiver = NvstReceiverSample()))
        collector.record(4000, base.copy(pingMs = 44, nvstReceiver = NvstReceiverSample(44)))
        val session = collector.snapshotIfDue(4500, "stopped")!!
        val report = PerformanceHistorySummary(session)
        assertEquals(1L, session.rttDistribution!!.samples)
        assertEquals(100, session.rttDistribution!!.medianMs)
        assertEquals(SampledRttDistribution(2, 30, 44, 44, 0), session.nvstRttDistribution)
        assertEquals(30.0, report.range(PerformanceMetric.NvstAttachmentRttMs)!!.average, 0.0)
        assertEquals(37.0, report.range(PerformanceMetric.NvstProbeRttMs)!!.average, 0.0)
        assertEquals(4.0, report.range(PerformanceMetric.NvstIntervalLossPercent)!!.maximum, 0.0)
        assertEquals(1.0, report.range(PerformanceMetric.NvstCumulativeLossPercent)!!.average, 0.0)
        assertEquals(1.75, report.range(PerformanceMetric.NvstInputQueueMs)!!.maximum, 0.0)
        assertEquals(session, OpenNowJson.decodeFromString<SessionPerformance>(OpenNowJson.encodeToString(session)))
    }

    @Test fun finiteHistoryCannotContainBadNativeCounters() {
        val stats = StreamRuntimeStats(nvstReceiver = NvstReceiverSample(1, Double.NaN,
            Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 101.0), longestDecodeIntervalMs = Double.NaN)
        val safe = stats.finiteDiagnosticValues()
        assertEquals(NvstReceiverSample(probeRttMs = 1), safe.nvstReceiver)
        assertNull(safe.longestDecodeIntervalMs)
    }
}
