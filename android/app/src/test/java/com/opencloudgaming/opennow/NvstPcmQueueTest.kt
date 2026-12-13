package com.opencloudgaming.opennow

import java.nio.ByteBuffer
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NvstPcmQueueTest {
    private fun frames(vararg frame: Int): ByteBuffer =
        ByteBuffer.allocate(4 + frame.size * 4).apply {
            putInt(-1)
            frame.forEach { putInt(it) }
            flip()
            position(4)
        }

    @Test fun partialWriteWrapPreservesExactFifoAndBufferIdentity() {
        val queue = NvstPcmQueue(16)
        queue.append(frames(10, 20, 30))
        var original: ByteBuffer? = null
        queue.drain {
            assertTrue(it.isDirect)
            original = it
            assertEquals(10, it.int)
            assertEquals(20, it.int)
            8
        }
        queue.append(frames(40, 50, 60))
        val played = mutableListOf<Int>()
        queue.drain {
            assertSame(original, it)
            val count = it.remaining()
            while (it.hasRemaining()) played += it.int
            count
        }
        assertEquals(listOf(30, 40, 50, 60), played)
        assertEquals(0L, queue.dropped)
        assertEquals(0, queue.size)
        assertEquals(16, queue.peak)
    }

    @Test fun simulatedStallsMatchReferenceAcrossTenThousandArbitraryWrites() {
        val random = Random(235)
        val queue = NvstPcmQueue(256)
        val reference = ArrayDeque<Int>()
        var next = 0
        var dropped = 0L
        repeat(10_000) {
            val writeBudget = random.nextInt(19)
            var remaining = writeBudget
            queue.drain { buffer ->
                val accepted = minOf(remaining, buffer.remaining() / 4)
                repeat(accepted) { assertEquals(reference.removeFirst(), buffer.int) }
                remaining -= accepted
                accepted * 4
            }
            val newFrames = IntArray(random.nextInt(21)) { next++ }
            newFrames.forEach { reference.addLast(it) }
            queue.append(frames(*newFrames))
            while (reference.size > 64) {
                reference.removeFirst()
                dropped += 4
            }
            assertEquals(reference.size * 4, queue.size)
            assertEquals(dropped, queue.dropped)
        }
        assertTrue(dropped > 0L)
        assertEquals(256, queue.peak)
    }

    @Test fun boundedToOneHundredMsWithoutDiscardingValidQueueOnMalformedInput() {
        val queue = NvstPcmQueue()
        repeat(5) { queue.append(ByteBuffer.allocate(3_840)) }
        queue.drain { 0 }
        assertEquals(19_200, queue.size)
        queue.append(ByteBuffer.allocate(3))
        queue.append(ByteBuffer.allocate(19_204))
        assertEquals(19_200, queue.size)
        assertEquals(19_207L, queue.dropped)
        queue.append(frames(99))
        assertEquals(19_211L, queue.dropped)
        queue.drain { it.remaining() }
        assertEquals(0, queue.size)
    }

    @Test fun routeRecoveryDoesNotLoopOnPersistentDeadTrack() {
        val recovery = NvstTrackRecovery()
        assertTrue(recovery.tryReopen(0))
        assertFalse(recovery.tryReopen(1))
        assertFalse(recovery.tryReopen(4_999))
        assertTrue(recovery.tryReopen(5_000))
        assertEquals(2, recovery.attempts)
    }
}
