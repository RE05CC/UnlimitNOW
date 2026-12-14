package com.opencloudgaming.opennow

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicrophoneSupportTest {
    @Test
    fun microphoneCaptureRequiresEnabledModeAndRuntimePermission() {
        assertTrue(
            shouldCaptureMicrophone(
                mode = MicrophoneMode.VoiceActivity,
                permissionGranted = true,
            ),
        )
        assertTrue(
            shouldCaptureMicrophone(
                mode = MicrophoneMode.PushToTalk,
                permissionGranted = true,
            ),
        )
        assertFalse(
            shouldCaptureMicrophone(
                mode = MicrophoneMode.Disabled,
                permissionGranted = true,
            ),
        )
        assertFalse(
            shouldCaptureMicrophone(
                mode = MicrophoneMode.VoiceActivity,
                permissionGranted = false,
            ),
        )
    }

    @Test fun userMuteSurvivesTransportReplacementEvenWhenPermissionRemainsGranted() {
        for (mode in MicrophoneMode.entries) {
            assertFalse(shouldCaptureMicrophone(mode, permissionGranted = true, muted = true))
            assertFalse(shouldCaptureMicrophone(mode, permissionGranted = false, muted = false))
            assertTrue(shouldCaptureMicrophone(mode, true, false) == (mode != MicrophoneMode.Disabled))
        }
    }

    @Test
    fun videoPresetChangesPreserveMicrophonePreferences() {
        val source = StreamSettings(
            microphoneMode = MicrophoneMode.VoiceActivity,
            microphoneDeviceId = "preferred-device",
        )

        val updated = StreamSettings(resolution = "1280x720")
            .withUserStreamOptionsFrom(source)

        assertTrue(updated.microphoneMode == MicrophoneMode.VoiceActivity)
        assertTrue(updated.microphoneDeviceId == "preferred-device")
    }

    @Test
    fun microphoneCleanupOnlyIgnoresTheWebRtcDisposedSenderFailure() {
        assertTrue(
            isDisposedRtpSenderFailure(
                IllegalStateException("RtpSender has been disposed."),
            ),
        )
        assertFalse(
            isDisposedRtpSenderFailure(
                IllegalStateException("RtpSender track update failed."),
            ),
        )
    }
}
