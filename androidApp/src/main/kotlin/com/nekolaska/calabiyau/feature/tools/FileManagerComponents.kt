package com.nekolaska.calabiyau.feature.tools

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.media.AudioPlayButton
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextColors
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import java.io.File

@Composable
internal fun DirectoryPickerBanner(
    config: FileManagerDirectoryPickerConfig,
    currentDir: File,
    selectedFiles: List<File>,
    enabled: Boolean,
    onPickCurrentDirectory: () -> Unit,
    onPickSelectedFiles: () -> Unit
) {
    val strings = LocalResources.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.xSmall, vertical = AppSpacing.small),
        shape = AppShapes.card,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.cardContent),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(config.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                config.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                shape = AppShapes.sectionIcon,
                color = MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                Text(
                    currentDir.absolutePath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (config.pickMode == FileManagerPickerMode.FILES && config.allowMultiSelect) {
                Text(
                    text = if (selectedFiles.isEmpty()) strings.getString(R.string.ui_no_files_selected) else strings.getString(R.string.ui_files_chosen, selectedFiles.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            when (config.pickMode) {
                FileManagerPickerMode.DIRECTORY -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                    ) {
                        FilledTonalButton(
                            onClick = onPickCurrentDirectory,
                            enabled = enabled,
                            shape = AppShapes.capsule,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(config.actionLabel ?: strings.getString(R.string.ui_use_this_folder))
                        }
                        config.systemPickerLabel?.let { label ->
                            OutlinedButton(
                                onClick = { config.onOpenSystemPicker?.invoke() },
                                enabled = config.onOpenSystemPicker != null,
                                shape = AppShapes.capsule,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(label)
                            }
                        }
                    }
                }
                FileManagerPickerMode.FILES -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                    ) {
                        FilledTonalButton(
                            onClick = onPickSelectedFiles,
                            enabled = enabled && selectedFiles.isNotEmpty() && (config.allowMultiSelect || selectedFiles.size == 1),
                            shape = AppShapes.capsule,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (config.allowMultiSelect) {
                                    strings.getString(R.string.ui_confirm_files, selectedFiles.size)
                                } else {
                                    config.actionLabel ?: strings.getString(R.string.ui_use_this_folder)
                                }
                            )
                        }
                        config.systemPickerLabel?.let { label ->
                            OutlinedButton(
                                onClick = { config.onOpenSystemPicker?.invoke() },
                                enabled = config.onOpenSystemPicker != null,
                                shape = AppShapes.capsule,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(label)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────── 子组件 ───────────────────────

@Composable
internal fun LocalAudioMiniBar() {
    val strings = LocalResources.current
    val source by AudioPlayerManager.playingSource
    val isPlaying by AudioPlayerManager.isPlaying
    val localFile = source?.let(::File)?.takeIf { it.isAbsolute } ?: return

    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)
        ) {
            Icon(Icons.Outlined.AudioFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(
                    if (isPlaying) strings.getString(R.string.ui_playing) else strings.getString(R.string.ui_local_audio),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(localFile.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = { AudioPlayerManager.stop() }) {
                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(AppSizes.iconSmall))
                Spacer(Modifier.width(AppSpacing.xSmall))
                Text(strings.getString(R.string.ui_stop))
            }
        }
    }
}

@Composable
internal fun FileListSkeleton() = ShimmerGroup {
    val loading = LocalResources.current.getString(R.string.core_ui_loading)
    LazyColumn(
        modifier = Modifier.fillMaxSize().semantics { contentDescription = loading },
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = AppSpacing.medium, vertical = AppSpacing.xSmall),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
    ) {
        items(7) { index ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp)
                    .padding(horizontal = AppSpacing.large, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShimmerBox(Modifier.size(44.dp), shape = AppShapes.chip)
                Spacer(Modifier.width(AppSpacing.iconGap))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    ShimmerBox(Modifier.fillMaxWidth(if (index % 2 == 0) 0.72f else 0.55f).height(AppSizes.iconXSmall))
                    ShimmerBox(Modifier.fillMaxWidth(0.4f).height(AppSpacing.large))
                }
                Spacer(Modifier.width(48.dp))
            }
        }
    }
}

@Composable
internal fun FileListItem(
    file: File,
    directory: Boolean,
    metadata: String,
    showMore: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit = {}
) {
    val strings = LocalResources.current
    val isAudio = !directory && file.isAudioFile()
    val isThisPlaying by remember {
        derivedStateOf {
            AudioPlayerManager.playingSource.value == file.absolutePath &&
                    AudioPlayerManager.isPlaying.value
        }
    }

    val backgroundColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        isThisPlaying -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
        else -> MaterialTheme.colorScheme.surface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.chip)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        color = backgroundColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.large, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 多选模式显示勾选框
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.size(44.dp)
                )
            } else if (isAudio) {
                AudioPlayButton(
                    source = file.absolutePath,
                    size = 44
                )
            } else {
                FileIcon(file, size = 44, directory = directory)
            }
            Spacer(Modifier.width(AppSpacing.iconGap))
            Column(Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (directory) FontWeight.Medium else FontWeight.Normal
                )
                Text(
                    text = metadata,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTextColors.muted,
                    maxLines = 1
                )
            }
            // 多选模式下隐藏更多操作按钮
            if (!isSelectionMode && showMore) {
                IconButton(onClick = onMoreClick) {
                    Icon(
                        Icons.Default.MoreVert, strings.getString(R.string.ui_actions),
                        modifier = Modifier.size(AppSizes.iconSmall),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun FileIcon(file: File, size: Int, directory: Boolean) {
    if (directory) {
        Surface(
            modifier = Modifier.size(size.dp),
            shape = AppShapes.chip,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Folder, null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size((size * 0.5).dp)
                )
            }
        }
    } else if (file.isImageFile()) {
        AsyncImage(
            model = file,
            contentDescription = null,
            modifier = Modifier
                .size(size.dp)
                .clip(AppShapes.chip),
            contentScale = ContentScale.Crop
        )
    } else if (file.isApkFile()) {
        Surface(
            modifier = Modifier.size(size.dp),
            shape = AppShapes.chip,
            color = MaterialTheme.colorScheme.tertiaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.InstallMobile, null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size((size * 0.5).dp)
                )
            }
        }
    } else {
        Surface(
            modifier = Modifier.size(size.dp),
            shape = AppShapes.chip,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    getFileIcon(file), null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size((size * 0.5).dp)
                )
            }
        }
    }
}

@Composable
internal fun FileActionItem(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.chip,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(AppSpacing.sectionGap))
            Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
        }
    }
}

internal fun File.isImageFile(): Boolean {
    val ext = extension.lowercase()
    return ext in listOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
}

internal fun File.isAudioFile(): Boolean {
    val ext = extension.lowercase()
    return ext in listOf("ogg", "mp3", "wav", "flac", "m4a", "aac")
}

private fun File.isVideoFile(): Boolean {
    val ext = extension.lowercase()
    return ext in listOf("mp4", "mkv", "avi", "mov", "webm")
}

private fun getFileIcon(file: File): ImageVector {
    return when {
        file.isApkFile() -> Icons.Outlined.InstallMobile
        file.isAudioFile() -> Icons.Outlined.AudioFile
        file.isVideoFile() -> Icons.Outlined.VideoFile
        file.isImageFile() -> Icons.Outlined.Image
        else -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }
}
