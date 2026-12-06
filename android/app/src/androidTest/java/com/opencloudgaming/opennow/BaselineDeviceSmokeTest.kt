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
        } finally {
            NvstBridge.stop(handle)
            assertFalse(NvstBridge.input(handle, byteArrayOf(), false))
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
