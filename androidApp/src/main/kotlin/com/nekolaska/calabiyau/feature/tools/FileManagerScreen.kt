package com.nekolaska.calabiyau.feature.tools

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import android.content.Context
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.media.AudioPlayButton
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextColors
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.FullscreenImageDialog
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.ZoomableImage
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

private data class ApkFileInfo(
    val versionName: String?,
    val versionCode: Long?
)

enum class FileManagerPickerMode {
    DIRECTORY,
    FILES
}

private data class DirectoryReadRequest(val directory: File, val generation: Int)
private class DirectoryReadFailure(val request: DirectoryReadRequest, val message: String)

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
    val rootDir = remember(rootPath) { File(rootPath).absoluteFile.normalize() }
    val location = rootPath to initialPath
    val currentLocation by rememberUpdatedState(location)
    var currentDir by remember(rootPath, initialPath) {
        mutableStateOf(
            initialPath
                ?.let { File(it).absoluteFile.normalize() }
                ?.takeIf { it.isDirectory && runCatching { it.isWithinManagedRoot(rootDir) }.getOrDefault(false) }
                ?: rootDir
        )
    }
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var entries by remember { mutableStateOf<List<ManagedFileEntry>>(emptyList()) }
    var metadataByPath by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loadError by remember(location) { mutableStateOf<DirectoryReadFailure?>(null) }
    var loadedRead by remember(location) { mutableStateOf<DirectoryReadRequest?>(null) }
    var isMutating by remember { mutableStateOf(false) }
    var refreshCounter by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val readRequest = DirectoryReadRequest(currentDir, refreshCounter)
    val directoryError = loadError?.takeIf { it.request == readRequest }
    val isLoading = loadedRead != readRequest && directoryError == null

    fun ownsRead(request: DirectoryReadRequest) = currentLocation == location &&
        request.directory == currentDir && request.generation == refreshCounter

    fun hasCurrentSnapshot() = loadedRead == readRequest && ownsRead(readRequest)

    fun navigateTo(directory: File) {
        if (currentDir == directory) return
        currentDir = directory
        refreshCounter++
    }

    // 选中文件的操作菜单
    var selectedFile by remember { mutableStateOf<File?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    // 图片画廊预览（所有图片文件列表 + 初始索引）
    var galleryImages by remember { mutableStateOf<List<File>>(emptyList()) }
    var galleryInitialIndex by remember { mutableIntStateOf(0) }
    var showGallery by remember { mutableStateOf(false) }

    // ── 多选模式状态 ──
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedFiles by remember { mutableStateOf<Set<String>>(emptySet()) } // 用绝对路径作 key
    var showBatchDeleteDialog by remember { mutableStateOf(false) }

    // 离开文件管理器时停止音频播放
    DisposableEffect(Unit) {
        onDispose { AudioPlayerManager.stop() }
    }

    // 切换目录时退出多选模式
    LaunchedEffect(currentDir, directoryPickerConfig?.pickMode, directoryPickerConfig?.allowMultiSelect) {
        isSelectionMode = false
        selectedFiles = emptySet()
        selectedFile = null
        showRenameDialog = false; showDeleteDialog = false; showBatchDeleteDialog = false
        showGallery = false
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshCounter++ }

    // 加载当前目录文件列表
    LaunchedEffect(location, readRequest) {
        try {
            val snapshot = withContext(Dispatchers.IO) {
                val rows = readManagedDirectory(rootDir, readRequest.directory)
                val apks = rows.filter { !it.directory && it.file.isApkFile() }
                    .mapNotNull { row -> readApkFileInfo(context, row.file)?.let { row.file.absolutePath to it } }.toMap()
                rows to rows.associate { it.file.absolutePath to fileMetaText(strings, it, apks[it.file.absolutePath]) }
            }
            if (!ownsRead(readRequest)) return@LaunchedEffect
            entries = snapshot.first
            files = entries.map { it.file }
            metadataByPath = snapshot.second
            loadedRead = readRequest
            loadError = null
            selectedFiles = selectedFiles.intersect(files.map { it.absolutePath }.toSet())
            if (selectedFiles.isEmpty()) {
                isSelectionMode = false
                showBatchDeleteDialog = false
            }
            val actionFile = selectedFile
            if (actionFile != null && actionFile !in files) {
                selectedFile = null
                showRenameDialog = false
                showDeleteDialog = false
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (!ownsRead(readRequest)) return@LaunchedEffect
            files = emptyList(); entries = emptyList(); metadataByPath = emptyMap()
            loadedRead = null
            selectedFiles = emptySet(); isSelectionMode = false
            selectedFile = null
            showRenameDialog = false; showDeleteDialog = false; showBatchDeleteDialog = false
            loadError = DirectoryReadFailure(readRequest, fileOperationFailureMessage(e.javaClass.simpleName, e, strings))
        }
    }

    val isPickerMode = directoryPickerConfig != null && (onDirectoryPicked != null || onFilesPicked != null)
    val pickerConfig = if (isPickerMode) directoryPickerConfig else null
    val pickerMode = pickerConfig?.pickMode ?: FileManagerPickerMode.DIRECTORY
    val pickDirectory = if (pickerMode == FileManagerPickerMode.DIRECTORY) onDirectoryPicked else null
    val pickFiles = if (pickerMode == FileManagerPickerMode.FILES) onFilesPicked else null
    val canPickFiles = pickerMode == FileManagerPickerMode.FILES && pickFiles != null
    val eligibleFiles = selectableManagedFiles(entries, isPickerMode)
    val fileOnlyPaths = remember(entries) { entries.filter { !it.directory }.map { it.file.absolutePath }.toSet() }

    fun submitPickedFiles(selection: List<File>) {
        if (isMutating || !hasCurrentSnapshot()) return
        isMutating = true
        scope.launch {
            try {
                val checked = withContext(Dispatchers.IO) {
                    validateManagedFileSelection(rootDir, selection, pickerConfig?.allowMultiSelect == true)
                }
                if (hasCurrentSnapshot()) pickFiles?.invoke(checked)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (hasCurrentSnapshot()) {
                    showSnack(fileOperationFailureMessage(strings.getString(R.string.ui_selected_file_unavailable), e, strings))
                    refreshCounter++
                }
            }
            finally { isMutating = false }
        }
    }

    fun clearSelection() {
        isSelectionMode = false
        selectedFiles = emptySet()
    }

    fun toggleSelectedPath(path: String, isSelected: Boolean) {
        selectedFiles = if (isSelected) selectedFiles - path else selectedFiles + path
    }

    fun enterSelectionWith(path: String) {
        isSelectionMode = true
        selectedFiles = setOf(path)
    }

    fun toggleAllSelection() {
        selectedFiles = if (selectedFiles.size == eligibleFiles.size && eligibleFiles.isNotEmpty()) {
            emptySet()
        } else {
            eligibleFiles.map { it.absolutePath }.toSet()
        }
    }

    // 返回键处理：多选模式下先退出多选，子目录时返回上级，在根目录时退出
    val isAtRoot = currentDir.isAtSamePath(rootDir)
    BackHandler(enabled = isSelectionMode) {
        clearSelection()
    }
    BackHandler(enabled = !isAtRoot && !isSelectionMode) {
        currentDir.parentFile?.let(::navigateTo)
    }
    BackHandler(enabled = isAtRoot && !isSelectionMode) { onBack() }

    // 多选模式下选中的文件对象列表
    val selectedFileObjects by remember(selectedFiles, files) {
        derivedStateOf {
            files.filter { it.absolutePath in selectedFiles }
        }
    }

    Scaffold(
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    title = {
                        Text(strings.getString(R.string.ui_items_selected, selectedFiles.size), style = AppTextStyles.topBarTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        FilledTonalIconButton(onClick = { clearSelection() }) {
                            Icon(Icons.Default.Close, strings.getString(R.string.ui_exit_selection))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    actions = {
                        val allSelected = selectedFiles.size == eligibleFiles.size && eligibleFiles.isNotEmpty()
                        IconButton(
                            onClick = { toggleAllSelection() },
                            enabled = !isLoading && !isMutating && eligibleFiles.isNotEmpty()
                        ) {
                            Icon(
                                if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                                if (allSelected) strings.getString(R.string.ui_deselect_all) else strings.getString(R.string.ui_select_all)
                            )
                        }
                        if (!isPickerMode) {
                            val shareableFiles = entries
                                .filter { !it.directory && it.file.absolutePath in selectedFiles }.map { it.file }
                            IconButton(
                                onClick = { shareFiles(context, shareableFiles, showSnack) },
                                enabled = shareableFiles.isNotEmpty() && !isMutating
                            ) {
                                Icon(Icons.Outlined.Share, strings.getString(R.string.ui_share_selected))
                            }
                            IconButton(
                                onClick = { showBatchDeleteDialog = true },
                                enabled = selectedFiles.isNotEmpty() && !isMutating
                            ) {
                                Icon(
                                    Icons.Outlined.Delete, strings.getString(R.string.ui_delete_selected),
                                    tint = if (selectedFiles.isNotEmpty() && !isMutating) MaterialTheme.colorScheme.error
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
                                currentDir.parentFile?.let(::navigateTo)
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
                                    else -> strings.getString(R.string.ui_item_count, files.size)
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
                        IconButton(onClick = { refreshCounter++ }, enabled = !isLoading && !isMutating) {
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
            if (isPickerMode) {
                DirectoryPickerBanner(
                    config = pickerConfig!!,
                    currentDir = currentDir,
                    selectedFiles = selectedFileObjects.filter { it.absolutePath in fileOnlyPaths },
                    enabled = loadedRead == readRequest && !isMutating,
                    onPickCurrentDirectory = {
                        if (!isMutating && hasCurrentSnapshot()) {
                            val pickedDirectory = readRequest.directory
                            isMutating = true
                            scope.launch {
                                try {
                                    val directory = withContext(Dispatchers.IO) {
                                        require(pickedDirectory.isDirectory && pickedDirectory.isWithinManagedRoot(rootDir)) { strings.getString(R.string.ui_folder_unavailable) }
                                        pickedDirectory
                                    }
                                    if (hasCurrentSnapshot()) pickDirectory?.invoke(directory)
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) {
                                    if (hasCurrentSnapshot()) {
                                        showSnack(fileOperationFailureMessage(strings.getString(R.string.ui_folder_error), e, strings))
                                        refreshCounter++
                                    }
                                }
                                finally { isMutating = false }
                            }
                        }
                    },
                    onPickSelectedFiles = { submitPickedFiles(selectedFileObjects) }
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading -> {
                    FileListSkeleton()
                }
                directoryError != null -> {
                    WikiErrorCard(
                        message = directoryError.message,
                        loading = false,
                        title = strings.getString(R.string.ui_cannot_read_this_folder),
                        supportingText = strings.getString(R.string.ui_check_that_the_folder_exists_and_the),
                        modifier = Modifier.align(Alignment.Center).verticalScroll(rememberScrollState())
                            .padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small),
                        retryLabel = strings.getString(R.string.ui_retry_folder),
                        onRetry = {
                            if (loadError === directoryError && ownsRead(directoryError.request) && !isMutating) {
                                refreshCounter++
                            }
                        }
                    )
                }
                files.isEmpty() -> {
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
                            val isSelected = file.absolutePath in selectedFiles
                            FileListItem(
                                file = file,
                                directory = entry.directory,
                                metadata = metadataByPath[file.absolutePath].orEmpty(),
                                showMore = !isPickerMode && !isMutating,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                onClick = {
                                    if (isMutating || !hasCurrentSnapshot()) return@FileListItem
                                    if (isSelectionMode) {
                                        // 多选模式下：点击切换选中
                                        if (isPickerMode && entry.directory) showSnack(strings.getString(R.string.ui_select_a_file_instead_of_a_folder))
                                        else toggleSelectedPath(file.absolutePath, isSelected)
                                    } else {
                                        if (entry.directory) {
                                            navigateTo(file)
                                        } else if (pickerMode == FileManagerPickerMode.DIRECTORY && isPickerMode) {
                                            showSnack(strings.getString(R.string.ui_selecting_a_save_folder))
                                        } else if (canPickFiles) {
                                            if (pickerConfig?.allowMultiSelect == true) {
                                                toggleSelectedPath(file.absolutePath, isSelected)
                                                isSelectionMode = selectedFiles.isNotEmpty()
                                            } else {
                                                submitPickedFiles(listOf(file))
                                            }
                                        } else if (file.isImageFile()) {
                                            val images = managedGalleryFiles(entries)
                                            galleryImages = images
                                            galleryInitialIndex = images.indexOf(file).coerceAtLeast(0)
                                            showGallery = true
                                        } else if (file.isAudioFile()) {
                                            AudioPlayerManager.play(file.absolutePath)
                                        } else {
                                            openFile(context, file, showSnack)
                                        }
                                    }
                                },
                                onLongClick = {
                                    if (isMutating || !hasCurrentSnapshot()) return@FileListItem
                                    if (isPickerMode && entry.directory) {
                                        if (!isSelectionMode) navigateTo(file)
                                    } else if (canPickFiles) {
                                        if (pickerConfig?.allowMultiSelect == true) {
                                            isSelectionMode = true
                                            toggleSelectedPath(file.absolutePath, isSelected)
                                        } else {
                                            submitPickedFiles(listOf(file))
                                        }
                                    } else if (isPickerMode) {
                                        showSnack(strings.getString(R.string.ui_selecting_a_save_folder))
                                    } else if (!isSelectionMode) {
                                        // 长按进入多选模式并选中当前项
                                        enterSelectionWith(file.absolutePath)
                                    } else {
                                        // 已在多选模式：切换选中
                                        toggleSelectedPath(file.absolutePath, isSelected)
                                    }
                                },
                                onMoreClick = {
                                    if (!isMutating && hasCurrentSnapshot()) selectedFile = file
                                }
                            )
                        }
                    }
                }
            }
            }
            LocalAudioMiniBar()
        }
    }

    // ── 文件操作菜单 BottomSheet ──
    if (selectedFile != null) {
        val file = selectedFile!!
        val directory = entries.firstOrNull { it.file == file }?.directory ?: false
        ModalBottomSheet(
            onDismissRequest = { selectedFile = null },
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
                        onClick = {
                            openFile(context, file, showSnack)
                            selectedFile = null
                        }
                    )
                }

                // 预览（仅图片）
                if (!directory && file.isImageFile()) {
                    FileActionItem(
                        icon = Icons.Outlined.Image,
                        label = strings.getString(R.string.ui_preview_action),
                        onClick = {
                            val images = managedGalleryFiles(entries)
                            galleryImages = images
                            galleryInitialIndex = images.indexOf(file).coerceAtLeast(0)
                            showGallery = true
                            selectedFile = null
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
                        onClick = {
                            if (isThisPlaying) {
                                AudioPlayerManager.stop()
                            } else {
                                AudioPlayerManager.play(file.absolutePath)
                            }
                            selectedFile = null
                        }
                    )
                }

                // 分享
                if (!directory) {
                    FileActionItem(
                        icon = Icons.Outlined.Share,
                        label = strings.getString(R.string.ui_share),
                        onClick = {
                            shareFile(context, file, showSnack)
                            selectedFile = null
                        }
                    )
                }

                // 重命名
                FileActionItem(
                    icon = Icons.Outlined.Edit,
                    label = strings.getString(R.string.ui_rename),
                    onClick = {
                        showRenameDialog = true
                    }
                )

                // 删除
                FileActionItem(
                    icon = Icons.Outlined.Delete,
                    label = strings.getString(R.string.ui_delete),
                    tint = MaterialTheme.colorScheme.error,
                    onClick = {
                        showDeleteDialog = true
                    }
                )
            }
        }
    }

    // ── 重命名对话框 ──
    if (showRenameDialog && selectedFile != null) {
        val file = selectedFile!!
        var newName by remember(file.absolutePath) { mutableStateOf(file.name) }
        var renameError by remember(file.absolutePath) { mutableStateOf<String?>(null) }
        val nameError = when {
            newName.isBlank() -> strings.getString(R.string.ui_enter_a_name)
            !validManagedFileName(newName) -> strings.getString(R.string.ui_names_cannot_be_or_or_contain_slashes)
            else -> renameError
        }
        val dismissRename = { if (!isMutating) showRenameDialog = false }
        AlertDialog(
            onDismissRequest = dismissRename,
            title = { Text(strings.getString(R.string.ui_rename)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it; renameError = null },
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
                    onClick = {
                        if (!isMutating && hasCurrentSnapshot()) {
                            val requestedName = newName
                            renameError = null
                            isMutating = true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { renameManagedFile(rootDir, file, requestedName) }
                                    showSnack(strings.getString(R.string.ui_renamed))
                                    selectedFile = null; showRenameDialog = false
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { renameError = fileMutationFailureMessage(strings, strings.getString(R.string.ui_rename_failed), e) }
                                finally { isMutating = false; refreshCounter++ }
                            }
                        }
                    },
                    enabled = validManagedFileName(newName) && newName != file.name && !isMutating && hasCurrentSnapshot()
                ) { Text(if (isMutating) strings.getString(R.string.ui_working) else strings.getString(R.string.ui_ok)) }
            },
            dismissButton = {
                TextButton(onClick = dismissRename, enabled = !isMutating) { Text(strings.getString(R.string.cancel)) }
            }
        )
    }

    // ── 删除确认对话框 ──
    if (showDeleteDialog && selectedFile != null) {
        val file = selectedFile!!
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(strings.getString(R.string.ui_delete_item)) },
            text = {
                Text(
                    if (entries.any { it.file == file && it.directory }) strings.getString(R.string.ui_delete_folder, file.name)
                    else strings.getString(R.string.ui_delete_file, file.name),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            shape = AppShapes.dialog,
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        if (isMutating || !hasCurrentSnapshot()) return@FilledTonalButton
                        isMutating = true
                        showDeleteDialog = false
                        selectedFile = null
                        scope.launch {
                            try {
                                val success = withContext(Dispatchers.IO) { deleteManagedFile(rootDir, file, ::isAndroidFileLink) }
                                showSnack(if (success) strings.getString(R.string.ui_deleted) else strings.getString(R.string.ui_deletion_incomplete_check_the_file_list_and))
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { showSnack(fileMutationFailureMessage(strings, strings.getString(R.string.ui_deletion_incomplete), e)) }
                            finally { isMutating = false; refreshCounter++ }
                        }
                    },
                    enabled = !isMutating && hasCurrentSnapshot(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) { Text(strings.getString(R.string.ui_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(strings.getString(R.string.cancel)) }
            }
        )
    }

    // ── 批量删除确认对话框 ──
    if (showBatchDeleteDialog && selectedFiles.isNotEmpty()) {
        val count = selectedFiles.size
        val folderCount = entries.count { it.directory && it.file.absolutePath in selectedFiles }
        AlertDialog(
            onDismissRequest = { showBatchDeleteDialog = false },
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
                    onClick = {
                        if (isMutating || !hasCurrentSnapshot()) return@FilledTonalButton
                        isMutating = true
                        showBatchDeleteDialog = false
                        // Selections are restricted to this directory, never ancestors and descendants together.
                        val toDelete = selectedFileObjects.toList()
                        isSelectionMode = false
                        selectedFiles = emptySet()
                        scope.launch {
                            var successCount = 0
                            var failCount = 0
                            try {
                                withContext(Dispatchers.IO) {
                                    toDelete.forEach { file ->
                                        val deleted = try { deleteManagedFile(rootDir, file, ::isAndroidFileLink) }
                                            catch (e: CancellationException) { throw e }
                                            catch (_: Exception) { false }
                                        if (deleted) successCount++ else failCount++
                                    }
                                }
                                val msg = buildString {
                                    append(strings.getString(R.string.ui_items_deleted, successCount))
                                    if (failCount > 0) append(strings.getString(R.string.ui_failed_count, failCount))
                                }
                                showSnack(msg)
                            } finally { isMutating = false; refreshCounter++ }
                        }
                    },
                    enabled = !isMutating && hasCurrentSnapshot(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) { Text(strings.getString(R.string.ui_delete_count, count)) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteDialog = false }) { Text(strings.getString(R.string.cancel)) }
            }
        )
    }

    // ── 图片画廊预览对话框（支持左右滑动） ──
    if (showGallery && galleryImages.isNotEmpty()) {
        val pagerState = rememberPagerState(
            initialPage = galleryInitialIndex,
            pageCount = { galleryImages.size }
        )
        val currentFile = galleryImages.getOrNull(pagerState.currentPage)

        FullscreenImageDialog(onDismiss = { showGallery = false }) {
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
                            IconButton(onClick = { showGallery = false }) {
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
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            ZoomableImage(
                                model = galleryImages[page],
                                contentDescription = galleryImages[page].name,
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

@Composable
private fun DirectoryPickerBanner(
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
                shape = smoothCornerShape(14.dp),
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
private fun LocalAudioMiniBar() {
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
                Text(localFile.name, style = AppTextStyles.listItemTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
private fun FileListSkeleton() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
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
private fun FileListItem(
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
                    style = AppTextStyles.listItemTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (directory) FontWeight.Medium else FontWeight.Normal
                )
                Text(
                    text = metadata,
                    style = AppTextStyles.listItemMeta,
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
private fun FileIcon(file: File, size: Int, directory: Boolean) {
    if (directory) {
        Surface(
            modifier = Modifier.size(size.dp),
            shape = smoothCornerShape(12.dp),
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
                .clip(smoothCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
    } else if (file.isApkFile()) {
        Surface(
            modifier = Modifier.size(size.dp),
            shape = smoothCornerShape(12.dp),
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
            shape = smoothCornerShape(12.dp),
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
private fun FileActionItem(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = smoothCornerShape(12.dp),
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

// ─────────────────────── 工具函数 ───────────────────────

private fun fileMutationFailureMessage(strings: android.content.res.Resources, fallback: String, error: Exception): String {
    val errno = error.fileErrno()
    Log.w("FileManager", "$fallback (${error.javaClass.simpleName}${errno?.let { ", errno=$it" }.orEmpty()})")
    return fileOperationFailureMessage(fallback, error, strings)
}

private fun Exception.fileErrno(): Int? = generateSequence<Throwable>(this) { it.cause }
    .take(16).filterIsInstance<ErrnoException>().firstOrNull()?.errno

/** Only app-defined reasons and known system codes may be displayed or copied. */
internal fun fileOperationFailureMessage(fallback: String, error: Exception, strings: android.content.res.Resources? = null): String {
    if (error is SecurityException) return strings?.getString(R.string.ui_error_permission, fallback) ?: "$fallback：没有存储权限"
    return when (error.fileErrno()) {
        OsConstants.EACCES, OsConstants.EPERM -> strings?.getString(R.string.ui_error_permission, fallback) ?: "$fallback：没有存储权限"
        OsConstants.ENOSPC -> strings?.getString(R.string.ui_error_space, fallback) ?: "$fallback：存储空间不足"
        OsConstants.EROFS -> strings?.getString(R.string.ui_error_readonly, fallback) ?: "$fallback：目录只读"
        else -> when (val message = error.message) {
            "同名文件已存在" -> strings?.getString(R.string.ui_file_exists) ?: message
            "重命名失败，请检查文件状态和存储权限" -> strings?.getString(R.string.ui_file_rename) ?: message
            "名称不能为 .、..，也不能包含斜线或控制字符" -> strings?.getString(R.string.ui_file_name) ?: message
            "无法重命名根目录" -> strings?.getString(R.string.ui_file_rename_root) ?: message
            "文件不在允许的范围内" -> strings?.getString(R.string.ui_file_file_boundary) ?: message
            "目标必须在原目录内" -> strings?.getString(R.string.ui_file_destination) ?: message
            "目录不在允许的范围内" -> strings?.getString(R.string.ui_file_folder_boundary) ?: message
            "目录不存在或已被移走" -> strings?.getString(R.string.ui_file_moved) ?: message
            "无法读取目录，请检查存储权限" -> strings?.getString(R.string.ui_file_read) ?: message
            "当前目录不可用" -> strings?.getString(R.string.ui_file_unavailable) ?: message
            "请选择一个文件" -> strings?.getString(R.string.ui_file_choose) ?: message
            "请选择至少一个文件" -> strings?.getString(R.string.ui_file_multiple) ?: message
            "所选文件已不存在或不在允许的范围内" -> strings?.getString(R.string.ui_file_missing) ?: message
            "不能删除管理根目录或范围外文件" -> strings?.getString(R.string.ui_file_delete_boundary) ?: message
            else -> fallback
        }
    }
}

private fun File.normalizePath(): String = absolutePath.replace('\\', '/')

private fun File.isAtSamePath(rootDir: File): Boolean =
    absoluteFile.normalizePath() == rootDir.absoluteFile.normalizePath()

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

private fun File.isImageFile(): Boolean {
    val ext = extension.lowercase()
    return ext in listOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
}

private fun File.isAudioFile(): Boolean {
    val ext = extension.lowercase()
    return ext in listOf("ogg", "mp3", "wav", "flac", "m4a", "aac")
}

private fun File.isVideoFile(): Boolean {
    val ext = extension.lowercase()
    return ext in listOf("mp4", "mkv", "avi", "mov", "webm")
}

private fun File.isApkFile(): Boolean = extension.equals("apk", ignoreCase = true)

private fun fileMetaText(strings: android.content.res.Resources, entry: ManagedFileEntry, apkInfo: ApkFileInfo? = null): String {
    val file = entry.file
    return buildString {
        if (entry.directory) {
            append(entry.childCount?.let { strings.getString(R.string.ui_item_count, it) } ?: strings.getString(R.string.ui_unreadable))
        } else {
            append(formatFileSize(entry.size))
            if (file.isApkFile()) {
                append(strings.getString(R.string.ui_apk_type))
                apkInfo?.versionName?.takeIf { it.isNotBlank() }?.let { versionName ->
                    append(" v")
                    append(versionName.removePrefix("v").removePrefix("V"))
                }
                apkInfo?.versionCode?.let { versionCode ->
                    append(" ($versionCode)")
                }
            }
        }
        append(", ")
        append(formatDateTime(entry.modified))
    }
}

@Suppress("DEPRECATION")
private fun readApkFileInfo(context: Context, file: File): ApkFileInfo? {
    return runCatching {
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
        val versionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
        ApkFileInfo(info.versionName, versionCode)
    }.getOrNull()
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

