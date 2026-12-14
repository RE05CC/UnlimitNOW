package com.opencloudgaming.opennow

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class OverlayExperienceInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun portraitOutsideVideoAndTouchThrough() = exercisePlacement()
    @Test fun landscapeOutsideVideoAndTouchThrough() = exercisePlacement()

    private fun exercisePlacement() {
        var taps = 0
        var settings by mutableStateOf(AppSettings(
            hideStreamButtons = true, streamStatsDock = StreamStatsDock.Automatic,
            streamStatsMetrics = StreamStatsMetrics(connection = false, fps = false, ping = false,
                decodedFps = true, surfaceFps = true, targetFps = true),
        ))
        var stats by mutableStateOf(StreamRuntimeStats(decodedFps = 99))
        compose.setContent {
            MaterialTheme {
                var viewport by remember { mutableStateOf(IntSize.Zero) }
                var picture by remember { mutableStateOf(IntSize.Zero) }
                var panel by remember { mutableStateOf(IntSize.Zero) }
                Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }.testTag("screen")) {
                    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { taps++ } })
                    Box(Modifier.align(Alignment.Center).aspectRatio(16f / 9f).background(Color.Gray)
                        .onSizeChanged { picture = it }.testTag("video"))
                    val placement = streamStatusPlacement(viewport, panel, settings, editing = false,
                        video = StreamVideoLayout(viewport, picture), onCommit = { error("Passive overlay") })
                    StreamStatsPill(
                        streamStats = stats, streamSettings = StreamSettings(fps = 120),
                        style = settings.streamStatsStyle, metrics = settings.streamStatsMetrics,
                        sessionStartBatteryPercent = null, sessionStartedAtMs = 0, sessionNowMs = 0,
                        backgroundAlpha = .8f, serverLocation = null,
                        keyboardButtonEnabled = false, onKeyboardOpen = {},
                        recentStatus = { AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 77, batteryTemperatureC = 33.7f) },
                        textSizeSp = settings.overlayTextSize(), dock = placement.dock,
                        modifier = placement.modifier.onSizeChanged { panel = it }.testTag("hud"),
                    )
                }
            }
        }
        val screen = compose.onNodeWithTag("screen").assertIsDisplayed()
        val hud = compose.onNodeWithTag("hud").assertIsDisplayed()
        val video = compose.onNodeWithTag("video").fetchSemanticsNode().boundsInRoot
        val before = hud.fetchSemanticsNode().boundsInRoot
        assertFalse(before.overlaps(video))
        val missing = context.getString(R.string.overlay_unavailable)
        val surface = context.getString(R.string.overlay_surface_fps)
        compose.onNodeWithTag("bar-SurfaceFps").assertContentDescriptionEquals(
            context.getString(R.string.overlay_short_format, surface, missing))
        compose.runOnIdle {
            stats = StreamRuntimeStats(decodedFps = 120,
                surfaceRender = SurfaceRenderSample(118, 118, 8.47, 9.3, 13.0, 20.0))
        }
        compose.onNodeWithTag("bar-SurfaceFps").assertContentDescriptionEquals(
            context.getString(R.string.overlay_short_format, surface, "118"))
        assertEquals(before, hud.fetchSemanticsNode().boundsInRoot)
        val origin = screen.fetchSemanticsNode().boundsInRoot.topLeft
        screen.performTouchInput { click(before.center - origin) }
        compose.runOnIdle {
            assertEquals(1, taps)
            settings = StreamStatusItem.BatteryTemperature.setEnabled(settings, true)
        }
        compose.onNodeWithTag("bar-BatteryTemperature").assertIsDisplayed()
            .assert(hasContentDescription("33.7 °C", substring = true))
        assertFalse(hud.fetchSemanticsNode().boundsInRoot.overlaps(video))
        compose.runOnIdle { settings = settings.copy(stretchStreamToFit = true) }
        compose.onNodeWithTag("bar-SurfaceFps").assertDoesNotExist()
        hud.assertIsDisplayed()
        compose.runOnIdle { settings = settings.copy(stretchStreamToFit = false) }
        compose.onNodeWithTag("bar-SurfaceFps").assertIsDisplayed()
        assertFalse(hud.fetchSemanticsNode().boundsInRoot.overlaps(video))
    }

    @Test fun portraitIndividualChoicesPersistAndDoNotEnableWifiIdentity() {
        var saved by mutableStateOf(AppSettings())
        compose.setContent {
            OpenNowTheme(saved, physicalControllerConnected = false) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    OverlaySettings(saved) { edit -> saved = edit(saved) }
                }
            }
        }
        compose.onNodeWithTag("overlay-readings").performScrollTo().performClick()
        for (name in listOf("DecodedFps", "TargetFps", "BatteryTemperature", "SurfaceP95", "RemoteGpu")) {
            compose.onNodeWithTag("toggle-" + name).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        }
        compose.runOnIdle {
            saved = decodeSettingsBackup(encodeSettingsBackup(saved).inputStream())
            val metrics = saved.streamStatsMetrics
            assertTrue(metrics.decodedFps && metrics.targetFps && metrics.batteryTemperature && metrics.surfaceP95 && metrics.remoteGpu)
            assertFalse(metrics.wifiSsid || metrics.surfaceFps || metrics.jitter)
        }
        compose.onNodeWithTag("toggle-SurfaceP95").performScrollTo().performClick()
        compose.runOnIdle { assertFalse(saved.streamStatsMetrics.needsSurfaceSamples()) }
    }
}
