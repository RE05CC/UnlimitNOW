package com.opencloudgaming.opennow

import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.opencloudgaming.opennow.ui.controls.ControlActionRow
import com.opencloudgaming.opennow.ui.controls.ControlNavigationRow

internal data class ExtraControllerKey(val descriptor: String, val name: String, val code: Int)

internal fun extraControllerKey(
    keyCode: Int,
    descriptor: String?,
    name: String,
    isController: Boolean,
): ExtraControllerKey? =
    if (isController && !descriptor.isNullOrBlank() && keyCode in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16) {
        ExtraControllerKey(descriptor, name, keyCode)
    } else null

@Composable
internal fun ExtraControllerButtonsSettings(settings: PhysicalInputSettings, onUpdate: (PhysicalInputSettings) -> Unit) {
    var captureOpen by rememberSaveable { mutableStateOf(false) }
    val names = remember(captureOpen, settings.extraGamepadButtons) {
        InputDevice.getDeviceIds().map(InputDevice::getDevice).filterNotNull()
            .filter(AndroidControllerInput::isControllerDevice)
            .associate { it.descriptor to it.name }
    }
    ControlNavigationRow(
        label = stringResource(R.string.extra_controller_buttons),
        onClick = { captureOpen = true },
    )
    for ((descriptor, bindings) in settings.extraGamepadButtons) {
        for ((keyCode, mask) in bindings.toSortedMap()) {
            val output = controllerActions.firstOrNull { it.first == mask } ?: continue
            ControlActionRow(
                label = stringResource(R.string.extra_controller_button, keyCode - KeyEvent.KEYCODE_BUTTON_1 + 1),
                value = stringResource(
                    R.string.extra_controller_binding,
                    names[descriptor] ?: stringResource(R.string.extra_controller_disconnected),
                    stringResource(output.second),
                ),
                actionLabel = stringResource(R.string.extra_controller_remove),
                onClick = {
                    val remaining = bindings - keyCode
                    val updated = settings.extraGamepadButtons - descriptor
                    onUpdate(settings.copy(
                        extraGamepadButtons = if (remaining.isEmpty()) updated else updated + (descriptor to remaining),
                    ))
                },
            )
        }
    }
    if (captureOpen) ExtraControllerBindingDialog(
        onDismiss = { captureOpen = false },
        onBind = { key, mask ->
            val bindings = settings.extraGamepadButtons[key.descriptor].orEmpty() + (key.code to mask)
            onUpdate(settings.copy(extraGamepadButtons = settings.extraGamepadButtons + (key.descriptor to bindings)))
            captureOpen = false
        },
    )
}

@Composable
private fun ExtraControllerBindingDialog(onDismiss: () -> Unit, onBind: (ExtraControllerKey, Int) -> Unit) {
    var held by remember { mutableStateOf<ExtraControllerKey?>(null) }
    var captured by remember { mutableStateOf<ExtraControllerKey?>(null) }
    var action by rememberSaveable { mutableIntStateOf(GamepadButtonMapping.A) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.extra_controller_buttons)) },
        text = {
            Column(
                Modifier.focusRequester(focus).onPreviewKeyEvent { event ->
                    if (captured != null) return@onPreviewKeyEvent false
                    val native = event.nativeKeyEvent
                    val key = extraControllerKey(
                        native.keyCode, native.device?.descriptor, native.device?.name.orEmpty(),
                        AndroidControllerInput.isControllerEvent(native.source, native.deviceId),
                    ) ?: return@onPreviewKeyEvent false
                    if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) held = key
                    if (native.action == KeyEvent.ACTION_UP && held == key) {
                        captured = key
                        held = null
                    }
                    true
                }.focusable().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LaunchedEffect(focus) {
                    withFrameNanos { }
                    focus.requestFocus()
                }
                val key = captured
                if (key == null) {
                    Text(stringResource(R.string.extra_controller_listen))
                } else {
                    Text(
                        stringResource(
                            R.string.extra_controller_capture_summary,
                            key.name,
                            key.code - KeyEvent.KEYCODE_BUTTON_1 + 1,
                        ),
                    )
                    ChoiceOptionRow(
                        label = stringResource(R.string.extra_controller_send_as),
                        options = controllerActions.map { (mask, label) -> SettingsChoiceOption(mask.toString(), stringResource(label)) },
                        selectedValue = action.toString(),
                        onSelect = { action = it.toInt() },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = captured != null,
                onClick = { captured?.let { onBind(it, action) } },
            ) { Text(stringResource(R.string.extra_controller_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private val controllerActions = listOf(
    GamepadButtonMapping.A to R.string.extra_controller_action_a,
    GamepadButtonMapping.B to R.string.extra_controller_action_b,
    GamepadButtonMapping.X to R.string.extra_controller_action_x,
    GamepadButtonMapping.Y to R.string.extra_controller_action_y,
    GamepadButtonMapping.START to R.string.extra_controller_action_start,
    GamepadButtonMapping.BACK to R.string.extra_controller_action_back,
    GamepadButtonMapping.GUIDE to R.string.extra_controller_action_guide,
    GamepadButtonMapping.LEFT_SHOULDER to R.string.extra_controller_action_left_shoulder,
    GamepadButtonMapping.RIGHT_SHOULDER to R.string.extra_controller_action_right_shoulder,
    GamepadButtonMapping.LEFT_THUMB to R.string.extra_controller_action_left_thumb,
    GamepadButtonMapping.RIGHT_THUMB to R.string.extra_controller_action_right_thumb,
    GamepadButtonMapping.DPAD_UP to R.string.extra_controller_action_dpad_up,
    GamepadButtonMapping.DPAD_DOWN to R.string.extra_controller_action_dpad_down,
    GamepadButtonMapping.DPAD_LEFT to R.string.extra_controller_action_dpad_left,
    GamepadButtonMapping.DPAD_RIGHT to R.string.extra_controller_action_dpad_right,
)
