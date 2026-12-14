package com.opencloudgaming.opennow

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

/** Real Android XML and SharedPreferences, isolated from the installed application. */
class PreferenceUpgradeInstrumentedTest {
    private val fixtureId = "upgrade-" + UUID.randomUUID()
    private val base = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(base.cacheDir, fixtureId)
    private val context = object : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir() = File(folder, "internal").apply { mkdirs() }
        override fun getExternalFilesDir(type: String?) = File(folder, "legacy").apply { mkdirs() }
        override fun getSharedPreferences(name: String, mode: Int) =
            super.getSharedPreferences("$fixtureId-$name", mode)
    }

    @org.junit.After fun cleanup() {
        base.deleteSharedPreferences("$fixtureId-opennow_auth_secure")
        base.deleteSharedPreferences("$fixtureId-opennow_native")
        folder.deleteRecursively()
    }

    @Test fun legacyFilesPreserveAccountAndPreferencesAcrossFreshRead() = runBlocking {
        val session = AuthSession(defaultProvider(), AuthTokens("test-only", expiresAt = 1), AuthUser("a", "Test"))
        val auth = PersistedAuthState(listOf(session), "a", session.provider)
        val prefs = context.getSharedPreferences("opennow_auth_secure", Context.MODE_PRIVATE)
        check(prefs.edit().putString("auth", OpenNowJson.encodeToString(auth))
            .putString("gfn_device_id", "fixture-identity").commit())

        val legacy = File(context.getExternalFilesDir(null), "opennow_native.xml")
        val original = """<map>
            <string name="settings">{"favoriteGameIds":["A&amp;B"],"streamPreset":"Custom",
            "stream":{"fps":120,"experimentalNvst":true},"nvstOptInVersion":1,
            "streamStatsCustomX":0.9,"streamStatsCustomY":0.01,
            "physicalInput":{"swapAB":true},"streamStatsPositionUsesFullBounds":true}</string>
            <string name="game_input_mode_test">Controller</string>
            </map>"""
        legacy.writeText(original)
        val store = SettingsStore(context)
        val initial = store.settings.value
        assertEquals(listOf("A&B"), initial.favoriteGameIds)
        assertEquals(120, initial.stream.fps)
        assertTrue(initial.stream.experimentalNvst)
        assertTrue(initial.physicalInput.swapAB)
        val game = GameInfo("game-A", title = "Test")
        assertEquals(StreamProfiles(), initial.streamProfiles)
        store.update { settings ->
            val profiles = settings.streamProfiles.save("Travel", StreamGoal.Unstable.target(settings.stream))
            settings.copy(streamProfiles = profiles.assign(game, profiles.saved.single().id))
        }
        store.update { it.copy(streamStatsCustomY = .97f) }
        store.update { it.copy(physicalInput = it.physicalInput.copy(swapXY = true)) }
        assertTrue(store.flush())

        val file = File(context.filesDir, legacy.name)
        assertTrue(file.exists())
        assertFalse(file.readText().contains("test-only"))
        assertEquals(original, legacy.readText())
        val reopened = ExternalPrefs(context, "opennow_native")
        val loaded = loadAndroidSettings(reopened.getString("settings", null), false)
        assertEquals(store.settings.value, loaded)
        assertEquals(10, loaded.selectedStreamFor(game).maxBitrateMbps)
        assertEquals(120, loaded.stream.fps)
        assertTrue(loaded.selectedStreamFor(game).experimentalNvst)
        assertTrue(loaded.streamStatsPositionUsesFullBounds)
        assertEquals(.97f, loaded.streamStatsCustomY)
        assertTrue(loaded.physicalInput.swapAB && loaded.physicalInput.swapXY)
        assertEquals("Controller", reopened.getString("game_input_mode_test", null))
        val accounts = AuthStore(context)
        assertTrue(auth == accounts.reload())
        assertEquals("fixture-identity", accounts.stableDeviceId())
    }

    @Test fun earlierSharedPreferencesMoveAuthAndDeviceOnlyToPrivateStore() {
        val prefs = context.getSharedPreferences("opennow_native", Context.MODE_PRIVATE)
        val auth = PersistedAuthState(listOf(AuthSession(defaultProvider(),
            AuthTokens("fixture-data", expiresAt = 1), AuthUser("a", "Test"))), "a")
        check(prefs.edit().putString("auth", OpenNowJson.encodeToString(auth))
            .putString("gfn_device_id", "fixture-id").putString("settings", """{"showStatsOnLaunch":false}""").commit())
        val accounts = AuthStore(context)
        assertTrue(auth == accounts.reload())
        assertFalse(SettingsStore(context).settings.value.showStatsOnLaunch)
        assertEquals("fixture-id", accounts.stableDeviceId())
        val file = File(context.filesDir, "opennow_native.xml")
        assertFalse(file.readText().contains("fixture-"))
        assertFalse(File(context.getExternalFilesDir(null), file.name).exists())
        assertTrue(AuthStore(context).activeSession() == auth.sessions.first())
    }

    @Test fun malformedNewerFileDoesNotMergePartialValuesIntoOldProfile() {
        val legacy = File(context.getExternalFilesDir(null), "opennow_native.xml")
        legacy.writeText("""<map><string name="game">valid</string></map>""")
        File(context.filesDir, legacy.name).writeText("""<map><string name="leaked">partial</string><string""")
        val reopened = ExternalPrefs(context, "opennow_native")
        assertEquals("valid", reopened.getString("game", null))
        assertNull(reopened.getString("leaked", null))
    }

    @Test fun delayedApplyCannotReplaceNewerCommit() {
        val prefs = ExternalPrefs(context, "opennow_native")
        repeat(100) { prefs.edit().putString("game", "value-$it").apply() }
        assertTrue(prefs.edit().putString("game", "last").commit())
        assertEquals("last", ExternalPrefs(context, "opennow_native").getString("game", null))
    }
}
