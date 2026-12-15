package com.opencloudgaming.opennow

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class EncodedFrameBufferPoolTest {
    @Test fun deferredInputOwnsItsBytesAfterBorrowedNativeStorageChanges() {
        val bytes = byteArrayOf(0, 0, 0, 1, 0x67, 2, 3)
        val original = ByteBuffer.wrap(bytes)
        val copied = EncodedFrameBufferPool().copy(original)
        bytes.fill(0)
        assertEquals(0x67, copied.get(4).toInt())
        assertEquals(0, original.position())
    }

    @Test fun copiesOnlyRemainingRangeWithoutChangingSourcePosition() {
        val original = ByteBuffer.wrap(byteArrayOf(9, 1, 2, 3, 9)).apply { position(1); limit(4) }
        val copied = EncodedFrameBufferPool().copy(original)
        assertEquals(3, copied.remaining())
        assertEquals(1, copied.get().toInt())
        assertEquals(1, original.position())
        assertEquals(4, original.limit())
    }

    @Test fun reusedBufferHasNoStaleBytesInItsVisibleRange() {
        val pool = EncodedFrameBufferPool()
        val first = pool.copy(ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4)))
        pool.recycle(first)
        val second = pool.copy(ByteBuffer.wrap(byteArrayOf(5, 6)))
        assertSame(first, second)
        assertEquals(2, second.remaining())
        assertEquals(5, second.get().toInt())
        assertEquals(6, second.get().toInt())
    }

    @Test fun oversizedBuffersAreNotRetainedByThePool() {
        val pool = EncodedFrameBufferPool()
        val large = ByteBuffer.allocate(4 * 1024 * 1024 + 1)
        pool.recycle(large)
        assertNotSame(large, pool.copy(ByteBuffer.wrap(byteArrayOf(1))))
    }

    @Test fun aDeltaDoesNotConsumeTheOnlyBufferLargeEnoughForTheNextKeyframe() {
        val pool = EncodedFrameBufferPool(direct = true)
        val key = ByteBuffer.allocateDirect(1024)
        val delta = ByteBuffer.allocateDirect(128)
        pool.recycle(key)
        pool.recycle(delta)
        assertSame(delta, pool.copy(ByteBuffer.allocate(64)))
        assertSame(key, pool.copy(ByteBuffer.allocate(1024)))
    }

    @Test fun directMemoryBudgetCountsCapacityEvenWhenReleaseShrankTheLimit() {
        val pool = EncodedFrameBufferPool(direct = true)
        val first = ByteBuffer.allocateDirect(3 * 1024 * 1024).apply { limit(1) }
        val excess = ByteBuffer.allocateDirect(2 * 1024 * 1024).apply { limit(1) }
        pool.recycle(first)
        pool.recycle(excess)
        assertSame(first, pool.copy(ByteBuffer.allocate(2)))
        assertNotSame(excess, pool.copy(ByteBuffer.allocate(2)))
        pool.recycle(excess)
        pool.clear()
        assertNotSame(excess, pool.copy(ByteBuffer.allocate(2)))
    }

    @Test fun aFullSmallPoolAdaptsAndNeverReturnsAHeapBufferToTheDirectDecoder() {
        val pool = EncodedFrameBufferPool(direct = true)
        repeat(8) { pool.recycle(ByteBuffer.allocateDirect(2)) }
        val larger = ByteBuffer.allocateDirect(32)
        pool.recycle(larger)
        assertSame(larger, pool.copy(ByteBuffer.allocate(30)))
        pool.recycle(ByteBuffer.allocate(7))
        assertTrue(pool.copy(ByteBuffer.allocate(7)).isDirect)
    }
}
