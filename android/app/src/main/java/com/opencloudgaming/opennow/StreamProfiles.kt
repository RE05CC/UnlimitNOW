package com.opencloudgaming.opennow

import java.util.UUID
import kotlinx.serialization.Serializable

internal const val MAX_SAVED_STREAM_PROFILES = 32
internal const val MAX_GAME_STREAM_PROFILES = 2048
internal const val MAX_STREAM_PROFILE_NAME = 36

/** Persist stable keys, never the translated display name or enum ordinal. */
internal enum class StreamGoal(val key: String, private val maxHeight: Int, private val fps: Int, private val mbps: Int) {
    Balanced("balanced", 1200, 60, 35),
    Competitive("competitive", 1200, 120, 45),
    Quality("quality", 1600, 120, 75),
    Battery("battery", 800, 30, 12),
    Unstable("unstable", 800, 60, 10);

    /** Allow 800p on 16:10 and 768p on 4:3, but use standard 720p for low-data 16:9. */
    fun target(base: StreamSettings): StreamSettings {
        fun choice(aspect: String): StreamResolutionChoice? {
            val heightLimit = if (maxHeight == 800 && aspect == "16:9") 720 else maxHeight
            return streamResolutionChoicesForAspect(aspect)
                .filter { it.height <= heightLimit }
                .maxByOrNull { it.width * it.height }
        }
        val size = choice(base.aspectRatio) ?: checkNotNull(choice("16:9"))
        return base.copy(
            resolution = size.value,
            aspectRatio = size.aspectRatio,
            fps = fps,
            maxBitrateMbps = mbps,
        )
    }
}

/**
 * An explicit allowlist. Copying StreamSettings here could silently include credentials,
 * proxy routing, microphone, native experiment flags or future capture permissions.
 */
@Serializable
data class SavedStreamProfile(
    val id: String,
    val name: String,
    val resolution: String,
    val aspectRatio: String,
    val fps: Int,
    val maxBitrateMbps: Int,
    val codec: VideoCodec,
    val colorQuality: ColorQuality,
) {
    internal fun applyTo(base: StreamSettings): StreamSettings = base.copy(
        resolution = resolution,
        aspectRatio = aspectRatio,
        fps = fps,
        maxBitrateMbps = maxBitrateMbps,
        codec = codec,
        colorQuality = colorQuality,
    ).withAndroidSettingsAvailability()
}

