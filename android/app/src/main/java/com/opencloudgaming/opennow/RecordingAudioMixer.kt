package com.opencloudgaming.opennow

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

/** Bounded PCM mixer on a 48 kHz stereo timeline. Missing inputs become silence, never a stall. */
internal class RecordingAudioMixer(private val originNs: Long) {
    companion object {
        const val SAMPLE_RATE = 48_000
        const val BLOCK_FRAMES = 480
        const val INPUT_DELAY_NS = 60_000_000L
        private const val CAPACITY = SAMPLE_RATE
    }

    enum class Source { Game, Microphone }
    data class Block(val bytes: ByteArray, val ptsNs: Long)

    private class Input {
        val tags = LongArray(CAPACITY) { -1L }
        val samples = ShortArray(CAPACITY * 2)
        var nextFrame = -1L
    }
    private val inputs = Array(2) { Input() }
    private var readFrame = 0L

    /** The timestamp denotes the beginning of this packet, in elapsedRealtimeNanos. */
    @Synchronized
    fun queue(source: Source, pcm: ByteBuffer, sampleRate: Int, channels: Int, ptsNs: Long) {
        if (sampleRate !in 8_000..96_000 || channels !in 1..2) return
        if (pcm.remaining() % (channels * 2) != 0) return
        val sourceFrames = pcm.remaining() / (channels * 2)
        if (sourceFrames == 0 || sourceFrames > sampleRate) return
        val data = if (pcm.order() == ByteOrder.LITTLE_ENDIAN) pcm else pcm.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val base = data.position()
        val input = inputs[source.ordinal]
        if (sampleRate == SAMPLE_RATE) {
            // Both stream transports normally deliver 48 kHz. Preserve PCM
            // bit-for-bit without interpolation or changing the caller's view.
            place(input, sourceFrames, ptsNs) { frame, dst ->
                val offset = base + frame * channels * 2
                val left = data.getShort(offset)
                input.samples[dst] = left
                input.samples[dst + 1] = if (channels == 1) left else data.getShort(offset + 2)
            }
            return
        }
        val frames = (sourceFrames.toLong() * SAMPLE_RATE / sampleRate).toInt()
        place(input, frames, ptsNs) { frame, dst ->
            val sourcePosition = frame.toDouble() * sampleRate / SAMPLE_RATE
            val low = sourcePosition.toInt().coerceAtMost(sourceFrames - 1)
            val high = (low + 1).coerceAtMost(sourceFrames - 1)
            val fraction = sourcePosition - low
            for (channel in 0..1) {
                val sourceChannel = channel.coerceAtMost(channels - 1)
                val a = data.getShort(base + (low * channels + sourceChannel) * 2).toInt()
                val b = data.getShort(base + (high * channels + sourceChannel) * 2).toInt()
                input.samples[dst + channel] = (a + (b - a) * fraction).roundToInt().toShort()
            }
        }
    }

    /** Borrow a mono 48 kHz frame only for this call. The capture worker immediately reuses it. */
    @Synchronized
    fun queueMicrophone(samples: ShortArray, ptsNs: Long) {
        if (samples.isEmpty() || samples.size > SAMPLE_RATE) return
        val input = inputs[Source.Microphone.ordinal]
        place(input, samples.size, ptsNs) { frame, dst ->
            input.samples[dst] = samples[frame]
            input.samples[dst + 1] = samples[frame]
        }
    }

    private inline fun place(input: Input, frames: Int, ptsNs: Long, copy: (Int, Int) -> Unit) {
        val arrivalFrame = ((ptsNs - originNs) * SAMPLE_RATE / 1_000_000_000L).coerceAtLeast(0L)
        // Use sample count between packets to remove callback scheduling jitter. Re-anchor after
        // a real gap or capture restart; never shift old speech into a later point in the video.
        val expected = input.nextFrame
        val firstFrame = if (expected < 0 || abs(arrivalFrame - expected) > SAMPLE_RATE / 20) arrivalFrame else expected
        input.nextFrame = firstFrame + frames
        val start = (readFrame - firstFrame).coerceIn(0L, frames.toLong()).toInt()
        val end = (readFrame + CAPACITY - firstFrame).coerceIn(0L, frames.toLong()).toInt()
        var slot = ((firstFrame + start) % CAPACITY).toInt()
        for (frame in start until end) {
            copy(frame, slot * 2)
            input.tags[slot] = firstFrame + frame
            if (++slot == CAPACITY) slot = 0
        }
    }

    /** The worker reads at most a fixed number of blocks each tick, including during shutdown. */
    @Synchronized
    fun poll(throughNs: Long): Block? {
        val availableFrames = ((throughNs - originNs).coerceAtLeast(0L) * SAMPLE_RATE / 1_000_000_000L)
        if (readFrame + BLOCK_FRAMES > availableFrames) return null
        // If the encoder falls a long way behind, drop old audio rather than retaining an
        // unbounded backlog of silence or replaying overwritten ring slots.
        if (availableFrames - readFrame > CAPACITY) readFrame = availableFrames - CAPACITY
        val ptsNs = originNs + readFrame * 1_000_000_000L / SAMPLE_RATE
        val output = ByteBuffer.allocate(BLOCK_FRAMES * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(BLOCK_FRAMES) {
            val slot = (readFrame % CAPACITY).toInt()
            for (channel in 0..1) {
                var sum = 0
                inputs.forEach { input ->
                    if (input.tags[slot] == readFrame) sum += input.samples[slot * 2 + channel].toInt()
                }
                output.putShort(sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            }
            inputs.forEach { input -> if (input.tags[slot] == readFrame) input.tags[slot] = -1L }
            readFrame++
        }
        return Block(output.array(), ptsNs)
    }
}
