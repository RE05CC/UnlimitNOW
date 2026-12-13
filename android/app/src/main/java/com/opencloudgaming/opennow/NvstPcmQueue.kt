package com.opencloudgaming.opennow

import java.nio.ByteBuffer

/** Single audio worker. Only the tail rejected by a non-blocking write needs a copy. */
internal class NvstPcmQueue(private val capacityBytes: Int = 19_200) {
    init { require(capacityBytes > 0 && capacityBytes % FRAME_BYTES == 0) }

    private val storage = ByteBuffer.allocateDirect(capacityBytes)
    private var start = 0
    var size = 0
        private set
    var peak = 0
        private set
    var dropped = 0L
        private set

    fun append(pcm: ByteBuffer) {
        val count = pcm.remaining()
        if (count == 0) return
        // Keep stereo channels aligned even if a driver returns an invalid fragment.
        if (count % FRAME_BYTES != 0 || count > capacityBytes) {
            dropped += count
            return
        }
        val excess = size + count - capacityBytes
        if (excess > 0) {
            consume(excess)
            dropped += excess
        }
        val end = (start + size) % capacityBytes
        storage.clear()
        storage.position(end)
        val limit = pcm.limit()
        if (pcm.remaining() > storage.remaining()) {
            pcm.limit(pcm.position() + storage.remaining())
            storage.put(pcm)
            pcm.limit(limit)
            storage.clear()
        }
        storage.put(pcm)
        size += count
        peak = maxOf(peak, size)
    }

    /** At most two slices even across wrap. A short write waits for the next tick. */
    fun drain(write: (ByteBuffer) -> Int) {
        while (size > 0) {
            val offered = minOf(size, capacityBytes - start)
            storage.clear()
            storage.position(start)
            storage.limit(start + offered)
            val written = write(storage)
            check(written in 0..offered && written % FRAME_BYTES == 0) { "Invalid NVST PCM write size" }
            consume(written)
            if (written < offered) return
        }
    }

    private fun consume(bytes: Int) {
        size -= bytes
        start = if (size == 0) 0 else (start + bytes) % capacityBytes
    }

    private companion object { const val FRAME_BYTES = 4 } // 16-bit stereo
}

/** A single route-loss retry per interval. A persistent failure follows normal transport recovery. */
internal class NvstTrackRecovery {
    private var lastAttemptMs: Long? = null
    var attempts = 0
        private set

    fun tryReopen(nowMs: Long): Boolean {
        val last = lastAttemptMs
        if (last != null && nowMs - last < 5_000L) return false
        lastAttemptMs = nowMs
        attempts++
        return true
    }
}
