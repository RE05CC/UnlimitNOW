package com.opencloudgaming.opennow

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.opencloudgaming.opennow.ui.theme.OpenNowPalette
import kotlinx.serialization.Serializable

@Serializable
enum class LibraryCollection { All, Favorites, Recent }

internal fun libraryCollectionGames(
    ordered: List<GameInfo>,
    collection: LibraryCollection,
    favorites: List<String>,
): List<GameInfo> = when (collection) {
    LibraryCollection.All -> ordered
    LibraryCollection.Favorites -> {
        val ids = favorites.toHashSet()
        ordered.filter { it.id in ids }
    }
    LibraryCollection.Recent -> ordered.mapNotNull { game ->
        game.recentPlaySortKey()?.let { played -> played to game }
    }.sortedByDescending { it.first }.map { it.second }
}

@Composable
internal fun LibraryCollections(
    active: LibraryCollection,
    games: List<GameInfo>,
    modifier: Modifier = Modifier,
    onSelect: (LibraryCollection) -> Unit,
) {
    if (games.isEmpty() && active == LibraryCollection.All) return
    val haptics = LocalOpenNowHaptics.current
    Row(
        modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LibraryCollection.entries.forEach { section ->
            var focused by remember { mutableStateOf(false) }
            val selected = section == active
            val label = stringResource(when (section) {
                LibraryCollection.All -> R.string.library_collection_all
                LibraryCollection.Favorites -> R.string.store_favorites
                LibraryCollection.Recent -> R.string.library_sort_recent
            })
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                    .onFocusChanged { focused = it.isFocused }
                    .focusMoveHaptics()
                    .selectable(selected, role = Role.Tab) {
                        if (!selected) {
                            haptics?.play(HapticCue.Activate)
                            onSelect(section)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (section == LibraryCollection.All) "$label  ${games.size}" else label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) OpenNowPalette.OnAccent else TextPrimary,
                    maxLines = 1,
                    modifier = Modifier.background(
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(10.dp),
                    ).padding(horizontal = 14.dp, vertical = 8.dp),
                )
                InteractionFocusFrame(focused, 10.dp, LocalAbsoluteCinemaEffects.current)
            }
        }
    }
}
