package com.opencloudgaming.opennow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opencloudgaming.opennow.ui.theme.LocalReduceForegroundMotion

/** Only display service-reported state. Keep the animated area small during long queues. */
@Composable
internal fun LaunchStatusPanel(
    game: GameInfo?,
    queueCopy: String,
    queuePosition: Int?,
    error: String?,
    canMinimize: Boolean,
    onMinimize: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier.widthIn(max = 812.dp).fillMaxWidth().testTag("launch-panel"),
        contentAlignment = Alignment.Center,
    ) {
        val fontScale = LocalDensity.current.fontScale
        val sideBySide = maxWidth >= 560.dp && maxWidth >= maxHeight * 1.3f && fontScale <= 1.4f
        val artwork = gameTvBannerImageUrl(context, game)
        val cover: @Composable (Modifier) -> Unit = { modifier ->
            if (artwork != null) {
                UrlImage(artwork, modifier.aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(16.dp)).background(colors.surfaceVariant))
            }
        }
        val status: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    game?.title ?: stringResource(R.string.queue_starting_stream),
                    color = colors.onBackground,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Row(
                    Modifier.fillMaxWidth().testTag("launch-status").clearAndSetSemantics {
                        liveRegion = LiveRegionMode.Polite
                        text = AnnotatedString(queueCopy)
                    },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (error.isNullOrBlank()) {
                        if (LocalReduceForegroundMotion.current || !LocalWindowInfo.current.isWindowFocused) {
                            Icon(Icons.Outlined.HourglassEmpty, null, Modifier.size(20.dp), tint = colors.primary)
                        } else {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                    AnimatedQueueStatusText(
                        queueCopy, queuePosition, compact = sideBySide, contentColor = colors.onBackground,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (!error.isNullOrBlank()) {
                    Text(remember(error) { safeErrorSummary(error) }, color = colors.error,
                        style = MaterialTheme.typography.bodyMedium)
                } else if (queuePosition != null && canMinimize) {
                    Text(stringResource(R.string.queue_minimize_hint), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                }
                val minimize: @Composable (Modifier) -> Unit = { size ->
                    Button(onClick = onMinimize, modifier = size.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)) {
                        Text(stringResource(R.string.action_minimize))
                    }
                }
                val cancel: @Composable (Modifier) -> Unit = { size ->
                    TextButton(onClick = onCancel, modifier = size.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_cancel), color = colors.onBackground)
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 258.dp * fontScale) {
                        Column {
                            if (canMinimize) minimize(Modifier.fillMaxWidth())
                            cancel(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (canMinimize) minimize(Modifier.weight(1f))
                            cancel(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        val scroll = rememberScrollState()
        if (sideBySide) {
            Row(Modifier.fillMaxWidth().verticalScroll(scroll),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically) {
                cover(Modifier.weight(.46f))
                status(Modifier.weight(.54f))
            }
        } else {
            Column(Modifier.widthIn(max = 392.dp).fillMaxWidth().verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(22.dp)) {
                if (this@BoxWithConstraints.maxHeight >= 408.dp) cover(Modifier.fillMaxWidth())
                status(Modifier.fillMaxWidth())
            }
        }
    }
}
