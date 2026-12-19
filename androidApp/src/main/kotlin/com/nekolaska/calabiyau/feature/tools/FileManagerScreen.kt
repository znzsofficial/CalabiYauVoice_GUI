package com.nekolaska.calabiyau.feature.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.FullscreenImageDialog
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.ZoomableImage
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import java.io.File

data class FileManagerDirectoryPickerConfig(
    val title: String,
    val description: String,
    val actionLabel: String? = null,
    val pickMode: FileManagerPickerMode = FileManagerPickerMode.DIRECTORY,
    val allowMultiSelect: Boolean = true,
    val systemPickerLabel: String? = null,
    val onOpenSystemPicker: (() -> Unit)? = null
)

/**
 * 内置文件管理器，支持：
 * - 浏览保存目录下的文件和子文件夹
 * - 预览图片 / 打开文件
 * - 重命名、删除、分享
 * - 返回上级目录
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileManagerScreen(
    rootPath: String,
    onBack: () -> Unit,
    initialPath: String? = null,
    directoryPickerConfig: FileManagerDirectoryPickerConfig? = null,
    onDirectoryPicked: ((File) -> Unit)? = null,
    onFilesPicked: ((List<File>) -> Unit)? = null
) {
    val strings = LocalResources.current
    val context = LocalContext.current
    val showSnack = rememberSnackbarLauncher()
    val pickerConfig = directoryPickerConfig
    val isPickerMode = pickerConfig != null
    val state = remember(rootPath, initialPath, pickerConfig?.pickMode, pickerConfig?.allowMultiSelect) {
        val root = File(rootPath).absoluteFile.normalize()
        val initial = initialManagedDirectory(root, initialPath)
        FileManagerState(root, initial, pickerConfig?.pickMode, pickerConfig?.allowMultiSelect == true)
    }
    val submit = fileManagerEffects(state, onDirectoryPicked, onFilesPicked, showSnack)
    val rootDir = state.root
    val readRequest = state.request
    val currentDir = readRequest.directory
    val directoryError = state.error
    val isLoading = state.loading
    val isMutating = state.busy
    val entries = state.snapshot?.entries.orEmpty()
    val metadataByPath = state.snapshot?.metadata.orEmpty()
    val isSelectionMode = state.selection != null
    val selectedFiles = state.selection.orEmpty()
    val selectedFileObjects = remember(state.snapshot, selectedFiles) {
        entries.filter { !it.directory && it in selectedFiles }.map { it.file }
    }
    val eligibleFiles = remember(state.snapshot, isPickerMode) { selectableManagedFiles(entries, isPickerMode) }
    var gallery by remember(state, currentDir) { mutableStateOf<File?>(null) }

    // 离开文件管理器时停止音频播放
    DisposableEffect(Unit) {
        onDispose { AudioPlayerManager.stop() }
    }

    fun click(entry: ManagedFileEntry, longPress: Boolean) {
        if (state.request !== readRequest) return
        val file = entry.file
        when (state.click(entry, longPress)) {
            FileClick.Handled -> Unit
            FileClick.FileRequired -> showSnack(strings.getString(R.string.ui_select_a_file_instead_of_a_folder))
            FileClick.DirectoryRequired -> showSnack(strings.getString(R.string.ui_selecting_a_save_folder))
            FileClick.Pick -> submit(state.pick(readRequest, entry))
            FileClick.Open -> when {
                file.isImageFile() -> gallery = file
                file.isAudioFile() -> AudioPlayerManager.play(file.absolutePath)
                else -> openFile(context, file, showSnack)
            }
        }
    }

    val isAtRoot = currentDir == rootDir
    BackHandler(enabled = isSelectionMode) { state.clearSelection() }
    BackHandler(enabled = !isAtRoot && !isSelectionMode) { state.up() }
    BackHandler(enabled = isAtRoot && !isSelectionMode) { onBack() }

    Scaffold(
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    title = {
                        Text(strings.getString(R.string.ui_items_selected, selectedFiles.size), style = AppTextStyles.topBarTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        FilledTonalIconButton(onClick = { state.clearSelection() }) {
                            Icon(Icons.Default.Close, strings.getString(R.string.ui_exit_selection))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    actions = {
                        val allSelected = selectedFiles.size == eligibleFiles.size && eligibleFiles.isNotEmpty()
                        IconButton(
                            onClick = { state.toggleAll() },
                            enabled = !isLoading && !isMutating && eligibleFiles.isNotEmpty()
                        ) {
                            Icon(
                                if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                                if (allSelected) strings.getString(R.string.ui_deselect_all) else strings.getString(R.string.ui_select_all)
                            )
                        }
                        if (!isPickerMode) {
                            val shareableFiles = selectedFileObjects
                            IconButton(
                                onClick = { shareFiles(context, shareableFiles, showSnack) },
                                enabled = shareableFiles.isNotEmpty() && state.ready
                            ) {
                                Icon(Icons.Outlined.Share, strings.getString(R.string.ui_share_selected))
                            }
                            IconButton(
                                onClick = { state.ask(FileAction.BatchDelete) },
                                enabled = selectedFiles.isNotEmpty() && state.ready
                            ) {
                                Icon(
                                    Icons.Outlined.Delete, strings.getString(R.string.ui_delete_selected),
                                    tint = if (selectedFiles.isNotEmpty() && state.ready) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                )
                            }
                        }
                    }
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        BackNavButton(onClick = {
                            if (!isAtRoot) {
                                state.up()
                            } else {
                                onBack()
                            }
                        })
                    },
                    title = {
                        Column {
                            Text(
                                text = when {
                                    pickerConfig != null && isAtRoot -> pickerConfig.title
                                    isAtRoot -> strings.getString(R.string.drawer_files)
                                    else -> currentDir.name
                                },
                                style = AppTextStyles.topBarTitle,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = (when {
                                    directoryError != null -> strings.getString(R.string.ui_could_not_read_files)
                                    isLoading -> strings.getString(R.string.ui_reading_folder)
                                    else -> strings.getString(R.string.ui_item_count, entries.size)
                                }) + if (!isAtRoot) ", ${
                                    currentDir.relativePathWithin(rootDir).orEmpty()
                                }" else "",
                                style = AppTextStyles.topBarSubtitle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { state.refresh() }, enabled = !isLoading && !isMutating) {
                            Icon(Icons.Default.Refresh, strings.getString(R.string.ui_refresh_files))
                        }
                    }
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            if (isMutating) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (pickerConfig != null) {
                DirectoryPickerBanner(
                    config = pickerConfig,
                    currentDir = currentDir,
                    selectedFiles = selectedFileObjects,
                    enabled = state.ready,
                    onPickCurrentDirectory = { submit(state.pick(readRequest)) },
                    onPickSelectedFiles = { submit(state.pick(readRequest)) }
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    isLoading -> {
                        FileListSkeleton()
                    }
                    directoryError != null -> {
                        WikiErrorCard(
                            message = directoryError,
                            loading = false,
                            title = strings.getString(R.string.ui_cannot_read_this_folder),
                            supportingText = strings.getString(R.string.ui_check_that_the_folder_exists_and_the),
                            modifier = Modifier.align(Alignment.Center).verticalScroll(rememberScrollState())
                                .padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small),
                            retryLabel = strings.getString(R.string.ui_retry_folder),
                            onRetry = {
                                if (state.request === readRequest && !state.busy) state.refresh()
                            }
                        )
                    }
                    entries.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Surface(
                                    modifier = Modifier.size(80.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.FolderOpen, null,
                                            modifier = Modifier.size(36.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(AppSpacing.sectionGap))
                                Text(
                                    strings.getString(R.string.ui_empty_folder),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = AppSpacing.medium, vertical = AppSpacing.xSmall),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
                        ) {
                            items(entries, key = { it.file.absolutePath }) { entry ->
                                val file = entry.file
                                val isSelected = entry in selectedFiles
                                FileListItem(
                                    file = file,
                                    directory = entry.directory,
                                    metadata = metadataByPath[file.absolutePath].orEmpty(),
                                    showMore = !isPickerMode && !isMutating,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = isSelected,
                                    onClick = { click(entry, false) },
                                    onLongClick = { click(entry, true) },
                                    onMoreClick = { if (state.request === readRequest) state.openMenu(entry) }
                                )
                            }
                        }
                    }
                }
            }
            LocalAudioMiniBar()
        }
    }

    state.menu?.let { menu ->
        FileManagerMenu(state, menu, showSnack) { gallery = it }
    }
    state.confirmation?.let { dialog ->
        FileManagerConfirmation(state, dialog, submit)
    }
    gallery?.let { image ->
        FileManagerGallery(image, entries, metadataByPath) { gallery = null }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileManagerMenu(
    state: FileManagerState,
    menu: ManagedFileEntry,
    showSnack: (String) -> Unit,
    onPreview: (File) -> Unit
) {
    val strings = LocalResources.current
    val context = LocalContext.current
    val metadataByPath = state.snapshot?.metadata.orEmpty()
    val file = menu.file
    val directory = menu.directory
    fun menuAction(action: () -> Unit): () -> Unit = {
        if (state.ready && state.menu == menu && state.confirmation == null) action()
    }
    ModalBottomSheet(
        onDismissRequest = { state.closeMenu() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = AppShapes.sheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // ModalBottomSheet already consumes its default bottom safe inset.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.medium)
                .padding(bottom = AppSpacing.screen)
        ) {
            // 文件信息头
            Row(
                modifier = Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.medium),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FileIcon(file, size = 48, directory = directory)
                Spacer(Modifier.width(AppSpacing.sectionGap))
                Column(Modifier.weight(1f)) {
                    Text(
                        file.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        metadataByPath[file.absolutePath].orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(AppSpacing.itemGap))
            HorizontalDivider(modifier = Modifier.padding(horizontal = AppSpacing.medium))
            Spacer(Modifier.height(AppSpacing.itemGap))

            // 打开
            if (!directory) {
                FileActionItem(
                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                    label = strings.getString(R.string.ui_open),
                    onClick = menuAction {
                        openFile(context, file, showSnack)
                        state.closeMenu()
                    }
                )
            }

            // 预览（仅图片）
            if (!directory && file.isImageFile()) {
                FileActionItem(
                    icon = Icons.Outlined.Image,
                    label = strings.getString(R.string.ui_preview_action),
                    onClick = menuAction {
                        onPreview(file)
                        state.closeMenu()
                    }
                )
            }

            // 播放（仅音频）
            if (!directory && file.isAudioFile()) {
                val isThisPlaying = AudioPlayerManager.playingSource.value == file.absolutePath &&
                        AudioPlayerManager.isPlaying.value
                FileActionItem(
                    icon = if (isThisPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    label = if (isThisPlaying) strings.getString(R.string.ui_stop_playback) else strings.getString(R.string.ui_play),
                    onClick = menuAction {
                        if (isThisPlaying) {
                            AudioPlayerManager.stop()
                        } else {
                            AudioPlayerManager.play(file.absolutePath)
                        }
                        state.closeMenu()
                    }
                )
            }

            // 分享
            if (!directory) {
                FileActionItem(
                    icon = Icons.Outlined.Share,
                    label = strings.getString(R.string.ui_share),
                    onClick = menuAction {
                        shareFile(context, file, showSnack)
                        state.closeMenu()
                    }
                )
            }

            // 重命名
            FileActionItem(
                icon = Icons.Outlined.Edit,
                label = strings.getString(R.string.ui_rename),
                onClick = menuAction {
                    state.ask(FileAction.Rename)
                }
            )

            // 删除
            FileActionItem(
                icon = Icons.Outlined.Delete,
                label = strings.getString(R.string.ui_delete),
                tint = MaterialTheme.colorScheme.error,
                onClick = menuAction {
                    state.ask(FileAction.Delete)
                }
            )
        }
    }
}

@Composable
private fun FileManagerConfirmation(
    state: FileManagerState,
    dialog: FileConfirmation,
    submit: (FileOperation?) -> Unit
) {
    val strings = LocalResources.current
    val isMutating = state.busy
    if (dialog.action == FileAction.Rename) {
        val file = dialog.targets.single().file
        var newName by remember(dialog) { mutableStateOf(file.name) }
        val nameError = when {
            newName.isBlank() -> strings.getString(R.string.ui_enter_a_name)
            !validManagedFileName(newName) -> strings.getString(R.string.ui_names_cannot_be_or_or_contain_slashes)
            else -> state.renameError
        }
        val dismissRename = { if (!isMutating) state.dismiss(dialog) }
        AlertDialog(
            onDismissRequest = dismissRename,
            title = { Text(strings.getString(R.string.ui_rename)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it; state.clearRenameError() },
                    label = { Text(strings.getString(R.string.ui_new_name)) },
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    singleLine = true,
                    isError = nameError != null,
                    supportingText = nameError?.let { message -> { Text(message) } },
                    enabled = !isMutating,
                    shape = smoothCornerShape(16.dp)
                )
            },
            shape = AppShapes.dialog,
            confirmButton = {
                FilledTonalButton(
                    onClick = { submit(state.confirm(dialog, newName)) },
                    enabled = validManagedFileName(newName) && newName != file.name && state.ready
                ) { Text(if (isMutating) strings.getString(R.string.ui_working) else strings.getString(R.string.ui_ok)) }
            },
            dismissButton = {
                TextButton(onClick = dismissRename, enabled = !isMutating) { Text(strings.getString(R.string.cancel)) }
            }
        )
    }

    // ── 删除确认对话框 ──
    if (dialog.action == FileAction.Delete) {
        val file = dialog.targets.single().file
        AlertDialog(
            onDismissRequest = { state.dismiss(dialog) },
            title = { Text(strings.getString(R.string.ui_delete_item)) },
            text = {
                Text(
                    if (dialog.targets.single().directory) strings.getString(R.string.ui_delete_folder, file.name)
                    else strings.getString(R.string.ui_delete_file, file.name),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            shape = AppShapes.dialog,
            confirmButton = {
                FilledTonalButton(
                    onClick = { submit(state.confirm(dialog)) },
                    enabled = state.ready,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) { Text(strings.getString(R.string.ui_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { state.dismiss(dialog) }) { Text(strings.getString(R.string.cancel)) }
            }
        )
    }

    // ── 批量删除确认对话框 ──
    if (dialog.action == FileAction.BatchDelete) {
        val count = dialog.targets.size
        val folderCount = dialog.targets.count { it.directory }
        AlertDialog(
            onDismissRequest = { state.dismiss(dialog) },
            title = { Text(strings.getString(R.string.ui_delete_selected_items)) },
            text = {
                Text(
                    buildString {
                        append(strings.getString(R.string.ui_delete_many, count, folderCount, count - folderCount))
                        if (folderCount > 0) append("\n\n").append(strings.getString(R.string.ui_folder_warning))
                    },
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            shape = AppShapes.dialog,
            confirmButton = {
                FilledTonalButton(
                    onClick = { submit(state.confirm(dialog)) },
                    enabled = state.ready,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) { Text(strings.getString(R.string.ui_delete_count, count)) }
            },
            dismissButton = {
                TextButton(onClick = { state.dismiss(dialog) }) { Text(strings.getString(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun FileManagerGallery(
    image: File,
    entries: List<ManagedFileEntry>,
    metadataByPath: Map<String, String>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalResources.current
    val galleryImages = remember(entries) { managedGalleryFiles(entries) }
    val galleryInitialIndex = galleryImages.indexOf(image)
    if (galleryInitialIndex < 0) {
        LaunchedEffect(image) { onDismiss() }
    } else {
        val pagerState = rememberPagerState(
            initialPage = galleryInitialIndex,
            pageCount = { galleryImages.size }
        )
        val currentFile = galleryImages.getOrNull(pagerState.currentPage)

        FullscreenImageDialog(onDismiss = onDismiss) {
            val galleryMessage = rememberSnackbarLauncher()
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(AppSpacing.medium),
                shape = AppShapes.dialog,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(Modifier.padding(AppSpacing.large)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = currentFile?.name ?: "",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pagerState.currentPage + 1} / ${galleryImages.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            if (currentFile != null) {
                                IconButton(onClick = { shareFile(context, currentFile, galleryMessage) }) {
                                    Icon(Icons.Outlined.Share, strings.getString(R.string.ui_share), modifier = Modifier.size(AppSizes.iconMedium))
                                }
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, strings.getString(R.string.core_ui_close), modifier = Modifier.size(AppSizes.iconMedium))
                            }
                        }
                    }
                    Spacer(Modifier.height(AppSpacing.itemGap))
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        pageSpacing = AppSpacing.sectionGap
                    ) { page ->
                        val pageFile = galleryImages.getOrNull(page) ?: return@HorizontalPager
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            ZoomableImage(
                                model = pageFile,
                                contentDescription = pageFile.name,
                                loadOriginalSize = true,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(AppShapes.compactCard)
                            )
                        }
                    }
                    Spacer(Modifier.height(AppSpacing.itemGap))
                    if (currentFile != null) {
                        Text(
                            text = metadataByPath[currentFile.absolutePath].orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun File.normalizePath(): String = absolutePath.replace('\\', '/')

private fun File.relativePathWithin(rootDir: File): String? {
    val rootPath = rootDir.absoluteFile.normalizePath().trimEnd('/')
    val candidatePath = absoluteFile.normalizePath().trimEnd('/')
    // Display only. All access/mutations use canonical checks in FileManagerFileSystem on IO.
    if (candidatePath != rootPath && !candidatePath.startsWith("$rootPath/")) return null
    return candidatePath
        .removePrefix(rootPath)
        .trimStart('/')
        .takeIf { it.isNotBlank() }
}
