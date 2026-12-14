package com.opencloudgaming.opennow

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineDeviceSmokeTest {
    @Test
    fun bundledNvstLibraryCreatesAndStopsAnIdleHandle() {
        val handle = NvstBridge.create()
        try {
            assertNotEquals(0L, handle)
            // Exercise JNI signatures without starting capture or opening a socket.
            NvstBridge.microphoneGeneration(handle, 1L)
            NvstBridge.microphoneGeneration(handle, 0L)
            NvstBridge.microphoneGeneration(handle, 2L)
            assertFalse(NvstBridge.microphoneFrame(handle, 1L, ShortArray(480), 0L, true))
        } finally {
            NvstBridge.stop(handle)
            assertFalse(NvstBridge.input(handle, byteArrayOf(), false))
            assertFalse(NvstBridge.microphoneFrame(handle, 2L, ShortArray(480), 0L, true))
            NvstBridge.stop(handle)
        }
    }

    @Test
    fun streamBitrateSurvivesReopeningSettings() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SettingsStore(context)
        val original = store.settings.value
        val bitrate = if (original.stream.maxBitrateMbps == 45) 50 else 45
        try {
            assertTrue(store.restore(original.copy(stream = original.stream.copy(maxBitrateMbps = bitrate))))
            assertEquals(bitrate, SettingsStore(context).settings.value.stream.maxBitrateMbps)
        } finally {
            assertTrue(store.restore(original))
        }
    }
}
