package com.opencloudgaming.opennow

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val StreamGoal.titleRes get() = when (this) {
    StreamGoal.Balanced -> R.string.stream_profile_balanced
    StreamGoal.Competitive -> R.string.stream_profile_competitive
    StreamGoal.Quality -> R.string.stream_profile_quality
    StreamGoal.Battery -> R.string.stream_profile_battery
    StreamGoal.Unstable -> R.string.stream_profile_unstable
}

private val StreamGoal.detailRes get() = when (this) {
    StreamGoal.Balanced -> R.string.stream_profile_balanced_detail
    StreamGoal.Competitive -> R.string.stream_profile_competitive_detail
    StreamGoal.Quality -> R.string.stream_profile_quality_detail
    StreamGoal.Battery -> R.string.stream_profile_battery_detail
    StreamGoal.Unstable -> R.string.stream_profile_unstable_detail
}

@Composable
private fun StreamSettings.profileSummary(withCodec: Boolean = false): String {
    val summary = stringResource(R.string.stream_profile_summary, resolution.replace('x', '×'), fps, maxBitrateMbps)
    return if (withCodec) summary + " · " + codec.name else summary
}

@Composable
internal fun StreamProfileButton(
    settings: AppSettings,
    editSettings: SettingsEditor,
    game: GameInfo? = null,
) {
    val profiles = settings.streamProfiles
    if (game != null && game.streamProfileKey() == null) return
    var open by rememberSaveable(game?.id) { mutableStateOf(false) }
    val key = profiles.forGame(game)
    val goal = StreamGoal.entries.firstOrNull { it.key == key }
    val label = if (game == null) stringResource(R.string.stream_profile_savable)
        else goal?.let { stringResource(it.titleRes) }
            ?: profiles.saved.firstOrNull { it.id == key }?.name
            ?: stringResource(R.string.stream_profile_use_default)
    val title = stringResource(if (game == null) R.string.stream_profiles_title else R.string.stream_profile_for_game)
    Surface(
        onClick = { open = true }, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("stream-profiles"),
        color = MaterialTheme.colorScheme.primary.copy(alpha = .09f),
    ) {
        Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Tune, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface)
                Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (!open) return
    Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
            contentAlignment = Alignment.Center) {
            StreamProfilePicker(settings, game, editSettings) { open = false }
        }
    }
}

/** Game selection stores a stable reference. A global selection copies only the requested video values. */
@Composable
internal fun StreamProfilePicker(
    settings: AppSettings,
    game: GameInfo?,
    editSettings: SettingsEditor,
    onDismiss: () -> Unit,
) {
    val profiles = settings.streamProfiles
    val activeKey = profiles.forGame(game)
    val current = settings.selectedStreamFor(game)
    val atLimit = game != null && activeKey == null && profiles.games.size >= MAX_GAME_STREAM_PROFILES
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    fun select(key: String?) {
        editSettings { latest ->
            if (game != null) latest.copy(streamProfiles = latest.streamProfiles.assign(game, key))
            else if (key != null) latest.withStreamProfile(key) else latest
        }
        onDismiss()
    }
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val info: @Composable () -> Unit = {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (game != null) Text(game.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(current.profileSummary(withCodec = true), style = typography.labelLarge, color = colors.primary)
            Text(stringResource(when {
                atLimit -> R.string.stream_profile_game_limit
                game != null -> R.string.stream_profile_game_help
                else -> R.string.stream_profile_picker_help
            }), color = colors.onSurfaceVariant, style = typography.bodySmall)
            if (game == null) {
                if (profiles.saved.size < MAX_SAVED_STREAM_PROFILES) {
                    FilledTonalButton(onClick = { editingId = "" }, modifier = Modifier.testTag("profile-save-current")) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.stream_profile_save))
                    }
                } else Text(stringResource(R.string.stream_profile_limit), style = typography.bodySmall)
            }
        }
    }
    BoxWithConstraints(Modifier.widthIn(max = 788.dp).fillMaxWidth()) {
        val split = maxWidth >= 648.dp && LocalDensity.current.fontScale <= 1.25f
        Surface(
            Modifier.widthIn(max = if (split) 788.dp else 472.dp).fillMaxWidth().align(Alignment.Center)
                .testTag("profile-picker"),
            shape = RoundedCornerShape(20.dp), color = colors.surface,
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.stream_profiles_title), Modifier.weight(1f),
                        style = typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.action_close))
                    }
                }
                Row(Modifier.weight(1f, fill = false)) {
                    if (split) {
                        Column(Modifier.weight(.39f).verticalScroll(rememberScrollState())) { info() }
                    }
                    LazyColumn(
                        Modifier.weight(if (split) .61f else 1f).testTag("profile-list"),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!split) item(key = "intro") { info() }
                        if (game != null) item(key = "default") {
                            StreamProfileChoice(title = stringResource(R.string.stream_profile_use_default),
                                summary = settings.stream.profileSummary(true), detail = stringResource(R.string.stream_profile_game_default),
                                checked = activeKey == null, tag = "profile-default", onClick = { select(null) })
                        }
                        items(StreamGoal.entries, key = { it.key }) { goal ->
                            val target = remember(goal, settings.stream) { goal.target(settings.stream) }
                            StreamProfileChoice(title = stringResource(goal.titleRes), summary = target.profileSummary(),
                                detail = stringResource(goal.detailRes), enabled = !atLimit, tag = "profile-" + goal.key,
                                checked = if (game != null) activeKey == goal.key else settings.stream == target,
                                onClick = { select(goal.key) })
                        }
                        if (profiles.saved.isNotEmpty()) item(key = "saved") {
                            Text(stringResource(R.string.stream_profile_saved), Modifier.padding(12.dp),
                                style = typography.titleSmall, color = colors.onSurfaceVariant)
                        }
                        items(profiles.saved, key = { it.id }) { saved ->
                            val target = saved.applyTo(settings.stream)
                            StreamProfileChoice(title = saved.name, summary = target.profileSummary(true),
                                checked = if (game != null) activeKey == saved.id else settings.stream == target,
                                tag = "profile-" + saved.id, enabled = !atLimit, onClick = { select(saved.id) },
                                onEdit = if (game == null) ({ editingId = saved.id }) else null)
                        }
                    }
                }
            }
        }
    }
    editingId?.let { id ->
        val existing = profiles.saved.firstOrNull { it.id == id }
        if (id.isEmpty() || existing != null) {
            StreamProfileEditor(settings, existing, editSettings) { editingId = null }
        } else LaunchedEffect(id) { editingId = null }
    }
}

