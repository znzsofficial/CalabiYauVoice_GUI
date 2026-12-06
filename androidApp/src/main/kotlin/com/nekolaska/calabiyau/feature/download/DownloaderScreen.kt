package com.nekolaska.calabiyau.feature.download

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.capsule.ContinuousCapsule
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.DownloadStatusBar
import com.nekolaska.calabiyau.core.ui.LocalLiquidGlassEnabled
import com.nekolaska.calabiyau.core.ui.LocalSnackbarHostState
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import data.SearchMode
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private val DownloadToolbarHeight = 64.dp
private val DownloadToolbarBottomGap = AppSpacing.screen

@Composable
internal fun DownloaderScreen(
    searchVM: SearchViewModel,
    downloadVM: DownloadViewModel,
    portraitVM: PortraitViewModel,
    onOpenDrawer: () -> Unit,
    showDrawerButton: Boolean = true,
    isActive: () -> Boolean,
    onOpenFileManager: () -> Unit = {},
    onOpenDownloadHistory: () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showVoiceLines by rememberSaveable { mutableStateOf(false) }
    val downloaderState = rememberSaveableStateHolder()
    if (showVoiceLines) {
        NativeVoiceScreen(isActive = { showVoiceLines && isActive() }, onClose = {
            if (showVoiceLines && isActive()) showVoiceLines = false
        })
        return
    }
    // Descendant launchers use the page host; full-screen image previews own their window host.
    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
        downloaderState.SaveableStateProvider("resource-downloads") {
            DownloaderContent(
                searchVM, downloadVM, portraitVM, snackbarHostState,
                onOpenDrawer, showDrawerButton, onOpenFileManager, onOpenDownloadHistory,
                isActive = { !showVoiceLines && isActive() },
                onOpenVoiceLines = {
                    if (!showVoiceLines && isActive() && searchVM.searchMode.value == SearchMode.VOICE_ONLY) {
                        showVoiceLines = true
                        searchVM.onDownloaderHidden()
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DownloaderContent(
    searchVM: SearchViewModel,
    downloadVM: DownloadViewModel,
    portraitVM: PortraitViewModel,
    snackbarHostState: SnackbarHostState,
    onOpenDrawer: () -> Unit,
    showDrawerButton: Boolean,
    onOpenFileManager: () -> Unit,
    onOpenDownloadHistory: () -> Unit,
    isActive: () -> Boolean,
    onOpenVoiceLines: () -> Unit
) {
    val pageIsActive by rememberUpdatedState(isActive)
    val active = pageIsActive()
    // ── SearchViewModel 状态 ──
    val searchKeyword by searchVM.searchKeyword.collectAsState()
    val searchMode = searchVM.searchMode.collectAsState().value
    val isSearching by searchVM.isSearching.collectAsState()
    val characterGroups by searchVM.characterGroups.collectAsState()
    val selectedGroup = searchVM.selectedGroup.collectAsState().value
    val subCategories by searchVM.subCategories.collectAsState()
    val checkedCategories by searchVM.checkedCategories.collectAsState()
    val isScanningTree by searchVM.isScanningTree.collectAsState()
    val categoryScanFailure by searchVM.categoryScanFailure.collectAsState()
    val fileSearchResults by searchVM.fileSearchResults.collectAsState()
    val fileSearchSelectedUrls by searchVM.fileSearchSelectedUrls.collectAsState()
    val fileSearchByName by searchVM.fileSearchByName.collectAsState()
    val exactFiles = searchVM.exactFiles.state.collectAsState().value
    val isFileSearch = searchMode == SearchMode.FILE_SEARCH
    val isExactFileSearch = isFileSearch && fileSearchByName
    val hasSearched by searchVM.hasSearched.collectAsState()
    val characterAvatars by searchVM.characterAvatars.collectAsState()
    val portraitCharacters by searchVM.portraitCharacters.collectAsState()
    val showFileDialog by searchVM.showFileDialog.collectAsState()
    val dialogCategoryName = searchVM.dialogCategoryName.collectAsState().value
    val dialogFileList by searchVM.dialogFileList.collectAsState()
    val dialogIsLoading by searchVM.dialogIsLoading.collectAsState()
    val dialogSelectedUrls by searchVM.dialogSelectedUrls.collectAsState()
    val dialogFailure = searchVM.dialogFailure.collectAsState().value
    val manualSelectionMap by searchVM.manualSelectionMap.collectAsState()
    val searchFailure = searchVM.searchFailure.collectAsState().value
    val searchError = searchFailure?.message
    val retrySearch = searchFailure?.let { failure -> { searchVM.retrySearch(failure) } }

    // ── DownloadViewModel 状态 ──
    val isDownloading by downloadVM.isDownloading.collectAsState()
    val downloadProgress by downloadVM.downloadProgress.collectAsState()
    val downloadStatusText by downloadVM.downloadStatusText.collectAsState()
    val favorites by downloadVM.favorites.collectAsState()
    val isNetworkAvailable by downloadVM.isNetworkAvailable.collectAsState()
    val recoverableRequest by downloadVM.recoverableRequest.collectAsState()

    // ── PortraitViewModel 状态 ──
    val selectedPortraitCharacter = portraitVM.selectedPortraitCharacter.collectAsState().value
    val portraitCatalog by portraitVM.portraitCatalog.collectAsState()
    val isLoadingPortrait by portraitVM.isLoadingPortrait.collectAsState()
    val selectedPortraitCostume by portraitVM.selectedPortraitCostume.collectAsState()

    var isToolbarVisible by remember { mutableStateOf(true) }
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (available.y < -10f) {
                    isToolbarVisible = false
                } else if (available.y > 10f) {
                    isToolbarVisible = true
                }
                return Offset.Zero
            }
        }
    }

    val focusManager = LocalFocusManager.current
    DisposableEffect(searchVM, downloadVM, portraitVM) {
        searchVM.onLog = { downloadVM.addLog(it) }
        onDispose {
            searchVM.onDownloaderHidden()
            portraitVM.onDownloaderHidden()
            searchVM.onLog = null
        }
    }
    LaunchedEffect(searchVM, portraitVM) {
        // The route can become inactive while its exit animation still keeps this content composed.
        snapshotFlow { pageIsActive() }.collect { visible ->
            if (visible) {
                searchVM.ensureLoaded { pageIsActive() }
                portraitVM.onDownloaderShown { pageIsActive() && searchVM.searchMode.value == SearchMode.PORTRAIT }
            } else {
                searchVM.onDownloaderHidden()
                portraitVM.onDownloaderHidden()
                focusManager.clearFocus()
            }
        }
    }

    fun changeMode(mode: SearchMode) {
        if (!pageIsActive() || searchVM.searchMode.value == mode) return
        portraitVM.clearSelectedPortraitCharacter()
        searchVM.onSearchModeChange(mode)
        focusManager.clearFocus()
    }

    fun isKeywordInputCurrent() = pageIsActive() && searchVM.searchMode.value == searchMode &&
        (!isFileSearch || !searchVM.fileSearchByName.value)

    /** 根据当前搜索模式构造下载任务 */
    fun buildDownloadTask(): DownloadTask? {
        if (!pageIsActive() || searchVM.searchMode.value != searchMode) return null
        return when (searchMode) {
            SearchMode.PORTRAIT -> {
                val name = selectedPortraitCharacter ?: return null
                if (portraitVM.selectedPortraitCharacter.value != name) return null
                val costume = portraitVM.selectedPortraitCostume.value ?: return null
                DownloadTask.Portrait(name, costume)
            }
            SearchMode.FILE_SEARCH -> {
                if (fileSearchByName != searchVM.fileSearchByName.value) return null
                if (isExactFileSearch) searchVM.selectedExactFiles(exactFiles)
                else {
                    val selected = searchVM.fileSearchSelectedUrls.value
                    val files = searchVM.fileSearchResults.value.filter { it.second in selected }
                    files.takeIf { it.isNotEmpty() }?.let { DownloadTask.FileSearch(it) }
                }
            }
            SearchMode.VOICE_ONLY, SearchMode.ALL_CATEGORIES -> {
                val group = selectedGroup ?: return null
                if (searchVM.selectedGroup.value != group || searchVM.isScanningTree.value || searchVM.categoryScanFailure.value != null) return null
                DownloadTask.Category(
                    group = group,
                    checkedCategories = searchVM.checkedCategories.value,
                    manualSelectionMap = searchVM.manualSelectionMap.value,
                    voiceOnly = searchMode == SearchMode.VOICE_ONLY
                )
            }
        }
    }

    val bottomBarStyle by remember { mutableIntStateOf(AppPrefs.bottomBarStyle) }
    val useDockedToolbar = bottomBarStyle == AppPrefs.BAR_STYLE_DOCKED_TOOLBAR
    val editingWithIme = WindowInsets.isImeVisible
    // Keep this footprint while scrolling hides the toolbar; changing it would move the last row.
    // The measured Scaffold bottomBar already accounts for progress, selection and system insets.
    val toolbarClearance = if (useDockedToolbar && !editingWithIme) {
        DownloadToolbarHeight + DownloadToolbarBottomGap
    } else 0.dp
    val listBottomPadding = AppSpacing.screen + toolbarClearance
    val fileDownloadCount = if (isExactFileSearch) exactFiles.selectedNames.size else fileSearchSelectedUrls.size
    val showFileDownloadBar = isFileSearch && fileDownloadCount != 0 &&
        !(isExactFileSearch && exactFiles.isSearching)
    // 搜索历史
    var searchHistoryList by remember { mutableStateOf(AppPrefs.searchHistory) }
    // 每次搜索关键词变化时刷新历史
    LaunchedEffect(searchKeyword) {
        searchHistoryList = AppPrefs.searchHistory
    }

    // 收集错误事件并显示 Snackbar
    LaunchedEffect(searchVM, snackbarHostState, active) {
        if (!active) return@LaunchedEffect
        searchVM.errorEvent.collectLatest { failure ->
            if (!searchVM.canRetrySearch(failure)) return@collectLatest
            val action = snackbarHostState.showSnackbar(failure.message, "重试", duration = SnackbarDuration.Short)
            if (action == SnackbarResult.ActionPerformed) searchVM.retrySearch(failure)
        }
    }
    LaunchedEffect(downloadVM, snackbarHostState) {
        launch {
            downloadVM.noticeEvent.collect { message ->
                snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Long)
            }
        }
        downloadVM.errorEvent.collect { failure ->
            // Failure text already includes any resume warning. Dismissing the notice must not drop it.
            snackbarHostState.currentSnackbarData?.dismiss()
            val duration = if ('\n' in failure.message) SnackbarDuration.Long else SnackbarDuration.Short
            snackbarHostState.showSnackbar(failure.message, "重试", duration = duration)
                .let { if (it == SnackbarResult.ActionPerformed) downloadVM.retryDownload(failure.request) }
        }
    }

    // 处理返回键
    BackHandler(enabled = active && selectedPortraitCharacter != null) {
        if (pageIsActive()) portraitVM.clearSelectedPortraitCharacter()
    }
    BackHandler(enabled = active && selectedGroup != null && selectedPortraitCharacter == null) {
        if (pageIsActive()) searchVM.clearSelectedGroup()
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            DownloaderTopBar(
                searchKeyword = searchKeyword,
                isSearching = isSearching,
                searchHistoryList = searchHistoryList,
                isFileSearch = isFileSearch,
                isExactFileSearch = isExactFileSearch,
                editingWithIme = editingWithIme,
                onFileSearchKindChange = { byName ->
                    if (pageIsActive() && searchVM.fileSearchByName.value == isExactFileSearch) {
                        focusManager.clearFocus()
                        searchVM.setFileSearchByName(byName)
                    }
                },
                onOpenDrawer = { if (pageIsActive()) onOpenDrawer() },
                showDrawerButton = showDrawerButton,
                onOpenDownloadHistory = { if (pageIsActive()) onOpenDownloadHistory() },
                onKeywordChange = { if (isKeywordInputCurrent()) searchVM.onSearchKeywordChange(it) },
                onSearch = {
                    if (isKeywordInputCurrent()) {
                        focusManager.clearFocus()
                        searchVM.performSearch()
                    }
                },
                onClearHistory = {
                    if (isKeywordInputCurrent()) {
                        AppPrefs.clearSearchHistory()
                        searchHistoryList = emptyList()
                    }
                },
                onHistoryItemClick = { item ->
                    if (isKeywordInputCurrent()) {
                        searchVM.onSearchKeywordChange(item)
                        focusManager.clearFocus()
                        searchVM.performSearch()
                    }
                }
            )
        },
        bottomBar = {
            Column(
                // BottomAppBar handles these itself in classic mode. In floating mode this
                // bottomBar owns them, including while there is no active download/selection.
                modifier = if (useDockedToolbar && !editingWithIme) Modifier.windowInsetsPadding(BottomAppBarDefaults.windowInsets)
                    else Modifier
            ) {
                AnimatedVisibility(
                    visible = showFileDownloadBar,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    FileSearchDownloadBar(
                        selectedCount = fileDownloadCount,
                        enabled = active && !isDownloading && showFileDownloadBar,
                        onDownload = {
                            if (showFileDownloadBar) buildDownloadTask()?.let {
                                focusManager.clearFocus()
                                downloadVM.startDownload(it)
                            }
                        }
                    )
                }
                // 下载进度条
                AnimatedVisibility(
                    visible = isDownloading && !editingWithIme,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                ) {
                    DownloadStatusBar(
                        progress = downloadProgress,
                        statusText = downloadStatusText,
                        onCancel = downloadVM::cancelDownload
                    )
                }
                // 经典底部应用栏模式
                if (!useDockedToolbar && !editingWithIme) {
                    BottomAppBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 0.dp
                    ) {
                        val modes = listOf(
                            Triple(SearchMode.VOICE_ONLY, "语音", Icons.Outlined.RecordVoiceOver),
                            Triple(SearchMode.ALL_CATEGORIES, "分类", Icons.Outlined.Category),
                            Triple(SearchMode.FILE_SEARCH, "文件搜索", Icons.Outlined.FindInPage),
                            Triple(SearchMode.PORTRAIT, "立绘", Icons.Outlined.Image)
                        )
                        modes.forEach { (mode, label, icon) ->
                            NavigationBarItem(
                                selected = searchMode == mode,
                                onClick = { changeMode(mode) },
                                icon = {
                                    Icon(
                                        if (searchMode == mode) when (mode) {
                                            SearchMode.VOICE_ONLY -> Icons.Default.RecordVoiceOver
                                            SearchMode.ALL_CATEGORIES -> Icons.Default.Category
                                            SearchMode.FILE_SEARCH -> Icons.Default.FindInPage
                                            SearchMode.PORTRAIT -> Icons.Default.Image
                                        } else icon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                alwaysShowLabel = true
                            )
                        }
                    }
                }
            }
        },
        snackbarHost = {
            // A modal sheet is a separate window. Move the same host to the topmost sheet,
            // where its measured height precedes content instead of covering confirmation actions.
            if (!showFileDialog && selectedGroup == null && selectedPortraitCharacter == null) {
                DownloadSnackbarHost(
                    snackbarHostState,
                    modifier = Modifier.padding(bottom = toolbarClearance)
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        val dlLiquidGlass = LocalLiquidGlassEnabled.current.value
        val dlBgColor = MaterialTheme.colorScheme.surface
        val dlBackdrop = if (dlLiquidGlass && useDockedToolbar && !editingWithIme) rememberLayerBackdrop {
            drawRect(dlBgColor)
            drawContent()
        } else null

        Box(modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding).fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (dlBackdrop != null) Modifier.layerBackdrop(dlBackdrop)
                        else Modifier
                    )
            ) {
                // 无网络横幅
                if (!editingWithIme) {
                    NetworkBanner(isNetworkAvailable)
                    recoverableRequest?.takeIf { !isDownloading }?.let { request ->
                        RecoverableDownloadBanner(
                            onResume = { downloadVM.retryDownload(request) },
                            onDiscard = downloadVM::discardRecoverableDownload
                        )
                    }
                }
                // 搜索失败提示横幅
                if (!isExactFileSearch && !editingWithIme) {
                    SearchErrorBanner(
                        searchError = searchError,
                        isNetworkAvailable = isNetworkAvailable,
                        onRetry = { retrySearch?.invoke() }
                    )
                }
                if (searchMode == SearchMode.VOICE_ONLY && !editingWithIme) {
                    FilledTonalButton(
                        onClick = {
                            focusManager.clearFocus()
                            onOpenVoiceLines()
                        },
                        modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall)
                    ) {
                        Icon(Icons.Outlined.FormatQuote, contentDescription = null, modifier = Modifier.size(AppSizes.iconSmall))
                        Spacer(Modifier.width(AppSpacing.itemGap))
                        Text("角色台词")
                    }
                }
                // 内容区
                Box(modifier = Modifier.weight(1f).fillMaxWidth().nestedScroll(nestedScrollConnection)) {
                    when (searchMode) {
                        SearchMode.FILE_SEARCH -> {
                            if (isExactFileSearch) {
                                ExactFileSearchPane(
                                    state = exactFiles,
                                    editingWithIme = editingWithIme,
                                    bottomContentPadding = listBottomPadding,
                                    onInputChange = searchVM.exactFiles::setInput,
                                    onFind = { expected, forceRefresh ->
                                        focusManager.clearFocus()
                                        searchVM.findExactFiles(expected, forceRefresh)
                                    },
                                    onCancel = { searchVM.exactFiles.cancel(exactFiles) },
                                    onToggle = { searchVM.exactFiles.toggle(it, exactFiles) },
                                    onToggleAll = { searchVM.exactFiles.toggleAll(exactFiles) }
                                )
                            } else {
                                FileSearchList(
                                    results = fileSearchResults,
                                    selectedUrls = fileSearchSelectedUrls,
                                    hasSearched = hasSearched,
                                    bottomContentPadding = listBottomPadding,
                                    searchError = searchError,
                                    onRetry = retrySearch,
                                    onToggle = { searchVM.toggleFileSearchSelection(it) },
                                    onSelectAll = { searchVM.selectAllFileSearchResults() },
                                    onClearSelection = { searchVM.clearFileSearchSelection() },
                                    onInvertSelection = { searchVM.invertFileSearchSelection() },
                                    isActive = { pageIsActive() && searchVM.isKeywordFileSearchActive() }
                                )
                            }
                        }

                        SearchMode.PORTRAIT -> {
                            PortraitGrid(
                                characters = portraitCharacters,
                                bottomContentPadding = listBottomPadding,
                                characterAvatars = characterAvatars,
                                hasSearched = hasSearched,
                                favorites = favorites,
                                searchError = searchError,
                                onRetry = retrySearch,
                                onToggleFavorite = { downloadVM.toggleFavorite(it) },
                                onSelectCharacter = { if (it in searchVM.portraitCharacters.value) portraitVM.onSelectPortraitCharacter(it) }
                            )
                        }

                        else -> {
                            CategoryGroupList(
                                characterGroups = characterGroups,
                                bottomContentPadding = listBottomPadding,
                                characterAvatars = characterAvatars,
                                hasSearched = hasSearched,
                                favorites = favorites,
                                searchError = searchError,
                                onRetry = retrySearch,
                                onToggleFavorite = { downloadVM.toggleFavorite(it) },
                                onSelectGroup = {
                                    if (searchVM.searchMode.value == searchMode && it in searchVM.characterGroups.value) searchVM.onSelectGroup(it)
                                }
                            )
                        }
                    }
                } // content Box
            } // Column

            // 浮动工具栏模式
            if (useDockedToolbar && !editingWithIme) {
                val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
                val tintColor = MaterialTheme.colorScheme.secondaryContainer
                AnimatedVisibility(
                    visible = isToolbarVisible,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = -DownloadToolbarBottomGap)
                        .zIndex(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // ── 主工具栏 ──
                        if (dlBackdrop != null) {
                            // 液态玻璃模式：用 Row + drawBackdrop 替代 HorizontalFloatingToolbar
                            Row(
                                modifier = Modifier
                                    .height(DownloadToolbarHeight)
                                    .drawBackdrop(
                                        backdrop = dlBackdrop,
                                        shape = { ContinuousCapsule },
                                        effects = {
                                            vibrancy()
                                            blur(4.dp.toPx())
                                            lens(16.dp.toPx(), 32.dp.toPx())
                                        },
                                        onDrawSurface = { drawRect(surfaceColor) }
                                    )
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val modes = listOf(
                                    Triple(SearchMode.VOICE_ONLY, "语音", Icons.Outlined.RecordVoiceOver),
                                    Triple(SearchMode.ALL_CATEGORIES, "分类", Icons.Outlined.Category),
                                    Triple(SearchMode.FILE_SEARCH, "文件搜索", Icons.Outlined.FindInPage),
                                    Triple(SearchMode.PORTRAIT, "立绘", Icons.Outlined.Image)
                                )
                                modes.forEach { (mode, label, icon) ->
                                    val isSelected = searchMode == mode
                                    val selectedIcon = when (mode) {
                                        SearchMode.VOICE_ONLY -> Icons.Default.RecordVoiceOver
                                        SearchMode.ALL_CATEGORIES -> Icons.Default.Category
                                        SearchMode.FILE_SEARCH -> Icons.Default.FindInPage
                                        SearchMode.PORTRAIT -> Icons.Default.Image
                                    }
                                    IconButton(
                                        onClick = { changeMode(mode) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            if (isSelected) selectedIcon else icon,
                                            contentDescription = label,
                                            modifier = Modifier.size(26.dp),
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            // 非玻璃模式：使用有透明度的 Capsule Surface 替代 HorizontalFloatingToolbar
                            Surface(
                                shape = ContinuousCapsule,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.height(DownloadToolbarHeight)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxHeight().padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val modes = listOf(
                                        Triple(SearchMode.VOICE_ONLY, "语音", Icons.Outlined.RecordVoiceOver),
                                        Triple(SearchMode.ALL_CATEGORIES, "分类", Icons.Outlined.Category),
                                        Triple(SearchMode.FILE_SEARCH, "文件搜索", Icons.Outlined.FindInPage),
                                        Triple(SearchMode.PORTRAIT, "立绘", Icons.Outlined.Image)
                                    )
                                    modes.forEach { (mode, label, icon) ->
                                        val isSelected = searchMode == mode
                                        val selectedIcon = when (mode) {
                                            SearchMode.VOICE_ONLY -> Icons.Default.RecordVoiceOver
                                            SearchMode.ALL_CATEGORIES -> Icons.Default.Category
                                            SearchMode.FILE_SEARCH -> Icons.Default.FindInPage
                                            SearchMode.PORTRAIT -> Icons.Default.Image
                                        }
                                        IconButton(
                                            onClick = { changeMode(mode) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                if (isSelected) selectedIcon else icon,
                                                contentDescription = label,
                                                modifier = Modifier.size(26.dp),
                                                tint = if (isSelected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // ── FAB ──
                        if (dlBackdrop != null) {
                            // Tinted glass FAB
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .drawBackdrop(
                                        backdrop = dlBackdrop,
                                        shape = { ContinuousCapsule },
                                        effects = {
                                            vibrancy()
                                            blur(4.dp.toPx())
                                            lens(16.dp.toPx(), 32.dp.toPx())
                                        },
                                        onDrawSurface = {
                                            drawRect(tintColor, blendMode = BlendMode.Hue)
                                            drawRect(tintColor.copy(alpha = 0.75f))
                                        }
                                    )
                                    .clickable { if (pageIsActive()) onOpenFileManager() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Outlined.FolderOpen,
                                    contentDescription = "文件管理",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        } else {
                            FloatingActionButton(
                                onClick = { if (pageIsActive()) onOpenFileManager() },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Icon(
                                    Icons.Outlined.FolderOpen,
                                    contentDescription = "文件管理"
                                )
                            }
                        }
                    }
                }
            }
        } // outer Box
    } // Scaffold content

    // --- Overlays / Sheets ---

    // 日志弹窗

    // 立绘详情 BottomSheet
    if (active && selectedPortraitCharacter != null) {
        ModalBottomSheet(
            onDismissRequest = { if (pageIsActive()) portraitVM.clearSelectedPortraitCharacter() },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = smoothCornerShape(28.dp),
            tonalElevation = 0.dp
        ) {
            if (!showFileDialog && selectedGroup == null) DownloadSnackbarHost(snackbarHostState)
            PortraitDetailContent(
                characterName = selectedPortraitCharacter,
                catalog = portraitCatalog,
                isLoading = isLoadingPortrait,
                selectedCostume = selectedPortraitCostume,
                isDownloading = isDownloading,
                onSelectCostume = { portraitVM.selectPortraitCostume(it) },
                onDownload = { buildDownloadTask()?.let { downloadVM.startDownload(it) } }
            )
        }
    }

    // 分类详情 BottomSheet
    if (active && selectedGroup != null) {
        ModalBottomSheet(
            onDismissRequest = { if (pageIsActive()) searchVM.clearSelectedGroup() },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = smoothCornerShape(28.dp)
        ) {
            if (!showFileDialog) DownloadSnackbarHost(snackbarHostState)
            CategoryDetailContent(
                group = selectedGroup,
                subCategories = subCategories,
                checkedCategories = checkedCategories,
                isScanning = isScanningTree,
                scanFailure = categoryScanFailure,
                onRetryScan = searchVM::retryCategoryScan,
                isDownloading = isDownloading,
                manualSelectionMap = manualSelectionMap,
                onCheckAll = { searchVM.checkAllCategories() },
                onUncheckAll = { searchVM.uncheckAllCategories() },
                onCategoryChecked = { cat, checked -> searchVM.setCategoryChecked(cat, checked) },
                onOpenFileDialog = { searchVM.openFileDialog(it) },
                onDownload = { buildDownloadTask()?.let { downloadVM.startDownload(it) } }
            )
        }
    }

    // 分类文件选择 BottomSheet
    if (active && showFileDialog) {
        FileSelectionSheet(
            categoryName = dialogCategoryName,
            files = dialogFileList,
            selectedUrls = dialogSelectedUrls,
            isLoading = dialogIsLoading,
            onToggle = { searchVM.toggleDialogFileSelection(it) },
            onSelectAll = { searchVM.selectAllDialogFiles() },
            onClear = { searchVM.clearDialogSelection() },
            onInvert = { searchVM.invertDialogSelection() },
            onConfirm = { searchVM.confirmFileDialog() },
            onDismiss = { if (pageIsActive()) searchVM.closeFileDialog() },
            error = dialogFailure?.message,
            onRetry = { dialogFailure?.let(searchVM::retryFileDialog) },
            snackbarHost = { DownloadSnackbarHost(snackbarHostState) },
            isActive = {
                pageIsActive() && searchVM.showFileDialog.value && searchVM.dialogCategoryName.value == dialogCategoryName &&
                    searchVM.searchMode.value == searchMode && searchVM.selectedGroup.value == selectedGroup
            }
        )
    }
}

// ─────────────────────── 顶栏 ───────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloaderTopBar(
    searchKeyword: String,
    isSearching: Boolean,
    searchHistoryList: List<String>,
    isFileSearch: Boolean,
    isExactFileSearch: Boolean,
    editingWithIme: Boolean,
    onFileSearchKindChange: (Boolean) -> Unit,
    onOpenDrawer: () -> Unit,
    showDrawerButton: Boolean,
    onOpenDownloadHistory: () -> Unit,
    onKeywordChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClearHistory: () -> Unit,
    onHistoryItemClick: (String) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.statusBarsPadding()) {
            // 标题栏
            if (!editingWithIme) Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 0.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showDrawerButton) {
                    FilledTonalIconButton(
                        onClick = onOpenDrawer,
                        modifier = Modifier.padding(horizontal = AppSpacing.medium).size(AppSizes.iconButton),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Icon(Icons.Outlined.Menu, contentDescription = "菜单", modifier = Modifier.size(AppSizes.iconMedium))
                    }
                } else {
                    Spacer(Modifier.width(AppSpacing.screen))
                }
                Text(
                    text = "资源下载",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.weight(1f))
                // 下载历史按钮
                FilledTonalIconButton(
                    onClick = onOpenDownloadHistory,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                ) {
                    Icon(Icons.Outlined.History, contentDescription = "下载历史", modifier = Modifier.size(20.dp))
                }
            }

            if (isFileSearch && !editingWithIme) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen)) {
                    SegmentedButton(
                        selected = !isExactFileSearch,
                        onClick = { onFileSearchKindChange(false) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) { Text("关键词") }
                    SegmentedButton(
                        selected = isExactFileSearch,
                        onClick = { onFileSearchKindChange(true) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) { Text("按文件名") }
                }
            }

            if (!isExactFileSearch) {
                SearchBar(
                    keyword = searchKeyword,
                    onKeywordChange = onKeywordChange,
                    onSearch = onSearch,
                    onClear = { onKeywordChange("") },
                    isSearching = isSearching,
                    placeholder = if (isFileSearch) "搜索 Wiki 文件" else "搜索角色名称…",
                    modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = 8.dp)
                )
            }

            // 搜索历史 chips
            if (!editingWithIme && !isExactFileSearch && searchHistoryList.isNotEmpty() && searchKeyword.isBlank()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    item {
                        AssistChip(
                            onClick = onClearHistory,
                            label = { Text("清除历史", style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = {
                                Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(16.dp))
                            },
                            shape = smoothCornerShape(12.dp)
                        )
                    }
                    items(searchHistoryList.size) { index ->
                        val historyItem = searchHistoryList[index]
                        SuggestionChip(
                            onClick = { onHistoryItemClick(historyItem) },
                            label = { Text(historyItem, style = MaterialTheme.typography.labelSmall) },
                            icon = {
                                Icon(Icons.Default.History, null, modifier = Modifier.size(16.dp))
                            },
                            shape = smoothCornerShape(12.dp)
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────── 横幅 ───────────────────────

@Composable
private fun RecoverableDownloadBanner(onResume: () -> Unit, onDiscard: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap),
        shape = AppShapes.compactCard,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Column(
            modifier = Modifier.padding(AppSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(AppSizes.iconMedium))
                Text("有未完成的下载任务", style = MaterialTheme.typography.titleSmall)
            }
            Text("继续时会核验并跳过已完成文件。", style = MaterialTheme.typography.bodySmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                FilledTonalButton(onClick = onResume) { Text("继续原任务") }
                TextButton(onClick = onDiscard) { Text("放弃任务（保留文件）") }
            }
        }
    }
}

@Composable
private fun NetworkBanner(isNetworkAvailable: Boolean) {
    AnimatedVisibility(
        visible = !isNetworkAvailable,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = AppShapes.compactCard,
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Outlined.WifiOff,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    "当前无网络连接",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SearchErrorBanner(
    searchError: String?,
    isNetworkAvailable: Boolean,
    onRetry: () -> Unit
) {
    AnimatedVisibility(
        visible = searchError != null && isNetworkAvailable,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = AppShapes.compactCard,
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    searchError ?: "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text("重试", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
