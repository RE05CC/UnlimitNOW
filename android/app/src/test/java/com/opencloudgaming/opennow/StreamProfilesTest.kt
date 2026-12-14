package com.opencloudgaming.opennow

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class StreamProfilesTest {
    private val game = GameInfo("card-A", uuid = "unique", launchAppId = "123", title = "Fixture")
    private val source = StreamSettings(
        resolution = "2560x1440", fps = 120, maxBitrateMbps = 83,
        codec = VideoCodec.H265, colorQuality = ColorQuality.EightBit420,
        region = "private-route", sessionProxyEnabled = true, sessionProxyUrl = "private-proxy",
        multiControllerEnabled = true, experimentalNvst = true, experimentalDynamicNetworkAdjustment = true,
        experimentalDynamicMinimumBitrateMbps = 25, recordingMicrophoneEnabled = true,
        videoOutput = StreamVideoOutput.WebRtcTexture, gameLanguage = "es_ES",
    )

    @Test fun allFiveTargetsPreserveTheTransportAndPersonalControls() {
        val expected = listOf(
            Triple("1920x1080", 60, 35),
            Triple("1920x1080", 120, 45),
            Triple("2560x1440", 120, 75),
            Triple("1280x720", 30, 12),
            Triple("1280x720", 60, 10),
        )
        val settings = AppSettings(stream = source)
        assertEquals(expected.size, StreamGoal.entries.size)
        StreamGoal.entries.zip(expected).forEach { (goal, target) ->
            val applied = settings.withStreamProfile(goal.key)
            assertEquals(StreamPreset.Custom, applied.streamPreset)
            assertEquals(source.copy(resolution = target.first, fps = target.second, maxBitrateMbps = target.third), applied.stream)
            assertTrue(StreamNetworkAdaptation.bitrateRange(applied.stream).minimumKbps <= target.third * 1000)
        }
        assertSame(settings, settings.withStreamProfile("unknown"))
    }

    @Test fun aspectAndMembershipLimitsAreIndependentOfSavedPreferences() {
        val wide = source.copy(resolution = "2340x1080", aspectRatio = "19.5:9")
        assertEquals("1376x640", StreamGoal.Battery.target(wide).resolution)
        assertEquals("2340x1080", StreamGoal.Competitive.target(wide).resolution)
        assertEquals("1280x720", StreamGoal.Unstable.target(source.copy(aspectRatio = "32:9")).resolution)
        val selected = StreamGoal.Quality.target(source)
        val requested = selected.eligibleForAndroidLaunch(null, "FREE", false)
        assertEquals(60, requested.fps)
        assertEquals("1920x1080", requested.resolution)
        assertEquals(120, selected.fps)
        assertEquals("2560x1440", selected.resolution)
    }

    @Test fun namedSnapshotsCannotCarryProxyCaptureRoutingOrInputPreferences() {
        val profiles = StreamProfiles().save("  Evening  ", source)
        val custom = profiles.saved.single()
        assertEquals("Evening", custom.name)
        val encoded = OpenNowJson.encodeToString(profiles)
        listOf("private-", "experimentalNvst", "microphone", "videoOutput", "es_ES", "sessionProxy").forEach {
            assertFalse(it, encoded.contains(it, ignoreCase = true))
        }
        val local = StreamSettings(region = "local", mouseSensitivity = 2f)
        assertEquals(
            local.copy(resolution = "2560x1440", fps = 120, maxBitrateMbps = 83,
                codec = VideoCodec.H265, colorQuality = ColorQuality.EightBit420),
            profiles.target(custom.id, local),
        )
    }

    @Test fun assignmentsFollowTheGameAcrossStoresAndRemainLocalToTheProvider() {
        val profiles = StreamProfiles().assign(game, "battery")
        val settings = AppSettings(stream = source, streamProfiles = profiles)
        val otherStore = game.copy(id = "card-B", title = "Localized", launchAppId = "124")
        assertEquals(StreamGoal.Battery.target(source), settings.selectedStreamFor(otherStore))
        assertSame(source, settings.selectedStreamFor(game.copy(uuid = "different")))
        assertSame(source, settings.selectedStreamFor(game.copy(id = BOOSTEROID_GAME_PREFIX + "card-A")))
        assertSame(source, settings.selectedStreamFor(null))
        assertSame(profiles, profiles.assign(game, "invalid"))
        assertNull(profiles.assign(game, null).forGame(game))
        assertNull(GameInfo("", title = "No identifier").streamProfileKey())
        assertEquals("gfn:123", game.copy(uuid = "").streamProfileKey())
        assertEquals("gfn:card-A", game.copy(uuid = null, launchAppId = " ").streamProfileKey())
    }

    @Test fun applyingUpdatingAndRemovingSnapshotsDoesNotRewriteGlobalOrUnrelatedGames() {
        val only = StreamProfiles().save("Train", source)
        val id = only.saved.single().id
        val second = game.copy(uuid = "elsewhere")
        val assigned = only.assign(game, id).assign(second, "balanced")
        val updated = assigned.save("Fast train", source.copy(fps = 90), replaceId = id)
        assertEquals(id, updated.forGame(game))
        assertEquals("Fast train", updated.saved.single().name)
        val settings = AppSettings(streamProfiles = updated)
        assertEquals(90, settings.selectedStreamFor(game).fps)
        assertEquals(60, settings.stream.fps)
        val deleted = updated.delete(id)
        assertNull(deleted.forGame(game))
        assertEquals("balanced", deleted.forGame(second))
        assertSame(deleted, deleted.save("Late", source, replaceId = id))
        assertSame(deleted, deleted.delete("balanced"))
    }

    @Test fun diskAndPortableBackupsRoundTripWithoutRestoringRemoteProxy() {
        val profiles = StreamProfiles().save("Wi-Fi", source).let { it.assign(game, it.saved.single().id) }
        val settings = AppSettings(stream = source, streamProfiles = profiles, favoriteGameIds = listOf("abc"))
        val restored = loadAndroidSettings(OpenNowJson.encodeToString(settings), false)
        assertEquals(profiles, restored.streamProfiles)
        val bytes = encodeSettingsBackup(restored)
        assertFalse(bytes.decodeToString().contains("private-proxy"))
        val backup = decodeSettingsBackup(bytes.inputStream())
        assertEquals(profiles, backup.streamProfiles)
        assertFalse(backup.selectedStreamFor(game).sessionProxyEnabled)
        assertEquals(listOf("abc"), backup.favoriteGameIds)
    }

    @Test fun invalidAndOversizedImportsDiscardBadReferencesAndKeepValidOnes() {
        val profiles = StreamProfiles().save("Train", source)
        val saved = profiles.saved.single()
        val dirty = StreamProfiles(
            listOf(saved.copy(resolution = "65000x65000"), saved.copy(fps = 999),
                saved.copy(id = "quality"), saved.copy(resolution = "2560x1440x9"), saved, saved),
            mapOf("gfn:no" to "missing", "foreign" to saved.id, "gfn:" to "competitive",
                "gfn:unique" to saved.id, "gfn:good" to "battery"),
        )
        val normalized = decodeSettingsBackup(encodeSettingsBackup(AppSettings(streamProfiles = dirty)).inputStream())
        assertEquals(profiles.saved, normalized.streamProfiles.saved)
        assertEquals(mapOf("gfn:unique" to saved.id, "gfn:good" to "battery"), normalized.streamProfiles.games)
        val many = StreamProfiles(games = (1..3000).associate { "gfn:" + it to "battery" }).normalized()
        assertEquals(MAX_GAME_STREAM_PROFILES, many.games.size)
        assertSame(many, many.assign(game, "quality"))
        assertEquals("quality", many.assign(game.copy(uuid = "1"), "quality").games["gfn:1"])
    }

    @Test fun duplicateAndInvalidNamesAreRefusedAndUnicodeIsCutAtACompleteCharacter() {
        val one = StreamProfiles().save("Night", source)
        assertSame(one, one.save(" NIGHT ", source))
        assertSame(one, one.save(" \u202e\u2069\n ", source))
        assertEquals("a".repeat(35), cleanStreamProfileName("a".repeat(35) + "🎮"))
        assertEquals("🐱", cleanStreamProfileName("\n🐱\t"))
        val full = (1..MAX_SAVED_STREAM_PROFILES).fold(StreamProfiles()) { current, n -> current.save("Name $n", source) }
        assertSame(full, full.save("More", source))
        assertEquals("Edited", full.save("Edited", source, full.saved.first().id).saved.first().name)
    }
}
