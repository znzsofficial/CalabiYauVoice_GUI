package com.nekolaska.calabiyau.feature.wiki.hub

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
                    Icon(Icons.Outlined.StarBorder, "收藏与最近浏览", modifier = Modifier.size(20.dp))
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
            if (favorite) "取消收藏${entry.title}" else "收藏${entry.title}",
            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (tonal) {
        WikiTonalAction(onClick = toggle, label = if (favorite) "取消收藏" else "收藏", content = icon)
    } else {
        IconButton(onClick = toggle, content = icon)
    }
    if (full) AlertDialog(
        shape = AppShapes.dialog,
        onDismissRequest = { full = false },
        title = { Text("收藏已满") },
        text = { Text("收藏上限为 $MAX_WIKI_FAVORITES 条。取消部分收藏后可继续添加。", style = MaterialTheme.typography.bodyMedium.tacticalTabular()) },
        confirmButton = { TextButton(onClick = { full = false }) { Text("确定") } }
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
        WikiListTabs(listOf("收藏", "最近浏览"), tab, colors.surfaceContainerLow) { tab = it }
        key(tab) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).weight(1f, fill = false),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (entries.isEmpty()) item {
                    CatalogEmptyResults(message = if (recent) "暂无浏览记录" else "暂无收藏")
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
                                Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text(entry.category, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            WikiFavoriteButton(library, entry) { entry in entries }
                            if (recent) IconButton(onClick = { library.forget(entry) }) {
                                Icon(Icons.Outlined.DeleteOutline, "从最近浏览移除${entry.title}", tint = colors.onSurfaceVariant)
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
            if (recent && entries.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text("清空记录") }
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = onDismiss) { Text("关闭") }
        }
        if (confirmClear) AlertDialog(
            shape = AppShapes.dialog,
            onDismissRequest = { confirmClear = false },
            title = { Text("清空浏览记录？") },
            text = { Text("将删除本机的全部浏览记录，不影响收藏和搜索历史。") },
            confirmButton = {
                TextButton(onClick = { library.clearHistory(); confirmClear = false }) { Text("清空", color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } }
        )
    }
}
