package com.opencloudgaming.opennow

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.SystemClock
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.util.LongSparseArray
import org.webrtc.EncodedImage
import org.webrtc.VideoCodecStatus
import org.webrtc.VideoDecoder
import org.webrtc.VideoFrame
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * A receive-only opaque frame. WebRTC schedules its presentation and records decoder statistics;
 * pixels remain in the MediaCodec output buffer until the sink presents it. Dropped frames release
 * the buffer without displaying it. There is deliberately no lossy 8-bit I420 readback of HDR.
 */
internal class MediaCodecSurfaceBuffer(
    private val width: Int,
    private val height: Int,
    private val finish: (Boolean) -> Boolean,
) : VideoFrame.Buffer {
    private val references = AtomicInteger(1)
    private val finished = AtomicBoolean(false)
    override fun getWidth() = width
    override fun getHeight() = height
    override fun toI420(): VideoFrame.I420Buffer? = null
    override fun retain() { check(references.incrementAndGet() > 1) }
    override fun release() {
        if (references.decrementAndGet() == 0 && finished.compareAndSet(false, true)) finish(false)
    }
    fun present(): Boolean = finished.compareAndSet(false, true) && finish(true)
    override fun cropAndScale(cropX: Int, cropY: Int, cropWidth: Int, cropHeight: Int,
        scaleWidth: Int, scaleHeight: Int): VideoFrame.Buffer {
        // Receive sinks must render the complete decoded frame; view layout owns aspect fitting.
        require(cropX == 0 && cropY == 0 && cropWidth == width && cropHeight == height &&
            scaleWidth == width && scaleHeight == height)
        retain()
        return this
    }
}

internal class DecoderSurfaceTarget(val surface: Surface, @Volatile var measureRendering: Boolean = false) {
    val renderWindow = java.util.concurrent.atomic.AtomicReference<SurfaceRenderWindow?>()
}

internal data class SurfaceDecoderConfiguration(
    val name: String,
    val format: MediaFormat,
    val onStarted: (MediaCodec) -> Unit = {},
)

