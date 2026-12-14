package com.opencloudgaming.opennow

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class SessionSurfaceTimingTest {
    private fun session(target: Int = 120) = SessionPerformanceCollector(
        game = "fixture", settings = StreamSettings(), zone = null, version = "test",
        wallStart = 0, elapsedStart = 0, targetFps = target,
    )

    private fun batch(vararg ns: Long): StreamRuntimeStats {
        val window = SurfaceRenderWindow()
        var now = 0L
        window.rendered(now)
        ns.forEach { now += it; window.rendered(now) }
        return StreamRuntimeStats(transport = PerformanceTransport.WebRTC, surfaceRender = window.drain(now)!!)
    }

    @Test fun ranksUseEveryReportedIntervalEvenWhenWindowsHaveDifferentSizes() {
        val session = session()
        session.record(1_000, batch(*LongArray(98) { 8_333_333L }))
        val first = session.snapshotIfDue(1_000)!!.surfaceTiming!!
        session.record(2_000, batch(37_000_001L, 120_000_000L))
        val report = session.snapshotIfDue(3_000, "stopped")!!
        val timing = report.surfaceTiming!!
        assertEquals(98L, first.intervals)
        assertEquals(100L, timing.intervals)
        val elapsed = 98L * 8_333_333L + 37_000_001L + 120_000_000L
        assertEquals(elapsed, timing.observedNs)
        assertEquals(elapsed / 100_000_000.0, timing.meanMs, 1e-9)
        assertEquals(100_000_000_000.0 / elapsed, timing.averageFps, 1e-9)
        assertEquals(8.4, timing.medianMs!!, 0.0)
        assertEquals(8.4, timing.p95Ms!!, 0.0)
        assertEquals(37.1, timing.p99Ms!!, 0.0)
        assertEquals(120_000_000L, timing.longestNs)
        assertEquals(2L, timing.slowIntervals)
        assertEquals(0L, timing.over250Ms)
        assertEquals(report, OpenNowJson.decodeFromString<SessionPerformance>(OpenNowJson.encodeToString(report)))
    }

    @Test fun upperTailIsExplicitAndBoundaryCountsAreExact() {
        val histogram = SessionSurfaceHistogram(60)
        assertNull(histogram.snapshot())
        histogram.observe(longArrayOf(-1, 0, 25_000_000, 25_000_001, 250_000_000, 250_000_001))
        with(histogram.snapshot()!!) {
            assertEquals(4L, intervals)
            assertEquals(3L, slowIntervals)
            assertEquals(1L, over250Ms)
            assertEquals(250_000_001L, longestNs)
            assertEquals(25.1, medianMs!!, 0.0)
            assertNull(p95Ms)
            assertNull(p99Ms)
        }
        val unknown = SessionSurfaceHistogram(0)
        unknown.observe(longArrayOf(250_000_000))
        assertEquals(250.0, unknown.snapshot()!!.p99Ms!!, 0.0)
        assertNull(unknown.snapshot()!!.slowIntervals)
    }

    @Test fun diagnosticsAndPersistedSummariesCannotReconstructOrRetainRawFrames() {
        val sample = batch(*LongArray(12) { 16_666_667L })
        val history = DiagnosticStreamHistory(2)
        history.record(0, sample)
        val serial = OpenNowJson.encodeToString(sample)
        assertFalse(serial.contains("observedNs"))
        assertFalse(serial.contains("16666667"))
        val collector = session()
        collector.record(500, history.capture().samples.single().stats)
        collector.record(750, OpenNowJson.decodeFromString<StreamRuntimeStats>(serial))
        assertNull(collector.snapshotIfDue(1000)!!.surfaceTiming)
        collector.record(1500, sample)
        assertEquals(12L, collector.snapshotIfDue(2000, "stopped")!!.surfaceTiming!!.intervals)
    }

    @Test fun missingWindowsAndLegacyRecordsRemainUnknown() {
        val collector = session()
        collector.record(1_000, StreamRuntimeStats(renderedFps = 60, decodedFps = 120))
        val saved = collector.snapshotIfDue(3_000, "stopped")!!
        val legacy = OpenNowJson.encodeToString(saved).replace(",\"surfaceTiming\":null", "")
        assertNull(OpenNowJson.decodeFromString<SessionPerformance>(legacy).surfaceTiming)
    }

    @Test fun sixHoursAt120FpsKeepCoverageAndTailAcrossCheckpointCompaction() {
        val session = session()
        val steady = batch(*LongArray(120) { 8_333_333L })
        val stalled = batch(400_000_000L)
        val seconds = 6 * 60 * 60
        repeat(seconds) { index ->
            val now = 1_000L * (index + 1)
            session.record(now, if (index % 60 == 0) stalled else steady)
            session.snapshotIfDue(now)
        }
        val report = session.snapshotIfDue(seconds * 1000L, "stopped")!!
        assertTrue(report.buckets.size <= SessionPerformanceCollector.MAX_BUCKETS)
        assertTrue(report.bucketWidthMs > 10_000L)
        with(report.surfaceTiming!!) {
            assertEquals((seconds - 360) * 120L + 360L, intervals)
            assertEquals(360L, over250Ms)
            assertEquals(360L, slowIntervals)
            assertEquals(8.4, p99Ms!!, 0.0)
            assertEquals(400_000_000L, longestNs)
        }
        assertTrue(OpenNowJson.encodeToString(report.surfaceTiming).length < 300)
    }
}
