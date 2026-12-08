package com.opencloudgaming.opennow

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class StreamStatusLetterboxInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun dragIntoBothLetterboxesThenRestoreSavedPosition() {
        var settings by mutableStateOf(AppSettings(streamStatsStyle = StreamStatsStyle.Small,
            streamStatsPosition = StreamStatsPosition.Center,
            streamStatsCustomX = .5f, streamStatsCustomY = .35f, streamStatsPositionUsesFullBounds = true,
            streamStatsMetrics = StreamStatsMetrics(fps = true, ping = true, battery = true)))
        var editing by mutableStateOf(true)
        var gameplayTaps = 0
        compose.setContent {
            MaterialTheme {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    // Use the same aspect as the target display, even on a portrait test runner.
                    val width = minOf(maxWidth, maxHeight * (900f / 416f))
                    val density = LocalDensity.current
                    var viewport by remember { mutableStateOf(IntSize.Zero) }
                    var pill by remember { mutableStateOf(IntSize.Zero) }
                    Box(Modifier.size(width, width * (416f / 900f)).background(Color.Black)
                        .onSizeChanged { viewport = it }.testTag("stream-letterbox")) {
                        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { gameplayTaps++ } })
                        val (videoWidth, videoHeight) = aspectFitStreamSurfaceSize(2560, 1080, viewport.width, viewport.height)
                        Image(
                            painterResource(R.drawable.catalog_colorful_abstract_background), null,
                            Modifier.align(Alignment.Center)
                                .size(with(density) { videoWidth.toDp() }, with(density) { videoHeight.toDp() })
                                .testTag("game-image"), contentScale = ContentScale.Crop,
                        )
                        val placement = streamStatusPlacement(viewport, pill, settings, editing) { position ->
                            settings = settings.copy(streamStatsCustomX = position.x, streamStatsCustomY = position.y,
                                streamStatsPositionUsesFullBounds = true)
                        }
                        StreamStatsPill(
                            streamStats = StreamRuntimeStats(fps = 117, pingMs = 32), streamSettings = StreamSettings(fps = 120),
                            style = settings.streamStatsStyle, metrics = settings.streamStatsMetrics, sessionStartBatteryPercent = null,
                            sessionStartedAtMs = 0, sessionNowMs = 0, backgroundAlpha = .94f, serverLocation = null,
                            keyboardButtonEnabled = false, onKeyboardOpen = {},
                            modifier = placement.modifier.onSizeChanged { pill = it }.testTag("status-pill"),
                        )
                    }
                }
            }
        }
        val root = compose.onNodeWithTag("stream-letterbox").assertIsDisplayed()
        val pill = compose.onNodeWithTag("status-pill").assertIsDisplayed()
        val game = compose.onNodeWithTag("game-image").assertIsDisplayed()
        fun drag(toBottom: Boolean) {
            val scene = root.fetchSemanticsNode().boundsInRoot
            val origin = pill.fetchSemanticsNode().boundsInRoot.center - scene.topLeft
            root.performTouchInput {
                swipe(origin, Offset(origin.x, if (toBottom) height - 1f else 1f), durationMillis = 450)
            }
        }
        drag(toBottom = false)
        compose.runOnIdle { assertEquals(0f, settings.streamStatsCustomY ?: -1f, .03f) }
        val top = pill.fetchSemanticsNode().boundsInRoot
        assertTrue(top.top < game.fetchSemanticsNode().boundsInRoot.top)
        drag(toBottom = true)
        val bottom = pill.fetchSemanticsNode().boundsInRoot
        assertTrue(bottom.bottom > game.fetchSemanticsNode().boundsInRoot.bottom)
        compose.runOnIdle {
            assertEquals(1f, settings.streamStatsCustomY ?: -1f, .03f)
            settings = OpenNowJson.decodeFromString(OpenNowJson.encodeToString(settings))
            editing = false
        }
        assertEquals(bottom, pill.fetchSemanticsNode().boundsInRoot)
        val pillCenter = bottom.center - root.fetchSemanticsNode().boundsInRoot.topLeft
        root.performTouchInput { click(pillCenter) }
        compose.runOnIdle { assertEquals(1, gameplayTaps) }
    }
}
