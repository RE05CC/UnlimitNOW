package com.opencloudgaming.opennow

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.opencloudgaming.opennow.ui.controls.ControlActionRow
import com.opencloudgaming.opennow.ui.controls.ControlRowStyle
import com.opencloudgaming.opennow.ui.controls.ControlSliderRow
import com.opencloudgaming.opennow.ui.controls.ControlSwitchRow
import kotlin.math.roundToInt

@Composable
internal fun OverlayTextSize(settings: AppSettings, onSizeChange: (Int) -> Unit) {
    // First stop restores the existing Compact / Small / Detailed size.
    val automatic = MIN_OVERLAY_SP - 1
    val match = stringResource(R.string.overlay_text_auto)
    ControlSliderRow(
        label = stringResource(R.string.overlay_text_size),
        value = (settings.streamStatsTextSizeSp.takeIf { it in MIN_OVERLAY_SP..MAX_OVERLAY_SP } ?: automatic).toFloat(),
        min = automatic.toFloat(), max = MAX_OVERLAY_SP.toFloat(), step = 1f,
        valueFormatter = { if (it.roundToInt() == automatic) match else "${it.roundToInt()} sp" },
        onChange = { onSizeChange(it.roundToInt().takeIf { sp -> sp > automatic } ?: 0) },
        modifier = Modifier.testTag("overlay-size"),
    )
}

@Composable
internal fun OverlaySettings(settings: AppSettings, edit: SettingsEditor) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ChoiceMenuRow(
        label = stringResource(R.string.overlay_docking),
        options = StreamStatsDock.entries.map { ChoiceMenuOption(it.name, stringResource(it.labelRes)) },
        selectedLabel = stringResource(settings.streamStatsDock.labelRes),
        description = stringResource(R.string.overlay_dock_help),
    ) { choice ->
        val mode = StreamStatsDock.valueOf(choice)
        edit { it.copy(streamStatsDock = mode) }
    }
    OverlayTextSize(settings) { size -> edit { it.copy(streamStatsTextSizeSp = size) } }
    ControlActionRow(
        modifier = Modifier.testTag("overlay-readings"),
        label = stringResource(R.string.overlay_metrics),
        actionLabel = stringResource(if (expanded) R.string.overlay_collapse else R.string.overlay_customize),
        value = stringResource(R.string.overlay_reading_count, settings.streamStatsMetrics.enabledCount()),
        onClick = { expanded = !expanded },
    )
    if (expanded) {
        OverlayMetricChoices(settings, includeShortcuts = false) { item, value ->
            edit { latest -> item.setEnabled(latest, value) }
        }
        if (settings.streamStatsMetrics.wifiSsid) StreamWifiNamePermissionHint()
        OverlayMetricGuide()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverlayMetricChoices(
    settings: AppSettings,
    includeShortcuts: Boolean,
    onChange: (StreamStatusItem, Boolean) -> Unit,
) {
    val base = if (includeShortcuts) ControlRowStyle.stream() else ControlRowStyle.settings()
    val style = base.copy(verticalPadding = 6.dp, labelStyle = MaterialTheme.typography.labelMedium)
    val requestWifiNamePermission = rememberRequestStreamWifiNamePermission()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val minWidth = 158.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = ((maxWidth + gap) / (minWidth + gap)).toInt().coerceIn(1, 5)
        val width = (maxWidth - gap * (columns - 1)) / columns.toFloat()
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = columns,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            StreamStatusItem.entries.forEach { item ->
                if (!includeShortcuts && (item == StreamStatusItem.TouchControls || item == StreamStatusItem.Keyboard)) return@forEach
                val gauge = item == StreamStatusItem.Fps && settings.streamStatsStyle == StreamStatsStyle.Detailed &&
                    settings.streamStatsDock == StreamStatsDock.Floating
                ControlSwitchRow(
                    label = stringResource(if (gauge) R.string.overlay_short_fps_gauge else item.labelRes),
                    checked = item.enabledIn(settings),
                    onCheckedChange = { enabled ->
                        if (item == StreamStatusItem.WifiSsid && enabled) requestWifiNamePermission()
                        onChange(item, enabled)
                    },
                    modifier = Modifier.width(width).heightIn(min = 48.dp).testTag("toggle-" + item.name),
                    style = style,
                )
            }
        }
    }
}

@Composable
internal fun OverlayMetricGuide() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
        for (id in listOf(R.string.overlay_target_explanation, R.string.overlay_surface_info, R.string.overlay_thermal_info)) {
            Text(stringResource(id), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
