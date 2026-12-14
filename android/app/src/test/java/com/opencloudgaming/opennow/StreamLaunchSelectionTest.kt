package com.opencloudgaming.opennow

import org.junit.Assert.*
import org.junit.Test

class StreamLaunchSelectionTest {
    private val primary = GameInfo("id", uuid = "A", launchAppId = "10", title = "A")
    private val other = GameInfo("other", uuid = "B", variants = listOf(GameVariant("20", "Steam")), title = "B")
    private val stream = StreamSettings(fps = 90, maxBitrateMbps = 48, region = "same-region")
    private val state = OpenNowUiState(
        games = listOf(primary), libraryGames = listOf(other),
        settings = AppSettings(
            stream = stream,
            streamProfiles = StreamProfiles().assign(primary, "quality").assign(other, "battery"),
        ),
    )

    @Test fun selectsBeforeMembershipAndDeviceChecksAndPreservesUserRequest() {
        val result = state.streamSelection(primary)
        assertEquals(120, result.selected.fps)
        assertEquals(60, result.eligible.fps)
        assertEquals(60, result.adjusted.fps)
        assertEquals("1920x1080", result.adjusted.resolution)
        assertTrue(result.temporaryVideo)
        assertEquals(90, state.settings.stream.fps)
        assertFalse(state.streamSelection(null).temporaryVideo)
    }

    @Test fun onlyExplicitOneShotFieldsOverrideTheGamesOwnProfile() {
        val video = ExternalLaunchSettings.parse(null, null, "23", null, null)
        val launch = state.streamSelection(other, external = video)
        assertEquals(30, launch.selected.fps)
        assertEquals("1280x720", launch.selected.resolution)
        assertEquals(23, launch.selected.maxBitrateMbps)
        assertEquals("same-region", launch.selected.region)
        assertEquals(12, state.streamSelection(other).selected.maxBitrateMbps)
        assertEquals(48, state.settings.stream.maxBitrateMbps)
        assertTrue(state.streamSelection(null, external = video).temporaryVideo)
    }

    @Test fun oneShotResolutionCarriesItsAspectRatioAndRejectsTrailingGarbage() {
        val wide = ExternalLaunchSettings.parse("1680X720", "120", null, null, null)
        val result = state.streamSelection(other, external = wide)
        assertEquals("21:9", result.selected.aspectRatio)
        assertEquals(60, result.eligible.fps)
        assertNull(ExternalLaunchSettings.parse("1920x1080x1", null, null, null, null))
    }

    @Test fun saferRetryAlwaysTakesPriorityOverTheGameAndLauncher() {
        val safe = stream.loweredSessionLaunchProfile()
        val video = ExternalLaunchSettings.parse("2560x1440", "120", null, "av1", null)
        val launch = state.streamSelection(primary, safe, video)
        assertEquals(safe, launch.selected)
        assertEquals(VideoCodec.H264, launch.adjusted.codec)
        assertFalse(launch.adjusted.experimentalNvst)
    }

    @Test fun resumeOfAnotherGameUsesItsOwnProfileAndTheExistingServerGeometry() {
        val pending = state.streamSelection(primary)
        val active = ActiveSessionInfo("fixture", 20, status = 2, resolution = "1920x1200", fps = 60)
        val target = state.resumeTarget(active, "10", primary, pending)
        assertEquals(other, target.game)
        assertEquals(12, target.launch.adjusted.maxBitrateMbps)
        assertEquals(30, target.launch.selected.fps)
        val resume = active.resumeSettings(target.launch.adjusted)
        assertEquals(12, resume.maxBitrateMbps)
        assertEquals("1920x1200", resume.resolution)
        assertEquals("16:10", resume.aspectRatio)
        assertEquals(60, resume.fps)
        assertEquals(120, pending.selected.fps)
    }

    @Test fun sameAppKeepsPendingOverrideButUnknownSessionDoesNotInheritAnotherGameOrTitle() {
        val explicit = state.streamSelection(primary, stream.copy(maxBitrateMbps = 9))
        val same = ActiveSessionInfo("fixture", 10, status = 2)
        assertSame(explicit, state.resumeTarget(same, "10", primary, explicit).launch)
        val unknown = state.resumeTarget(same.copy(appId = 999), "10", primary, explicit)
        assertNull(unknown.game)
        assertFalse(unknown.launch.temporaryVideo)
        assertEquals(stream, unknown.launch.selected)
        assertEquals("same-region", unknown.launch.adjusted.region)
        assertNull(state.gameForActiveSession(same.copy(appId = 0)))
    }

    @Test fun resumedSessionMatchesThePerGameSignatureAfterRestart() {
        val adjusted = state.streamSelection(other).adjusted
        val active = ActiveSessionInfo("fixture", 20, status = 2, resolution = adjusted.resolution,
            fps = adjusted.fps, settingsSignature = streamSettingsSessionSignature(adjusted))
        assertTrue(active.matchesStreamSettings(state.resumeTarget(active).launch.adjusted))
        assertFalse(active.matchesStreamSettings(state.streamSelection(null).adjusted))
    }
}
