package com.opencloudgaming.opennow

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val NVST_AUDIO_DIAGNOSTIC_INTERVAL_MS = 5_000L

/** Android's Opus decoder; partial writes retain PCM within a bounded 100 ms queue. */
internal class NvstAudioOutput(
    private val lowLatencyGameAudio: Boolean,
    private val recordingAudio: (ByteBuffer) -> Unit,
) {
    private val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
    private var track: AudioTrack
    private val info = MediaCodec.BufferInfo()
    private val pending = NvstPcmQueue()
    private val pendingWriter: (ByteBuffer) -> Int = ::writePcm
    private val recovery = NvstTrackRecovery()
    private var underrunsBeforeReopen = 0
    private var muted = false
    private var droppedOpusPackets = 0L
    private var lastPressureLoggedAtMs = -NVST_AUDIO_DIAGNOSTIC_INTERVAL_MS
    var appliedMute: Boolean? = null
        private set

    init {
        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, 48000, 2)
            val head = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
                .put("OpusHead".toByteArray(Charsets.US_ASCII)).put(1).put(2).putShort(0).putInt(48000).putShort(0).put(0)
            format.setByteBuffer("csd-0", ByteBuffer.wrap(head.array()))
            format.setByteBuffer("csd-1", ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(0).apply { flip() })
            format.setByteBuffer("csd-2", ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(80_000_000).apply { flip() })
            codec.configure(format, null, null, 0)
            codec.start()
            track = openTrack()
        } catch (error: Exception) {
            codec.release()
            throw error
        }
    }

    private fun openTrack(): AudioTrack {
        val request = shouldUseLowLatencyStreamAudio(android.os.Build.VERSION.SDK_INT, lowLatencyGameAudio)
        return try {
            createTrack(request)
        } catch (error: RuntimeException) {
            // Some routes reject the optional performance hint at creation.
            if (!request || (error !is IllegalArgumentException && error !is UnsupportedOperationException)) throw error
            NativeInputDiagnostics.retain("nvst.audio-mode", "NVST low-latency track rejected, using default mixer")
            createTrack(false)
        }
    }

    private fun createTrack(requestLowLatency: Boolean): AudioTrack {
        val openedTrack = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(streamAudioUsage(lowLatencyGameAudio)).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(3840, AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .apply {
                if (requestLowLatency && android.os.Build.VERSION.SDK_INT >= 26) {
                    setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
            }
            .build()
        try {
            check(openedTrack.state == AudioTrack.STATE_INITIALIZED) { "NVST audio output unavailable" }
            if (muted) check(openedTrack.setVolume(0f) == AudioTrack.SUCCESS) { "NVST audio mute failed" }
            appliedMute = muted
            openedTrack.play()
            return openedTrack
        } catch (error: Exception) {
            openedTrack.release()
            throw error
        }
    }

    fun feed(bytes: ByteBuffer, ptsUs: Long, muted: Boolean) {
        drain(muted)
        // This dedicated audio worker can wait briefly without holding up video or input.
        val index = codec.dequeueInputBuffer(5_000)
        if (index >= 0) {
            val size = bytes.remaining()
            codec.getInputBuffer(index)!!.apply { clear(); put(bytes) }
            codec.queueInputBuffer(index, 0, size, ptsUs, 0)
        } else {
            droppedOpusPackets++
            recordPressure("decoder-input-unavailable")
        }
        drain()
    }

    // A mute toggle can arrive after the last packet. Apply it before
    // draining either pending PCM or late decoder output on the audio worker.
    fun drain(muted: Boolean = this.muted) {
        this.muted = muted
        if (appliedMute != muted) {
            val result = track.setVolume(if (muted) 0f else 1f)
            if (result == AudioTrack.ERROR_DEAD_OBJECT) reopenTrack()
            else if (result == AudioTrack.SUCCESS) appliedMute = muted
        }
        if (pending.size != 0) pending.drain(pendingWriter)
        repeat(8) {
            val output = codec.dequeueOutputBuffer(info, 0)
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || output == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) return@repeat
            if (output < 0) return
            try {
                codec.getOutputBuffer(output)?.let { pcm ->
                    pcm.position(info.offset)
                    pcm.limit(info.offset + info.size)
                    if (pcm.hasRemaining()) {
                        // Borrowed until the callback returns. Only a live recorder duplicates it.
                        runCatching { recordingAudio(pcm) }
                    }
                    if (pending.size == 0 && pcm.hasRemaining()) writePcm(pcm)
                    if (pcm.hasRemaining()) {
                        val dropped = pending.dropped
                        pending.append(pcm)
                        if (pending.dropped != dropped) recordPressure("pcm-queue-overflow")
                    }
                }
            } finally { codec.releaseOutputBuffer(output, false) }
        }
    }

    val hasPendingPcm: Boolean get() = pending.size > 0

    private fun writePcm(pcm: ByteBuffer): Int {
        // Fail closed if a driver rejected mute. The recording tap remains independent.
        if (muted && appliedMute != true) {
            val count = pcm.remaining()
            pcm.position(pcm.limit())
            return count
        }
        var written = track.write(pcm, pcm.remaining(), AudioTrack.WRITE_NON_BLOCKING)
        if (written == AudioTrack.ERROR_DEAD_OBJECT) {
            // Android reports the dead object on a call that transferred zero bytes.
            reopenTrack()
            written = track.write(pcm, pcm.remaining(), AudioTrack.WRITE_NON_BLOCKING)
        }
        check(written >= 0) { "NVST audio output write failed: $written" }
        return written
    }

    private fun reopenTrack() {
        check(recovery.tryReopen(SystemClock.elapsedRealtime())) { "Repeated NVST audio route failure" }
        underrunsBeforeReopen += runCatching { track.underrunCount }.getOrDefault(0)
        track.release()
        track = openTrack()
        NativeInputDiagnostics.retain("nvst.audio-route", "NVST replaced dead AudioTrack count=${recovery.attempts}")
    }

    private fun recordPressure(event: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPressureLoggedAtMs < NVST_AUDIO_DIAGNOSTIC_INTERVAL_MS) return
        lastPressureLoggedAtMs = now
        NativeInputDiagnostics.retain("nvst.audio-pressure", diagnosticSummary(event))
    }

    private fun diagnosticSummary(event: String): String =
        "NVST audio event=$event droppedOpusPackets=$droppedOpusPackets " +
            "droppedPcmBytes=${pending.dropped} pendingPcmBytes=${pending.size} peakPendingPcmBytes=${pending.peak} " +
            "pendingMs=${pending.size / 192} routeReopens=${recovery.attempts}"

    fun close() {
        try {
            NativeInputDiagnostics.addRetained(
                "nvst.audio-summary",
                "${diagnosticSummary("close")} trackUnderruns=${underrunsBeforeReopen + track.underrunCount}",
            )
        } finally {
            try { codec.stop() } finally {
                try { codec.release() } finally { track.release() }
            }
        }
    }
}
