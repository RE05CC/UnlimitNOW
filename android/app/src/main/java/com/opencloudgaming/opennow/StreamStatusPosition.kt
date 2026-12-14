package com.opencloudgaming.opennow

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.waterfall
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.LayoutDirection
import com.opencloudgaming.opennow.ui.theme.OpenNowSpacing
import kotlin.math.roundToInt

/** The physical window area within which the visible pill can be placed. */
internal data class StreamStatusBounds(val start: Offset, val end: Offset) {
    fun clamp(position: Offset) = Offset(
        position.x.coerceIn(start.x, end.x), position.y.coerceIn(start.y, end.y),
    )

    fun position(settings: AppSettings, margin: Float): Offset {
        val travel = end - start
        val insetX = minOf(margin, travel.x / 2)
        val insetY = minOf(margin, travel.y / 2)
        val presetX = when (settings.streamStatsPosition) {
            StreamStatsPosition.Left -> 0f
            StreamStatsPosition.Center -> 0.5f
            StreamStatsPosition.Right -> 1f
        }
        return start + Offset(
            axisPosition(settings.streamStatsCustomX, presetX, travel.x, insetX, settings.streamStatsPositionUsesFullBounds),
            axisPosition(settings.streamStatsCustomY, 0f, travel.y, insetY, settings.streamStatsPositionUsesFullBounds),
        )
    }

    fun fractions(position: Offset): Offset {
        val offset = clamp(position) - start
        val travel = end - start
        return Offset(if (travel.x > 0) offset.x / travel.x else 0f, if (travel.y > 0) offset.y / travel.y else 0f)
    }

    private fun axisPosition(custom: Float?, preset: Float, travel: Float, margin: Float, fullBounds: Boolean): Float {
        val saved = custom?.takeIf(Float::isFinite)?.coerceIn(0f, 1f)
        if (saved != null && fullBounds) return saved * travel
        // Presets and older saved positions included the original transparent outside padding.
        return margin + (saved ?: preset) * (travel - 2 * margin)
    }
}

internal data class StreamStatusPlacement(
    val modifier: Modifier,
    val topNoticeOffset: Int,
    val dock: StreamBarGrid? = null,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BoxScope.streamStatusPlacement(
    viewport: IntSize,
    pill: IntSize,
    settings: AppSettings,
    editing: Boolean,
    video: StreamVideoLayout? = null,
    shortcutCount: Int = 0,
    onCommit: (Offset) -> Unit,
): StreamStatusPlacement {
    val density = LocalDensity.current
    val insets = WindowInsets.displayCutout.union(WindowInsets.waterfall).union(WindowInsets.systemBars)
    val left = insets.getLeft(density, LayoutDirection.Ltr).coerceAtMost(viewport.width)
    val top = insets.getTop(density).coerceAtMost(viewport.height)
    val right = (viewport.width - insets.getRight(density, LayoutDirection.Ltr)).coerceAtLeast(left)
    val bottom = (viewport.height - insets.getBottom(density)).coerceAtLeast(top)
    val margin = with(density) { OpenNowSpacing.sm.toPx() }
    if (!editing && settings.streamStatsDock != StreamStatsDock.Floating &&
        !settings.stretchStreamToFit && video?.viewport == viewport) {
        val safe = IntRect(left, top, right, bottom)
        val textPx = with(density) { settings.overlayTextSize().sp.toPx() }
        val readings = settings.streamStatsMetrics.enabledCount()
        val dock = remember(video, safe, settings.streamStatsDock, readings, shortcutCount, textPx, density) {
            streamBarGrid(video, safe, settings.streamStatsDock, readings, shortcutCount, textPx, density.density)
        }
        if (dock != null) {
            val box = dock.box
            val overlaps = box.left < viewport.width * .65f && box.right > viewport.width * .35f &&
                box.top < viewport.height / 2
            val noticePx = if (overlaps) box.bottom + margin else top + margin
            return StreamStatusPlacement(
                streamStatusBarPlacement(box.left.toFloat(), box.top.toFloat()),
                with(density) { noticePx.toDp().value.roundToInt() },
                dock,
            )
        }
    }
    val bounds = StreamStatusBounds(
        Offset(left.toFloat(), top.toFloat()),
        Offset(maxOf(left, right - pill.width).toFloat(), maxOf(top, bottom - pill.height).toFloat()),
    )
    var moving by remember(editing, viewport, left, top, right, bottom) { mutableStateOf<Offset?>(null) }
    val position = bounds.clamp(moving ?: bounds.position(settings, margin))
    val latestPosition by rememberUpdatedState(position)
    val latestBounds by rememberUpdatedState(bounds)
    val commit by rememberUpdatedState(onCommit)
    var placement = streamStatusBarPlacement(position.x, position.y)
    if (right > left) placement = placement.widthIn(max = with(density) { (right - left).toDp() })
    if (editing) {
        placement = placement.pointerInput(viewport, left, top, right, bottom) {
            var beforeDrag: Offset? = null
            var moved = false
            detectDragGestures(
                orientationLock = null,
                // The editor owns these touches, and a narrow pill can be shorter than touch slop.
                shouldAwaitTouchSlop = { false },
                onDragStart = { _, _, _ ->
                    beforeDrag = moving
                    moving = latestPosition
                    moved = false
                },
                onDragEnd = {
                    if (moved) moving?.let { commit(latestBounds.fractions(it)) } else moving = beforeDrag
                },
                onDragCancel = { moving = beforeDrag },
            ) { change, delta ->
                change.consume()
                val before = moving ?: latestPosition
                val after = latestBounds.clamp(before + delta)
                moved = moved || after != before
                moving = after
            }
        }
    }
    val overlapsTopCenter = pill.width > 0 && position.x < viewport.width * 0.65f &&
        position.x + pill.width > viewport.width * 0.35f && position.y < top + margin * 3
    val noticePx = if (overlapsTopCenter) position.y + pill.height + margin else top + margin
    return StreamStatusPlacement(placement, with(density) { noticePx.toDp().value.roundToInt() })
}
