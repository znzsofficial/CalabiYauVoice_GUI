package com.nekolaska.calabiyau.feature.download

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.media.AudioPlayButton
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalSelectionRow
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular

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
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onInvertSelection: () -> Unit,
    isActive: () -> Boolean = { true }
) {
    val strings = LocalResources.current
    var previewImage by remember(results) { mutableStateOf<Pair<String, String>?>(null) }

    if (results.isEmpty()) {
        LazyColumn(contentPadding = downloadListPadding(bottom = bottomContentPadding)) {
            item {
                TacticalEmptyResults(
                    message = if (hasSearched) strings.getString(R.string.ui_no_matching_wiki_files_try_another_keyword)
                    else strings.getString(R.string.ui_enter_a_keyword_to_find_wiki_files)
                )
            }
        }
        return
    }
    val visible = isActive()
    val playbackOwner = rememberFilePreviewOwner(results, visible)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = downloadListPadding(bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
    ) {
        item(key = "file-search-heading") {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                TacticalSectionHeader(title = strings.getString(R.string.ui_search_results), countText = strings.getString(R.string.ui_file_count, results.size))
                FileBulkActions(
                    allSelected = selectedUrls.size == results.size,
                    onSelectAll = onSelectAll,
                    onClear = onClearSelection,
                    onInvert = onInvertSelection,
                    isActive = isActive
                )
            }
        }
        items(results, key = { it.second }, contentType = { "file" }) { [name, url] ->
            FileItem(
                name = name,
                url = url,
                isSelected = url in selectedUrls,
                onToggle = { onToggle(url) },
                onPreview = { if (isActive()) previewImage = name to url },
                playbackOwner = playbackOwner,
                isActive = isActive
            )
        }
    }

    previewImage?.takeIf { visible }?.let { [name, url] ->
        DownloadImagePreview(model = url, name = name, onDismiss = { previewImage = null })
    }
}

/** Owned by the screen's bottomBar so content, toolbar and Snackbar share its measured height. */
@Composable
internal fun FileSearchDownloadBar(selectedCount: Int, enabled: Boolean, onDownload: () -> Unit) {
    val strings = LocalResources.current
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            HorizontalDivider(color = TacticalStyle.dividerColor())
            Button(
                onClick = onDownload,
                modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap)
                    .heightIn(min = 48.dp),
                enabled = enabled,
                shape = TacticalStyle.tileShape
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(AppSizes.iconSmall))
                Spacer(Modifier.width(AppSpacing.itemGap))
                Text(strings.getString(R.string.ui_download_files, selectedCount), style = MaterialTheme.typography.labelLarge.tacticalTabular())
            }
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
    val kind = downloadFileKind(url)
    val enabled = isActive()
    val toggle = { if (isActive()) onToggle() }
    if (kind != DownloadFileKind.IMAGE && kind != DownloadFileKind.AUDIO) {
        TacticalSelectionRow(
            title = name,
            selected = isSelected,
            onClick = toggle,
            enabled = enabled,
            multiple = true,
            leading = { DownloadFileGlyph(name = name, highlighted = isSelected) }
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    TacticalCard(
        compact = true,
        highlighted = isSelected,
        containerColor = if (isSelected) colors.primaryContainer else colors.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (kind == DownloadFileKind.IMAGE) {
                FileThumbnail(name = name, url = url, enabled = enabled, onPreview = onPreview)
            } else {
                AudioPlayButton(
                    source = url,
                    size = 52, // The shared button insets its touch control by 4dp.
                    owner = playbackOwner,
                    isActive = { playbackOwner.resumed && isActive() }
                )
            }
            Row(
                modifier = Modifier.weight(1f).heightIn(min = 60.dp)
                    .toggleable(value = isSelected, role = Role.Checkbox, enabled = enabled, onValueChange = { toggle() })
                    .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                Text(
                    text = name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) colors.onPrimaryContainer else colors.onSurface
                )
                Checkbox(checked = isSelected, onCheckedChange = null, enabled = enabled)
            }
        }
    }
}

@Composable
private fun FileThumbnail(name: String, url: String, enabled: Boolean, onPreview: () -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    var loaded by remember(url) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.size(48.dp)
            .clip(TacticalStyle.iconFrameShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onPreview),
        shape = TacticalStyle.iconFrameShape,
        color = colors.surfaceContainerHigh,
        border = TacticalStyle.tileBorder()
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (!loaded) {
                Icon(
                    Icons.Outlined.Image,
                    contentDescription = null,
                    modifier = Modifier.size(AppSizes.iconMedium),
                    tint = colors.onSurfaceVariant
                )
            }
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { loaded = false }
            )
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd).size(18.dp),
                shape = TacticalStyle.pillShape,
                color = colors.inverseSurface,
                contentColor = colors.inverseOnSurface
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Outlined.ZoomIn,
                        contentDescription = strings.getString(R.string.ui_preview, name),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

