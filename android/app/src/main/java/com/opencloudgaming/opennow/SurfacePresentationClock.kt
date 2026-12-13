package com.opencloudgaming.opennow

internal enum class SurfacePresentationMode {
    Immediate,
    MediaCadence,
}

/** WebRTC paces its sink callbacks; a direct NVST decoder needs its own bounded media clock. */
internal class SurfacePresentationClock(
    fps: Int,
    private val mode: SurfacePresentationMode = SurfacePresentationMode.MediaCadence,
) {
    private val frameNs = 1_000_000_000L / fps.coerceAtLeast(1)
    private var mediaAnchorNs = 0L
    private var localAnchorNs = 0L
    private var lastMediaNs = 0L
    private var lastTargetNs = 0L
    private var anchored = false

    fun next(mediaNs: Long, nowNs: Long): Long {
        if (mode == SurfacePresentationMode.Immediate) return nowNs
        val target = localAnchorNs + (mediaNs - mediaAnchorNs)
        val lead = target - nowNs
        val next = when {
            !anchored -> anchor(mediaNs, nowNs + frameNs)
            mediaNs <= lastMediaNs || lead <= -frameNs -> {
                // A timestamp reset can follow a burst already scheduled two frames
                // ahead. Do not submit a newer buffer before that burst.
                anchor(mediaNs, maxOf(lastTargetNs, nowNs + frameNs))
            }
            lead > 2 * frameNs -> anchor(mediaNs, nowNs + 2 * frameNs)
            // If just late, submit immediately without shifting every future frame
            // another interval into the future. Keep the original media timeline.
            else -> maxOf(target, nowNs)
        }
        anchored = true
        lastMediaNs = mediaNs
        lastTargetNs = next
        return next
    }

    private fun anchor(mediaNs: Long, targetNs: Long): Long {
        mediaAnchorNs = mediaNs
        localAnchorNs = targetNs
        return targetNs
    }

    fun reset() { anchored = false }
}
