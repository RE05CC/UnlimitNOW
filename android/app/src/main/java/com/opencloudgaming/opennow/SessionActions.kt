package com.opencloudgaming.opennow

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opencloudgaming.opennow.ui.theme.OpenNowPalette

/** A side panel leaves the rest of the live game visible. Expanded mode owns the full screen. */
internal fun sessionPanelWidthDp(widthDp: Int, fontScale: Float): Int =
    (widthDp * .48f).toInt().coerceIn(388, 452) + ((fontScale - 1f).coerceIn(0f, 1f) * 124).toInt()

@Composable
internal fun SessionActions(
    recordingPhase: StreamRecorderPhase?,
    screenshotEnabled: Boolean,
    screenshotBusy: Boolean,
    onRecord: () -> Unit,
    onScreenshot: () -> Unit,
    onKeyboard: () -> Unit,
    onExit: () -> Unit,
) {
    val recordingLabel = when (recordingPhase) {
        StreamRecorderPhase.Starting -> R.string.stream_record_starting
        StreamRecorderPhase.Finalizing -> R.string.stream_record_saving
        StreamRecorderPhase.Recording -> R.string.stream_record_stop
        else -> R.string.stream_record_start
    }
    val recording = recordingPhase == StreamRecorderPhase.Recording
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val singleColumn = maxWidth < 284.dp * LocalDensity.current.fontScale
        val actions: @Composable (Modifier, Boolean) -> Unit = { size, capture ->
            if (capture) {
                SessionAction(
                    stringResource(recordingLabel),
                    if (recording) Icons.Outlined.Stop else Icons.Outlined.FiberManualRecord,
                    size, enabled = recordingPhase != StreamRecorderPhase.Starting &&
                        recordingPhase != StreamRecorderPhase.Finalizing,
                    warning = recording,
                    onClick = onRecord,
                )
                SessionAction(
                    stringResource(if (screenshotBusy) R.string.stream_screenshot_saving else R.string.stream_screenshot),
                    Icons.Outlined.CameraAlt, size, enabled = screenshotEnabled && !screenshotBusy,
                    onClick = onScreenshot,
                )
            } else {
                SessionAction(stringResource(R.string.stream_panel_keyboard), Icons.Outlined.Keyboard, size, onClick = onKeyboard)
                SessionAction(stringResource(R.string.stream_panel_exit), Icons.AutoMirrored.Outlined.ExitToApp,
                    size, warning = true, onClick = onExit)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (singleColumn) {
                actions(Modifier.fillMaxWidth(), true)
                actions(Modifier.fillMaxWidth(), false)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions(Modifier.weight(1f), true) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions(Modifier.weight(1f), false) }
            }
        }
    }
}

@Composable
private fun SessionAction(
    label: String, icon: ImageVector, modifier: Modifier, enabled: Boolean = true,
    warning: Boolean = false, onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val color = if (warning) OpenNowPalette.OnErrorContainer else OpenNowPalette.TextPrimary
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).onFocusChanged { focused = it.isFocused },
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (warning) OpenNowPalette.ErrorContainer else OpenNowPalette.PanelAlt,
            contentColor = color,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        border = if (focused) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp).align(Alignment.CenterVertically))
        Spacer(Modifier.width(8.dp))
        Text(label, maxLines = 2, fontWeight = FontWeight.SemiBold, overflow = TextOverflow.Ellipsis)
    }
}
