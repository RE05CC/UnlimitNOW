package com.opencloudgaming.opennow

import android.view.InputDevice
import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class PhysicalControllerOwnershipTest {
    @Test fun compositeControllerDoesNotSelectKeyboardMouseButSeparateReceiverStillDoes() {
        val composite = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_MOUSE or InputDevice.SOURCE_KEYBOARD
        assertFalse(keyboardMouseCapabilities(composite, InputDevice.KEYBOARD_TYPE_ALPHABETIC, "DualSense Wireless Controller").connected)
        val receiver = keyboardMouseCapabilities(composite, InputDevice.KEYBOARD_TYPE_ALPHABETIC, "USB Mouse")
        assertTrue(receiver.mouseConnected)
        assertTrue(receiver.keyboardConnected)
    }

    @Test fun releasesOriginalMappingAfterEditAndCoalescesTwoSources() {
        val pad = PhysicalGamepadState()
        val a = GamepadButtonMapping.A
        val b = GamepadButtonMapping.B
        assertEquals(a, pad.buttonEdge(4, 100, true, a))
        assertNull(pad.buttonEdge(4, 100, true, b))
        assertNull(pad.buttonEdge(4, 101, true, a))
        assertNull(pad.buttonEdge(4, 100, false, b))
        assertEquals(a, pad.buttonEdge(4, 101, false, null))
        assertEquals(b, pad.buttonEdge(4, 100, true, b))
        pad.leftStickX = 27
        pad.rightTrigger = 63
        assertTrue(pad.releaseForUi())
        assertEquals(0, pad.leftStickX)
        assertEquals(0, pad.rightTrigger)
        assertNull(pad.buttonEdge(4, 100, false, a))
        assertFalse(pad.releaseForUi())
    }

    @Test fun cloudKeepsControllerBackAliasesUntilLocalOverlayTakesOwnership() {
        for (key in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT)) {
            assertTrue(NativeStreamInputRouter.ownsGameplayControllerKey(key, 0, controller = true))
            assertFalse(NativeStreamInputRouter.ownsGameplayControllerKey(key, 0, controller = false))
            assertTrue(NativeStreamInputRouter.isStreamOverlayControllerBack(key, controller = true, overlayOpen = true))
            assertFalse(NativeStreamInputRouter.isStreamOverlayControllerBack(key, controller = true, overlayOpen = false))
        }
        assertFalse(NativeStreamInputRouter.isStreamOverlayControllerBack(KeyEvent.KEYCODE_BUTTON_A, true, true))
        assertTrue(NativeStreamInputRouter.ownsGameplayControllerKey(KeyEvent.KEYCODE_BUTTON_1, 0, controller = true))
    }

    @Test fun extraButtonBindingsAreDeviceSpecificAndCannotInjectUnknownMask() {
        val extra = KeyEvent.KEYCODE_BUTTON_1
        val config = PhysicalInputSettings(swapAB = true, extraGamepadButtons = mapOf(
            "pad" to mapOf(extra to GamepadButtonMapping.A, extra + 1 to 0xffff),
        ))
        assertEquals(GamepadButtonMapping.A, config.mappedGamepadButton("pad", extra))
        assertEquals(GamepadButtonMapping.B, config.mappedGamepadButton("pad", KeyEvent.KEYCODE_BUTTON_A))
        assertNull(config.mappedGamepadButton("pad", extra + 1))
        assertNull(config.mappedGamepadButton("other", extra))
        assertEquals(ExtraControllerKey("pad", "Controller", extra), extraControllerKey(extra, "pad", "Controller", true))
        assertNull(extraControllerKey(extra, null, "Controller", true))
        assertNull(extraControllerKey(extra, "mouse", "Mouse", false))
        assertNull(extraControllerKey(KeyEvent.KEYCODE_HOME, "pad", "Controller", true))
    }
}
