package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic observations at the app policy boundary. No provider media is generated. */
class StreamImpairmentReplayTest {
    @Test fun jitterAndBandwidthDipWithLiveDecodeDoesNotRestartOrRequestAKeyframe() {
        val disconnect = IceDisconnectRecovery(startedAtMs = 0)
        val postLoss = StreamPacketLossRecoveryGate()
        val samples = listOf(
            sample(ping = 280, jitter = 36.0, rate = 25_000, lost = 80, decoded = 85),
            sample(ping = 1456, jitter = 68.0, rate = 8_000, lost = 103, decoded = 28),
            sample(ping = 411, jitter = 22.0, rate = 16_000, lost = 20, decoded = 71),
            sample(ping = 47, jitter = 4.0, rate = 55_000, lost = 0, decoded = 119),
        )
        samples.forEachIndexed { index, stats ->
            disconnect.observe((index + 1) * 1000L, stats)
            assertFalse(postLoss.observe(stats, recoveryEligible = true))
            if (index == 2) assertTrue(disconnect.remainingMs(ICE_DISCONNECTED_GRACE_MS) > 0)
        }
        assertTrue(disconnect.remainingMs(4_050) > 0)
    }

    @Test fun noMediaKeepsTheOutageDeadlineAndTheStalledDecoderStillGetsAKeyframe() {
        val disconnect = IceDisconnectRecovery(startedAtMs = 0)
        val postLoss = StreamPacketLossRecoveryGate()
        val outage = sample(ping = 1456, jitter = 68.0, rate = 0, lost = 0, decoded = 0)
        repeat(3) { disconnect.observe((it + 1) * 1000L, outage) }
        assertEquals(0L, disconnect.remainingMs(ICE_DISCONNECTED_GRACE_MS))

        val congested = sample(ping = 411, jitter = 30.0, rate = 8_000, lost = 80, decoded = 0)
        repeat(2) { assertFalse(postLoss.observe(congested, recoveryEligible = true)) }
        val packetsBack = sample(ping = 47, jitter = 5.0, rate = 35_000, lost = 0, decoded = 0)
        assertTrue(postLoss.observe(packetsBack, recoveryEligible = true))
        assertFalse(postLoss.observe(packetsBack, recoveryEligible = true))
    }

    private fun sample(ping: Int, jitter: Double, rate: Int, lost: Long, decoded: Long) = StreamRuntimeStats(
        transport = PerformanceTransport.WebRTC,
        videoIntervalMs = 1_000.0,
        pingMs = ping,
        jitterMs = jitter,
        bitrateKbps = rate,
        receivedVideoBytesDelta = rate * 125L,
        packetsLostDelta = lost,
        packetsReceivedDelta = if (rate > 0) 1_000L - lost else 0,
        decodedFramesDelta = decoded,
    )
}
