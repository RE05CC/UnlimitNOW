package com.opencloudgaming.opennow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun SelectionEffectColorSetting(settings: AppSettings, enabled: Boolean = true, onSave: (SelectionEffectColors?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
        Text(stringResource(if (settings.selectionEffectColors == null) R.string.effect_theme else R.string.effect_custom))
    }
    if (enabled && open) {
        val style = settings.activeSelectionEffectStyle()
        val colors = controllerFocusEnergyColors(settings.uiAccent == UiAccent.AbsoluteCinema,
            style.color, style.secondaryColor, settings.selectionEffectColors)
        EffectColorDialog(
            initial = SelectionEffectColors(colors.first.toArgb(), colors.second.toArgb()).normalized(),
            onDismiss = { open = false },
            onSave = { onSave(it); open = false },
        )
    }
}

@Composable
private fun EffectColorDialog(initial: SelectionEffectColors, onDismiss: () -> Unit, onSave: (SelectionEffectColors?) -> Unit) {
    var first by rememberSaveable { mutableStateOf(effectColorHex(initial.firstRgb)) }
    var second by rememberSaveable { mutableStateOf(effectColorHex(initial.secondRgb)) }
    var editingSecond by rememberSaveable { mutableStateOf(false) }
    val firstRgb = parseEffectColor(first)
    val secondRgb = parseEffectColor(second)
    val draft = SelectionEffectColors(firstRgb ?: initial.firstRgb, secondRgb ?: initial.secondRgb)
    val current = if (editingSecond) draft.secondRgb else draft.firstRgb
    fun update(rgb: Int) {
        if (editingSecond) second = effectColorHex(rgb) else first = effectColorHex(rgb)
    }
    val firstLabel = stringResource(R.string.effect_first)
    val secondLabel = stringResource(R.string.effect_second)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.effect_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.effect_help), style = MaterialTheme.typography.bodySmall)
                CompositionLocalProvider(LocalSelectionEffectColors provides draft,
                    LocalAbsoluteCinemaEffects provides true, LocalAbsoluteCinemaPalette provides false) {
                    Box(Modifier.fillMaxWidth().padding(8.dp).height(64.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.effect_preview))
                        ControllerFocusFrame(visible = true, cornerRadius = 16.dp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = first, onValueChange = { first = it },
                        label = { Text(stringResource(R.string.effect_input, firstLabel)) }, singleLine = true,
                        isError = firstRgb == null, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = second, onValueChange = { second = it },
                        label = { Text(stringResource(R.string.effect_input, secondLabel)) }, singleLine = true,
                        isError = secondRgb == null, modifier = Modifier.weight(1f))
                }
                if (firstRgb == null || secondRgb == null) {
                    Text(stringResource(R.string.effect_invalid), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
                ChoiceMenuRow(
                    label = stringResource(R.string.effect_adjust),
                    options = listOf(ChoiceMenuOption("first", firstLabel), ChoiceMenuOption("second", secondLabel)),
                    selectedLabel = if (editingSecond) secondLabel else firstLabel,
                    selectedValue = if (editingSecond) "second" else "first",
                ) { editingSecond = it == "second" }
                listOf(R.string.effect_red to 16, R.string.effect_green to 8, R.string.effect_blue to 0).forEach { (label, shift) ->
                    NumberSlider(stringResource(label), ((current shr shift) and 255).toFloat(), 0f, 255f, 1f) { value ->
                        update((current and (255 shl shift).inv()) or (value.roundToInt() shl shift))
                    }
                }
                ChoiceMenuRow(
                    label = stringResource(R.string.effect_preset),
                    options = listOf(
                        ChoiceMenuOption("violet", stringResource(R.string.effect_violet)),
                        ChoiceMenuOption("cinema", stringResource(R.string.effect_cinema)),
                        ChoiceMenuOption("mint", stringResource(R.string.effect_mint)),
                        ChoiceMenuOption("white", stringResource(R.string.effect_white)),
                    ),
                    selectedLabel = stringResource(R.string.effect_choose),
                ) { preset ->
                    val pair = when (preset) {
                        "cinema" -> 0xFF6A2B to 0x42C9FF
                        "mint" -> 0x72F1B8 to 0x67CFFF
                        "white" -> 0xFFFFFF to 0xFFFFFF
                        else -> 0xB49BFF to 0xCBF0FF
                    }
                    first = effectColorHex(pair.first); second = effectColorHex(pair.second)
                }
                TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.effect_follow)) }
            }
        },
        confirmButton = {
            TextButton(enabled = firstRgb != null && secondRgb != null, onClick = { onSave(draft.normalized()) }) { Text(stringResource(R.string.effect_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
