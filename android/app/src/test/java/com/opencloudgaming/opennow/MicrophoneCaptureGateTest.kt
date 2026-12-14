package com.opencloudgaming.opennow

import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class MicrophoneCaptureGateTest {
    @Test fun idleWorkerParksWithoutADeadlineUntilUserAndChannelAreReady() {
        val calls = mutableListOf<Long>()
        val gate = MicrophoneCaptureGate { calls.add(it) }
        val started = CountDownLatch(1)
        val first = FutureTask(Callable { started.countDown(); gate.awaitCapture() })
        val worker = Thread(first).apply { isDaemon = true; start() }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (worker.state != Thread.State.WAITING && System.nanoTime() < deadline) Thread.yield()
            assertEquals(Thread.State.WAITING, worker.state)
            gate.setReady(true)
            gate.setReady(false)
            gate.setEnabled(true)
            assertFalse(first.isDone)
            assertTrue(calls.isEmpty())
            gate.setReady(true)
            val capture = first.get(5, TimeUnit.SECONDS)!!
            assertTrue(gate.isActive(capture))
            assertEquals(listOf(capture), calls)
        } finally {
            gate.close()
            worker.join(5000)
        }
        assertFalse(worker.isAlive)
    }

    @Test fun rapidMuteOrInputReconnectInvalidatesEvenAPartiallyFilledBuffer() {
        val calls = mutableListOf<Long>()
        val gate = MicrophoneCaptureGate { calls.add(it) }
        gate.setEnabled(true)
        gate.setReady(true)
        val first = gate.awaitCapture()!!
        gate.setEnabled(true)
        gate.setReady(true)
        assertTrue(gate.isActive(first))
        gate.setEnabled(false)
        gate.setEnabled(true)
        val second = gate.awaitCapture()!!
        assertFalse(gate.isActive(first))
        gate.setReady(false)
        gate.setReady(true)
        val third = gate.awaitCapture()!!
        assertFalse(gate.isActive(second))
        assertFalse(gate.disableIfCurrent(first))
        assertTrue(gate.isActive(third))
        assertTrue(gate.disableIfCurrent(third))
        gate.setReady(false)
        gate.setReady(true)
        assertFalse(gate.isActive(third))
        assertFalse(gate.isActive(0))
        assertEquals(listOf(1L, 0L, 2L, 0L, 3L, 0L), calls)
        gate.close()
    }

    @Test fun stopWakesParkedWorkerAndPreventsFuturePublication() {
        val gate = MicrophoneCaptureGate { fail("Closed microphone reopened") }
        val pending = FutureTask(Callable { gate.awaitCapture() })
        val worker = Thread(pending).apply { isDaemon = true; start() }
        gate.close()
        assertNull(pending.get(5, TimeUnit.SECONDS))
        worker.join(5000)
        assertFalse(worker.isAlive)
        gate.setReady(true)
        gate.setEnabled(true)
        gate.close()
        assertNull(gate.awaitCapture())
    }

    @Test fun recordingStopDuringSetupCannotStartALateCapture() {
        for (stopBeforeReady in listOf(true, false)) {
            val gate = MicrophoneCaptureGate { fail("Cannot grant capture after stop") }
            if (stopBeforeReady) gate.close()
            gate.setReady(true)
            gate.close()
            gate.setEnabled(true)
            assertNull(gate.awaitCapture())
        }
    }

    @Test fun shutdownRevokesOnceEvenIfWorkerAndUiRace() {
        val calls = mutableListOf<Long>()
        val gate = MicrophoneCaptureGate { calls.add(it) }
        gate.setReady(true)
        gate.setEnabled(true)
        val generation = gate.awaitCapture()!!
        val threads = List(4) { Thread { repeat(500) { gate.close() } } }
        threads.forEach(Thread::start)
        threads.forEach { it.join(5000) }
        assertTrue(threads.none(Thread::isAlive))
        assertFalse(gate.isActive(generation))
        assertEquals(listOf(1L, 0L), calls)
    }

    @Test fun muteDisconnectAndCloseWakeAnActiveReadWait() {
        for (action in listOf<MicrophoneCaptureGate.() -> Unit>({ setEnabled(false) }, { setReady(false) }, { close() })) {
            val gate = MicrophoneCaptureGate {}
            gate.setReady(true)
            gate.setEnabled(true)
            val current = gate.awaitCapture()!!
            val pending = FutureTask(Callable { gate.awaitData(current, 60_000); gate.isActive(current) })
            val worker = Thread(pending).apply { isDaemon = true; start() }
            try {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (worker.state != Thread.State.TIMED_WAITING && System.nanoTime() < deadline) Thread.yield()
                assertEquals(Thread.State.TIMED_WAITING, worker.state)
                gate.action()
                assertFalse(pending.get(5, TimeUnit.SECONDS))
                gate.awaitData(current, 60_000) // a stale token cannot park again
            } finally {
                gate.close()
                worker.join(5000)
            }
            assertFalse(worker.isAlive)
        }
    }
}
