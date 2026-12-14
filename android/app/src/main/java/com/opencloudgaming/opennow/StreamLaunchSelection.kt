package com.opencloudgaming.opennow

/**
 * Capture the decision once. A profile describes a request. Plan and hardware
 * constraints are evaluated at launch without writing a downgrade to disk.
 */
internal data class StreamLaunchSelection(
    val selected: StreamSettings,
    val eligible: StreamSettings,
    val adjusted: StreamSettings,
    val temporaryVideo: Boolean,
)

internal fun OpenNowUiState.streamSelection(
    game: GameInfo?,
    override: StreamSettings? = null,
    external: ExternalLaunchVideo? = null,
): StreamLaunchSelection {
    val key = settings.streamProfiles.forGame(game)
    val base = settings.streamProfiles.target(key, settings.stream) ?: settings.stream
    val selected = override ?: external?.applyTo(base) ?: base
    val eligible = selected.eligibleForAndroidLaunch(
        subscriptionInfo = subscriptionInfo,
        fallbackMembershipTier = authSession?.user?.membershipTier,
        androidTvProfile = androidTvProfile,
    )
    return StreamLaunchSelection(
        selected, eligible, eligible.adjustedForDevice(codecReport),
        temporaryVideo = override != null || external != null || key != null,
    )
}

internal fun OpenNowUiState.gameForActiveSession(active: ActiveSessionInfo): GameInfo? {
    if (active.appId <= 0) return null
    val id = active.appId.toString()
    fun matches(game: GameInfo): Boolean = !game.isBoosteroidGame &&
        (game.launchAppId == id || game.variants.any { it.id == id })
    return games.firstOrNull(::matches) ?: libraryGames.firstOrNull(::matches)
}

internal data class ResumeTarget(val game: GameInfo?, val launch: StreamLaunchSelection)

/** Never apply the requested game's overrides to another running cloud rig. */
internal fun OpenNowUiState.resumeTarget(
    active: ActiveSessionInfo,
    requestedAppId: String? = null,
    requestedGame: GameInfo? = null,
    requestedLaunch: StreamLaunchSelection? = null,
): ResumeTarget {
    if (active.appId > 0 && active.appId == requestedAppId?.toIntOrNull() && requestedLaunch != null) {
        return ResumeTarget(requestedGame ?: gameForActiveSession(active), requestedLaunch)
    }
    val game = gameForActiveSession(active)
    return ResumeTarget(game, streamSelection(game))
}

internal fun ActiveSessionInfo.resumeSettings(requested: StreamSettings): StreamSettings {
    val size = resolution?.takeIf { parseResolutionPixelsOrNull(it) != null }
    return requested.copy(
        resolution = size ?: requested.resolution,
        aspectRatio = size?.let(::streamAspectRatioForResolution) ?: requested.aspectRatio,
        fps = fps?.takeIf { it > 0 } ?: requested.fps,
    ).withCodecColorCompatibility()
}
