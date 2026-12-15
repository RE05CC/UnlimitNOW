package com.opencloudgaming.opennow

import java.nio.ByteBuffer

/**
 * Own a copy only when a decoder can outlive the borrowed frame. Release callbacks
 * may arrive on a different thread. Never allocate or copy a frame under the pool lock.
 */
internal class EncodedFrameBufferPool(private val direct: Boolean = false) {
    private val available = ArrayList<ByteBuffer>(MAX_BUFFERS)
    private var availableBytes = 0

    fun copy(source: ByteBuffer): ByteBuffer {
        val bytes = source.remaining()
        val buffer = take(bytes) ?: if (direct) ByteBuffer.allocateDirect(bytes) else ByteBuffer.allocate(bytes)
        return buffer.apply {
            clear()
            put(source.duplicate())
            flip()
        }
    }

    @Synchronized private fun take(bytes: Int): ByteBuffer? {
        // Keep a large keyframe buffer available when a smaller delta buffer fits.
        var best = -1
        for (index in available.indices) {
            val size = available[index].capacity()
            if (size >= bytes && (best < 0 || size < available[best].capacity())) {
                best = index
                if (size == bytes) break
            }
        }
        if (best < 0) return null
        return available.removeAt(best).also { availableBytes -= it.capacity() }
    }

    @Synchronized fun recycle(buffer: ByteBuffer) {
        val bytes = buffer.capacity()
        if (bytes !in 1..MAX_BYTES || buffer.isDirect != direct) return
        if (available.size == MAX_BUFFERS) {
            // A full set of small buffers must be able to adapt after a size increase.
            var smallest = 0
            for (index in 1 until available.size) {
                if (available[index].capacity() < available[smallest].capacity()) smallest = index
            }
            val previous = available[smallest].capacity()
            if (bytes <= previous || availableBytes - previous > MAX_BYTES - bytes) return
            available.removeAt(smallest)
            availableBytes -= previous
        }
        if (availableBytes <= MAX_BYTES - bytes) {
            available.add(buffer)
            availableBytes += bytes
        }
    }

    @Synchronized fun clear() {
        available.clear()
        availableBytes = 0
    }

    private companion object {
        const val MAX_BUFFERS = 8
        const val MAX_BYTES = 4 * 1024 * 1024
    }
}
