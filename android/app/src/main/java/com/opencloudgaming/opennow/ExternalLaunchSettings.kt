package com.opencloudgaming.opennow

import android.content.Intent

/**
 * One-session stream settings a launcher may pass with an external launch, e.g.
 * `opennow://launch?id=<game>&resolution=1920x1080&fps=120&bitrate=50&codec=av1&hdr=false`
 * (or the same names as intent extras). Only these video settings are accepted, each is validated,
 * and anything missing keeps the user's saved setting. The result is still adjusted for the device
 * and membership like any launch, and the saved settings are never changed.
 */
internal object ExternalLaunchSettings {
    const val RESOLUTION = "resolution"
    const val FPS = "fps"
    const val BITRATE_MBPS = "bitrate"
    const val CODEC = "codec"
    const val HDR = "hdr"

    fun fromIntent(intent: Intent): ExternalLaunchVideo? {
        val uri = intent.data
        fun read(name: String): String? = intent.getStringExtra(name)
            ?: intent.extras?.get(name)?.toString()
            ?: uri?.takeIf { it.isHierarchical }?.let { runCatching { it.getQueryParameter(name) }.getOrNull() }
        return parse(read(RESOLUTION), read(FPS), read(BITRATE_MBPS), read(CODEC), read(HDR))
    }

    /** Returns null when nothing valid was given, so the launch keeps the normal path. */
    fun parse(
        resolution: String?,
        fps: String?,
        bitrateMbps: String?,
        codec: String?,
        hdr: String?,
    ): ExternalLaunchVideo? {
        val size = resolution?.trim()?.lowercase()?.let { value ->
            parseResolutionPixelsOrNull(value)?.takeIf { (w, h) ->
                w in 640..7680 && h in 360..4320 && value == "${w}x${h}"
            }?.let { value }
        }
        val video = ExternalLaunchVideo(
            resolution = size,
            fps = fps?.trim()?.toIntOrNull()?.takeIf { it in 30..240 },
            maxBitrateMbps = bitrateMbps?.trim()?.toIntOrNull()?.takeIf { it in 5..250 },
            codec = when (codec?.trim()?.lowercase()) {
                "h264", "avc" -> VideoCodec.H264
                "h265", "hevc" -> VideoCodec.H265
                "av1" -> VideoCodec.AV1
                else -> null
            },
            hdrEnabled = when (hdr?.trim()?.lowercase()) {
                "true", "1", "on" -> true
                "false", "0", "off" -> false
                else -> null
            },
        )
        return video.takeUnless { it == ExternalLaunchVideo() }
    }
}

/** Only validated video choices survive a launcher, region or membership prompt. */
data class ExternalLaunchVideo internal constructor(
    val resolution: String? = null,
    val fps: Int? = null,
    val maxBitrateMbps: Int? = null,
    val codec: VideoCodec? = null,
    val hdrEnabled: Boolean? = null,
) {
    internal fun applyTo(base: StreamSettings) = base.copy(
        resolution = resolution ?: base.resolution,
        aspectRatio = resolution?.let(::streamAspectRatioForResolution) ?: base.aspectRatio,
        fps = fps ?: base.fps,
        maxBitrateMbps = maxBitrateMbps ?: base.maxBitrateMbps,
        codec = codec ?: base.codec,
        hdrEnabled = hdrEnabled ?: base.hdrEnabled,
    )
}
