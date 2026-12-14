package com.opencloudgaming.opennow

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class StreamBarGeometryTest {
    private val landscape = IntSize(900, 416)
    private val video = StreamVideoLayout(landscape, IntSize(740, 416))
    private val full = IntRect(0, 0, 900, 416)

    private fun grid(
        mode: StreamStatsDock = StreamStatsDock.Automatic,
        safe: IntRect = full,
        presentation: StreamVideoLayout? = video,
        count: Int = 7,
        buttons: Int = 0,
        px: Float = 11f,
    ) = streamBarGrid(presentation, safe, mode, count, buttons, px, density = 1f)

    @Test fun ultrawideFitHandlesTheCutoutOnEitherSideAndRespectsExplicitChoices() {
        assertTrue(grid()!!.box.left > 820)
        assertTrue(grid(safe = full.copy(right = 873))!!.box.right < 80)
        assertTrue(grid(safe = full.copy(left = 30))!!.box.left > 820)
        assertTrue(grid(StreamStatsDock.LeftOrTop)!!.box.right < 80)
        assertNull(grid(StreamStatsDock.LeftOrTop, safe = full.copy(left = 38)))
        assertTrue(grid(StreamStatsDock.RightOrBottom)!!.box.left > 820)
        assertNull(grid(StreamStatsDock.Floating))
    }

    @Test fun rotationUsesTopAndBottomWithSafeInsets() {
        val fit = StreamVideoLayout(IntSize(416, 900), IntSize(416, 234))
        val safe = IntRect(0, 28, 416, 852)
        val top = grid(StreamStatsDock.LeftOrTop, safe, fit, count = 17, buttons = 2)!!
        val bottom = grid(StreamStatsDock.RightOrBottom, safe, fit, count = 17, buttons = 2)!!
        assertTrue(top.box.top >= 28 && top.box.bottom < 333)
        assertTrue(bottom.box.top > 567 && bottom.box.bottom <= 852)
        assertTrue(top.columns > 1 && top.rows > 1)
    }

    @Test fun slimHorizontalBarsUseOneLineOnlyWhenItFits() {
        val fit = video.copy(renderer = IntSize(900, 380))
        val slim = grid(presentation = fit, count = 4)!!
        assertTrue(slim.singleLine)
        assertEquals(1, slim.rows)
        assertNull(grid(presentation = fit, count = 4, buttons = 1))
        assertNull(grid(presentation = fit, count = 4, px = 16f))
    }

    @Test fun zoomAndPanMoveTheBoundariesAndStretchDisablesDocking() {
        assertNull(grid(presentation = video.copy(renderer = landscape)))
        assertNull(grid(presentation = video.copy(scale = 1.2f)))
        val panned = video.copy(scale = 1.2f, offset = Offset(90f, 0f))
        assertTrue(grid(presentation = panned)!!.box.right < panned.bounds()!!.left)
        assertNull(grid(presentation = video.copy(scale = Float.NaN)))
        assertNull(grid(presentation = video.copy(renderer = IntSize.Zero)))
        assertNull(grid(presentation = null))
    }

    @Test fun extremeFontsAndTooManyItemsFallBackRatherThanHidingOrCoveringThePicture() {
        assertNull(grid(count = 0))
        assertNull(grid(count = 1, px = 20f))
        assertNull(grid(count = 17))
        assertNull(grid(count = 9, buttons = 2))
        assertEquals(8, grid(count = 6, buttons = 2)!!.rows)
    }

    @Test fun everyReturnedGridStaysInsideTheSafeAreaAndOutsideTheMeasuredVideo() {
        var placed = 0
        for (size in listOf(900 to 416, 416 to 900, 3120 to 1440, 2340 to 1080, 1921 to 1041, 887 to 399)) {
            val (w, h) = size
            val viewport = IntSize(w, h)
            val d = w.coerceAtLeast(h) / 900f
            val safe = IntRect(w / 35, h / 48, w - w / 60, h - h / 32)
            for ((vw, vh) in listOf(1920 to 1080, 2560 to 1080, 1280 to 960, 3840 to 2160, 2340 to 1080)) {
                val (rw, rh) = aspectFitStreamSurfaceSize(vw, vh, w, h)
                for (scale in listOf(1f, 1.07f, 1.8f)) for (direction in -1..1) {
                    val offset = Offset((scale - 1) * w * direction / 2, (scale - 1) * h * direction / 2)
                    val layout = StreamVideoLayout(viewport, IntSize(rw, rh), scale, offset)
                    val picture = layout.bounds()!!
                    for (dock in StreamStatsDock.entries) for (count in 1..24) for (buttons in 0..2) {
                        val result = streamBarGrid(layout, safe, dock, count, buttons, 10f * d, d) ?: continue
                        val panel = result.box
                        placed++
                        assertTrue(result.rows * result.columns >= count + buttons)
                        assertTrue(panel.left >= safe.left && panel.right <= safe.right)
                        assertTrue(panel.top >= safe.top && panel.bottom <= safe.bottom)
                        assertTrue(panel.right < picture.left || panel.left > picture.right ||
                            panel.bottom < picture.top || panel.top > picture.bottom)
                    }
                }
            }
        }
        assertTrue(placed > 500)
    }

    @Test fun oldLatencySwitchAndNewIndependentChoicesSurviveStorage() {
        val old = OpenNowJson.decodeFromString<AppSettings>("""{"streamStatsMetrics":{"latency":true}}""")
        assertTrue(old.streamStatsMetrics.frameInterval)
        assertTrue(old.streamStatsMetrics.jitter)
        assertEquals(StreamStatsDock.Floating, old.streamStatsDock)
        assertEquals(11, old.overlayTextSize())
        val custom = old.copy(streamStatsDock = StreamStatsDock.LeftOrTop, streamStatsTextSizeSp = 13,
            streamStatsMetrics = old.streamStatsMetrics.copy(jitter = false, surfaceFps = true))
        val loaded = loadAndroidSettings(OpenNowJson.encodeToString(custom), false)
        assertFalse(loaded.streamStatsMetrics.jitter)
        assertEquals(custom.streamStatsMetrics, loaded.streamStatsMetrics)
        assertEquals(StreamStatsDock.LeftOrTop, loaded.streamStatsDock)
        assertEquals(13, loaded.overlayTextSize())
        assertEquals(0, custom.copy(streamStatsTextSizeSp = 500).normalizedForAndroid().streamStatsTextSizeSp)
    }

    @Test fun onlyHistoryOrVisibleSurfaceMetricsRequestMediaCodecCallbacks() {
        val off = AppSettings(recordPerformanceHistory = false)
        assertFalse(off.needsSurfaceTiming(true))
        val on = off.copy(streamStatsMetrics = StreamStatsMetrics(surfaceP95 = true))
        assertFalse(on.needsSurfaceTiming(false))
        assertTrue(on.needsSurfaceTiming(true))
        assertTrue(off.copy(recordPerformanceHistory = true).needsSurfaceTiming(false))
    }
}
