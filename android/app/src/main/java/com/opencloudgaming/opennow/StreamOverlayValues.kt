package com.opencloudgaming.opennow

import androidx.annotation.StringRes
import kotlin.math.roundToLong

/** Only the target is a request. Never fill an absent measurement with a requested
 * value, an attachment RTT, an average since launch, or a different FPS counter. */
internal data class StreamOverlayValues(
    val stats: StreamRuntimeStats,
    val targetFps: Int,
    val device: CompactStreamDeviceStatus = CompactStreamDeviceStatus(),
    val startBattery: Int? = null,
    val startedAtMs: Long = 0,
    val nowMs: Long = 0,
    val serverLocation: String? = null,
    val remoteGpu: String? = null,
) {
    fun reading(item: StreamStatusItem): String? = when (item) {
        StreamStatusItem.Fps -> stats.fps.rate()
        StreamStatusItem.ReceivedFps -> stats.receivedFps.rate()
        StreamStatusItem.DecodedFps -> stats.decodedFps.rate()
        StreamStatusItem.SurfaceFps -> stats.surfaceRender?.fps.rate()
        StreamStatusItem.TargetFps -> targetFps.takeIf { it > 0 }?.toString()
        StreamStatusItem.FrameInterval -> stats.interFrameMs.ms()
        StreamStatusItem.SurfaceP95 -> stats.surfaceRender?.p95Ms.ms()
        StreamStatusItem.Jitter -> stats.jitterMs.ms()
        StreamStatusItem.Latency -> stats.decodeMs.ms()
        StreamStatusItem.Ping -> stats.pingMs?.takeIf { it >= 0 }?.let { "${it} ms" }
        StreamStatusItem.PacketLoss -> stats.currentLossPct?.takeIf { it in 0.0..100.0 }?.let {
            val pct = (it * 100).roundToLong()
            "${pct / 100}.${(pct % 100).toString().padStart(2, '0')}%"
        }
        StreamStatusItem.Bitrate -> stats.bitrateKbps?.takeIf { it >= 0 }?.let(::formatRuntimeBitrate)
        StreamStatusItem.Resolution -> measuredVideoResolution(stats.resolution)?.replace('x', '×')
        StreamStatusItem.Codec -> measuredVideoCodec(stats.codec)
        StreamStatusItem.Server -> serverLocation?.removePrefix("NPA-")?.removePrefix("NP-")
            ?.trim()?.uppercase()?.takeIf(String::isNotBlank)
        StreamStatusItem.RemoteGpu -> reportedGpuName(remoteGpu)
        StreamStatusItem.Battery -> device.batteryPercent?.takeIf { it in 0..100 }?.let { "$it%" }
        StreamStatusItem.BatteryTemperature -> device.batteryTemperatureC?.takeIf { it.isFinite() }
            ?.let { "${(it * 10).roundToLong() / 10.0} °C" }
        StreamStatusItem.SessionBattery -> {
            val delta = if (startBattery != null && device.batteryPercent != null)
                device.batteryPercent - startBattery else null
            delta?.let { if (it > 0) "+$it%" else "$it%" }
        }
        StreamStatusItem.Playtime -> formatSessionTimerDuration(sessionElapsedSeconds(startedAtMs, nowMs))
        StreamStatusItem.Connection -> when (device.networkKind) {
            AndroidNetworkKind.Unknown -> null
            AndroidNetworkKind.Cellular -> device.cellularGeneration ?: device.networkKind.label
            else -> device.networkKind.label
        }
        StreamStatusItem.WifiSsid -> device.wifiName?.takeIf { device.networkKind == AndroidNetworkKind.Wifi }
        // The clock keeps its own minute-aligned timer. Shortcut cells render a real control.
        StreamStatusItem.Clock, StreamStatusItem.Keyboard, StreamStatusItem.TouchControls -> null
    }

    private fun Int?.rate() = this?.takeIf { it >= 0 }?.toString()
    private fun Double?.ms() = this?.takeIf { it.isFinite() && it >= 0 }
        ?.let { "${(it * 10).roundToLong() / 10.0} ms" }
}

private val videoSizePattern = Regex("[1-9][0-9]{0,4}x[1-9][0-9]{0,4}")

internal fun measuredVideoResolution(raw: String?): String? =
    raw?.let(::formatRuntimeResolution)?.takeIf(videoSizePattern::matches)

internal fun measuredVideoCodec(raw: String?): String? =
    raw?.trim()?.takeIf { it.length in 1..40 && !it.equals("unknown", ignoreCase = true) && it.none(Char::isISOControl) }

internal fun reportedGpuName(raw: String?): String? =
    raw?.trim()?.takeIf { value ->
        value.length in 1..80 && value.any(Char::isLetterOrDigit) &&
            value.none { it.isISOControl() || it in ":=@?#" } &&
            !value.equals("unknown", ignoreCase = true) && !value.equals("null", ignoreCase = true)
    }

@get:StringRes
internal val StreamStatusItem.shortLabelRes: Int
    get() = when (this) {
        StreamStatusItem.Fps -> R.string.overlay_short_stream
        StreamStatusItem.Ping -> R.string.overlay_short_ping
        StreamStatusItem.Bitrate -> R.string.overlay_short_bitrate
        StreamStatusItem.Battery -> R.string.overlay_short_battery
        StreamStatusItem.SessionBattery -> R.string.overlay_short_usage
        StreamStatusItem.Playtime -> R.string.overlay_short_session
        StreamStatusItem.Clock -> R.string.overlay_short_clock
        StreamStatusItem.Connection -> R.string.overlay_short_network
        StreamStatusItem.WifiSsid -> R.string.overlay_short_ssid
        StreamStatusItem.Resolution -> R.string.overlay_short_resolution
        StreamStatusItem.Codec -> R.string.overlay_short_codec
        StreamStatusItem.Server -> R.string.overlay_short_server
        StreamStatusItem.Latency -> R.string.overlay_short_decode
        StreamStatusItem.PacketLoss -> R.string.overlay_short_loss
        else -> previewValueRes ?: labelRes
    }
