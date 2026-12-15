package com.opencloudgaming.opennow

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opencloudgaming.opennow.ui.controls.ControlNavigationRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

@Composable
internal fun PerformanceHistorySettings(
    settings: AppSettings,
    store: PerformanceHistoryStore,
    onSettingsChange: SettingsEditor,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    ControlNavigationRow(stringResource(R.string.performance_history_open), onClick = { open = true })
    SettingSwitch(
        label = stringResource(R.string.performance_history_record),
        description = stringResource(R.string.performance_history_record_description),
        checked = settings.recordPerformanceHistory,
    ) { onSettingsChange { saved -> saved.copy(recordPerformanceHistory = it) } }
    SettingSwitch(
        label = stringResource(R.string.settings_show_session_report),
        checked = settings.showSessionReportAfterStream,
    ) { onSettingsChange { saved -> saved.copy(showSessionReportAfterStream = it) } }
    if (open) PerformanceHistoryDialog(store, onClose = { open = false })
}

private data class HistoryIndex(val entries: List<SessionHistoryEntry>, val retention: Int)

@Composable
internal fun PerformanceHistoryDialog(
    store: PerformanceHistoryStore,
    onClose: () -> Unit,
    initialId: String? = null,
) {
    val change by store.changes.collectAsStateWithLifecycle()
    var detailId by rememberSaveable(initialId) { mutableStateOf(initialId) }
    var openedFromReport by rememberSaveable(initialId) { mutableStateOf(initialId != null) }
    // Direct links only need the selected report. Once history has been visited,
    // retain the index and scroll position across detail and comparison screens.
    val historyVisibleOrVisited = !openedFromReport
    val historyScroll = rememberLazyListState()
    val index by produceState<Result<HistoryIndex>?>(null, store, change, historyVisibleOrVisited) {
        if (historyVisibleOrVisited) value = historyIo { HistoryIndex(store.entries(), store.retention()) }
    }
    var selected by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var compareOpen by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var updateFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val navigateBack = {
        when {
            compareOpen -> compareOpen = false
            detailId != null && !openedFromReport -> detailId = null
            else -> onClose()
        }
    }
    val ids = if (compareOpen) selected else listOfNotNull(detailId)
    val reports by key(ids) {
        produceState<Result<List<SessionPerformance>>?>(null, store, change) {
            if (ids.isNotEmpty()) value = historyIo { ids.map { requireNotNull(store.read(it)) } }
        }
    }
    val title = when {
        compareOpen -> R.string.performance_compare
        detailId != null -> R.string.session_report_title
        else -> R.string.performance_history
    }

    fun updateHistory(action: () -> Unit) {
        scope.launch {
            busy = true
            updateFailed = historyIo(action).isFailure
            busy = false
        }
    }

    Dialog(
        onDismissRequest = navigateBack,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().weight(1f)) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = navigateBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                        }
                        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        MeasurementExportAction(reports?.getOrNull(), visible = ids.isNotEmpty())
                        if (openedFromReport && detailId != null) {
                            TextButton(onClick = {
                                openedFromReport = false
                                detailId = null
                            }) {
                                Text(stringResource(R.string.performance_history))
                            }
                        }
                    }
                    if (ids.isNotEmpty()) {
                        key(ids) {
                            when {
                                reports == null -> HistoryLoading()
                                reports?.isFailure == true -> HistoryStatus(R.string.performance_report_unavailable)
                                else -> PerformanceReports(checkNotNull(reports?.getOrNull()))
                            }
                        }
                    } else {
                        val data = index?.getOrNull()
                        when {
                            index == null -> HistoryLoading()
                            data == null -> HistoryStatus(R.string.performance_history_unavailable)
                            else -> {
                                val available = selected.filter { id -> data.entries.any { it.id == id } }
                                if (data.entries.size >= 2) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(stringResource(R.string.performance_compare_select), Modifier.weight(1f))
                                        Button(
                                            enabled = available.size == 2,
                                            onClick = {
                                                selected = available
                                                compareOpen = true
                                            },
                                        ) { Text(stringResource(R.string.performance_compare)) }
                                    }
                                }
                                LazyColumn(
                                    modifier = Modifier.weight(1f).testTag("performance-history-list"),
                                    state = historyScroll,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (data.entries.isEmpty()) item {
                                        Text(stringResource(R.string.performance_history_empty), style = MaterialTheme.typography.bodyLarge)
                                    }
                                    items(data.entries, key = { it.id }) { entry ->
                                        HistoryRow(entry, available, data.entries.size >= 2, onOpen = { detailId = entry.id }) {
                                            selected = when {
                                                entry.id in available -> available - entry.id
                                                available.size < 2 -> available + entry.id
                                                else -> available
                                            }
                                        }
                                    }
                                    item {
                                        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            val limits = listOf(10, 30, 60, 100)
                                            ChoiceOptionRow(
                                                label = stringResource(R.string.performance_history_limit),
                                                options = limits.map {
                                                    SettingsChoiceOption(it.toString(), stringResource(R.string.performance_history_count, it))
                                                },
                                                selectedValue = data.retention.toString(),
                                                onSelect = { limit -> if (!busy) updateHistory { store.setRetention(limit.toInt()) } },
                                            )
                                            TextButton(
                                                onClick = { confirmClear = true },
                                                enabled = !busy && data.entries.isNotEmpty(),
                                            ) { Text(stringResource(R.string.performance_history_clear)) }
                                            if (updateFailed) Text(
                                                stringResource(R.string.performance_history_update_failed),
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.performance_history_clear)) },
            text = { Text(stringResource(R.string.performance_history_clear_confirm)) },
            confirmButton = {
                Button(onClick = {
                    confirmClear = false
                    selected = emptyList()
                    updateHistory(store::clear)
                }) { Text(stringResource(R.string.performance_history_clear)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private suspend fun <T> historyIo(action: () -> T): Result<T> = withContext(Dispatchers.IO) {
    try {
        Result.success(action())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Result.failure(error)
    }
}

@Composable
private fun HistoryLoading() {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun HistoryStatus(@StringRes message: Int) {
    Text(stringResource(message), Modifier.padding(20.dp))
}

@Composable
private fun HistoryRow(
    entry: SessionHistoryEntry,
    selected: List<String>,
    canCompare: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    val game = entry.game.ifBlank { stringResource(R.string.performance_cloud_session) }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable(onClick = onOpen, role = Role.Button).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(game, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.performance_date_duration, historyDate(entry.startEpochMs), performanceDuration(entry.elapsedMs)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (entry.end == null) Text(stringResource(R.string.performance_partial), style = MaterialTheme.typography.labelMedium)
            }
            if (canCompare) {
                val checked = entry.id in selected
                val enabled = checked || selected.size < 2
                Box(
                    Modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
                        .semantics { contentDescription = game }.padding(14.dp),
                ) {
                    Checkbox(checked, onCheckedChange = null, enabled = enabled)
                }
            }
        }
    }
}

private enum class HistorySection(@StringRes val label: Int) {
    Summary(R.string.performance_tab_summary),
    Video(R.string.performance_tab_video),
    Network(R.string.performance_tab_network),
    Device(R.string.performance_tab_device),
    Events(R.string.performance_tab_events),
}

private data class HistorySeries(
    @StringRes val label: Int,
    val metric: PerformanceMetric,
    val multiplier: Double = 1.0,
) {
    val section: HistorySection get() = when (metric) {
        PerformanceMetric.RttMs, PerformanceMetric.NvstProbeRttMs, PerformanceMetric.VideoKbps,
        PerformanceMetric.LossPercent, PerformanceMetric.NvstCumulativeLossPercent,
        PerformanceMetric.NvstIntervalLossPercent, PerformanceMetric.NvstInputQueueMs,
        PerformanceMetric.NvstAssemblyMs, PerformanceMetric.NvstSubmissionMs,
        PerformanceMetric.JitterMs, PerformanceMetric.BufferMs -> HistorySection.Network
        PerformanceMetric.ProcessCpuPercent, PerformanceMetric.BatteryC,
        PerformanceMetric.BatteryPercent -> HistorySection.Device
        else -> HistorySection.Video
    }
}

private val primarySeries = listOf(
    HistorySeries(R.string.performance_fps, PerformanceMetric.StreamFps),
    HistorySeries(R.string.performance_received_fps, PerformanceMetric.ReceivedFps),
    HistorySeries(R.string.performance_rendered_fps, PerformanceMetric.RenderedFps),
    HistorySeries(R.string.performance_surface_fps, PerformanceMetric.SurfaceFps),
    HistorySeries(R.string.performance_surface_mean, PerformanceMetric.SurfaceIntervalMs),
    HistorySeries(R.string.performance_surface_p95, PerformanceMetric.SurfaceP95Ms),
    HistorySeries(R.string.performance_surface_p99, PerformanceMetric.SurfaceP99Ms),
    HistorySeries(R.string.performance_surface_longest, PerformanceMetric.SurfaceLongestMs),
    HistorySeries(R.string.performance_rtt, PerformanceMetric.RttMs),
    HistorySeries(R.string.performance_nvst_probe, PerformanceMetric.NvstProbeRttMs),
    HistorySeries(R.string.performance_bitrate, PerformanceMetric.VideoKbps, 0.001),
    HistorySeries(R.string.performance_jitter_chart, PerformanceMetric.JitterMs),
    HistorySeries(R.string.performance_buffer_chart, PerformanceMetric.BufferMs),
    HistorySeries(R.string.performance_frame_deviation_chart, PerformanceMetric.InterFrameDeviationMs),
    HistorySeries(R.string.performance_packet_loss, PerformanceMetric.LossPercent),
    HistorySeries(R.string.performance_nvst_loss, PerformanceMetric.NvstCumulativeLossPercent),
    HistorySeries(R.string.performance_nvst_interval_loss, PerformanceMetric.NvstIntervalLossPercent),
    HistorySeries(R.string.performance_nvst_queue, PerformanceMetric.NvstInputQueueMs),
    HistorySeries(R.string.performance_nvst_assembly, PerformanceMetric.NvstAssemblyMs),
    HistorySeries(R.string.performance_nvst_submission, PerformanceMetric.NvstSubmissionMs),
    HistorySeries(R.string.performance_decode, PerformanceMetric.DecodeMs),
    HistorySeries(R.string.performance_frame_interval, PerformanceMetric.InterFrameMs),
    HistorySeries(R.string.performance_decoder_gap, PerformanceMetric.LongestDecodeIntervalMs),
    HistorySeries(R.string.performance_process_cpu, PerformanceMetric.ProcessCpuPercent),
    HistorySeries(R.string.performance_temperature, PerformanceMetric.BatteryC),
    HistorySeries(R.string.performance_battery, PerformanceMetric.BatteryPercent),
)

private val overviewMetrics = setOf(
    PerformanceMetric.StreamFps, PerformanceMetric.RttMs, PerformanceMetric.NvstProbeRttMs,
    PerformanceMetric.VideoKbps, PerformanceMetric.LossPercent, PerformanceMetric.NvstIntervalLossPercent,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PerformanceReports(sessions: List<SessionPerformance>) {
    val reports = remember(sessions) { sessions.map(::PerformanceHistorySummary) }
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
    val series = remember(reports) { primarySeries.filter { line -> reports.any { it.range(line.metric) != null } } }
    val tabs = remember(series) {
        HistorySection.entries.filter { tab ->
            tab == HistorySection.Summary || tab == HistorySection.Events || series.any { it.section == tab }
        }
    }
    var selected by rememberSaveable { mutableStateOf(HistorySection.Summary) }
    val current = selected.takeIf(tabs::contains) ?: HistorySection.Summary
    PrimaryScrollableTabRow(
        selectedTabIndex = tabs.indexOf(current),
        edgePadding = 8.dp, minTabWidth = 68.dp,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        tabs.forEach { tab ->
            Tab(
                selected = tab == current,
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { selected = tab },
                text = { Text(stringResource(tab.label)) },
                modifier = Modifier.testTag("report-${tab.name}"),
            )
        }
    }
    key(current) {
        val summary = current == HistorySection.Summary
        val hasSurface = reports.any { it.session.surfaceTiming != null }
        val visible = series.filter { if (summary) it.metric in overviewMetrics else it.section == current }
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("performance-report"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (summary) item {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= 600.dp && LocalDensity.current.fontScale <= 1.25f
                    if (wide) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            reports.forEachIndexed { index, report ->
                                PerformanceConfig(report.session, colors[index], Modifier.weight(1f), index.takeIf { reports.size > 1 })
                            }
                            if (reports.size == 1 && hasSurface) SurfaceTimingCard(reports, colors, Modifier.weight(1f))
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            reports.forEachIndexed { index, report ->
                                PerformanceConfig(report.session, colors[index], Modifier, index.takeIf { reports.size > 1 })
                            }
                            if (reports.size == 1 && hasSurface) SurfaceTimingCard(reports, colors)
                        }
                    }
                }
            }
            if (!summary && reports.size > 1) item {
                Column {
                    reports.forEachIndexed { i, report ->
                        MetricReadout(reportTitle(report.session, i), colors[i])
                    }
                }
            }
            if (hasSurface && (current == HistorySection.Video || (summary && reports.size > 1))) item {
                SurfaceTimingCard(reports, colors)
            }
            items(visible, key = { it.metric.name }) { line -> HistoryChartCard(reports, colors, line) }
            if (current == HistorySection.Events) item { SessionEvents(reports, colors) }
            item {
                Text(
                    stringResource(R.string.performance_history_accuracy_notes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun reportTitle(session: SessionPerformance, index: Int?): String {
    val title = session.game.ifBlank { stringResource(R.string.performance_cloud_session) }
    return if (index == null) title else stringResource(R.string.performance_compare_entry, index + 1, title)
}

@Composable
private fun SurfaceTimingCard(
    reports: List<PerformanceHistorySummary>, colors: List<Color>, modifier: Modifier = Modifier,
) {
    ReportCard(stringResource(R.string.performance_surface_session), modifier.testTag("surface-timing")) {
        reports.forEachIndexed { i, report ->
            val session = report.session
            if (reports.size > 1) {
                Text(reportTitle(session, i),
                    color = colors[i], style = MaterialTheme.typography.labelLarge)
            }
            val timing = session.surfaceTiming
            if (timing == null) {
                MetricReadout(stringResource(R.string.common_unavailable), colors[i])
            } else {
                MetricReadout(stringResource(
                    R.string.performance_surface_coverage, historyNumber(timing.averageFps),
                    timing.intervals, historySeconds(timing.observedNs / 1_000_000L),
                ), colors[i])
                MetricReadout(stringResource(
                    R.string.performance_surface_ranks, surfaceRank(timing.medianMs),
                    surfaceRank(timing.p95Ms), surfaceRank(timing.p99Ms),
                ), colors[i])
                val target = session.videoTiming?.targetFps
                if (target != null && timing.slowIntervals != null) {
                    MetricReadout(stringResource(
                        R.string.performance_surface_slow, timing.slowIntervals, historyNumber(1500.0 / target),
                        target, timing.over250Ms,
                    ), colors[i])
                }
            }
        }
        Text(stringResource(R.string.performance_surface_source), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SessionEvents(reports: List<PerformanceHistorySummary>, colors: List<Color>) {
    ReportCard(stringResource(R.string.performance_session_events)) {
        reports.forEachIndexed { i, report ->
            val session = report.session
            if (reports.size > 1) Text(reportTitle(session, i), color = colors[i], fontWeight = FontWeight.SemiBold)
            MetricReadout(reportCountLabel(R.string.performance_recoveries, session.observedRecoveryAttempts.toString()), colors[i])
            MetricReadout(reportCountLabel(R.string.performance_dropped, report.range(PerformanceMetric.DroppedFrames)?.total?.toLong()?.toString()), colors[i])
            MetricReadout(reportCountLabel(R.string.performance_freezes, report.range(PerformanceMetric.Freezes)?.total?.toLong()?.toString()), colors[i])
            MetricReadout(reportCountLabel(R.string.performance_high_rtt, report.range(PerformanceMetric.HighRttSamples)?.total?.toLong()?.toString()), colors[i])
            session.rttDistribution?.let { rtt ->
                MetricReadout(stringResource(
                    R.string.performance_rtt_distribution, rttLabel(rtt.medianMs), rttLabel(rtt.p95Ms),
                    rttLabel(rtt.p99Ms), rtt.samples,
                ), colors[i])
                MetricReadout(stringResource(
                    R.string.performance_severe_rtt, SampledRttDistribution.SEVERE_RTT_MS, rtt.severeEpisodes,
                ), colors[i])
            }
            session.nvstRttDistribution?.let { rtt ->
                MetricReadout(stringResource(
                    R.string.performance_nvst_distribution, rttLabel(rtt.medianMs), rttLabel(rtt.p95Ms),
                    rttLabel(rtt.p99Ms), rtt.samples,
                ), colors[i])
            }
            session.videoTiming?.let { timing ->
                timing.startupToVideoMs?.let {
                    MetricReadout(stringResource(R.string.performance_startup_duration, historySeconds(it)), colors[i])
                }
                if (timing.observedFpsMs > 0) {
                    MetricReadout(stringResource(
                        R.string.performance_below_target, historySeconds(timing.belowTargetMs), timing.targetFps,
                        historySeconds(timing.observedFpsMs),
                    ), colors[i])
                }
                timing.observedIceOutageMs?.let {
                    MetricReadout(stringResource(R.string.performance_ice_outage, historySeconds(it)), colors[i])
                }
                timing.longestRecoveryMs?.let {
                    MetricReadout(stringResource(
                        R.string.performance_recovery_duration, timing.completedRecoveries,
                        historySeconds(timing.completedRecoveryMs / timing.completedRecoveries.coerceAtLeast(1)),
                        historySeconds(it),
                    ), colors[i])
                }
                timing.unfinishedRecoveryMs?.let {
                    MetricReadout(stringResource(R.string.performance_recovery_incomplete, historySeconds(it)), colors[i])
                }
            }
            MetricReadout(reportCountLabel(R.string.performance_nvst_rtt, report.range(PerformanceMetric.NvstAttachmentRttMs)?.average?.let(::historyNumber)), colors[i])
            MetricReadout(reportCountLabel(R.string.performance_jitter, report.range(PerformanceMetric.JitterMs)?.average?.let(::historyNumber)), colors[i])
            MetricReadout(reportCountLabel(R.string.performance_frame_deviation, report.range(PerformanceMetric.InterFrameDeviationMs)?.average?.let(::historyNumber)), colors[i])
            MetricReadout(reportCountLabel(R.string.performance_loss_total, report.webRtcLossPercent?.let(::historyNumber)), colors[i])
            MetricReadout(reportCountLabel(R.string.performance_battery_drop, report.batteryDropPoints?.toString()), colors[i])
            MetricReadout(reportCountLabel(R.string.performance_thermal, session.worstThermal?.logValue), colors[i])
        }
    }
}

@Composable
private fun PerformanceConfig(session: SessionPerformance, color: Color, modifier: Modifier, index: Int?) {
    val unavailable = stringResource(R.string.common_unavailable)
    ReportCard(reportTitle(session, index), modifier) {
        Text(historyDate(session.startedAtEpochMs), color = color, style = MaterialTheme.typography.labelLarge)
        Text(stringResource(R.string.performance_version_duration, session.appVersion, performanceDuration(session.elapsedMs)))
        Text(stringResource(R.string.performance_transport, session.transports.joinToString().ifEmpty { unavailable }))
        Text(stringResource(R.string.performance_requested_compact, session.configuredResolution, session.configuredFps, session.configuredCodec.name, session.configuredBitrateMbps))
        Text(stringResource(
            R.string.performance_delivered,
            session.resolutions.joinToString().ifEmpty { unavailable },
            session.codecs.joinToString().ifEmpty { unavailable },
        ))
        session.zone?.let { Text(stringResource(R.string.performance_zone, it)) }
        val ending = when (session.end) {
            null -> R.string.performance_partial
            "stopped" -> null
            "stream error", "recovery failed" -> R.string.performance_stream_error
            else -> R.string.performance_client_closed
        }
        ending?.let { Text(stringResource(it), style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
private fun ReportCard(title: String, modifier: Modifier = Modifier, body: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface)
            ProvideTextStyle(MaterialTheme.typography.bodyMedium, body)
        }
    }
}

@Composable
private fun reportCountLabel(@StringRes label: Int, value: String?): String =
    stringResource(label, value ?: stringResource(R.string.common_unavailable))

@Composable
private fun MetricReadout(text: String, color: Color) {
    Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
}

private data class HistoryPoint(val time: Double, val average: Double, val low: Double, val high: Double)

@Composable
private fun HistoryChartCard(reports: List<PerformanceHistorySummary>, colors: List<Color>, series: HistorySeries) {
    val decodedFps = series.metric == PerformanceMetric.StreamFps
    val title = stringResource(if (decodedFps && reports.all { it.session.videoTiming != null }) {
        R.string.performance_decoded_fps
    } else series.label)
    val data = remember(reports, series) {
        reports.map { report ->
            report.session.buckets.mapNotNull { bucket ->
                bucket.metrics[series.metric]?.let {
                    HistoryPoint(bucket.offsetMs.toDouble(), it.average * series.multiplier,
                        it.minimum * series.multiplier, it.maximum * series.multiplier)
                }
            }
        }
    }
    ReportCard(title) {
        reports.forEachIndexed { index, report ->
            val value = report.range(series.metric)
            val weighted = when (series.metric) {
                PerformanceMetric.StreamFps -> report.activeDecodedFps
                PerformanceMetric.VideoKbps -> report.measuredVideoKbps
                PerformanceMetric.SurfaceFps -> report.session.surfaceTiming?.averageFps
                PerformanceMetric.SurfaceIntervalMs -> report.session.surfaceTiming?.meanMs
                else -> null
            }
            val summary = if (value == null) stringResource(R.string.common_unavailable) else stringResource(
                R.string.performance_range,
                historyNumber((weighted ?: value.average) * series.multiplier),
                historyNumber(value.minimum * series.multiplier),
                historyNumber(value.maximum * series.multiplier),
            )
            MetricReadout(if (reports.size == 1) summary else stringResource(
                R.string.performance_compare_entry, index + 1, summary,
            ), colors[index])
        }
        if (data.any { it.isNotEmpty() }) {
            val minimum = data.mapNotNull { points -> points.minOfOrNull { it.low } }.minOrNull()!!
            val maximum = data.mapNotNull { points -> points.maxOfOrNull { it.high } }.maxOrNull()!!
            val duration = reports.maxOf { it.session.elapsedMs }.coerceAtLeast(1).toDouble()
            val outline = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .22f)
            Canvas(Modifier.fillMaxWidth().height(88.dp).semantics { contentDescription = title }) {
                val inset = 4.dp.toPx()
                val chartWidth = size.width - inset * 2
                val chartHeight = size.height - inset * 2
                fun y(value: Double): Float {
                    val fraction = if (maximum > minimum) (value - minimum) / (maximum - minimum) else .5
                    return inset + (1 - fraction).toFloat() * chartHeight
                }
                for (fraction in listOf(0f, 0.5f, 1f)) {
                    val y = inset + chartHeight * fraction
                    drawLine(outline, Offset(inset, y), Offset(size.width - inset, y))
                }
                data.forEachIndexed { index, points ->
                    var previous: Offset? = null
                    var previousTime: Double? = null
                    for ((time, average, low, high) in points) {
                        val x = inset + (time / duration).coerceIn(0.0, 1.0).toFloat() * chartWidth
                        val point = Offset(x, y(average))
                        if (high > low) drawLine(colors[index].copy(alpha = .55f), Offset(x, y(low)), Offset(x, y(high)), 1.dp.toPx())
                        if (previous != null && previousTime != null &&
                            time - previousTime <= reports[index].session.bucketWidthMs
                        ) {
                            drawLine(colors[index], previous, point, strokeWidth = 2.dp.toPx())
                        }
                        drawCircle(colors[index], 2.dp.toPx(), point)
                        previous = point
                        previousTime = time
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(performanceDuration(0), style = MaterialTheme.typography.labelSmall)
                Text(performanceDuration(duration.toLong()), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun historyDate(epochMs: Long): String =
    remember(epochMs) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs)) }

private fun historyNumber(value: Double): String = NumberFormat.getNumberInstance().apply {
    maximumFractionDigits = 1
}.format(value)

private fun surfaceRank(ms: Double?): String = ms?.let(::historyNumber) ?: ">${historyNumber(250.0)}"

private fun rttLabel(ms: Int): String =
    if (ms == SampledRttDistribution.OVERFLOW_MS) ">${historyNumber(ms - 1.0)}" else historyNumber(ms.toDouble())

private fun historySeconds(ms: Long): String = historyNumber(ms / 1000.0)

private fun performanceDuration(ms: Long): String =
    android.text.format.DateUtils.formatElapsedTime(ms.coerceAtLeast(0) / 1000)
