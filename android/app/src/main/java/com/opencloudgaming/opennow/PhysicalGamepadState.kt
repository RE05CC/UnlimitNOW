package com.opencloudgaming.opennow

import kotlinx.coroutines.Job

/** Input from one Android controller. Host gamepad packets are full snapshots per slot. */
internal class PhysicalGamepadState {
    var buttons = 0
    var hatButtons = 0
    var leftTriggerButtonPressed = false
    var rightTriggerButtonPressed = false
    var leftTrigger = 0
    var rightTrigger = 0
    var leftStickX = 0
    var leftStickY = 0
    var rightStickX = 0
    var rightStickY = 0
    val steamOverlayChord = SteamOverlayChordState()
    var guideAutoReleaseJob: Job? = null
    var steamOverlayChordReleaseJob: Job? = null

    private data class PhysicalKey(val deviceId: Int, val keyCode: Int, val scanCode: Int)

    private val heldKeys = mutableMapOf<PhysicalKey, Int>()

    /** Return a host edge only for the first press / final release mapped to a given action. */
    fun buttonEdge(deviceId: Int, keyCode: Int, pressed: Boolean, mapping: Int?, scanCode: Int = 0): Int? {
        val key = PhysicalKey(deviceId, keyCode, scanCode)
        if (pressed) {
            if (mapping == null || key in heldKeys) return null
            val first = mapping !in heldKeys.values
            heldKeys[key] = mapping
            return mapping.takeIf { first }
        }
        val released = heldKeys.remove(key) ?: return null
        return released.takeUnless { it in heldKeys.values }
    }

    fun isActive(): Boolean =
        heldKeys.isNotEmpty() || buttons != 0 || hatButtons != 0 ||
            leftTriggerButtonPressed || rightTriggerButtonPressed || leftTrigger != 0 || rightTrigger != 0 ||
            leftStickX != 0 || leftStickY != 0 || rightStickX != 0 || rightStickY != 0

    fun releaseForUi(): Boolean {
        val active = isActive()
        if (active) reset()
        return active
    }

    fun reset() {
        heldKeys.clear()
        guideAutoReleaseJob?.cancel()
        guideAutoReleaseJob = null
        steamOverlayChordReleaseJob?.cancel()
        steamOverlayChordReleaseJob = null
        steamOverlayChord.reset()
        buttons = 0
        hatButtons = 0
        leftTriggerButtonPressed = false
        rightTriggerButtonPressed = false
        leftTrigger = 0
        rightTrigger = 0
        leftStickX = 0
        leftStickY = 0
        rightStickX = 0
        rightStickY = 0
    }
}
