package com.opencloudgaming.opennow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.opencloudgaming.opennow.ui.theme.OpenNowPalette
import com.opencloudgaming.opennow.ui.theme.numeric

/** Passive text never claims touches. The only interactive slots are explicit shortcuts. */
@Composable
internal fun StreamBarOverlay(
    grid: StreamBarGrid,
    metrics: StreamStatsMetrics,
    readings: StreamOverlayValues,
    background: Color,
    modifier: Modifier,
    touchShortcut: @Composable () -> Unit,
    keyboardShortcut: @Composable () -> Unit,
) {
    val items = remember(metrics) { StreamStatusItem.entries.filter { it.enabledIn(metrics) } }
    Layout(
        modifier = modifier.testTag("bar-overlay").background(background, RoundedCornerShape(9.dp)),
        content = {
            touchShortcut()
            for (item in items) {
                val value = if (item == StreamStatusItem.Clock) rememberOverlayClock() else readings.reading(item)
                BarValue(item, value, grid.singleLine)
            }
            keyboardShortcut()
        },
    ) { children, constraints ->
        // Fixed cells prevent a delayed reading or an extra digit moving either shortcut.
        val width = grid.box.width.coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = grid.box.height.coerceIn(constraints.minHeight, constraints.maxHeight)
        val cell = Constraints.fixed(width / grid.columns, height / grid.rows)
        val placeables = children.map { it.measure(cell) }
        layout(width, height) {
            for (index in placeables.indices) {
                val column = index % grid.columns
                val row = index / grid.columns
                placeables[index].place(column * width / grid.columns, row * height / grid.rows)
            }
        }
    }
}

@Composable
private fun BarValue(item: StreamStatusItem, value: String?, single: Boolean) {
    val title = stringResource(item.shortLabelRes)
    val full = stringResource(item.labelRes)
    val display = value ?: "--"
    val description = stringResource(R.string.overlay_short_format, full, value ?: stringResource(R.string.overlay_unavailable))
    val style = LocalTextStyle.current.numeric()
    Box(
        Modifier.testTag("bar-" + item.name).clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (single) {
            Text(stringResource(R.string.overlay_short_format, title, display), style = style,
                color = OpenNowPalette.TextPrimary, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, fontSize = style.fontSize * .88f, lineHeight = style.lineHeight * .94f,
                    fontWeight = FontWeight.Medium, color = OpenNowPalette.TextMuted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(display, style = style, fontWeight = FontWeight.Bold, color = OpenNowPalette.TextPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
