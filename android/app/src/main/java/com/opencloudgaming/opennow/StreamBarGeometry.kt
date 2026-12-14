package com.opencloudgaming.opennow

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.floor

internal const val MIN_OVERLAY_SP = 9
internal const val MAX_OVERLAY_SP = 18

@Serializable
enum class StreamStatsDock(@StringRes val labelRes: Int) {
    Floating(R.string.overlay_floating),
    Automatic(R.string.overlay_auto),
    LeftOrTop(R.string.overlay_start),
    RightOrBottom(R.string.overlay_end),
}

internal fun AppSettings.needsSurfaceTiming(visible: Boolean): Boolean =
    recordPerformanceHistory || (visible && streamStatsMetrics.needsSurfaceSamples())

internal fun AppSettings.overlayTextSize(): Int =
    streamStatsTextSizeSp.takeIf { it in MIN_OVERLAY_SP..MAX_OVERLAY_SP }
        ?: if (streamStatsStyle == StreamStatsStyle.Small) 10 else 11

/** The outer AndroidView is centered in the complete viewport. Use its measured
 * size, not the requested resolution. An inset inside the renderer is private. */
internal data class StreamVideoLayout(
    val viewport: IntSize,
    val renderer: IntSize,
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero,
) {
    fun bounds(): IntRect? {
        if (renderer.width !in 1..viewport.width || renderer.height !in 1..viewport.height ||
            !scale.isFinite() || scale < 1f || !offset.x.isFinite() || !offset.y.isFinite()) return null
        val centerX = viewport.width / 2f + offset.x
        val centerY = viewport.height / 2f + offset.y
        // Reserve a rounding pixel at a centered view's odd edges, including under zoom.
        val halfWidth = (renderer.width + (viewport.width - renderer.width) % 2) * scale / 2f
        val halfHeight = (renderer.height + (viewport.height - renderer.height) % 2) * scale / 2f
        return IntRect(
            floor(centerX - halfWidth).toInt().coerceIn(0, viewport.width),
            floor(centerY - halfHeight).toInt().coerceIn(0, viewport.height),
            ceil(centerX + halfWidth).toInt().coerceIn(0, viewport.width),
            ceil(centerY + halfHeight).toInt().coerceIn(0, viewport.height),
        ).takeUnless { it.isEmpty }
    }
}

internal data class StreamBarGrid(
    val box: IntRect,
    val columns: Int,
    val rows: Int,
    val singleLine: Boolean,
)

/**
 * Dock only if the complete grid fits a single safe bar. Prefer the less
 * obstructed edge, then the right/bottom edge. Coordinates are physical even
 * in RTL. Nothing is persisted when cutouts, zoom, text or video size changes.
 */
internal fun streamBarGrid(
    layout: StreamVideoLayout?,
    safe: IntRect,
    mode: StreamStatsDock,
    readings: Int,
    shortcuts: Int,
    textPx: Float,
    density: Float,
): StreamBarGrid? {
    if (mode == StreamStatsDock.Floating || layout == null || safe.isEmpty ||
        readings < 0 || shortcuts !in 0..2 || readings + shortcuts <= 0 ||
        !textPx.isFinite() || textPx <= 0 || !density.isFinite() || density <= 0) return null
    val video = layout.bounds() ?: return null
    val count = readings + shortcuts
    val guard = ceil(density).toInt()
    val start = listOf(
        IntRect(safe.left, safe.top, minOf(video.left - guard, safe.right), safe.bottom),
        IntRect(safe.left, safe.top, safe.right, minOf(video.top - guard, safe.bottom)),
    )
    val end = listOf(
        IntRect(maxOf(video.right + guard, safe.left), safe.top, safe.right, safe.bottom),
        IntRect(safe.left, maxOf(video.bottom + guard, safe.top), safe.right, safe.bottom),
    )
    val candidates = when (mode) {
        StreamStatsDock.Floating -> return null
        StreamStatsDock.LeftOrTop -> start
        StreamStatsDock.RightOrBottom -> end
        StreamStatsDock.Automatic -> end + start
    }.filterNot { it.isEmpty }.sortedByDescending { it.width.toLong() * it.height }
    for (bar in candidates) {
        val single = bar.height < ceil(textPx * 2.45f + 6 * density).toInt()
        if (single && shortcuts > 0) continue
        val width = ceil(if (single) textPx * 13f + 8 * density else textPx * 6.1f + 4 * density).toInt()
        val height = ceil(if (single) textPx * 1.22f + 2 * density
            else maxOf(textPx * 2.45f + 6 * density, if (shortcuts > 0) 48 * density else 0f)).toInt()
        val columns = minOf(count, bar.width / width)
        if (columns < 1) continue
        val rows = (count + columns - 1) / columns
        if (rows > bar.height / height) continue
        val w = minOf(bar.width, (width + (6 * density).toInt()) * columns)
        val h = height * rows
        val x = bar.left + (bar.width - w) / 2
        val y = bar.top + (bar.height - h) / 2
        return StreamBarGrid(IntRect(x, y, x + w, y + h), columns, rows, single)
    }
    return null
}