private enum class DownloadFileKind(val icon: ImageVector) {
    IMAGE(Icons.Outlined.Image),
    AUDIO(Icons.Outlined.AudioFile),
    VIDEO(Icons.Outlined.Movie),
    OTHER(Icons.AutoMirrored.Outlined.InsertDriveFile)
}

private fun downloadFileKind(nameOrUrl: String): DownloadFileKind = when (nameOrUrl.substringAfterLast('.', "").lowercase()) {
    "png", "jpg", "jpeg", "webp", "gif" -> DownloadFileKind.IMAGE
    "ogg", "mp3", "wav", "flac", "m4a", "aac" -> DownloadFileKind.AUDIO
    "mp4", "webm", "mov", "mkv" -> DownloadFileKind.VIDEO
    else -> DownloadFileKind.OTHER
}

@Composable
internal fun DownloadFileGlyph(name: String, highlighted: Boolean = false) {
    TacticalFramedIcon(
        icon = downloadFileKind(name).icon,
        size = TacticalStyle.compactIconFrameSize,
        iconSize = AppSizes.iconSmall,
        highlighted = highlighted
    )
}

@Composable
internal fun FileSelectionSheet(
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
    error: LookupIssue? = null,
    onRetry: () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    isActive: () -> Boolean = { true }
) {
    val strings = LocalResources.current
    var previewImage by remember(categoryName, files) { mutableStateOf<Pair<String, String>?>(null) }
    var searchKeyword by remember(categoryName) { mutableStateOf("") }

    val filteredFiles = remember(files, searchKeyword) {
        if (searchKeyword.isBlank()) files
        else files.filter { [name, _] -> name.contains(searchKeyword, ignoreCase = true) }
    }
    val visible = isActive()
    val playbackOwner = rememberFilePreviewOwner(categoryName, filteredFiles, visible, isLoading, error)
    val dismiss = {
        if (isActive() && playbackOwner.resumed) {
            playbackOwner.stop()
            onDismiss()
        }
    }

    val canConfirm = !isLoading && error == null
    val displayName = categoryDisplayName(categoryName)
    val voiceCategory = displayName.trimEnd().endsWith("语音")
    val languageTargets = remember(files) {
        listOf("CN" to strings.getString(R.string.ui_cn), "JP" to strings.getString(R.string.ui_jp), "EN" to strings.getString(R.string.ui_en)).mapNotNull { [language, label] ->
            val urls = files.filter { [name, _] ->
                val upperName = name.uppercase()
                upperName.endsWith(language) || upperName.contains("$language.")
            }.map { it.second }
            if (urls.isEmpty()) null else label to urls
        }
    }

    WikiSheetFrame(onDismiss = dismiss) {
        snackbarHost()
        DownloadSelectionContent(
            heightFraction = 0.92f,
            footer = if (!isLoading && error != null) null else {
                {
                    DownloadSelectionFooter(
                        label = strings.getString(R.string.ui_confirm_count, selectedUrls.size),
                        icon = Icons.Filled.Check,
                        enabled = visible && playbackOwner.resumed && canConfirm,
                        onClick = {
                            if (canConfirm && isActive() && playbackOwner.resumed) {
                                playbackOwner.stop()
                                onConfirm()
                            }
                        }
                    )
                }
            }
        ) {
            item(key = "manual-file-heading") {
                DownloadSelectionHeader(
                    title = displayName,
                    icon = Icons.Outlined.FolderOpen,
                    count = if (canConfirm && files.isNotEmpty()) strings.getString(R.string.ui_files_selected, selectedUrls.size, files.size) else null,
                    trailing = {
                        IconButton(onClick = dismiss, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = strings.getString(R.string.ui_close_file_picker))
                        }
                    }
                )
            }
            when {
                isLoading -> item {
                    DownloadLookupProgress(strings.getString(R.string.ui_loading_files))
                }
                error != null -> item {
                    WikiListGroupError(
                        message = error.render(strings),
                        loading = false,
                        title = strings.getString(R.string.ui_could_not_load_category_files),
                        retryLabel = strings.getString(R.string.ui_retry_load),
                        tactical = true,
                        onRetry = { if (isActive()) onRetry() }
                    )
                }
                files.isEmpty() -> item {
                    TacticalEmptyResults(
                        message = if (voiceCategory) strings.getString(R.string.ui_no_audio_files_available) else strings.getString(R.string.ui_no_files_available_in_this_category)
                    )
                }
                else -> {
                    item(key = "manual-file-search") {
                        SearchBar(
                            keyword = searchKeyword,
                            onKeywordChange = { searchKeyword = it },
                            onClear = { searchKeyword = "" },
                            isSearching = false,
                            placeholder = strings.getString(R.string.ui_filter_by_file_name)
                        )
                    }
                    item(key = "manual-file-actions") {
                        // Search narrows rows only; all bulk commands still address the full category.
                        FileBulkActions(
                            allSelected = selectedUrls.size == files.size,
                            onSelectAll = onSelectAll,
                            onClear = onClear,
                            onInvert = onInvert,
                            isActive = isActive,
                            more = {
                                languageTargets.forEach { [label, targets] ->
                                    val languageSelected = targets.all { it in selectedUrls }
                                    TacticalFilterChip(
                                        label = label,
                                        selected = languageSelected,
                                        enabled = visible,
                                        onClick = {
                                            if (isActive()) {
                                                targets.forEach { url ->
                                                    if (languageSelected || url !in selectedUrls) onToggle(url)
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        )
                    }
                    if (filteredFiles.isEmpty()) {
                        item {
                            TacticalEmptyResults(
                                message = strings.getString(R.string.ui_no_matching_files_in_this_category),
                                actionLabel = strings.getString(R.string.ui_clear_search),
                                onClear = { searchKeyword = "" }
                            )
                        }
                    } else {
                        items(filteredFiles, key = { it.second }, contentType = { "file" }) { [name, url] ->
                            FileItem(
                                name = name,
                                url = url,
                                isSelected = url in selectedUrls,
                                onToggle = { onToggle(url) },
                                onPreview = { if (isActive()) previewImage = name to url },
                                playbackOwner = playbackOwner,
                                isActive = isActive
                            )
                        }
                    }
                }
            }
        }
    }

    previewImage?.takeIf { visible }?.let { [name, url] ->
        DownloadImagePreview(model = url, name = name, onDismiss = { previewImage = null })
    }
}

@Composable
private fun FileBulkActions(
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onInvert: () -> Unit,
    isActive: () -> Boolean,
    more: @Composable FlowRowScope.() -> Unit = {}
) {
    val strings = LocalResources.current
    val enabled = isActive()
    val setAll = if (allSelected) onClear else onSelectAll
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
    ) {
        TacticalFilterChip(
            label = if (allSelected) strings.getString(R.string.ui_deselect_all) else strings.getString(R.string.ui_select_all),
            selected = allSelected,
            enabled = enabled,
            onClick = { if (isActive()) setAll() }
        )
        TacticalFilterChip(
            label = strings.getString(R.string.ui_invert_selection),
            selected = false,
            enabled = enabled,
            onClick = { if (isActive()) onInvert() }
        )
        more()
    }
}

internal fun downloadListPadding(bottom: Dp = AppSpacing.itemGap) = PaddingValues(
    start = AppSpacing.screen, end = AppSpacing.screen,
    top = AppSpacing.itemGap, bottom = bottom
)

/** Keep the action visible while the entire sheet header and list can scroll above it. */
@Composable
internal fun DownloadSelectionContent(
    heightFraction: Float,
    footer: (@Composable () -> Unit)?,
    content: LazyListScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight(heightFraction)) {
        // Very short windows can scroll to the action instead of having it take up the whole viewport.
        val pinFooter = maxHeight >= 160.dp
        Column(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = downloadListPadding(),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                content()
                if (!pinFooter && footer != null) item(key = "selection-footer") { footer() }
            }
            if (pinFooter && footer != null) footer()
        }
    }
}

@Composable
internal fun DownloadSelectionHeader(
    title: String,
    icon: ImageVector,
    count: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
    ) {
        TacticalFramedIcon(icon, highlighted = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (count != null) {
                Text(count, style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun DownloadSelectionFooter(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = TacticalStyle.dividerColor())
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            shape = TacticalStyle.tileShape,
            modifier = Modifier.align(Alignment.End).padding(horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap)
                .heightIn(min = 48.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(AppSizes.iconSmall))
            Spacer(Modifier.width(AppSpacing.itemGap))
            Text(label, style = MaterialTheme.typography.labelLarge.tacticalTabular())
        }
    }
}

@Composable
internal fun DownloadLookupProgress(message: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            message,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
