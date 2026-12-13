package com.opencloudgaming.opennow

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StreamTimingOverlayInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun batteryAndCellularReadingsDoNotMoveTheSmallPill() {
        var sample by mutableStateOf(AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 8))
        compose.setContent {
            MaterialTheme {
                // Re-enter the status reader so this test doesn't depend on a polling timer.
                key(sample) {
                    StreamStatsPill(
                        streamStats = StreamRuntimeStats(fps = 120), streamSettings = StreamSettings(fps = 120),
                        style = StreamStatsStyle.Small, metrics = StreamStatsMetrics(),
                        sessionStartBatteryPercent = null, sessionStartedAtMs = 0, sessionNowMs = 0,
                        backgroundAlpha = .9f, serverLocation = null, keyboardButtonEnabled = false,
                        onKeyboardOpen = {}, modifier = Modifier.testTag("compact"), recentStatus = { sample },
                    )
                }
            }
        }
        compose.onNodeWithText("8%").assertIsDisplayed()
        val before = compose.onNodeWithTag("compact").fetchSemanticsNode().boundsInRoot
        compose.runOnIdle {
            sample = AndroidRuntimeDiagnosticsSnapshot(
                batteryPercent = 100, networkKind = AndroidNetworkKind.Cellular, cellularGeneration = "LTE+",
            )
        }
        compose.onNodeWithText("100%").assertIsDisplayed()
        compose.onNodeWithText("LTE+").assertIsDisplayed()
        assertEquals(before, compose.onNodeWithTag("compact").fetchSemanticsNode().boundsInRoot)
    }

    @Test fun detailedTimingUsesDecodedRatePreservesGapsAndPassesThroughTaps() {
        var stats by mutableStateOf(StreamRuntimeStats(
            fps = 117, decodedFps = 119, pingMs = 34, decodeMs = 3.25, jitterMs = 1.0,
            interFrameMs = 8.36, interFrameDeviationMs = 1.14,
        ))
        var taps = 0
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().testTag("game").pointerInput(Unit) {
                    detectTapGestures { taps++ }
                }) {
                    StreamStatsPill(
                        streamStats = stats, streamSettings = StreamSettings(fps = 240), targetFps = 120,
                        style = StreamStatsStyle.Detailed,
                        metrics = StreamStatsMetrics(latency = true, battery = false, connection = false),
                        sessionStartBatteryPercent = null, sessionStartedAtMs = 0, sessionNowMs = 0,
                        backgroundAlpha = .9f, serverLocation = null,
                        keyboardButtonEnabled = false, onKeyboardOpen = {},
                        modifier = Modifier.testTag("timing"),
                    )
                }
            }
        }
        compose.onNodeWithText("119 / 120").assertIsDisplayed()
        compose.onNodeWithText("8.4").assertIsDisplayed()
        val game = compose.onNodeWithTag("game")
        val center = compose.onNodeWithTag("timing").fetchSemanticsNode().boundsInRoot.center
        val origin = game.fetchSemanticsNode().boundsInRoot.topLeft
        game.performTouchInput { click(center - origin) }
        compose.runOnIdle {
            assertEquals(1, taps)
            stats = StreamRuntimeStats(decodedFps = 0)
        }
        compose.onNodeWithText("0 / 120").assertIsDisplayed()
        compose.onNodeWithText("8.4").assertDoesNotExist()
        compose.runOnIdle { stats = StreamRuntimeStats() }
        compose.onNodeWithText("-- / 120").assertIsDisplayed()
    }
}
