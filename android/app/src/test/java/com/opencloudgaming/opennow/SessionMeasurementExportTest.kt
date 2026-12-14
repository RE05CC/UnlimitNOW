package com.opencloudgaming.opennow

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class SessionMeasurementExportTest {
    private fun session() = SessionPerformanceCollector(
        "Private title", StreamSettings(fps = 120, codec = VideoCodec.AV1),
        "PRIVATE-ZONE", "3.2.0-dev", 1_777_777_777_777L, 0, startupToVideoMs = 1500L,
    )

    private fun json(vararg sessions: SessionPerformance) = Json.parseToJsonElement(
        exportSessionMeasurements(sessions.map(::PerformanceHistorySummary)),
    ).jsonObject

    @Test fun syntheticExportMatchesTheOfflineComparisonFixture() {
        val collector = SessionPerformanceCollector(
            "synthetic", StreamSettings(resolution = "1920x1080", fps = 120, maxBitrateMbps = 45,
                codec = VideoCodec.H265), null, "3.2.0-dev", 0, 0, startupToVideoMs = 1500,
        )
        val window = SurfaceRenderWindow()
        var at = 0L
        window.rendered(at)
        repeat(60) { i ->
            repeat(120) {
                at += 8_333_333
                window.rendered(at)
            }
            collector.record(1000L * (i + 1), StreamRuntimeStats(
                transport = PerformanceTransport.WebRTC, codec = "HEVC", resolution = "1920x1080",
                receivedFps = 120, videoIntervalMs = 1000.0, decodedFramesDelta = 120L,
                receivedVideoBytesDelta = 4_000_000, pingMs = 10 + i % 5, jitterMs = 1.5,
                packetsReceivedDelta = 9_999, packetsLostDelta = 1, surfaceRender = window.drain(at),
                droppedFramesDelta = 0, freezeCountDelta = 0,
            ))
        }
        val exported = json(collector.snapshotIfDue(60_000, "stopped")!!)
        val reference = checkNotNull(javaClass.getResourceAsStream("/measurements/synthetic-v1.json"))
            .bufferedReader().use { it.readText() }
        assertEquals(Json.parseToJsonElement(reference), exported)
    }

    @Test fun exportedFieldsAreAllowlistedEvenForUnexpectedMetadata() {
        val data = session().snapshotIfDue(3000, "Unknown PRIVATE reason")!!.copy(
            appVersion = "3.2.0-private.42",
            id = "private-session",
            codecs = setOf("AVC", "av01", "h.265", "private-key"),
            configuredResolution = "100x100xPRIVATE",
            resolutions = setOf("1920x1080", "100x100xPRIVATE", "private.example", "3x4\nPRIVATE"),
        )
        val exported = json(data)
        val encoded = exported.toString()
        assertFalse(encoded.contains("private", ignoreCase = true))
        assertFalse(encoded.contains(data.startedAtEpochMs.toString()))
        assertEquals("unlimitnow.measurements/1", exported.getValue("schema").jsonPrimitive.content)
        with(exported.getValue("sessions").jsonArray.single().jsonObject) {
            assertEquals(JsonNull, get("version"))
            assertEquals("disconnected", getValue("outcome").jsonPrimitive.content)
            assertEquals(JsonNull, getValue("requested").jsonObject["size"])
            val observed = getValue("observed").jsonObject
            assertEquals("[\"1920x1080\"]", observed["sizes"].toString())
            assertEquals("[\"H264\",\"AV1\",\"H265\"]", observed["codecs"].toString())
            assertFalse(containsKey("buckets"))
        }
    }

    @Test fun exportsCoverageAndKnownZerosWithoutAssumingAnUnsupportedReading() {
        val collector = session()
        collector.record(1_000, StreamRuntimeStats(
            transport = PerformanceTransport.WebRTC, videoIntervalMs = 1000.0, pingMs = 13,
            decodedFramesDelta = 0, receivedVideoBytesDelta = 0, packetsLostDelta = 1, packetsReceivedDelta = 99,
            jitterMs = 0.0, droppedFramesDelta = 0L, processCpuPercent = 108.0,
        ))
        collector.device(1000, AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 90))
        collector.device(31_000, AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 89, batteryCharging = true))
        val result = json(collector.snapshotIfDue(32_000, "stopped")!!)["sessions"]!!.jsonArray.single().jsonObject
        assertEquals("3.2.0-dev", result.getValue("version").jsonPrimitive.content)
        assertEquals(JsonNull, result["battery_drop_points"])
        assertEquals(JsonNull, result["receiver_freezes"])
        assertEquals(0L, result.getValue("receiver_dropped_frames").jsonPrimitive.long)
        assertEquals(1.0, result.getValue("webrtc_packet_loss_pct").jsonPrimitive.double, 0.0)
        assertNull(result["media_codec_surface"])
        assertNull(result["nvst_probe_rtt"])
        val video = result.getValue("video").jsonObject
        assertEquals(0.0, video.getValue("active_decoded_fps").jsonPrimitive.double, 0.0)
        assertEquals(0.0, video.getValue("received_kbps").jsonPrimitive.double, 0.0)
        assertEquals(1000L, video.getValue("bitrate_coverage_ms").jsonPrimitive.long)
        assertEquals(JsonNull, video.getValue("observed_ice_outage_ms"))
        val samples = result.getValue("samples").jsonObject
        assertEquals(108.0, samples.getValue("process_cpu_percent").jsonObject.getValue("mean").jsonPrimitive.double, 0.0)
        assertEquals(0.0, samples.getValue("jitter_ms").jsonObject.getValue("mean").jsonPrimitive.double, 0.0)
        assertNull(samples["battery_c"])
    }

    @Test fun separatesProbeAndAttachmentAndCannotTurnOverflowIntoAnExactRank() {
        val collector = session()
        val surface = SurfaceRenderWindow()
        surface.rendered(0)
        surface.rendered(300_000_000L)
        collector.record(1000, StreamRuntimeStats(
            transport = PerformanceTransport.NVST,
            nvstAttachmentRttMs = 987, pingMs = 987, nvstReceiver = NvstReceiverSample(probeRttMs = 5500),
            surfaceRender = surface.drain(300_000_000L),
        ))
        val result = json(collector.snapshotIfDue(1000, "recovery failed")!!)["sessions"]!!.jsonArray.single().jsonObject
        assertEquals("recovery_failed", result.getValue("outcome").jsonPrimitive.content)
        assertFalse(result.toString().contains("987"))
        assertNull(result["webrtc_rtt"])
        val probe = result.getValue("nvst_probe_rtt").jsonObject
        assertEquals(JsonNull, probe["median_ms"])
        assertEquals(5500.0, probe.getValue("mean_ms").jsonPrimitive.double, 0.0)
        val timing = result.getValue("media_codec_surface").jsonObject
        assertEquals(JsonNull, timing["p95_upper_ms"])
        assertEquals(1L, timing.getValue("over_250_ms").jsonPrimitive.long)
        assertEquals(300_000_000L, timing.getValue("longest_ns").jsonPrimitive.long)
    }

    @Test fun onlyChosenSessionsAndTheirOrderSurviveAndPartialReportsStayLabeled() {
        val first = session().snapshotIfDue(1_000)!!
        val second = session().snapshotIfDue(2_000, "stopped")!!
        val rows = json(second, first)["sessions"]!!.jsonArray
        assertEquals(listOf(2000, 1000), rows.map { it.jsonObject.getValue("elapsed_ms").jsonPrimitive.int })
        assertEquals(listOf("stopped", "partial"), rows.map { it.jsonObject.getValue("outcome").jsonPrimitive.content })
        assertThrows(IllegalArgumentException::class.java) { json() }
        assertThrows(IllegalArgumentException::class.java) { json(first, second, first) }
    }
}