/** Shared opaque surface decoder for SDR and HDR. Input/output callbacks replace polling. */
internal class MediaCodecSurfaceVideoDecoder(
    private val fps: Int,
    private val surface: () -> DecoderSurfaceTarget?,
    private val hdr: Boolean,
    private val presentationMode: SurfacePresentationMode = SurfacePresentationMode.MediaCadence,
    private val configuration: (Int, Int, Int) -> SurfaceDecoderConfiguration?,
) : VideoDecoder {
    private data class FrameInfo(val timestampNs: Long, val rotation: Int, val queuedAtMs: Long, val size: Int)
    private data class PendingFrame(val buffer: ByteBuffer, val info: FrameInfo)
    private val encodedBuffers = SurfaceEncodedBufferPool()
    private val pendingFrames = java.util.ArrayDeque<PendingFrame>()
    private val inputSlots = java.util.ArrayDeque<Int>()
    private val lock = Any()
    private val queuePolicy = SurfaceDecoderQueuePolicy(fps)
    private val presentationClock = SurfacePresentationClock(fps, presentationMode)
    private var queuedBytes = 0L
    private var inputCount = 0
    private var outputCount = 0
    private var outputCallbackCount = 0
    private var submittedCount = 0
    private var peakQueueDepth = 0
    private var peakDecodeMs = 0
    private var peakSubmitGapNs = 0L
    private var previousSubmissionNs: Long = 0
    private var codec: MediaCodec? = null
    private var outputSurface: DecoderSurfaceTarget? = null
    private var renderWindow: SurfaceRenderWindow? = null
    private var renderSamplingRequested = false
    private var callback: VideoDecoder.Callback? = null
    private var width = 0
    private var height = 0
    private var outputWidth = 0
    private var outputHeight = 0
    private var rotation = 0
    private var generation = 0
    private var nextPtsUs = 0L
    // MediaCodec timestamps are primitive longs; avoid a boxed key and map
    // entry per frame. nextPtsUs increases, so the first key is the oldest input.
    private val frames = LongSparseArray<FrameInfo>()
    private var needsKeyFrame = true
    private var running = false
    private var callbackThread: HandlerThread? = null
    @Volatile var failureReason: String? = null
        private set

    override fun initDecode(settings: VideoDecoder.Settings?, decodeCallback: VideoDecoder.Callback?): VideoCodecStatus {
        if (settings == null || decodeCallback == null) return VideoCodecStatus.ERR_PARAMETER
        synchronized(lock) {
            if (running) return VideoCodecStatus.ERROR
            width = settings.width
            height = settings.height
            callback = decodeCallback
            failureReason = null
            needsKeyFrame = true
            callbackThread = HandlerThread("OpenNOW-surface-codec").also { it.start() }
            running = true
        }
        return VideoCodecStatus.OK
    }

    override fun decode(frame: EncodedImage?, info: VideoDecoder.DecodeInfo?): VideoCodecStatus = synchronized(lock) {
        if (!running || frame == null) return@synchronized VideoCodecStatus.UNINITIALIZED
        val target = surface()?.takeIf { it.surface.isValid }
        if (target == null) {
            stopCodecLocked()
            return@synchronized VideoCodecStatus.NO_OUTPUT
        }
        val nextWidth = frame.encodedWidth.takeIf { it > 0 } ?: width
        val nextHeight = frame.encodedHeight.takeIf { it > 0 } ?: height
        if (failureReason != null || target !== outputSurface || nextWidth != width || nextHeight != height || frame.rotation != rotation) {
            stopCodecLocked()
        }
        if (needsKeyFrame && frame.frameType != EncodedImage.FrameType.VideoFrameKey) return@synchronized VideoCodecStatus.ERROR
        try {
            if (codec == null) {
                val selected = configuration(nextWidth, nextHeight, fps)
                    ?: return@synchronized failLocked("unsupported size/rate/profile")
                width = nextWidth
                height = nextHeight
                rotation = frame.rotation
                outputWidth = width
                outputHeight = height
                val decoder = MediaCodec.createByCodecName(selected.name)
                // Publish before configuring so failures and late callbacks can be released safely.
                codec = decoder
                val codecGeneration = generation
                val handler = Handler(callbackThread!!.looper)
                decoder.setCallback(codecCallbacks(codecGeneration), handler)
                selected.format.setInteger(MediaFormat.KEY_ROTATION, rotation)
                decoder.configure(selected.format, target.surface, null, 0)
                decoder.setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                outputSurface = target
                decoder.start()
                selected.onStarted(decoder)
                failureReason = null
                NativeInputDiagnostics.addRetained("surface-decoder",
                    "MediaCodec direct surface decoder=${selected.name} size=${width}x$height fps=$fps hdr=$hdr async=true presentation=$presentationMode")
            }
            val sample = target.measureRendering
            if (sample != renderSamplingRequested) updateRenderSamplingLocked(target, sample)
            val nowMs = SystemClock.elapsedRealtime()
            val oldestMs = minOf((if (frames.size() > 0) frames.valueAt(0).queuedAtMs else nowMs),
                pendingFrames.peekFirst()?.info?.queuedAtMs ?: nowMs)
            val inFlight = frames.size() + pendingFrames.size
            queuePolicy.failure(inFlight, queuedBytes + frame.buffer.remaining(),
                nowMs - oldestMs, nowMs)?.let { return@synchronized failLocked(it) }
            val frameInfo = FrameInfo(frame.captureTimeNs, frame.rotation, nowMs, frame.buffer.remaining())
            peakQueueDepth = maxOf(peakQueueDepth, inFlight + 1)
            queuedBytes += frameInfo.size
            needsKeyFrame = false
            if (pendingFrames.isEmpty() && inputSlots.isNotEmpty()) {
                // Borrowed native data is safe only while this decode call is still executing.
                queueInputLocked(codec!!, inputSlots.removeFirst(), frame.buffer, frameInfo)
            } else {
                pendingFrames.addLast(PendingFrame(encodedBuffers.copy(frame.buffer), frameInfo))
                feedInputLocked(codec!!)
            }
            VideoCodecStatus.OK
        } catch (error: Exception) {
            failLocked("input/configure", error)
        }
    }

    private fun codecCallbacks(codecGeneration: Int) = object : MediaCodec.Callback() {
        override fun onInputBufferAvailable(decoder: MediaCodec, index: Int) {
            synchronized(lock) {
                if (!isCurrentCodec(decoder, codecGeneration) || failureReason != null) return
                inputSlots.addLast(index)
                try { feedInputLocked(decoder) }
                catch (error: Exception) { failLocked("input callback", error) }
            }
        }

        override fun onOutputBufferAvailable(decoder: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            val deliveredFrame: VideoFrame
            val decodeMs: Int
            val recipient: VideoDecoder.Callback?
            synchronized(lock) {
                if (!isCurrentCodec(decoder, codecGeneration)) return
                try {
                    outputCallbackCount++
                    // Codec configuration is not a video frame. Some codecs reuse its
                    // timestamp for the first picture, which still needs its input metadata.
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        decoder.releaseOutputBuffer(index, false)
                        return
                    }
                    val frame = frames[info.presentationTimeUs]
                    frames.remove(info.presentationTimeUs)
                    if (frame != null) queuedBytes -= frame.size
                    if (frame == null || failureReason != null) {
                        if (frame == null) NativeInputDiagnostics.addRetained("surface-unmatched-output",
                            "surface output unmatched ptsUs=${info.presentationTimeUs} flags=${info.flags} " +
                                "oldestPtsUs=${(if (frames.size() > 0) frames.keyAt(0) else null)} newestPtsUs=$nextPtsUs callbacks=$outputCallbackCount")
                        decoder.releaseOutputBuffer(index, false)
                        return
                    }
                    val outputAtMs = SystemClock.elapsedRealtime()
                    decodeMs = (outputAtMs - frame.queuedAtMs).toInt()
                    peakDecodeMs = maxOf(peakDecodeMs, decodeMs)
                    queuePolicy.outputProduced(outputAtMs)
                    outputCount++
                    val buffer = MediaCodecSurfaceBuffer(outputWidth, outputHeight) { render ->
                        synchronized(lock) {
                            if (!isCurrentCodec(decoder, codecGeneration)) false
                            else try {
                                val present = render && failureReason == null && surface() === outputSurface && outputSurface?.surface?.isValid == true
                                // WebRTC has already paced sink delivery. Only direct NVST
                                // callbacks need an additional media clock for SurfaceView.
                                if (present) {
                                    val nowNs = System.nanoTime()
                                    decoder.releaseOutputBuffer(index, presentationClock.next(frame.timestampNs, nowNs))
                                    if (submittedCount > 0) {
                                        peakSubmitGapNs = maxOf(peakSubmitGapNs, nowNs - previousSubmissionNs)
                                    }
                                    previousSubmissionNs = nowNs
                                    submittedCount++
                                    retainProgressLocked()
                                } else decoder.releaseOutputBuffer(index, false)
                                present
                            } catch (error: Exception) {
                                failLocked("output release", error)
                                false
                            }
                        }
                    }
                    deliveredFrame = VideoFrame(buffer, frame.rotation, frame.timestampNs)
                    recipient = callback
                } catch (error: Exception) {
                    failLocked("output callback", error)
                    return
                }
            }
            // Do not call WebRTC under the codec lock: rendering/dropped-frame release returns slots.
            try { recipient?.onDecodedFrame(deliveredFrame, decodeMs, null) }
            catch (error: Exception) {
                synchronized(lock) {
                    if (isCurrentCodec(decoder, codecGeneration)) failLocked("frame delivery", error)
                }
            }
            finally { deliveredFrame.release() }
        }

        override fun onOutputFormatChanged(decoder: MediaCodec, format: MediaFormat) {
            synchronized(lock) {
                if (!isCurrentCodec(decoder, codecGeneration)) return
                try {
                    outputWidth = croppedDimension(format, "crop-left", "crop-right", MediaFormat.KEY_WIDTH, width)
                    outputHeight = croppedDimension(format, "crop-top", "crop-bottom", MediaFormat.KEY_HEIGHT, height)
                    require(outputWidth > 0 && outputHeight > 0)
                    NativeInputDiagnostics.addRetained("codec-output-format",
                        "MediaCodec direct output hdrRequested=$hdr format=$format")
                    if (hdr && !hdrOutputColorSupported(format.integerOrNull(MediaFormat.KEY_COLOR_STANDARD),
                            format.integerOrNull(MediaFormat.KEY_COLOR_TRANSFER))) {
                        failLocked("HDR output color conversion")
                        return
                    }
                    // Format changes can reset scaling mode. Surface layout owns aspect fitting.
                    decoder.setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                } catch (error: Exception) { failLocked("format callback", error) }
            }
        }

        override fun onError(decoder: MediaCodec, error: MediaCodec.CodecException) {
            synchronized(lock) {
                if (isCurrentCodec(decoder, codecGeneration)) failLocked("codec callback", error)
            }
        }
    }

    private fun isCurrentCodec(decoder: MediaCodec, codecGeneration: Int): Boolean =
        running && codec === decoder && generation == codecGeneration

    private fun failLocked(operation: String, error: Exception): VideoCodecStatus {
        if (failureReason == null) NativeInputDiagnostics.addRetained("surface-decoder-exception",
            "MediaCodec direct surface $operation ${mediaCodecFailureDetail(error)}")
        return failLocked("$operation ${error.javaClass.simpleName}: ${error.message.orEmpty().take(512)}")
    }

    private fun failLocked(reason: String): VideoCodecStatus {
        if (failureReason != null) return VideoCodecStatus.ERROR
        failureReason = reason
        NativeInputDiagnostics.addRetained("surface-decoder-error",
            "MediaCodec direct surface failure=$reason hdr=$hdr input=$inputCount output=$outputCount " +
                "submitted=$submittedCount callbacks=$outputCallbackCount pending=${pendingFrames.size} inCodec=${frames.size()}")
        return VideoCodecStatus.ERROR
    }

    private fun feedInputLocked(decoder: MediaCodec) {
        while (pendingFrames.isNotEmpty() && inputSlots.isNotEmpty()) {
            val index = inputSlots.removeFirst()
            val pending = pendingFrames.removeFirst()
            try {
                queueInputLocked(decoder, index, pending.buffer, pending.info)
            } finally { encodedBuffers.recycle(pending.buffer) }
        }
    }

    private fun queueInputLocked(decoder: MediaCodec, index: Int, source: ByteBuffer, info: FrameInfo) {
        val input = decoder.getInputBuffer(index) ?: error("Missing surface codec input buffer")
        input.clear()
        require(info.size <= input.remaining()) { "Encoded frame exceeds codec buffer bytes=${info.size} capacity=${input.remaining()}" }
        input.put(source.duplicate())
        nextPtsUs = maxOf(nextPtsUs + 1, info.timestampNs / 1000)
        frames.append(nextPtsUs, info)
        decoder.queueInputBuffer(index, 0, info.size, nextPtsUs, 0)
        inputCount++
    }

    private fun MediaFormat.integerOrNull(key: String): Int? = if (containsKey(key)) getInteger(key) else null
    private fun croppedDimension(format: MediaFormat, start: String, end: String, size: String, fallback: Int): Int =
        if (format.containsKey(start) && format.containsKey(end)) format.getInteger(end) - format.getInteger(start) + 1
        else if (format.containsKey(size)) format.getInteger(size) else fallback

    // Keep MediaCodec calls on the decoder path under the same lifetime lock.
    // A mid-session metric toggle never replaces the decoder or its surface.
    private fun updateRenderSamplingLocked(target: DecoderSurfaceTarget, enabled: Boolean) {
        renderSamplingRequested = enabled
        if (android.os.Build.VERSION.SDK_INT < 34) return
        val decoder = codec ?: return
        renderWindow?.let { target.renderWindow.compareAndSet(it, null) }
        renderWindow = null
        runCatching {
            if (enabled) {
                val window = SurfaceRenderWindow()
                val handler = Handler(checkNotNull(callbackThread).looper)
                decoder.setOnFrameRenderedListener({ _, _, atNs -> window.rendered(atNs) }, handler)
                renderWindow = window
                target.renderWindow.set(window)
            } else {
                decoder.setOnFrameRenderedListener(null, null)
            }
        }.onFailure {
            // Do not retry a failed optional listener on every frame.
            NativeInputDiagnostics.add("MediaCodec surface timing unavailable: ${it.javaClass.simpleName}")
        }
    }

    private fun stopCodecLocked() {
        generation++
        val previous = codec
        codec = null
        renderWindow?.let { outputSurface?.renderWindow?.compareAndSet(it, null) }
        renderWindow = null
        renderSamplingRequested = false
        outputSurface = null
        frames.clear()
        inputSlots.clear()
        pendingFrames.clear()
        encodedBuffers.clear()
        queuedBytes = 0
        queuePolicy.reset()
        presentationClock.reset()
        inputCount = 0
        outputCount = 0
        outputCallbackCount = 0
        submittedCount = 0
        peakQueueDepth = 0
        peakDecodeMs = 0
        peakSubmitGapNs = 0
        previousSubmissionNs = 0
        needsKeyFrame = true
        if (previous != null) {
            runCatching { previous.stop() }
            runCatching { previous.release() }
        }
    }

    override fun release(): VideoCodecStatus {
        val worker = synchronized(lock) {
            running = false
            stopCodecLocked()
            callback = null
            callbackThread.also { callbackThread = null }
        }
        worker?.quitSafely()
        if (worker != null && Thread.currentThread() !== worker) worker.join(1000)
        return if (worker?.isAlive == true && Thread.currentThread() !== worker) VideoCodecStatus.TIMEOUT else VideoCodecStatus.OK
    }

    override fun getImplementationName() = "OpenNOW-MediaCodec-${if (hdr) "HDR10" else "SDR"}-Surface"

    private fun retainProgressLocked() {
        if (submittedCount == 1 || submittedCount % fps.coerceAtLeast(1) == 0) {
            NativeInputDiagnostics.addRetained("surface-decoder-progress",
                "MediaCodec direct surface progress input=$inputCount output=$outputCount submitted=$submittedCount " +
                    "pending=${pendingFrames.size} inCodec=${frames.size()} queuedBytes=$queuedBytes hdr=$hdr " +
                    "peakQueueDepth=$peakQueueDepth peakDecodeMs=$peakDecodeMs peakSubmitGapUs=${peakSubmitGapNs / 1000}")
            peakQueueDepth = frames.size() + pendingFrames.size
            peakDecodeMs = 0
            peakSubmitGapNs = 0
        }
    }
}
