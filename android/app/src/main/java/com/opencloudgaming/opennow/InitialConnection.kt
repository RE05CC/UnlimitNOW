package com.opencloudgaming.opennow

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opencloudgaming.opennow.ui.theme.LocalReduceForegroundMotion
import com.opencloudgaming.opennow.ui.theme.OpenNowPalette

/** Receivers send technical state, never display that raw data or a fabricated percentage. */
internal enum class InitialStreamConnectionStatus(
    @StringRes val phase: Int,
    @StringRes val title: Int,
    @StringRes val detail: Int,
) {
    Preparing(
        R.string.stream_connection_preparing_phase,
        R.string.stream_connection_preparing_title,
        R.string.stream_connection_preparing_detail,
    ),
    Signaling(
        R.string.stream_connection_signaling_phase,
        R.string.stream_connection_signaling_title,
        R.string.stream_connection_signaling_detail,
    ),
    Offer(
        R.string.stream_connection_offer_phase,
        R.string.stream_connection_offer_title,
        R.string.stream_connection_offer_detail,
    ),
    Route(
        R.string.stream_connection_route_phase,
        R.string.stream_connection_route_title,
        R.string.stream_connection_route_detail,
    ),
    Disconnected(
        R.string.stream_connection_disconnected_phase,
        R.string.stream_connection_disconnected_title,
        R.string.stream_connection_disconnected_detail,
    ),
    RecoverFrame(
        R.string.stream_connection_recover_frame_phase,
        R.string.stream_connection_recover_frame_title,
        R.string.stream_connection_recover_frame_detail,
    ),
    SafeVideo(
        R.string.stream_connection_safe_video_phase,
        R.string.stream_connection_safe_video_title,
        R.string.stream_connection_safe_video_detail,
    ),
    Reconnect(
        R.string.stream_connection_reconnect_phase,
        R.string.stream_connection_reconnect_title,
        R.string.stream_connection_reconnect_detail,
    ),
    Restore(
        R.string.stream_connection_restore_phase,
        R.string.stream_connection_restore_title,
        R.string.stream_connection_restore_detail,
    ),
    FirstFrame(
        R.string.stream_connection_first_frame_phase,
        R.string.stream_connection_first_frame_title,
        R.string.stream_connection_first_frame_detail,
    ),
    Starting(
        R.string.stream_connection_starting_phase,
        R.string.stream_connection_starting_title,
        R.string.stream_connection_starting_detail,
    ),
}

internal fun initialStreamConnectionStatus(nativeState: String): InitialStreamConnectionStatus {
    val normalized = nativeState.trim().replace('_', ' ')
    return when {
        normalized.equals("Preparing", ignoreCase = true) -> InitialStreamConnectionStatus.Preparing
        normalized.startsWith("Connecting signaling", ignoreCase = true) -> InitialStreamConnectionStatus.Signaling
        normalized.startsWith("Waiting for offer", ignoreCase = true) -> InitialStreamConnectionStatus.Offer
        normalized.equals("ICE CHECKING", ignoreCase = true) ||
            normalized.equals("ICE NEW", ignoreCase = true) -> InitialStreamConnectionStatus.Route
        normalized.equals("ICE DISCONNECTED", ignoreCase = true) ||
            normalized.equals("ICE FAILED", ignoreCase = true) -> InitialStreamConnectionStatus.Disconnected
        normalized.startsWith("Recovering video", ignoreCase = true) -> InitialStreamConnectionStatus.RecoverFrame
        normalized.contains("safe H264 profile", ignoreCase = true) -> InitialStreamConnectionStatus.SafeVideo
        normalized.startsWith("Reconnecting", ignoreCase = true) -> InitialStreamConnectionStatus.Reconnect
        normalized.startsWith("Recovering cloud session", ignoreCase = true) -> InitialStreamConnectionStatus.Restore
        normalized.equals("Streaming", ignoreCase = true) -> InitialStreamConnectionStatus.FirstFrame
        else -> InitialStreamConnectionStatus.Starting
    }
}

@Composable
internal fun InitialStreamConnectionOverlay(
    gameTitle: String?,
    status: InitialStreamConnectionStatus,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp).widthIn(max = 428.dp).fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(18.dp),
        color = OpenNowPalette.Panel,
        contentColor = OpenNowPalette.TextPrimary,
        border = BorderStroke(1.dp, OpenNowPalette.Divider),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val indicator = Modifier.size(18.dp).clearAndSetSemantics {}
                if (LocalReduceForegroundMotion.current || !LocalWindowInfo.current.isWindowFocused) {
                    Icon(Icons.Outlined.HourglassEmpty, null, indicator, tint = accent)
                } else {
                    CircularProgressIndicator(indicator, color = accent, strokeWidth = 2.dp)
                }
                Text(
                    gameTitle?.takeIf(String::isNotBlank) ?: stringResource(R.string.app_name),
                    modifier = Modifier.weight(1f), color = accent, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(stringResource(status.phase), color = OpenNowPalette.TextMuted,
                    style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(stringResource(status.title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(stringResource(status.detail), color = OpenNowPalette.TextMuted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