@Serializable
data class StreamProfiles(
    val saved: List<SavedStreamProfile> = emptyList(),
    val games: Map<String, String> = emptyMap(),
) {
    internal fun target(key: String?, base: StreamSettings): StreamSettings? {
        if (key == null) return null
        return StreamGoal.entries.firstOrNull { it.key == key }?.target(base)
            ?: saved.firstOrNull { it.id == key }?.applyTo(base)
    }

    internal fun forGame(game: GameInfo?): String? = if (games.isEmpty()) null
        else game?.streamProfileKey()?.let(games::get)

    internal fun assign(game: GameInfo, key: String?): StreamProfiles {
        val gameKey = game.streamProfileKey() ?: return this
        if (key == null) return copy(games = games - gameKey)
        if (games.size >= MAX_GAME_STREAM_PROFILES && gameKey !in games) return this
        if (StreamGoal.entries.none { it.key == key } && saved.none { it.id == key }) return this
        return copy(games = games + (gameKey to key))
    }

    /** Replace in place so every game referencing this profile keeps its assignment. */
    internal fun save(name: String, source: StreamSettings, replaceId: String? = null): StreamProfiles {
        val replace = saved.firstOrNull { it.id == replaceId }
        if (replaceId != null && replace == null) return this
        if (replace == null && saved.size >= MAX_SAVED_STREAM_PROFILES) return this
        val title = cleanStreamProfileName(name)
        if (!canName(title, replaceId)) return this
        val snapshot = SavedStreamProfile(
            id = replace?.id ?: "user-" + UUID.randomUUID(),
            name = title,
            resolution = source.resolution,
            aspectRatio = source.aspectRatio,
            fps = source.fps,
            maxBitrateMbps = source.maxBitrateMbps,
            codec = source.codec,
            colorQuality = source.colorQuality,
        )
        if (!snapshot.isValid()) return this
        return copy(saved = if (replace == null) saved + snapshot else saved.map { if (it.id == replaceId) snapshot else it })
    }

    internal fun canName(title: String, except: String? = null): Boolean =
        title.isNotBlank() && saved.none { it.id != except && it.name.equals(title, ignoreCase = true) }

    internal fun rename(id: String, name: String): StreamProfiles {
        val title = cleanStreamProfileName(name)
        if (!canName(title, id) || saved.none { it.id == id }) return this
        return copy(saved = saved.map { if (it.id == id) it.copy(name = title) else it })
    }

    internal fun delete(id: String): StreamProfiles {
        if (saved.none { it.id == id }) return this
        return copy(saved = saved.filterNot { it.id == id }, games = games.filterValues { it != id })
    }

    /** Only on disk load or import. Avoid walking a large library during a slider drag. */
    internal fun normalized(): StreamProfiles {
        if (saved.isEmpty() && games.isEmpty()) return this
        val valid = saved.asSequence().map { it.copy(name = cleanStreamProfileName(it.name)) }
            .filter { it.isValid() }.distinctBy { it.id }.distinctBy { it.name.lowercase() }
            .take(MAX_SAVED_STREAM_PROFILES).toList()
        val keys = StreamGoal.entries.map { it.key }.toSet() + valid.map { it.id }
        return StreamProfiles(
            saved = valid,
            games = games.asSequence().filter { (game, key) -> validGameKey(game) && key in keys }
                .take(MAX_GAME_STREAM_PROFILES).associate { it.toPair() },
        )
    }
}

private val profileId = Regex("user-[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")

private fun SavedStreamProfile.isValid(): Boolean = profileId.matches(id) && name.isNotBlank() &&
    validProfileVideo(resolution, aspectRatio, fps, maxBitrateMbps)

internal fun StreamSettings.validForProfile(): Boolean =
    validProfileVideo(resolution, aspectRatio, fps, maxBitrateMbps)

private fun validProfileVideo(resolution: String, aspectRatio: String, fps: Int, maxBitrateMbps: Int): Boolean {
    if (fps !in 30..360 || maxBitrateMbps !in 1..150) return false
    val (w, h) = parseResolutionPixelsOrNull(resolution) ?: return false
    return w in 1..8192 && h in 1..8192 && resolution == w.toString() + "x" + h &&
        aspectRatio in streamAspectRatioOptions() &&
        (streamAspectRatioForResolution(resolution)?.let { it == aspectRatio } ?: true)
}

internal fun cleanStreamProfileName(value: String): String = value
    .filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
    .trim().take(MAX_STREAM_PROFILE_NAME).dropLastWhile { it.isHighSurrogate() }.trimEnd()

private fun validGameKey(key: String) = key.startsWith("gfn:") && key.length in 5..260 &&
    key.drop(4).isNotBlank() && key.none(Char::isISOControl)

internal fun GameInfo.streamProfileKey(): String? =
    if (isBoosteroidGame) null else ("gfn:" + gameTrackingKey(this)).takeIf(::validGameKey)

internal fun AppSettings.withStreamProfile(key: String): AppSettings {
    val target = streamProfiles.target(key, stream) ?: return this
    return copy(stream = target, streamPreset = StreamPreset.Custom)
}

internal fun AppSettings.selectedStreamFor(game: GameInfo?): StreamSettings =
    streamProfiles.target(streamProfiles.forGame(game), stream) ?: stream

/** Run when accepting a whole preferences file, outside the normal edit path. */
internal fun AppSettings.normalizingGamePreferences(): AppSettings =
    copy(streamProfiles = streamProfiles.normalized()).normalizingGameTouchLayouts()
