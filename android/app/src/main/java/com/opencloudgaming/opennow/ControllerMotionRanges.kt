package com.opencloudgaming.opennow

import android.view.InputDevice
import android.view.MotionEvent

/** The neutral end of a signed trigger is -1. Never select a scale by the sign of a sample. */
internal data class TriggerAxisRange(val minimum: Float, val maximum: Float) {
    fun position(value: Float): Float {
        if (!value.isFinite()) return 0f
        val span = maximum - minimum
        if (!span.isFinite() || span <= 0f) return value.coerceIn(0f, 1f)
        return ((value - minimum) / span).coerceIn(0f, 1f)
    }
}

internal data class TriggerAxes(
    val canonical: TriggerAxisRange? = null,
    val alias: TriggerAxisRange? = null,
) {
    val hasAnalog get() = canonical != null || alias != null

    fun position(value: Float, aliasValue: Float, pressed: Boolean): Float {
        if (!hasAnalog) return if (pressed) 1f else 0f
        // Composite HID devices sometimes also expose a centred, signed
        // brake/gas axis. Do not let that idle zero hold a 0..1 trigger halfway.
        if (canonical != null && alias != null && canonical.minimum >= 0f && alias.minimum < 0f) {
            return canonical.position(value)
        }
        return maxOf(canonical?.position(value) ?: 0f, alias?.position(aliasValue) ?: 0f)
    }
}

internal data class ControllerMotionRanges(
    val sticks: AndroidGamepadAxisAvailability,
    val left: TriggerAxes,
    val right: TriggerAxes,
) {
    companion object {
        fun read(device: InputDevice?, source: Int): ControllerMotionRanges {
            fun range(axis: Int) = device?.getMotionRange(axis, source)
                ?: device?.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK)
                ?: device?.getMotionRange(axis)
            fun trigger(axis: Int) = range(axis)?.let { TriggerAxisRange(it.min, it.max) }
            return ControllerMotionRanges(
                sticks = AndroidGamepadAxisAvailability(
                    x = range(MotionEvent.AXIS_X) != null,
                    y = range(MotionEvent.AXIS_Y) != null,
                    z = range(MotionEvent.AXIS_Z) != null,
                    rz = range(MotionEvent.AXIS_RZ) != null,
                    rx = range(MotionEvent.AXIS_RX) != null,
                    ry = range(MotionEvent.AXIS_RY) != null,
                    hatX = range(MotionEvent.AXIS_HAT_X) != null,
                    hatY = range(MotionEvent.AXIS_HAT_Y) != null,
                ),
                left = TriggerAxes(trigger(MotionEvent.AXIS_LTRIGGER), trigger(MotionEvent.AXIS_BRAKE)),
                right = TriggerAxes(trigger(MotionEvent.AXIS_RTRIGGER), trigger(MotionEvent.AXIS_GAS)),
            )
        }
    }
}
