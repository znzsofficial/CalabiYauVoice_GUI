package com.nekolaska.calabiyau.feature.download

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.media.AudioPlayButton
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.ui.EmptyState
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.smoothCornerShape

private class FilePreviewOwner {
    var resumed by mutableStateOf(false)

    fun stop() = AudioPlayerManager.stopOwned(this)
}

@Composable
private fun rememberFilePreviewOwner(vararg keys: Any?): FilePreviewOwner {
    val owner = remember(*keys) { FilePreviewOwner() }
    LifecycleResumeEffect(owner) {
        owner.resumed = true
        onPauseOrDispose {
            owner.resumed = false
            owner.stop()
        }
    }
    return owner
}

@Composable
fun FileSearchList(
    results: List<Pair<String, String>>,
    selectedUrls: Set<String>,
    hasSearched: Boolean,
    bottomContentPadding: Dp = AppSpacing.screen,
    searchError: String? = null,
    onRetry: (() -> Unit)? = null,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onInvertSelection: () -> Unit,
    isActive: () -> Boolean = { true }
) {
    // 图片预览弹窗状态
    var previewImage by remember(results) { mutableStateOf<Pair<String, String>?>(null) }

    if (results.isEmpty()) {
        Box(Modifier.padding(bottom = bottomContentPadding)) {
            EmptyState(
                icon = Icons.Outlined.FindInPage,
                message = if (hasSearched) "未找到文件" else "按关键词搜索 Wiki 文件",
                errorMessage = if (hasSearched) searchError else null,
                onRetry = onRetry
            )
        }
        return
    }
    val visible = isActive()
    val playbackOwner = rememberFilePreviewOwner(results, visible)

    Column(Modifier.fillMaxSize()) {
        // Result header
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = smoothCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            FlowRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                Text(
                    "找到 ${results.size} 个文件",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                    val allSelected = selectedUrls.size == results.size
                    FilledTonalButton(
                        onClick = { if (allSelected) onClearSelection() else onSelectAll() },
                        shape = smoothCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Text(if (allSelected) "取消全选" else "全选", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = onInvertSelection,
                        shape = smoothCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Text("反选", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = AppSpacing.screen, end = AppSpacing.screen,
                top = AppSpacing.itemGap, bottom = bottomContentPadding
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(results, key = { it.second }) { (name, url) ->
                FileItem(
                    name = name,
                    url = url,
                    isSelected = url in selectedUrls,
                    onToggle = { onToggle(url) },
                    onPreview = { if (isActive()) previewImage = Pair(name, url) },
                    playbackOwner = playbackOwner,
                    isActive = isActive
                )
            }
        }
    }

    // 图片预览弹窗
    previewImage?.takeIf { visible }?.let { (name, url) ->
        DownloadImagePreview(
            model = url,
            name = name,
            onDismiss = { previewImage = null }
        )
    }
}

/** Owned by the screen's bottomBar so content, toolbar and Snackbar share its measured height. */
@Composable
internal fun FileSearchDownloadBar(selectedCount: Int, enabled: Boolean, onDownload: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Button(
            onClick = onDownload,
            modifier = Modifier.fillMaxWidth().padding(AppSpacing.screen).heightIn(min = 56.dp),
            enabled = enabled,
            shape = AppShapes.capsule
        ) {
            Icon(Icons.Default.Download, null)
            Spacer(Modifier.width(AppSpacing.itemGap))
            Text("下载选中文件 ($selectedCount)", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun FileItem(
    name: String,
    url: String,
    isSelected: Boolean,
    onToggle: () -> Unit,
    onPreview: () -> Unit,
    playbackOwner: FilePreviewOwner,
    isActive: () -> Boolean
) {
    val isImage = url.lowercase().let {
        it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".jpeg") ||
                it.endsWith(".webp") || it.endsWith(".gif")
    }
    val isAudio = url.lowercase().let {
        it.endsWith(".ogg") || it.endsWith(".mp3") || it.endsWith(".wav") ||
                it.endsWith(".flac") || it.endsWith(".m4a") || it.endsWith(".aac")
    }
    Card(
        onClick = onToggle,
        shape = smoothCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected)
                MaterialTheme.colorScheme.secondaryContainer
            else
                MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isImage) {
                Box {
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(smoothCornerShape(12.dp))
                            .clickable { onPreview() },
                        contentScale = ContentScale.Crop
                    )
                    // 预览图标提示
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(18.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.6f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.ZoomIn, null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.inverseOnSurface
                            )
                        }
                    }
                }
            } else if (isAudio) {
                AudioPlayButton(
                    source = url,
                    size = 48,
                    owner = playbackOwner,
                    isActive = { playbackOwner.resumed && isActive() }
                )
            } else {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = smoothCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Outlined.InsertDriveFile, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                color = if (isSelected)
                    MaterialTheme.colorScheme.onSecondaryContainer
                else
                    MaterialTheme.colorScheme.onSurface
            )
            if (isSelected) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Default.CheckCircle, null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileSelectionSheet(
    categoryName: String,
    files: List<Pair<String, String>>,
    selectedUrls: Set<String>,
    isLoading: Boolean,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onInvert: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    error: String? = null,
    onRetry: () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    isActive: () -> Boolean = { true }
) {
    var previewImage by remember(categoryName, files) { mutableStateOf<Pair<String, String>?>(null) }
    var searchKeyword by remember(categoryName) { mutableStateOf("") }

    val filteredFiles = remember(files, searchKeyword) {
        if (searchKeyword.isBlank()) files
        else files.filter { (name, _) -> name.contains(searchKeyword, ignoreCase = true) }
    }
    val visible = isActive()
    val playbackOwner = rememberFilePreviewOwner(categoryName, filteredFiles, visible, isLoading, error)
    val dismiss = {
        if (isActive() && playbackOwner.resumed) {
            playbackOwner.stop()
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = smoothCornerShape(28.dp),
        tonalElevation = 0.dp
    ) {
        snackbarHost()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(bottom = 16.dp)
        ) {
            // ── 标题区 ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = smoothCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Folder, null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = categoryDisplayName(categoryName),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isLoading && files.isNotEmpty()) {
                        Text(
                            text = "已选 ${selectedUrls.size} / ${files.size} 个文件",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FilledTonalIconButton(
                    onClick = dismiss,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Default.Close, null, modifier = Modifier.size(18.dp))
                }
            }

            // ── 搜索栏 ──
            TextField(
                value = searchKeyword,
                onValueChange = { searchKeyword = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = smoothCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent
                ),
                placeholder = { Text("搜索文件名…", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingIcon = {
                    if (searchKeyword.isNotEmpty()) {
                        IconButton(onClick = { searchKeyword = "" }) {
                            Icon(Icons.Default.Close, "清空")
                        }
                    }
                },
                singleLine = true
            )

            // ── 操作栏：全选/清空 + 语言筛选 ──
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                // 全选/清空合并为一个 FilterChip
                val allSelected = files.isNotEmpty() && selectedUrls.size == files.size
                FilterChip(
                    selected = allSelected,
                    onClick = { if (allSelected) onClear() else onSelectAll() },
                    label = { Text(if (allSelected) "取消全选" else "全选") },
                    leadingIcon = {
                        Icon(
                            if (allSelected) Icons.Default.RemoveDone else Icons.Default.DoneAll,
                            null, modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = smoothCornerShape(12.dp)
                )

                FilterChip(
                    selected = false,
                    onClick = onInvert,
                    label = { Text("反选") },
                    leadingIcon = {
                        Icon(Icons.Default.SwapHoriz, null, modifier = Modifier.size(16.dp))
                    },
                    shape = smoothCornerShape(12.dp)
                )

                // 语言快捷筛选
                listOf("CN" to "中", "JP" to "日", "EN" to "英").forEach { (lang, label) ->
                    val targets = files
                        .filter { (n, _) -> n.uppercase().let { it.endsWith(lang) || it.contains("$lang.") } }
                        .map { it.second }
                    if (targets.isNotEmpty()) {
                        val isLangSelected = targets.all { it in selectedUrls }
                        FilterChip(
                            selected = isLangSelected,
                            onClick = {
                                if (isLangSelected) {
                                    targets.forEach { onToggle(it) }
                                } else {
                                    targets.filter { it !in selectedUrls }.forEach { onToggle(it) }
                                }
                            },
                            label = { Text(label) },
                            shape = smoothCornerShape(12.dp)
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            // ── 文件列表 ──
            when {
                isLoading -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(8.dp))
                            Text("正在加载文件列表…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                error != null -> {
                    Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(error, color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = onRetry) { Text("重试加载") }
                    }
                }
                filteredFiles.isEmpty() -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                if (files.isEmpty()) Icons.Default.FolderOff else Icons.Default.SearchOff,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (files.isEmpty()) "此分类下无文件" else "无匹配结果",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredFiles, key = { it.second }) { (name, url) ->
                            FileItem(
                                name = name,
                                url = url,
                                isSelected = url in selectedUrls,
                                onToggle = { onToggle(url) },
                                onPreview = { if (isActive()) previewImage = Pair(name, url) },
                                playbackOwner = playbackOwner,
                                isActive = isActive
                            )
                        }
                    }
                }
            }

            // ── 确认按钮 ──
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (isActive() && playbackOwner.resumed) {
                        playbackOwner.stop()
                        onConfirm()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 24.dp),
                enabled = visible && playbackOwner.resumed && !isLoading && error == null,
                shape = smoothCornerShape(28.dp)
            ) {
                Icon(Icons.Default.Check, null)
                Spacer(Modifier.width(8.dp))
                Text("确认选择 (${selectedUrls.size})", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    // 图片预览弹窗
    previewImage?.takeIf { visible }?.let { (name, url) ->
        DownloadImagePreview(
            model = url,
            name = name,
            onDismiss = { previewImage = null }
        )
    }
}
