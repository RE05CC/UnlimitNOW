package com.opencloudgaming.opennow

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class StreamRouteTrackerTest {
    private val wifi = StreamRoute(AndroidNetworkKind.Wifi, validated = true, metered = false)
    private val cell = StreamRoute(AndroidNetworkKind.Cellular, validated = true, metered = true)

    @Test fun lateLossOrCapabilitiesFromOldDefaultCannotUndoHandoff() {
        val tracker = StreamRouteTracker<Int>()
        assertTrue(tracker.available(1, wifi))
        assertFalse(tracker.available(1))
        assertFalse(tracker.capabilities(1, wifi))
        assertTrue(tracker.available(2))
        assertFalse(tracker.route.useWifiLock)
        assertFalse(tracker.lost(1))
        assertFalse(tracker.capabilities(1, wifi))
        assertTrue(tracker.capabilities(2, cell))
        assertEquals(cell, tracker.route)
        assertFalse(tracker.route.waitBeforeRetry)
        assertFalse(tracker.route.useWifiLock)
        assertTrue(tracker.lost(2))
        assertTrue(tracker.route.waitBeforeRetry)
        assertFalse(tracker.route.useWifiLock)
        assertTrue(tracker.available(3, wifi))
        assertTrue(tracker.route.useWifiLock)
    }

    @Test fun offlineRetryWaitsForValidatedReplacementNotJustTheInterface() = runBlocking {
        val tracker = StreamRouteTracker<Int>()
        tracker.offline()
        val ready = async(start = CoroutineStart.UNDISPATCHED) { tracker.awaitReady(5_000) }
        tracker.available(42)
        tracker.capabilities(42, wifi.copy(validated = false))
        yield()
        assertFalse(ready.isCompleted)
        tracker.capabilities(42, wifi)
        assertTrue(ready.await())
    }

    @Test fun filteredValidationHasABoundedFallbackAndUnavailableObserverNeverBlocks() = runBlocking {
        val tracker = StreamRouteTracker<String>()
        assertTrue(tracker.awaitReady(0))
        tracker.available("filtered", cell.copy(validated = false))
        assertFalse(tracker.awaitReady(0))
        tracker.reset()
        assertTrue(tracker.awaitReady(0))
        assertTrue(tracker.route.useWifiLock)
    }

    @Test fun stopCancelsPendingRecoveryAndIgnoresOldCallbacks() = runBlocking {
        val tracker = StreamRouteTracker<Int>()
        tracker.available(1)
        val ready = async(start = CoroutineStart.UNDISPATCHED) { tracker.awaitReady(5_000) }
        ready.cancelAndJoin()
        tracker.reset()
        assertFalse(tracker.capabilities(1, wifi))
        assertFalse(tracker.lost(1))
        assertTrue(ready.isCancelled)
    }

    @Test fun onlyNewDecodedMediaCanCancelAStallRecovery() {
        val wait = IceDisconnectRecovery(500)
        val ok = StreamRuntimeStats(videoIntervalMs = 1000.0, decodedFramesDelta = 120, receivedVideoBytesDelta = 200)
        wait.observe(1499, ok)
        wait.observe(1600, ok.copy(decodedFramesDelta = 0))
        wait.observe(1700, ok.copy(receivedVideoBytesDelta = 0))
        assertFalse(wait.hasProgress)
        wait.observe(1800, ok)
        assertTrue(wait.hasProgress)
    }
}
