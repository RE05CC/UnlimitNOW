package com.opencloudgaming.opennow

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** Offline gallery scene. All readings are synthetic and labeled in the capture. */
@Composable
internal fun PreviewOverlay(floating: Boolean) {
    val settings = remember {
        AppSettings(
            streamStatsDock = if (floating) StreamStatsDock.Floating else StreamStatsDock.Automatic,
            streamStatsStyle = if (floating) StreamStatsStyle.Detailed else StreamStatsStyle.Compact,
            streamStatsMetrics = StreamStatsMetrics(
                fps = floating, connection = false, ping = true, surfaceFps = true, packetLoss = true,
                battery = true, batteryTemperature = true, bitrate = true, targetFps = !floating,
                receivedFps = true, decodedFps = !floating, surfaceP95 = true, jitter = floating,
                frameInterval = floating, codec = floating, resolution = floating, remoteGpu = false,
            ),
        )
    }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var picture by remember { mutableStateOf(IntSize.Zero) }
    var overlay by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { viewport = it }) {
        Box(Modifier.align(Alignment.Center).aspectRatio(16f / 9f).onSizeChanged { picture = it }
            .testTag("preview-picture")) {
            Image(painterResource(R.drawable.catalog_colorful_abstract_background), null, Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
            Text("Simulated stream  ·  Test data", Modifier.align(Alignment.BottomCenter).padding(10.dp)
                .background(Color.Black.copy(alpha = .78f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
        val placement = streamStatusPlacement(viewport, overlay, settings, editing = false,
            video = StreamVideoLayout(viewport, picture), onCommit = {})
        StreamStatsPill(
            streamStats = StreamRuntimeStats(
                fps = 118, receivedFps = 120, decodedFps = 119, pingMs = 26, packetLossPct = .18,
                bitrateKbps = 37100, jitterMs = 1.7, resolution = "1920x1080", codec = "AV1",
                surfaceRender = SurfaceRenderSample(118, 118, 8.47, 9.27, 11.20, 16.67),
                interFrameMs = 8.4, interFrameDeviationMs = .7,
            ),
            streamSettings = StreamSettings(fps = 120),
            style = settings.streamStatsStyle, metrics = settings.streamStatsMetrics, targetFps = 120,
            sessionStartBatteryPercent = 89, sessionStartedAtMs = 0, sessionNowMs = 120000,
            backgroundAlpha = .88f, serverLocation = null, keyboardButtonEnabled = false,
            onKeyboardOpen = {}, recentStatus = {
                AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 83, batteryTemperatureC = 32.5f)
            },
            dock = placement.dock,
            modifier = placement.modifier.onSizeChanged { overlay = it }.testTag("preview-hud"),
        )
    }
}
