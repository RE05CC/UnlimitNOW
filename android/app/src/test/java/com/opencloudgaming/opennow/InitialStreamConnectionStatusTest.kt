package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Test

class InitialStreamConnectionStatusTest {
    @Test
    fun failedOrUnknownStatesNeverSuggestVideoHasStarted() {
        assertEquals(InitialStreamConnectionStatus.Disconnected, initialStreamConnectionStatus("ice_failed"))
        assertEquals(InitialStreamConnectionStatus.RecoverFrame, initialStreamConnectionStatus("Recovering video"))
        assertEquals(InitialStreamConnectionStatus.Restore, initialStreamConnectionStatus("Recovering cloud session"))
        assertEquals(InitialStreamConnectionStatus.Starting, initialStreamConnectionStatus("ICE COMPLETED"))
        assertEquals(InitialStreamConnectionStatus.Starting, initialStreamConnectionStatus("unknown"))
    }

    @Test
    fun translatesInitialNativeStatesIntoUserFacingCopy() {
        assertEquals(R.string.stream_connection_preparing_title, initialStreamConnectionStatus("Preparing").title)
        assertEquals(R.string.stream_connection_signaling_title, initialStreamConnectionStatus("Connecting signaling").title)
        assertEquals(R.string.stream_connection_offer_title, initialStreamConnectionStatus("Waiting for offer").title)
        assertEquals(R.string.stream_connection_route_title, initialStreamConnectionStatus("ICE_CHECKING").title)
        assertEquals(R.string.stream_connection_first_frame_title, initialStreamConnectionStatus("Streaming").title)
    }

    @Test
    fun explainsAnInitialRetryWithoutTechnicalErrorText() {
        val retry = initialStreamConnectionStatus("Reconnecting stream (1/3)")

        assertEquals(R.string.stream_connection_reconnect_phase, retry.phase)
        assertEquals(R.string.stream_connection_reconnect_title, retry.title)
        assertEquals(
            R.string.stream_connection_reconnect_detail,
            retry.detail,
        )
    }

    @Test
    fun explainsSafeVideoFallback() {
        val fallback = initialStreamConnectionStatus(
            "Video packets arrived but no frame rendered. Restarting with safe H264 profile.",
        )

        assertEquals(R.string.stream_connection_safe_video_phase, fallback.phase)
        assertEquals(R.string.stream_connection_safe_video_title, fallback.title)
    }
}
