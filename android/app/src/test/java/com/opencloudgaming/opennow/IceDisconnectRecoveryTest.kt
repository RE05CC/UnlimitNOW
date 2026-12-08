package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Test

class IceDisconnectRecoveryTest {
    @Test
    fun retransmissionWithoutDecodesAndOldBufferedVideoDoNotDelayReconnect() {
        val recovery = IceDisconnectRecovery(2_000)
        recovery.observe(2_500, video(decoded = 75, receivedBytes = 500_000))
        recovery.observe(3_500, video(decoded = 25, receivedBytes = 0))
        recovery.observe(4_500, video(decoded = 0, receivedBytes = 800_000))
        recovery.observe(5_500, video(decoded = null, receivedBytes = 100_000))
        assertEquals(0L, recovery.remainingMs(5_500))
    }

    @Test
    fun continuingMediaSurvivesTheOldDeadlineAndAnActualOutageStillRestarts() {
        val recovery = IceDisconnectRecovery(2_000)
        recovery.observe(3_000, video(decoded = 65, receivedBytes = 500_000))
        recovery.observe(4_000, video(decoded = 95, receivedBytes = 900_000))
        recovery.observe(5_000, video(decoded = 32, receivedBytes = 250_000))
        assertEquals(3_000L, recovery.remainingMs(5_500))
        recovery.observe(6_000, video(decoded = 0, receivedBytes = 0))
        recovery.observe(7_000, video(decoded = 0, receivedBytes = 0))
        assertEquals(1L, recovery.remainingMs(8_499))
        assertEquals(0L, recovery.remainingMs(8_500))
    }

    private fun video(decoded: Long?, receivedBytes: Long?) = StreamRuntimeStats(
        videoIntervalMs = 1_000.0,
        decodedFramesDelta = decoded,
        receivedVideoBytesDelta = receivedBytes,
    )
}
