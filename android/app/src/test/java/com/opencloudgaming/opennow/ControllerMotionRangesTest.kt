package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerMotionRangesTest {
    @Test fun signedTriggersStayMonotonicThroughZero() {
        val signed = TriggerAxisRange(-1f, 1f)
        repeat(201) { step ->
            assertEquals(step / 200f, signed.position(step / 100f - 1f), 0.00001f)
        }
        assertEquals(0f, signed.position(-2f))
        assertEquals(1f, signed.position(1.1f))
        assertEquals(0f, signed.position(Float.NaN))
    }

    @Test fun rangeNormalizationPrecedesUserDeadZone() {
        val settings = PhysicalInputSettings(triggerDeadZone = 0.2f)
        val brake = TriggerAxes(alias = TriggerAxisRange(0f, 255f))
        assertTrue(brake.hasAnalog)
        assertEquals(0f, settings.triggerValue(brake.position(1f, 51f, true)))
        assertEquals(0.5f, settings.triggerValue(brake.position(0f, 153f, false)), 0.00001f)
    }

    @Test fun digitalAndCompositeControllersKeepNeutralRestState() {
        val digital = TriggerAxes()
        assertFalse(digital.hasAnalog)
        assertEquals(0f, digital.position(1f, 1f, false))
        assertEquals(1f, digital.position(0f, 0f, true))
        val axes = TriggerAxes(TriggerAxisRange(0f, 1f), TriggerAxisRange(-1f, 1f))
        assertEquals(0f, axes.position(0f, 0f, false))
        assertEquals(0.3f, axes.position(0.3f, 0f, true))
    }

    @Test fun duplicateUnsignedBrakeAndGasAxesRemainUsable() {
        val axes = TriggerAxes(TriggerAxisRange(0f, 1f), TriggerAxisRange(0f, 1f))
        assertEquals(0.7f, axes.position(0f, 0.7f, false))
        assertEquals(0.8f, axes.position(0.8f, 0.7f, true))
        assertEquals(0.5f, TriggerAxisRange(0f, 0f).position(0.5f))
    }

    @Test fun fifthPadCannotHijackAnOccupiedSlotButCanUseAReleasedOne() {
        val slots = mutableMapOf(1 to 0, 2 to 1, 3 to 2, 4 to 3)
        val rejected = AndroidControllerSlotRegistry.assign(slots, 5, setOf(1, 2, 3, 4, 5), 4)
        assertNull(rejected.slot)
        assertEquals(mapOf(1 to 0, 2 to 1, 3 to 2, 4 to 3), slots)
        val replacement = AndroidControllerSlotRegistry.assign(slots, 5, setOf(1, 3, 4, 5), 4)
        assertEquals(mapOf(2 to 1), replacement.removedDevices)
        assertEquals(1, replacement.slot)
        assertEquals(0, slots[1])
    }

    @Test fun slotResetDiscardsQueuedMovementAndAcceptsFirstNewSample() {
        val limiter = GamepadStateBurstLimiter(16)
        assertEquals(2, limiter.offer(2, 100, leftTrigger = 44))
        assertNull(limiter.offer(2, 102, leftTrigger = 44))
        limiter.reset()
        assertNull(limiter.flush(103))
        assertEquals(2, limiter.offer(2, 104))
    }

    @Test fun scanBackoffRequiresCallbacksAndNoHeldInputs() {
        assertEquals(5000L, controllerScanIntervalMs(true, false))
        assertEquals(1000L, controllerScanIntervalMs(true, true))
        assertEquals(1000L, controllerScanIntervalMs(false, false))
    }

    @Test fun multiplayerPresenceIncludesTouchWithoutChangingPlayStationIdentity() {
        val sony = mapOf(0 to AndroidControllerFamily.PlayStation)
        assertEquals(1, androidGamepadConnectionBitmapForSlots(listOf(0), sony, virtualConnected = true))
        assertEquals(0x303, androidGamepadConnectionBitmapForSlots(listOf(1), emptyMap(), virtualConnected = true))
        assertEquals(0x202, androidGamepadConnectionBitmapForSlots(listOf(1), emptyMap()))
    }

    @Test fun resetReleasesMappedKeysAndAxisStateForAnIndividualPlayer() {
        val pad = PhysicalGamepadState()
        pad.buttonEdge(3, 11, true, GamepadButtonMapping.A)
        pad.hatButtons = 1
        pad.rightTrigger = 255
        pad.leftStickY = -100
        assertTrue(pad.isActive())
        pad.reset()
        assertFalse(pad.isActive())
        assertNull(pad.buttonEdge(3, 11, false, GamepadButtonMapping.A))
        assertEquals(GamepadButtonMapping.A, pad.buttonEdge(7, 11, true, GamepadButtonMapping.A))
    }
}
