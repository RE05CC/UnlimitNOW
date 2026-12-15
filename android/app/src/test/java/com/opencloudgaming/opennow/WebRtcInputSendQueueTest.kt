package com.opencloudgaming.opennow

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class WebRtcInputSendQueueTest {
    @Test
    fun aStalledSenderBackpressuresAndDrainsInOrder() {
        val pending = ArrayDeque<Runnable>()
        val queue = WebRtcInputSendQueue { pending.addLast(it) }
        val delivered = mutableListOf<Int>()
        repeat(256) { id ->
            assertEquals(WebRtcInputSendQueue.Admission.Queued, queue.enqueue { delivered.add(id) })
        }
        repeat(100) {
            assertEquals(WebRtcInputSendQueue.Admission.Full, queue.enqueue { error("overflow") })
        }
        assertEquals(256, queue.size)
        assertTrue(delivered.isEmpty())
        pending.removeFirst().run()
        assertEquals(255, queue.size)
        assertEquals(WebRtcInputSendQueue.Admission.Queued, queue.enqueue { delivered.add(256) })
        while (pending.isNotEmpty()) pending.removeFirst().run()
        assertEquals((0..256).toList(), delivered)
        assertEquals(0, queue.size)
    }

    @Test
    fun rejectionDuringShutdownDoesNotSendInlineOrLeakASlot() {
        val queue = WebRtcInputSendQueue { throw RejectedExecutionException() }
        repeat(300) {
            assertEquals(WebRtcInputSendQueue.Admission.Closed, queue.enqueue { error("ran inline") })
        }
        assertEquals(0, queue.size)
    }

    @Test
    fun throwingWorkerReleasesItsSlot() {
        val pending = ArrayDeque<Runnable>()
        val queue = WebRtcInputSendQueue { pending.addLast(it) }
        queue.enqueue { throw IllegalStateException() }
        assertThrows(IllegalStateException::class.java) { pending.removeFirst().run() }
        assertEquals(0, queue.size)
    }

    @Test
    fun concurrentProducersShareTheSameBoundIncludingTheActiveSend() {
        val sender = Executors.newSingleThreadExecutor()
        val producers = Executors.newFixedThreadPool(4)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val delivered = AtomicInteger()
        try {
            val queue = WebRtcInputSendQueue(sender)
            queue.enqueue { started.countDown(); release.await() }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            val futures = List(4) {
                producers.submit<Int> {
                    (1..300).count {
                        queue.enqueue { delivered.incrementAndGet() } == WebRtcInputSendQueue.Admission.Queued
                    }
                }
            }
            assertEquals(255, futures.sumOf { it.get(5, TimeUnit.SECONDS) })
            assertEquals(256, queue.size)
            release.countDown()
            sender.shutdown()
            assertTrue(sender.awaitTermination(5, TimeUnit.SECONDS))
            assertEquals(255, delivered.get())
            assertEquals(0, queue.size)
        } finally {
            release.countDown()
            producers.shutdownNow()
            sender.shutdownNow()
        }
    }
}
