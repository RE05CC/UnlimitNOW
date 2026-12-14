package com.opencloudgaming.opennow

import org.junit.Assert.*
import org.junit.Test

class OverlayValuesTest {
    private val empty = StreamOverlayValues(StreamRuntimeStats(), 120)

    @Test fun requestDoesNotInventMeasurementsOrTreatFramesSubmittedAsSurfaceFrames() {
        for (item in StreamStatusItem.entries) {
            if (item == StreamStatusItem.TargetFps || item == StreamStatusItem.Playtime) continue
            assertNull(item.name, empty.reading(item))
        }
        assertEquals("120", empty.reading(StreamStatusItem.TargetFps))
        val stats = StreamRuntimeStats(renderedFps = 119, gameFps = 105, fps = 97,
            nvstAttachmentRttMs = 13, availableIncomingBitrateKbps = 60000)
        val data = empty.copy(stats = stats)
        assertNull(data.reading(StreamStatusItem.SurfaceFps))
        assertNull(data.reading(StreamStatusItem.DecodedFps))
        assertNull(data.reading(StreamStatusItem.ReceivedFps))
        assertNull(data.reading(StreamStatusItem.Ping))
        assertNull(data.reading(StreamStatusItem.Bitrate))
    }

    @Test fun networkDecoderAndSurfaceMeasurementsStaySeparateAndPreserveZeroes() {
        val data = empty.copy(stats = StreamRuntimeStats(fps = 115, receivedFps = 119, decodedFps = 117,
            pingMs = 28, decodeMs = 3.7, jitterMs = 0.0, packetLossPct = .493, bitrateKbps = 37500,
            resolution = "1920x1080", codec = "HEVC", interFrameMs = 8.56,
            surfaceRender = SurfaceRenderSample(112, 147, 8.93, 14.58, 21.74, 27.0)))
        assertEquals("115", data.reading(StreamStatusItem.Fps))
        assertEquals("119", data.reading(StreamStatusItem.ReceivedFps))
        assertEquals("117", data.reading(StreamStatusItem.DecodedFps))
        assertEquals("112", data.reading(StreamStatusItem.SurfaceFps))
        assertEquals("8.6 ms", data.reading(StreamStatusItem.FrameInterval))
        assertEquals("14.6 ms", data.reading(StreamStatusItem.SurfaceP95))
        assertEquals("28 ms", data.reading(StreamStatusItem.Ping))
        assertEquals("3.7 ms", data.reading(StreamStatusItem.Latency))
        assertEquals("0.0 ms", data.reading(StreamStatusItem.Jitter))
        assertEquals("0.49%", data.reading(StreamStatusItem.PacketLoss))
        assertEquals("37.5 Mbps", data.reading(StreamStatusItem.Bitrate))
        assertEquals("1920×1080", data.reading(StreamStatusItem.Resolution))
        assertEquals("HEVC", data.reading(StreamStatusItem.Codec))
        assertEquals("0", empty.copy(stats = StreamRuntimeStats(decodedFps = 0)).reading(StreamStatusItem.DecodedFps))
    }

    @Test fun invalidValuesAndNvstLifetimeLossNeverProduceReadings() {
        val stats = StreamRuntimeStats(transport = PerformanceTransport.NVST, packetLossPct = 7.4,
            jitterMs = Double.NaN, pingMs = -1, resolution = "0x0", codec = "unknown")
        val data = empty.copy(stats = stats)
        assertNull(data.reading(StreamStatusItem.PacketLoss))
        assertNull(data.reading(StreamStatusItem.Jitter))
        assertNull(data.reading(StreamStatusItem.Ping))
        assertNull(data.reading(StreamStatusItem.Resolution))
        assertNull(data.reading(StreamStatusItem.Codec))
        assertNull(reportedGpuName("unknown"))
        assertNull(reportedGpuName("URL?sample=ignored"))
        assertEquals("RTX 4080", reportedGpuName("  RTX 4080 "))
    }

    @Test fun temperatureAndSessionChangesUseOnlyBatteryMeasurements() {
        val battery = CompactStreamDeviceStatus(batteryPercent = 75, batteryTemperatureC = 32.4f)
        val data = empty.copy(device = battery, startBattery = 78, remoteGpu = "L40S")
        assertEquals("75%", data.reading(StreamStatusItem.Battery))
        assertEquals("-3%", data.reading(StreamStatusItem.SessionBattery))
        assertEquals("32.4 °C", data.reading(StreamStatusItem.BatteryTemperature))
        assertEquals("L40S", data.reading(StreamStatusItem.RemoteGpu))
    }
}
