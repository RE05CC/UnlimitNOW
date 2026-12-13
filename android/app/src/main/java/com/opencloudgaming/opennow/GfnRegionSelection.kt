package com.opencloudgaming.opennow

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A saved URL is a preference. Only the active provider can advertise a destination for credentials. */
internal data class GfnRegionSelection(
    val baseUrl: String,
    val manualRegion: StreamRegion?,
    val savedUnavailable: Boolean,
)

internal fun OpenNowUiState.regionsFor(
    provider: LoginProvider = authSession?.provider ?: selectedProvider,
): List<StreamRegion> =
    if (regionsSource == provider.streamingServiceUrl) regions else emptyList()

internal fun OpenNowUiState.regionSelection(
    provider: LoginProvider = authSession?.provider ?: selectedProvider,
    configured: String = settings.stream.region,
): GfnRegionSelection = selectGfnRegion(provider.streamingServiceUrl, configured, regionsFor(provider))

internal fun selectGfnRegion(
    providerUrl: String,
    saved: String,
    regions: List<StreamRegion>,
): GfnRegionSelection {
    val parsed = saved.trim().toHttpUrlOrNull()
    val canonical = parsed?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.encodedPath == "/" &&
            it.query == null && it.fragment == null
    }?.toString()
    val match = if (canonical == null) null else regions.firstOrNull { it.url == canonical }
    return GfnRegionSelection(
        baseUrl = match?.url ?: providerUrl,
        manualRegion = match,
        savedUnavailable = saved.isNotBlank() && match == null,
    )
}

internal fun regionChoiceLabels(regions: List<StreamRegion>, auto: String): Map<String, StreamRegion> {
    val counts = regions.groupingBy { it.name }.eachCount()
    return regions.associateBy { region ->
        if (counts[region.name] == 1 && region.name != auto) region.name
        else "${region.name} · ${region.url.toHttpUrlOrNull()?.host.orEmpty()}"
    }
}
