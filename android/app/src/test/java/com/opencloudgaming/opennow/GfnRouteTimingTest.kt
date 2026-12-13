package com.opencloudgaming.opennow

import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GfnRouteTimingTest {
    @Test fun excludeWarmupAndKeepPartialData() = runBlocking {
        suspend fun sample(vararg results: Long?): Long? {
            val samples = results.iterator()
            return measureGfnRoute(connect = { samples.next() }, separateSamples = {})
        }
        assertEquals(31L, sample(1000L, 30L, 32L))
        assertEquals(28L, sample(123L, 28L, null))
        assertEquals(26L, sample(45L, null, 26L))
        assertEquals(36L, sample(null, 36L, 35L))
        assertNull(sample(null, null))
        assertNull(sample(33L, null, null))
    }

    @Test fun closingSelectorStopsAdditionalAttemptsEvenIfWarmupJustCompleted() = runBlocking {
        var count = 0
        val job = launch {
            measureGfnRoute(connect = {
                count++
                cancel()
                17L
            })
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1, count)
    }
}
