package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.core.i18n.isEnglishUi
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.feature.wiki.map.api.MapListApi
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.WikiListTabs
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.WikiTonalAction
import com.nekolaska.calabiyau.core.ui.tacticalTabular

@Composable
internal fun WikiLibraryShortcut(backdrop: Backdrop, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(0.22f, tone = colors.surfaceContainerHigh, wallpaperAlpha = 0.86f)
    Surface(
        onClick = onOpen,
        shape = AppShapes.capsule,
        color = material.containerColor,
        modifier = Modifier.size(56.dp).hubPanelGlass(backdrop, AppShapes.capsule, material)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                shape = AppShapes.capsule,
                color = colors.primaryContainer.copy(alpha = 0.72f),
                contentColor = colors.onPrimaryContainer,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.StarBorder, stringResource(R.string.library), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
internal fun WikiFavoriteButton(
    library: WikiLibrary,
    entry: WikiLibraryEntry,
    tonal: Boolean = false,
    isActive: () -> Boolean
) {
    val favorite = entry in library.favorites
    var full by remember(entry) { mutableStateOf(false) }
    val toggle = {
        if (isActive() && !library.toggle(entry)) full = true
    }
    val icon: @Composable () -> Unit = {
        Icon(
            if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
            if (favorite) stringResource(R.string.hub_unfavorite_named, entry.displayTitle()) else stringResource(R.string.hub_favorite_named, entry.displayTitle()),
            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (tonal) {
        WikiTonalAction(onClick = toggle, label = if (favorite) stringResource(R.string.hub_remove_favorite) else stringResource(R.string.hub_favorites), content = icon)
    } else {
        IconButton(onClick = toggle, content = icon)
    }
    if (full) AlertDialog(
        shape = AppShapes.dialog,
        onDismissRequest = { full = false },
        title = { Text(stringResource(R.string.hub_favorites_full)) },
        text = { Text(stringResource(R.string.hub_favorite_limit, MAX_WIKI_FAVORITES), style = MaterialTheme.typography.bodyMedium.tacticalTabular()) },
        confirmButton = { TextButton(onClick = { full = false }) { Text(stringResource(R.string.ui_ok)) } }
    )
}

@Composable
internal fun WikiLibrarySheet(onDismiss: () -> Unit, onOpen: (WikiLibraryEntry) -> Unit) {
    val library = rememberWikiLibrary()
    var tab by rememberSaveable { mutableIntStateOf(if (library.favorites.isEmpty()) 1 else 0) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val recent = tab == 1
    val entries = if (recent) library.history else library.favorites
    val colors = MaterialTheme.colorScheme
    WikiSheetFrame(onDismiss) {
        WikiListTabs(listOf(stringResource(R.string.hub_favorites), stringResource(R.string.hub_recently_viewed)), tab, colors.surfaceContainerLow) { tab = it }
        key(tab) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).weight(1f, fill = false),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (entries.isEmpty()) item {
                    CatalogEmptyResults(message = if (recent) stringResource(R.string.hub_no_recent_pages) else stringResource(R.string.hub_no_favorites_yet))
                }
                items(entries, key = { it.key }) { entry ->
                    Surface(
                        onClick = { onOpen(entry) },
                        shape = AppShapes.compactCard,
                        color = colors.surfaceContainer,
                        contentColor = colors.onSurface
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.displayTitle(), style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text(stringResource(entry.category), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            WikiFavoriteButton(library, entry) { entry in entries }
                            if (recent) IconButton(onClick = { library.forget(entry) }) {
                                Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.hub_forget_named, entry.displayTitle()), tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (recent && entries.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.ui_clear_records)) }
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = onDismiss) { Text(stringResource(R.string.core_ui_close)) }
        }
        if (confirmClear) AlertDialog(
            shape = AppShapes.dialog,
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.hub_clear_browsing_history)) },
            text = { Text(stringResource(R.string.hub_clear_history_hint)) },
            confirmButton = {
                TextButton(onClick = { library.clearHistory(); confirmClear = false }) { Text(stringResource(R.string.clear), color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun WikiLibraryEntry.displayTitle(): String {
    val target = route ?: return title
    if (target !is WikiRoute.ModeMaps && !key.startsWith("page|")) return gameName(title)
    // Library page titles can be more specific than the Chinese directory labels.
    if (!isEnglishUi()) return title
    if (target is WikiRoute.ModeMaps) return hubModeName(target.modeDisplayName())
    val label = pageTitleRes?.let { stringResource(it) } ?: return gameName(title)
    val difficulty = difficultyRes ?: return label
    return stringResource(R.string.extraction_field, label, stringResource(difficulty))
}

internal fun WikiRoute.ModeMaps.modeDisplayName(): String =
    MapListApi.GAME_MODES.firstOrNull { it.second == templateName }?.first ?: templateName
