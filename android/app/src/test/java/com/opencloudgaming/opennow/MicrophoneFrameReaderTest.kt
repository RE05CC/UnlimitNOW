package com.opencloudgaming.opennow

import org.junit.Assert.*
import org.junit.Test

class MicrophoneFrameReaderTest {
    private data class Frame(val samples: ShortArray, val timestamp: Long, val restart: Boolean)

    private class Capture {
        var now = 1_000L
        var live = true
        val frames = mutableListOf<Frame>()
        val waits = mutableListOf<Long>()
        var granted = true
        var permissionChecks = 0
        var selected: Int? = null
        var current: Int? = null
        var transportReady = true
        var reads = 0

        fun run(source: (Int) -> Int) {
            readMicrophoneFrames(
                selectedDeviceId = selected,
                active = { live },
                nowMs = { now },
                permissionGranted = { permissionChecks++; granted },
                routedDeviceId = { checkNotNull(selected); current },
                read = { pcm, offset, size ->
                    check(++reads <= 1_000) { "Worker did not finish" }
                    val count = source(size)
                    if (count in 1..size) pcm.fill(reads.toShort(), offset, offset + count)
                    count
                },
                awaitData = { waits.add(it); now += it },
                send = { pcm, timestamp, restart ->
                    frames.add(Frame(pcm.copyOf(), timestamp, restart))
                    transportReady
                },
            )
        }
    }

    @Test fun onlyWholeFramesLeaveCaptureAndEachRestartGetsANewClock() {
        val capture = Capture()
        capture.run { size ->
            when (capture.reads) {
                1 -> 150
                2 -> { assertEquals(330, size); size }
                3 -> { capture.now += 23; size }
                else -> { capture.live = false; 0 }
            }
        }
        val (first, second) = capture.frames
        assertArrayEquals(ShortArray(480) { if (it < 150) 1 else 2 }, first.samples)
        assertArrayEquals(ShortArray(480) { 3 }, second.samples)
        assertTrue(first.restart)
        assertFalse(second.restart)
        assertEquals(48_000, first.timestamp)
        assertEquals(48_480, second.timestamp)
        assertTrue(capture.waits.isEmpty())
        capture.live = true
        capture.run { size -> if (capture.reads == 5) size else { capture.live = false; 0 } }
        assertTrue(capture.frames.last().restart)
        assertEquals(capture.now * 48, capture.frames.last().timestamp)
    }

    @Test fun muteDuringReadDiscardsEvenTheLastSampleAndNeverReplaysIt() {
        val capture = Capture()
        capture.run { size ->
            if (capture.reads == 1) 479 else { capture.live = false; size }
        }
        assertTrue(capture.frames.isEmpty())
        capture.live = true
        capture.run { size ->
            if (capture.reads == 3) { assertEquals(480, size); size }
            else { capture.live = false; 0 }
        }
        assertArrayEquals(ShortArray(480) { 3 }, capture.frames.single().samples)
    }

    @Test fun anUnconfirmedPreferredRouteIsDiscardedAndFallbackMidFrameFailsClosed() {
        val capture = Capture().apply { selected = 24 }
        assertThrows(IllegalStateException::class.java) {
            capture.run { size ->
                when (capture.reads) {
                    1 -> size // route still being published
                    2 -> { capture.current = 24; size }
                    3 -> 30
                    else -> { capture.current = 12; size }
                }
            }
        }
        assertEquals(4, capture.reads)
        assertArrayEquals(ShortArray(480) { 2 }, capture.frames.single().samples)
    }

    @Test fun unresolvedOrLostSelectedRouteCannotSilentlySwitchToDefault() {
        for (initial in listOf(null, 4)) {
            val capture = Capture().apply { selected = 4; current = initial }
            assertThrows(IllegalStateException::class.java) {
                capture.run { size ->
                    if (capture.reads == 2) {
                        capture.current = null
                        if (initial == null) capture.now += 500
                    }
                    size
                }
            }
            assertEquals(2, capture.reads)
            assertEquals(if (initial == null) 0 else 1, capture.frames.size)
        }
    }

    @Test fun periodicPermissionCheckCoversBothDataAndIdleDriver() {
        for (read in listOf(0, 480)) {
            val capture = Capture()
            val failure = assertThrows(IllegalStateException::class.java) {
                capture.run {
                    if (capture.reads == 2) { capture.now += 250; capture.granted = false }
                    read
                }
            }
            assertTrue(failure.message!!.contains("permission"))
            assertEquals(2, capture.permissionChecks)
            assertEquals(if (read == 0) 0 else 1, capture.frames.size)
        }
    }

    @Test fun emptyReadCadenceBacksOffWithoutSlowingABacklog() {
        val capture = Capture()
        var nextAt = capture.now
        capture.run { size ->
            if (capture.frames.size == 101) { capture.live = false; 0 }
            else if (capture.now >= nextAt) { nextAt += 10; size } else 0
        }
        assertEquals(1_000L, capture.now - 1_000L)
        assertEquals(101, capture.frames.size)
        assertEquals(200, capture.waits.size)
        assertTrue(capture.waits.all { it in 2L..8L })
        assertEquals(5, capture.permissionChecks)
    }

    @Test fun driverAndTransportFailureDoNotLoopOrDeliverPartialData() {
        for (count in listOf(-6, 481, 480)) {
            val capture = Capture().apply { transportReady = false }
            val failure = assertThrows(IllegalStateException::class.java) { capture.run { count } }
            assertTrue(failure.message!!.contains(if (count == 480) "transport" else "read"))
            assertEquals(1, capture.reads)
            assertEquals(if (count == 480) 1 else 0, capture.frames.size)
        }
    }
}
