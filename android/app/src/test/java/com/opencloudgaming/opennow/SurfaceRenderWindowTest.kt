package com.opencloudgaming.opennow

import org.junit.Assert.*
import org.junit.Test

class SurfaceRenderWindowTest {
    @Test fun delayedBurstUsesAndroidTimestampsAndDoesNotReplayAtNextPoll() {
        val window = SurfaceRenderWindow()
        val frame = 8_333_333L
        repeat(121) { window.rendered(50L + frame * it) }
        val result = window.drain(1_900_000_000L)!!
        assertEquals(120, result.fps)
        assertEquals(120, result.intervals)
        assertEquals(8.333333, result.meanMs, 0.000001)
        assertEquals(8.333333, result.p95Ms, 0.000001)
        assertNull(window.drain(1_950_000_000L))
        repeat(120) { window.rendered(50L + frame * (121 + it)) }
        assertEquals(120, window.drain(2_000_000_050L)!!.intervals)
    }

    @Test fun irregularDeliveryPreservesPercentilesAndLongStall() {
        val window = SurfaceRenderWindow()
        var now = 0L
        window.rendered(now)
        repeat(100) { index ->
            now += when (index) {
                in 0..93 -> 8_000_000L
                in 94..97 -> 16_000_000L
                98 -> 25_000_000L
                else -> 250_000_000L
            }
            window.rendered(now)
        }
        val result = window.drain(now)!!
        assertEquals(16.0, result.p95Ms, 0.0)
        assertEquals(25.0, result.p99Ms, 0.0)
        assertEquals(250.0, result.longestMs, 0.0)
        assertEquals(92, result.fps)
    }

    @Test fun incompleteStaleOrInsufficientSamplesCannotImplyLivePresentation() {
        val window = SurfaceRenderWindow()
        assertNull(window.drain(0))
        window.rendered(0)
        window.rendered(20_000_000)
        assertNull(window.drain(20_000_000))
        window.rendered(220_000_000)
        assertNull(window.drain(3_220_000_000))
        window.rendered(3_230_000_000)
        assertNull(window.drain(3_240_000_000))
        window.rendered(3_200_000_000)
        window.rendered(3_500_000_000)
        assertNull(window.drain(3_500_000_000))
        repeat(1100) { window.rendered(4_000_000_000L + 1_000_000L * it) }
        assertNull(window.drain(5_100_000_000L))
    }

    @Test fun delayedRetiredCodecCallbacksCannotFillATextureOrReplacementReport() {
        val retired = SurfaceRenderWindow()
        val next = SurfaceRenderWindow()
        repeat(60) { retired.rendered(it * 16_666_667L) }
        assertNull(next.drain(1_000_000_000L))
        val collector = SessionPerformanceCollector("fixture", StreamSettings(), null, "test", 0, 0)
        collector.record(1000, StreamRuntimeStats(renderedFps = 90, decodedFps = 120))
        collector.record(2000, StreamRuntimeStats(surfaceRender = retired.drain(1_000_000_000L)))
        val report = PerformanceHistorySummary(collector.snapshotIfDue(2100, "stop")!!)
        assertEquals(1L, report.range(PerformanceMetric.SurfaceFps)!!.count)
        assertEquals(60.0, report.range(PerformanceMetric.SurfaceFps)!!.average, 0.0)
        assertNull(report.range(PerformanceMetric.RenderedFps))
    }
}
