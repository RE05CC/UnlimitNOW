package com.opencloudgaming.opennow

import org.junit.Assert.*
import org.junit.Test

class StreamMicrophoneSwitchTest {
    @Test fun staleTrackCannotUnmuteOrDisconnectTheCurrentPeer() {
        val muteCalls = mutableListOf<Boolean>()
        val mic = StreamMicrophoneSwitch { muteCalls += it }
        mic.setRequested(true)
        assertFalse(mic.peerActive)
        assertFalse(mic.setAttached(1, true))
        mic.resetPeer(1)
        assertTrue(mic.setAttached(1, true))
        assertTrue(mic.peerActive)
        mic.resetPeer(2)
        assertFalse(mic.peerActive)
        assertTrue(mic.requested)
        assertFalse(mic.setAttached(1, true))
        assertFalse(mic.peerActive)
        assertTrue(mic.setAttached(2, true))
        assertFalse(mic.setAttached(1, false))
        assertTrue(mic.peerActive)
        assertEquals(listOf(true, false, true, false), muteCalls)
    }

    @Test fun mutePersistsThroughRenegotiationAndReattach() {
        val mic = StreamMicrophoneSwitch {}
        mic.resetPeer(1)
        mic.setRequested(true)
        mic.setAttached(1, true)
        mic.setRequested(false)
        assertFalse(mic.peerActive)
        mic.setAttached(1, false)
        mic.setAttached(1, true)
        assertFalse(mic.peerActive)
        mic.resetPeer(2)
        mic.setAttached(2, true)
        assertFalse(mic.requested)
        assertFalse(mic.peerActive)
        mic.setRequested(true)
        assertTrue(mic.peerActive)
        mic.setAttached(2, false)
        assertFalse(mic.peerActive)
    }

    @Test fun nvstWithoutPeerNeverOpensWebRtcAudioEvenWhenUserEnablesMicrophone() {
        val mic = StreamMicrophoneSwitch { muted -> assertTrue(muted) }
        mic.resetPeer(1)
        mic.setRequested(true)
        mic.setRequested(false)
        mic.setRequested(true)
        assertTrue(mic.requested)
        assertFalse(mic.peerActive)
    }
}
