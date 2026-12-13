package com.opencloudgaming.opennow

import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class SettingsDurabilityTest {
    private val initial = loadAndroidSettings(null, playStoreRelease = false)

    private class PausedDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks.add(block) }
        fun drain() { while (tasks.isNotEmpty()) tasks.removeFirst().run() }
    }

    @Test fun immediateFirstEditAndRapidSliderChangesPersistEvenBeforeFirstDispatcherTurn() {
        val worker = PausedDispatcher()
        val writes = mutableListOf<String>()
        val store = SettingsPersistence(initial, worker) { writes.add(OpenNowJson.encodeToString(it)) }
        store.update { it.copy(favoriteGameIds = listOf("mine")) }
        store.update { it.copy(streamStatsCustomX = .03f, streamStatsCustomY = .99f) }
        store.update { it.copy(physicalInput = it.physicalInput.copy(swapAB = true)) }
        for (bitrate in 1..100) store.update { it.copy(stream = it.stream.copy(maxBitrateMbps = bitrate)) }
        assertTrue(writes.isEmpty())
        assertEquals(100, store.settings.value.stream.maxBitrateMbps)
        worker.drain()
        val reloaded = loadAndroidSettings(writes.single(), playStoreRelease = false)
        assertEquals(store.settings.value, reloaded)
        assertEquals(.99f, reloaded.streamStatsCustomY)
        assertTrue(reloaded.physicalInput.swapAB)
        assertEquals(listOf("mine"), reloaded.favoriteGameIds)
        store.update { it }
        worker.drain()
        assertEquals(1, writes.size)
    }

    @Test fun failedStorageDoesNotSpinAndLastEditCanBeRetriedOnStop() {
        val worker = PausedDispatcher()
        var attempts = 0
        var disk = initial
        val store = SettingsPersistence(initial, worker) {
            if (++attempts == 1) error("Storage offline")
            disk = it
            true
        }
        store.update { it.copy(streamStatsCustomX = .8f) }
        worker.drain()
        assertEquals(1, attempts)
        assertEquals(initial, disk)
        store.retryPending()
        worker.drain()
        assertEquals(store.settings.value, disk)
        store.retryPending()
        worker.drain()
        assertEquals(2, attempts)
    }

    @Test fun restorationOnlyBecomesVisibleAfterSuccessfulWrite() = runBlocking {
        var ok = false
        var disk = initial
        val store = SettingsPersistence(initial) { if (ok) disk = it; ok }
        val backup = initial.copy(physicalInput = initial.physicalInput.copy(swapXY = true))
        assertFalse(store.restore(backup))
        assertEquals(initial, store.settings.value)
        ok = true
        store.update { it.copy(showStatsOnLaunch = false) }
        assertTrue(store.restore(backup))
        assertTrue(store.flush())
        assertEquals(backup, store.settings.value)
        assertEquals(backup, disk)
    }

    @Test fun explicitChangeDuringBlockedRestoreWinsOnDiskAndInMemory() = runBlocking {
        val writing = CountDownLatch(1)
        val resume = CountDownLatch(1)
        var disk = initial
        val store = SettingsPersistence(initial) {
            if (it.stream.fps == 90) {
                writing.countDown()
                check(resume.await(5, TimeUnit.SECONDS))
            }
            disk = it
            true
        }
        val restoring = async(Dispatchers.IO) { store.restore(initial.copy(stream = initial.stream.copy(fps = 90))) }
        try {
            assertTrue(writing.await(5, TimeUnit.SECONDS))
            store.update { it.copy(stream = it.stream.copy(fps = 120)) }
        } finally { resume.countDown() }
        assertFalse(restoring.await())
        assertTrue(store.flush())
        assertEquals(120, disk.stream.fps)
        assertEquals(disk, store.settings.value)
    }

    @Test fun incompatibleOrBrokenFieldDoesNotEraseOtherPreferences() {
        val raw = """{"stream":{"codec":"future","fps":120,"maxBitrateMbps":"bad"},
            "favoriteGameIds":["abc"],"physicalInput":{"swapAB":true},"streamStatsCustomY":0.91,
            "uiAccent":"future","streamStatsMetrics":{"clock":true},"nvstOptInVersion":1}"""
        val value = loadAndroidSettings(raw, false)
        assertEquals(120, value.stream.fps)
        assertEquals("abc", value.favoriteGameIds.single())
        assertTrue(value.physicalInput.swapAB)
        assertTrue(value.streamStatsMetrics.clock)
        assertEquals(.91f, value.streamStatsCustomY)
        loadAndroidSettings("[broken", false) { fail("Never overwrite unreadable settings on load") }
    }

    @Test fun recommendationChangesVideoWithoutOverwritingRoutingInputOrRecordingChoices() {
        val custom = StreamSettings(
            region = "eu", keyboardLayout = "fr-FR", gameLanguage = "fr_FR", multiControllerEnabled = true,
            sessionProxyEnabled = true, sessionProxyUrl = "https://example.invalid:444",
            mouseSensitivity = 2f, touchMouseSensitivity = 1.8f, mouseAcceleration = 43, mouseScrollSensitivity = 50,
            streamSharpeningEnabled = true, streamSharpeningAmount = .8f, videoOutput = StreamVideoOutput.WebRtcTexture,
            experimentalNvst = true, browserClientMode = true, microphoneMode = MicrophoneMode.VoiceActivity,
            recordingFps = 30, recordingBitrateMbps = 24,
        )
        val recommendation = StreamSettings(fps = 120, codec = VideoCodec.H265)
        assertEquals(custom.copy(fps = 120, codec = VideoCodec.H265), recommendation.withUserStreamOptionsFrom(custom))
    }
}
