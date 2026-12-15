package com.opencloudgaming.opennow

import org.webrtc.EncodedImage
import org.webrtc.OpenNowMediaCodecTuning
import org.webrtc.VideoDecoder
import java.nio.ByteBuffer

/** Unknown decoders retain the existing owned-copy contract. Never infer borrowing from a codec name. */
internal fun VideoDecoder.supportsBorrowedNvstInput(): Boolean = when (this) {
    is MediaCodecSurfaceVideoDecoder -> true // Copies any asynchronously queued input itself.
    is LowLatencyVideoDecoder -> this.canBorrowEncodedInput
    is DecoderInitializationFallback -> this.canBorrowEncodedInput
    is SurfaceOrTextureVideoDecoder -> this.canBorrowEncodedInput
    else -> OpenNowMediaCodecTuning.consumesEncodedInputSynchronously(this)
}

/** Rust keeps the frame alive until onNativeMedia returns. Only audited decoders can borrow it. */
internal class NvstDecoderInput(borrowInput: Boolean) {
    private val copiedBuffers = if (borrowInput) null else EncodedFrameBufferPool(direct = true)

    fun frame(source: ByteBuffer, timestampNs: Long, keyframe: Boolean): EncodedImage {
        val pool = copiedBuffers
        if (pool == null) {
            // A slice prevents decoder reads from mutating the caller's position/limit.
            return nvstEncodedImage(source.slice(), timestampNs, keyframe) {}
        }
        val buffer = pool.copy(source)
        return nvstEncodedImage(buffer, timestampNs, keyframe) { pool.recycle(buffer) }
    }
}
