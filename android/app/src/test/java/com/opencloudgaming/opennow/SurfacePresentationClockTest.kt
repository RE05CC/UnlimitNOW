package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfacePresentationClockTest {
    @Test fun webRtcPacedFramesDoNotGainAnotherFrameOfPresentationDelay() {
        for (fps in listOf(30, 60, 120, 240, 360)) {
            val clock = SurfacePresentationClock(fps, SurfacePresentationMode.Immediate)
            val interval = 1_000_000_000L / fps
            val now = 40_000_000_000_000L
            val media = 100_000_000_000L
            assertEquals(now, clock.next(media, now))
            assertEquals(now + interval + 4_000_000,
                clock.next(media + interval, now + interval + 4_000_000))
            assertEquals(now + 2 * interval - 4_000_000,
                clock.next(media + 2 * interval, now + 2 * interval - 4_000_000))
        }
    }

    @Test fun webRtcCatchupPauseAndResetNeverBuildAnotherPresentationQueue() {
        val clock = SurfacePresentationClock(60, SurfacePresentationMode.Immediate)
        val interval = 1_000_000_000L / 60
        for (frame in 0..100) {
            val now = 1000L + frame * 100_000L
            assertEquals(now, clock.next(frame * interval, now))
        }
        assertEquals(1_000_000_000L, clock.next(0, 1_000_000_000L))
        clock.reset()
        assertEquals(2_000_000_000L, clock.next(100, 2_000_000_000L))
    }

    @Test fun callbackJitterDoesNotChangeMediaCadence() {
        val clock = SurfacePresentationClock(60)
        val interval = 1_000_000_000L / 60
        val now = 40_000_000_000_000L
        val media = 100_000_000_000L
        val first = clock.next(media, now)
        val second = clock.next(media + interval, now + interval + 4_000_000)
        val third = clock.next(media + 2 * interval, now + 2 * interval - 4_000_000)
        assertEquals(interval, second - first)
        assertEquals(interval, third - second)
    }

    @Test fun pauseAndBackwardTimestampReanchorWithoutAccumulatedDelay() {
        val clock = SurfacePresentationClock(60)
        val interval = 1_000_000_000L / 60
        clock.next(0, 0)
        assertEquals(1_000_000_000L + interval, clock.next(interval, 1_000_000_000L))
        assertEquals(1_010_000_000L + interval, clock.next(0, 1_010_000_000L))
        clock.reset()
        assertEquals(2_000_000_000L + interval, clock.next(100, 2_000_000_000L))
    }

    @Test fun catchupCannotQueueUnboundedFutureFrames() {
        val clock = SurfacePresentationClock(60)
        val interval = 1_000_000_000L / 60
        for (frame in 0..500) {
            val target = clock.next(frame * interval, 1000)
            assertTrue(target >= 1000)
            assertTrue(target <= 1000 + 2 * interval)
        }
    }

    @Test fun catchupBurstNeverSchedulesANewerFrameBeforeAnOlderFrame() {
        val clock = SurfacePresentationClock(60)
        val interval = 1_000_000_000L / 60
        var previous = 0L
        for (frame in 0..100) {
            val now = 1000L + frame * 100_000L
            val target = clock.next(frame * interval, now)
            assertTrue("frame $frame: $target before $previous", target >= previous)
            assertTrue(target <= now + 2 * interval)
            previous = target
        }
    }

    @Test fun lateNvstCallbackDoesNotAddAFrameOrShiftTheNextDeadline() {
        for (fps in listOf(60, 120, 240, 360)) {
            val clock = SurfacePresentationClock(fps)
            val frame = 1_000_000_000L / fps
            val start = 10_000_000_000L
            assertEquals(start + frame, clock.next(0, start))
            val late = start + 2 * frame + 1_000_000
            assertEquals(late, clock.next(frame, late))
            assertEquals(start + 3 * frame, clock.next(2 * frame, late + 100_000))
        }
    }

    @Test fun discontinuityAfterBurstNeverMovesPresentationBackwards() {
        val frame = 1_000_000_000L / 120
        val clock = SurfacePresentationClock(120)
        clock.next(0, 0)
        val horizon = clock.next(5 * frame, 1)
        assertEquals(2 * frame + 1, horizon)
        assertEquals(horizon, clock.next(5 * frame, 2))
        assertEquals(horizon, clock.next(0, 3))
        clock.reset()
        assertEquals(frame + 4, clock.next(0, 4))
    }

    @Test fun irregular120FpsDeliveryStaysMonotonicAndBoundedAcrossRepeatedStalls() {
        val clock = SurfacePresentationClock(120)
        val frame = 1_000_000_000L / 120
        var previous = 0L
        var now = 0L
        for (i in 0..7199) {
            now += when {
                i % 480 == 0 -> 90_000_000L
                i % 15 == 0 -> 1L
                i % 15 == 1 -> 2 * frame
                else -> frame
            }
            val target = clock.next(i % 600 * frame, now)
            assertTrue(target in now..(now + 2 * frame))
            assertTrue(target >= previous)
            previous = target
        }
    }

    @Test fun highFpsRetainsItsOwnSchedulingInterval() {
        for (fps in listOf(120, 240, 360)) {
            val clock = SurfacePresentationClock(fps)
            val interval = 1_000_000_000L / fps
            val first = clock.next(100, 1000)
            assertEquals(1000 + interval, first)
            assertEquals(interval, clock.next(100 + interval, 1000 + interval) - first)
        }
    }
}