@Composable
private fun StreamProfileChoice(
    title: String,
    summary: String,
    checked: Boolean,
    tag: String,
    onClick: () -> Unit,
    detail: String? = null,
    enabled: Boolean = true,
    onEdit: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val tone = if (checked) colors.primary.copy(alpha = .11f) else colors.surfaceVariant.copy(alpha = .36f)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tone),
        verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).testTag(tag).semantics { selected = checked }
                .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
                .heightIn(min = 56.dp).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(summary, style = MaterialTheme.typography.labelMedium, color = colors.primary)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = colors.primary)
        }
        if (onEdit != null) {
            IconButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit, stringResource(R.string.stream_profile_edit, title), Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun StreamProfileEditor(
    settings: AppSettings,
    existing: SavedStreamProfile?,
    editSettings: SettingsEditor,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var updateValues by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var removing by rememberSaveable(existing?.id) { mutableStateOf(false) }
    if (existing != null && removing) {
        PhoneFormDialog(
            onDismissRequest = { removing = false },
            title = { Text(stringResource(R.string.stream_profile_remove)) },
            text = {
                Text(stringResource(R.string.stream_profile_remove_desc, existing.name),
                    modifier = Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                TextButton(onClick = {
                    editSettings { latest -> latest.copy(streamProfiles = latest.streamProfiles.delete(existing.id)) }
                    onDismiss()
                }, modifier = Modifier.testTag("profile-confirm-remove")) {
                    Text(stringResource(R.string.stream_profile_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { removing = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
        return
    }

    val title = cleanStreamProfileName(name)
    val duplicate = title.isNotEmpty() && !settings.streamProfiles.canName(title, existing?.id)
    val validVideo = (existing != null && !updateValues) || settings.stream.validForProfile()
    PhoneFormDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (existing == null) R.string.stream_profile_save else R.string.stream_profile_edit_title))
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, singleLine = true, isError = duplicate,
                    onValueChange = { if (it.length <= MAX_STREAM_PROFILE_NAME) name = it },
                    label = { Text(stringResource(R.string.stream_profile_name)) },
                    modifier = Modifier.fillMaxWidth().testTag("profile-name"),
                )
                if (duplicate) Text(stringResource(R.string.stream_profile_name_taken),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (existing != null) {
                    Row(Modifier.fillMaxWidth().toggleable(value = updateValues, role = Role.Checkbox,
                        onValueChange = { updateValues = it }).heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Checkbox(checked = updateValues, onCheckedChange = null)
                        Text(stringResource(R.string.stream_profile_update_video), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                val shown = if (existing != null && !updateValues) existing.applyTo(settings.stream) else settings.stream
                Text(shown.profileSummary(true), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Text(stringResource(if (validVideo) R.string.stream_profile_snapshot
                    else R.string.stream_profile_snapshot_invalid), style = MaterialTheme.typography.bodySmall)
                if (existing != null) {
                    TextButton(onClick = { removing = true }) {
                        Text(stringResource(R.string.stream_profile_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val replace = updateValues
                editSettings { latest ->
                    val profiles = if (existing != null && !replace) latest.streamProfiles.rename(existing.id, title)
                        else latest.streamProfiles.save(title, settings.stream, existing?.id)
                    latest.copy(streamProfiles = profiles)
                }
                onDismiss()
            }, enabled = title.isNotBlank() && !duplicate && validVideo, modifier = Modifier.testTag("profile-confirm-save")) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
