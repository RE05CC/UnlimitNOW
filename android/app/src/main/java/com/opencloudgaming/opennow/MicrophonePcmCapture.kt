package com.opencloudgaming.opennow

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import androidx.core.content.ContextCompat

/** Capture owns AudioRecord and effects on one worker. Never opens a recorder while muted. */
internal class MicrophonePcmCapture(
    private val context: Context,
    private val deviceId: String,
    private val gate: MicrophoneCaptureGate,
    private val send: (Long, ShortArray, Long, Boolean) -> Boolean,
    private val error: (String) -> Unit,
) {
    private val worker = Thread(::capture, "OpenNOW-microphone")

    fun start() = worker.start()
    fun isActive(generation: Long) = gate.isActive(generation)
    fun setEnabled(enabled: Boolean) = gate.setEnabled(enabled)
    fun setReady(ready: Boolean) = gate.setReady(ready)
    fun stop() = gate.close()
    fun awaitStopped() = worker.join()

    private fun capture() {
        fun permissionGranted() = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        while (true) {
            val captureGeneration = gate.awaitCapture() ?: return
            fun active() = gate.isActive(captureGeneration)
            var recorder: AudioRecord? = null
            var echo: AcousticEchoCanceler? = null
            var noise: NoiseSuppressor? = null
            try {
                check(permissionGranted()) {
                    "Microphone permission is unavailable"
                }
                if (!active()) continue
                val minimum = AudioRecord.getMinBufferSize(MICROPHONE_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                check(minimum > 0) { "48 kHz microphone capture is unavailable" }
                recorder = AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(MICROPHONE_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(maxOf(minimum, MICROPHONE_FRAME_SAMPLES * 2 * 8)).build()
                check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialization failed" }
                val selectedDeviceId = if (deviceId.isNotBlank()) {
                    val selected = context.getSystemService(AudioManager::class.java)
                        .getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.id.toString() == deviceId }
                    check(selected != null && recorder.setPreferredDevice(selected)) { "Selected microphone is unavailable" }
                    selected.id
                } else null
                if (AcousticEchoCanceler.isAvailable()) echo = AcousticEchoCanceler.create(recorder.audioSessionId)?.also { it.enabled = true }
                if (NoiseSuppressor.isAvailable()) noise = NoiseSuppressor.create(recorder.audioSessionId)?.also { it.enabled = true }
                if (!active()) continue
                recorder.startRecording()
                check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone did not start" }
                readMicrophoneFrames(
                    selectedDeviceId = selectedDeviceId,
                    active = { active() },
                    nowMs = { android.os.SystemClock.elapsedRealtime() },
                    permissionGranted = { permissionGranted() },
                    routedDeviceId = { recorder.routedDevice?.id },
                    read = { samples, offset, size ->
                        recorder.read(samples, offset, size, AudioRecord.READ_NON_BLOCKING)
                    },
                    awaitData = { gate.awaitData(captureGeneration, it) },
                    send = { samples, timestamp, restart -> send(captureGeneration, samples, timestamp, restart) },
                )
            } catch (failure: Exception) {
                if (gate.disableIfCurrent(captureGeneration)) {
                    error(failure.message ?: "Microphone capture failed")
                }
            } finally {
                runCatching { recorder?.stop() }
                runCatching { echo?.release() }
                runCatching { noise?.release() }
                runCatching { recorder?.release() }
            }
        }
    }
}
