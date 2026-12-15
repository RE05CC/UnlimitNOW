package com.opencloudgaming.opennow

import java.nio.ByteBuffer
import org.webrtc.EncodedImage

/** Same WebRTC frame contract and eight outstanding references, no kernel or codec timings. */
private fun reusableCapacity(bytes: Int, frame: (ByteBuffer, Long, Boolean) -> EncodedImage): Long {
    val source = ByteBuffer.allocateDirect(bytes).apply {
        putInt(0, 12345)
        putInt(bytes - 4, 54321)
    }
    val first = List(8) { frame(source, it.toLong(), true) }
    val buffers = first.map { it.buffer }
    source.putInt(0, 0)
    check(first.all {
        it.buffer.isDirect && it.buffer.remaining() == bytes &&
            it.buffer.getInt(0) == 12345 && it.buffer.getInt(bytes - 4) == 54321
    })
    first.forEach { it.release() }

    // Holding eight small frames at once tests which released buffers are still offered.
    val next = List(8) { frame(ByteBuffer.wrap(byteArrayOf(42)), it + 8L, false) }
    check(next.all { it.buffer.remaining() == 1 && it.buffer.get(0) == 42.toByte() })
    val reused = next.sumOf { image ->
        if (buffers.any { it === image.buffer }) image.buffer.capacity().toLong() else 0L
    }
    next.forEach { it.release() }
    return reused
}

fun main() {
    println("frame_bytes,outstanding,handoff_reused_bytes,new_reused_bytes")
    for (size in listOf(65536, 262144, 524288, 1048576, 2097152, 4194305)) {
        val before = reusableCapacity(size, BaselineNvstDecoderInput(false)::frame)
        val after = reusableCapacity(size, NvstDecoderInput(false)::frame)
        check(before == 8L * size)
        check(after == minOf(8, (4 * 1024 * 1024) / size).toLong() * size)
        println("$size,8,$before,$after")
    }
}
