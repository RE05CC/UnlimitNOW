package com.opencloudgaming.opennow

import kotlinx.serialization.decodeFromString
import org.junit.Assert.*
import org.junit.Test

class HardwareRateTest {
    private val decoder = CodecCapability(
        codec = VideoCodec.H265, decoderAvailable = true, encoderAvailable = false,
        hardwareDecoder = true, hardwareEncoder = false, webRtcHardwareDecoderAvailable = true,
        probedHardwareDecoder = "c2.qti.hevc.decoder", hevcMain10Advertised = true,
        advertisedMaxFps = mapOf("1920x1080" to 240, "2560x1440" to 120, "3840x2160" to 0),
    )
    private val request = StreamSettings(codec = VideoCodec.H265, resolution = "2560x1440",
        aspectRatio = "16:9", fps = 240, colorQuality = ColorQuality.TenBit420)

    @Test fun sizeLimitsAreAdvisoryAndCannotImplySuccessfulHdrOrTenBitPlayback() {
        val report = RuntimeCodecReport(listOf(decoder), "{}", false, false)
        val effective = request.copy(hdrEnabled = true).adjustedForDevice(report)
        assertEquals(120, decoder.advertisedRateFor(request))
        assertEquals(240, effective.fps)
        assertFalse(effective.hdrEnabled)
        assertEquals(ColorQuality.EightBit420, effective.colorQuality)
        assertEquals(ColorQuality.TenBit420, request.colorQuality)
    }

    @Test fun unknownAndUnsupportedAreSeparateAndCannotLeakAcrossCodecs() {
        assertEquals(0, decoder.advertisedRateFor(request.copy(resolution = "3840x2160")))
        assertNull(decoder.advertisedRateFor(request.copy(resolution = "2000x1050")))
        assertNull(decoder.advertisedRateFor(request.copy(codec = VideoCodec.AV1)))
        assertNull(decoder.copy(probedHardwareDecoder = null).advertisedRateFor(request))
    }

    @Test fun previousReportsRemainReadableAndUnknown() {
        val old = OpenNowJson.decodeFromString<CodecCapability>(
            """{"codec":"H265","decoderAvailable":true,"encoderAvailable":false,"hardwareDecoder":true,"hardwareEncoder":false}"""
        )
        assertNull(old.advertisedRateFor(request))
        assertNull(old.hevcMain10Advertised)
    }
}
