package com.opencloudgaming.opennow

/**
 * Keep the user's choice across transport retries, but only unmute the
 * WebRTC audio module after this generation has attached a live sender.
 * NVST uses [requested] with its own capture gate. This switch only updates
 * JavaAudioDeviceModule's mute flag, never a track or a native sender.
 */
internal class StreamMicrophoneSwitch(private val setPeerMuted: (Boolean) -> Unit) {
    @Volatile var requested = false
        private set
    @Volatile var peerActive = false
        private set
    private var generation: Int? = null
    private var attached = false

    @Synchronized
    fun resetPeer(generation: Int) {
        this.generation = generation
        attached = false
        peerActive = false
        setPeerMuted(true)
    }

    @Synchronized
    fun setRequested(enabled: Boolean) {
        requested = enabled
        applyState()
    }

    @Synchronized
    fun setAttached(generation: Int, attached: Boolean): Boolean {
        if (this.generation != generation) return false
        this.attached = attached
        applyState()
        return true
    }

    private fun applyState() {
        val enabled = requested && attached
        if (enabled == peerActive) return
        peerActive = enabled
        setPeerMuted(!enabled)
    }
}
