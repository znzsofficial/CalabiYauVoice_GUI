package com.nekolaska.calabiyau.feature.download

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.MutableTransitionState
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.DownloadStatusBar
import com.nekolaska.calabiyau.core.ui.LiquidGlassTuning
import com.nekolaska.calabiyau.core.ui.LocalLiquidGlassEnabled
import com.nekolaska.calabiyau.core.ui.LocalSnackbarHostState
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.liquidGlass
import data.SearchMode
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import portrait.PortraitCostume

private val DownloadToolbarHeight = 64.dp
private val DownloadToolbarBottomGap = AppSpacing.screen

private data class DownloadModeItem(
    val mode: SearchMode,
    val labelRes: Int,
    val icon: ImageVector,
    val activeIcon: ImageVector
)

private val downloadModes = listOf(
    DownloadModeItem(SearchMode.VOICE_ONLY, R.string.ui_voice, Icons.Outlined.RecordVoiceOver, Icons.Filled.RecordVoiceOver),
    DownloadModeItem(SearchMode.ALL_CATEGORIES, R.string.ui_category_tab, Icons.Outlined.Category, Icons.Filled.Category),
    DownloadModeItem(SearchMode.FILE_SEARCH, R.string.ui_files, Icons.Outlined.FindInPage, Icons.Filled.FindInPage),
    DownloadModeItem(SearchMode.PORTRAIT, R.string.ui_artwork, Icons.Outlined.Image, Icons.Filled.Image)
)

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
    val strings = LocalResources.current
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
    val searchFailure = searchVM.searchFailure.collectAsState().value?.takeIf {
        !isExactFileSearch && !isSearching && it.mode == searchMode && it.keyword == searchMode.sourceKeyword(searchKeyword)
    }

    // ── DownloadViewModel 状态 ──
    val isDownloading by downloadVM.isDownloading.collectAsState()
    val downloadProgress by downloadVM.downloadProgress.collectAsState()
    val downloadStatusText by downloadVM.downloadStatusText.collectAsState()
    val favorites by downloadVM.favorites.collectAsState()
    val hasNetworkRoute by downloadVM.hasNetworkRoute.collectAsState()
    val recoverableRequest by downloadVM.recoverableRequest.collectAsState()

    // ── PortraitViewModel 状态 ──
    val selectedPortraitCharacter = portraitVM.selectedPortraitCharacter.collectAsState().value
    val portraitCatalog = portraitVM.portraitCatalog.collectAsState().value
    val isLoadingPortrait by portraitVM.isLoadingPortrait.collectAsState()
    val selectedPortraitCostume = portraitVM.selectedPortraitCostume.collectAsState().value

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

    fun ownsPortraitSheet(name: String): Boolean = pageIsActive() &&
        searchVM.searchMode.value == SearchMode.PORTRAIT && portraitVM.selectedPortraitCharacter.value == name

    fun isCurrentPortraitResult(name: String): Boolean = pageIsActive() &&
        searchVM.searchMode.value == SearchMode.PORTRAIT && name in searchVM.portraitCharacters.value

    /** 根据当前搜索模式构造下载任务 */
    fun buildDownloadTask(portraitCostume: PortraitCostume? = null): DownloadTask? {
        if (!pageIsActive() || searchVM.searchMode.value != searchMode) return null
        return when (searchMode) {
            SearchMode.PORTRAIT -> {
                val name = selectedPortraitCharacter ?: return null
                val catalog = portraitCatalog ?: return null
                val costume = portraitCostume ?: return null
                if (!ownsPortraitSheet(name) || portraitVM.isLoadingPortrait.value ||
                    portraitVM.portraitCatalog.value !== catalog || catalog.characterName != name ||
                    portraitVM.selectedPortraitCostume.value !== costume || costume !in catalog.costumes
                ) return null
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

    // The search error is inline unless a sheet is covering the search pane.
    val hasOpenSheet = showFileDialog || selectedGroup != null || selectedPortraitCharacter != null
    LaunchedEffect(searchVM, snackbarHostState, active, searchMode, fileSearchByName, searchKeyword, hasOpenSheet) {
        if (!active) return@LaunchedEffect
        searchVM.errorEvent.collectLatest { failure ->
            if (!searchVM.canRetrySearch(failure)) return@collectLatest
            if (!searchVM.showFileDialog.value && searchVM.selectedGroup.value == null &&
                portraitVM.selectedPortraitCharacter.value == null) return@collectLatest
            val action = snackbarHostState.showSnackbar(strings.getString(failure.titleRes), strings.getString(R.string.ui_retry), duration = SnackbarDuration.Short)
            if (action == SnackbarResult.ActionPerformed) searchVM.retrySearch(failure)
        }
    }
    LaunchedEffect(downloadVM, snackbarHostState) {
        launch {
            downloadVM.noticeEvent.collect { warning ->
                snackbarHostState.showSnackbar(strings.getString(warning.label), duration = SnackbarDuration.Long)
            }
        }
        downloadVM.errorEvent.collectLatest { failure ->
            // Failure text already includes any resume warning. Dismissing the notice must not drop it.
            snackbarHostState.currentSnackbarData?.dismiss()
            val message = failure.render(strings)
            val duration = if ('\n' in message) SnackbarDuration.Long else SnackbarDuration.Short
            snackbarHostState.showSnackbar(message, strings.getString(R.string.ui_retry), duration = duration)
                .let { action ->
                    if (action == SnackbarResult.ActionPerformed && pageIsActive() &&
                        downloadVM.recoverableRequest.value === failure.request
                    ) downloadVM.retryDownload(failure.request)
                }
        }
    }

    // 处理返回键
    BackHandler(enabled = active && selectedPortraitCharacter != null) {
        if (selectedPortraitCharacter != null && ownsPortraitSheet(selectedPortraitCharacter)) {
            portraitVM.clearSelectedPortraitCharacter()
        }
    }
    BackHandler(enabled = active && selectedGroup != null && selectedPortraitCharacter == null) {
        if (pageIsActive()) searchVM.clearSelectedGroup()
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            DownloaderTopBar(
                searchKeyword = searchKeyword.orEmpty(),
                isSearching = isSearching,
                searchHistoryList = searchHistoryList,
                isFileSearch = isFileSearch,
                isExactFileSearch = isExactFileSearch,
                editingWithIme = editingWithIme,
                onFileSearchKindChange = { byName ->
                    if (pageIsActive() && searchVM.searchMode.value == SearchMode.FILE_SEARCH &&
                        searchVM.fileSearchByName.value == isExactFileSearch
                    ) {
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
                // NavigationBar handles bottom insets in classic mode. In floating mode this
                // bottomBar owns them, including while there is no active download/selection.
                modifier = Modifier.windowInsetsPadding(
                    if (useDockedToolbar && !editingWithIme) NavigationBarDefaults.windowInsets
                    else WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                )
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
                        statusText = downloadStatusText?.render(strings).orEmpty(),
                        onCancel = { if (pageIsActive()) downloadVM.cancelDownload() }
                    )
                }
                // 经典底部应用栏模式
                if (!useDockedToolbar && !editingWithIme) {
                    DownloadNavigationBar(searchMode = searchMode, onModeChange = ::changeMode)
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
        val background = MaterialTheme.colorScheme.background
        val useGlass = LocalLiquidGlassEnabled.current.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val dock = if (useDockedToolbar && !editingWithIme) {
            remember { MutableTransitionState(isToolbarVisible) }.apply { targetState = isToolbarVisible }
        } else null
        val dlBackdrop = if (useGlass && dock != null && (dock.currentState || dock.targetState || !dock.isIdle)) {
            rememberLayerBackdrop {
                drawRect(background)
                drawContent()
            }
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
                    NetworkBanner(hasNetworkRoute)
                    recoverableRequest?.takeIf { !isDownloading }?.let { request ->
                        RecoverableDownloadBanner(
                            onResume = {
                                if (pageIsActive() && downloadVM.recoverableRequest.value === request) downloadVM.retryDownload(request)
                            },
                            onDiscard = {
                                if (pageIsActive() && downloadVM.recoverableRequest.value === request) downloadVM.discardRecoverableDownload()
                            }
                        )
                    }
                }
                if (searchMode == SearchMode.VOICE_ONLY && !editingWithIme) {
                    OutlinedButton(
                        onClick = {
                            if (pageIsActive() && searchVM.searchMode.value == SearchMode.VOICE_ONLY) {
                                focusManager.clearFocus()
                                onOpenVoiceLines()
                            }
                        },
                        modifier = Modifier
                            .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall)
                            .minimumInteractiveComponentSize(),
                        shape = TacticalStyle.compactCardShape,
                        border = TacticalStyle.cardBorder(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                        contentPadding = PaddingValues(horizontal = AppSpacing.large, vertical = AppSpacing.small)
                    ) {
                        Icon(
                            Icons.Outlined.FormatQuote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(AppSizes.iconSmall)
                        )
                        Spacer(Modifier.width(AppSpacing.itemGap))
                        Text(strings.getString(R.string.ui_voice_lines))
                    }
                }
                // 内容区
                Box(modifier = Modifier.weight(1f).fillMaxWidth().nestedScroll(nestedScrollConnection)) {
                    when {
                        searchFailure != null -> {
                            WikiListGroupError(
                                message = searchFailure.issue.render(strings),
                                loading = false,
                                title = strings.getString(searchFailure.titleRes),
                                modifier = Modifier.verticalScroll(rememberScrollState()).padding(
                                    start = AppSpacing.screen, end = AppSpacing.screen,
                                    top = AppSpacing.itemGap, bottom = listBottomPadding
                                ),
                                tactical = true,
                                onRetry = { searchVM.retrySearch(searchFailure) }
                            )
                        }
                        searchMode == SearchMode.FILE_SEARCH -> {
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
                                    onToggle = { searchVM.toggleFileSearchSelection(it) },
                                    onSelectAll = { searchVM.selectAllFileSearchResults() },
                                    onClearSelection = { searchVM.clearFileSearchSelection() },
                                    onInvertSelection = { searchVM.invertFileSearchSelection() },
                                    isActive = { pageIsActive() && searchVM.isKeywordFileSearchActive() }
                                )
                            }
                        }

                        searchMode == SearchMode.PORTRAIT -> {
                            PortraitGrid(
                                characters = portraitCharacters,
                                bottomContentPadding = listBottomPadding,
                                characterAvatars = characterAvatars,
                                hasSearched = hasSearched,
                                favorites = favorites,
                                onToggleFavorite = { name ->
                                    if (isCurrentPortraitResult(name)) downloadVM.toggleFavorite(name)
                                },
                                onSelectCharacter = { name ->
                                    if (isCurrentPortraitResult(name)) portraitVM.onSelectPortraitCharacter(name)
                                }
                            )
                        }

                        else -> {
                            CategoryGroupList(
                                characterGroups = characterGroups,
                                bottomContentPadding = listBottomPadding,
                                characterAvatars = characterAvatars,
                                hasSearched = hasSearched,
                                favorites = favorites,
                                onToggleFavorite = { downloadVM.toggleFavorite(it) },
                                onSelectGroup = {
                                    if (searchVM.searchMode.value == searchMode && it in searchVM.characterGroups.value) searchVM.onSelectGroup(it)
                                }
                            )
                        }
                    }
                } // content Box
            } // Column

            if (dock != null) {
                AnimatedVisibility(
                    visibleState = dock,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = -DownloadToolbarBottomGap)
                        .zIndex(1f)
                ) {
                    DownloadFloatingToolbar(
                        searchMode = searchMode,
                        backdrop = dlBackdrop,
                        onModeChange = ::changeMode,
                        onOpenFileManager = { if (pageIsActive()) onOpenFileManager() }
                    )
                }
            }
        } // outer Box
    } // Scaffold content

    // --- Overlays / Sheets ---

    // 立绘详情 BottomSheet
    if (active && searchMode == SearchMode.PORTRAIT && selectedPortraitCharacter != null) {
        WikiSheetFrame(onDismiss = {
            if (ownsPortraitSheet(selectedPortraitCharacter)) portraitVM.clearSelectedPortraitCharacter()
        }) {
            if (!showFileDialog && selectedGroup == null) DownloadSnackbarHost(snackbarHostState)
            PortraitDetailContent(
                characterName = selectedPortraitCharacter,
                catalog = portraitCatalog,
                isLoading = isLoadingPortrait,
                selectedCostume = selectedPortraitCostume,
                isDownloading = isDownloading,
                onSelectCostume = { costume ->
                    if (ownsPortraitSheet(selectedPortraitCharacter) && portraitCatalog != null &&
                        portraitVM.portraitCatalog.value === portraitCatalog && costume in portraitCatalog.costumes
                    ) portraitVM.selectPortraitCostume(costume)
                },
                onDownload = { costume -> buildDownloadTask(costume)?.let(downloadVM::startDownload) }
            )
        }
    }

    // 分类详情 BottomSheet
    if (active && selectedGroup != null) {
        WikiSheetFrame(onDismiss = { if (pageIsActive()) searchVM.clearSelectedGroup() }) {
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
            error = dialogFailure?.issue,
            onRetry = { dialogFailure?.let(searchVM::retryFileDialog) },
            snackbarHost = { DownloadSnackbarHost(snackbarHostState) },
            isActive = {
                pageIsActive() && searchVM.showFileDialog.value && searchVM.dialogCategoryName.value == dialogCategoryName &&
                    searchVM.searchMode.value == searchMode && searchVM.selectedGroup.value == selectedGroup
            }
        )
    }
}

@Composable
private fun DownloadNavigationBar(searchMode: SearchMode, onModeChange: (SearchMode) -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = colors.onPrimaryContainer,
        selectedTextColor = colors.primary,
        indicatorColor = colors.primaryContainer,
        unselectedIconColor = colors.onSurfaceVariant,
        unselectedTextColor = colors.onSurfaceVariant
    )
    NavigationBar(containerColor = colors.background, tonalElevation = 0.dp) {
        downloadModes.forEach { item ->
            val selected = searchMode == item.mode
            NavigationBarItem(
                selected = selected,
                onClick = { onModeChange(item.mode) },
                icon = { Icon(if (selected) item.activeIcon else item.icon, contentDescription = null) },
                label = {
                    Text(
                        strings.getString(item.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = itemColors
            )
        }
    }
}

@Composable
private fun DownloadFloatingToolbar(
    searchMode: SearchMode,
    backdrop: Backdrop?,
    onModeChange: (SearchMode) -> Unit,
    onOpenFileManager: () -> Unit
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
    ) {
        Row(
            modifier = Modifier
                .height(DownloadToolbarHeight)
                .downloadDockSurface(backdrop, colors.surfaceContainerHighest)
                .padding(horizontal = AppSpacing.itemGap)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
        ) {
            val itemShape = TacticalStyle.tileShape
            downloadModes.forEach { item ->
                val selected = searchMode == item.mode
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(itemShape)
                        .background(if (selected) colors.primaryContainer else Color.Transparent)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onModeChange(item.mode) }),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (selected) item.activeIcon else item.icon,
                        contentDescription = strings.getString(item.labelRes),
                        tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(56.dp)
                .downloadDockSurface(backdrop, colors.secondaryContainer)
                .clickable(role = Role.Button, onClick = onOpenFileManager),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = strings.getString(R.string.drawer_files), tint = colors.onSecondaryContainer)
        }
    }
}

@Composable
private fun Modifier.downloadDockSurface(backdrop: Backdrop?, containerColor: Color): Modifier {
    val shape = TacticalStyle.cardShape
    val material = if (backdrop == null) {
        Modifier.clip(shape).background(containerColor)
    } else {
        Modifier.liquidGlass(
            shadow = null,
            backdrop = backdrop,
            shape = { shape },
            tuning = LiquidGlassTuning(surfaceColor = containerColor.copy(alpha = 0.90f))
        )
    }
    return then(material).border(TacticalStyle.cardBorder(), shape)
}

// ─────────────────────── 顶栏 ───────────────────────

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
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        ) {
            if (!editingWithIme) {
                TopAppBar(
                    title = { Text(strings.getString(R.string.shortcut_downloader), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        if (showDrawerButton) {
                            DownloadTopAction(Icons.Outlined.Menu, strings.getString(R.string.drawer_menu), onClick = onOpenDrawer)
                        }
                    },
                    actions = {
                        DownloadTopAction(Icons.Outlined.History, strings.getString(R.string.ui_download_history), onClick = onOpenDownloadHistory)
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.background,
                        scrolledContainerColor = colors.background
                    )
                )
            }

            if (isFileSearch && !editingWithIme) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                ) {
                    TacticalFilterChip(
                        label = strings.getString(R.string.ui_keyword),
                        selected = !isExactFileSearch,
                        onClick = { onFileSearchKindChange(false) }
                    )
                    TacticalFilterChip(
                        label = strings.getString(R.string.ui_file_names),
                        selected = isExactFileSearch,
                        onClick = { onFileSearchKindChange(true) }
                    )
                }
            }

            if (!isExactFileSearch) {
                SearchBar(
                    keyword = searchKeyword,
                    onKeywordChange = onKeywordChange,
                    onSearch = onSearch,
                    onClear = { onKeywordChange("") },
                    isSearching = isSearching,
                    placeholder = if (isFileSearch) strings.getString(R.string.ui_search_wiki_files) else strings.getString(R.string.ui_search_agents),
                    modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall)
                )
            }

            // 搜索历史 chips
            if (!editingWithIme && !isExactFileSearch && searchHistoryList.isNotEmpty() && searchKeyword.isBlank()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = AppSpacing.screen),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                ) {
                    item {
                        AssistChip(
                            onClick = onClearHistory,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                            label = { Text(strings.getString(R.string.ui_clear_search_history), style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = {
                                Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(16.dp))
                            },
                            shape = TacticalStyle.badgeShape,
                            border = TacticalStyle.tileBorder()
                        )
                    }
                    items(searchHistoryList, key = { "history:$it" }) { historyItem ->
                        SuggestionChip(
                            onClick = { onHistoryItemClick(historyItem) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                            label = {
                                Text(
                                    historyItem,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            icon = {
                                Icon(Icons.Default.History, null, modifier = Modifier.size(16.dp))
                            },
                            shape = TacticalStyle.badgeShape,
                            border = TacticalStyle.tileBorder()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTopAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { contentDescription = label }
    ) {
        TacticalFramedIcon(icon, iconTint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ─────────────────────── 横幅 ───────────────────────

@Composable
private fun RecoverableDownloadBanner(onResume: () -> Unit, onDiscard: () -> Unit) {
    val strings = LocalResources.current
    TacticalCard(
        modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall),
        accentColor = MaterialTheme.colorScheme.primary
    ) {
        Column(
            modifier = Modifier.padding(AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                TacticalFramedIcon(Icons.Outlined.Download, size = TacticalStyle.compactIconFrameSize)
                Text(strings.getString(R.string.ui_unfinished_download), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                strings.getString(R.string.ui_completed_files_will_be_verified_and_skipped),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                FilledTonalButton(
                    onClick = onResume,
                    shape = TacticalStyle.tileShape,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) { Text(strings.getString(R.string.ui_resume)) }
                TextButton(
                    onClick = onDiscard,
                    shape = TacticalStyle.tileShape,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(strings.getString(R.string.ui_discard_task_and_keep_files))
                }
            }
        }
    }
}

@Composable
private fun NetworkBanner(hasNetworkRoute: Boolean) {
    val strings = LocalResources.current
    AnimatedVisibility(
        visible = !hasNetworkRoute,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        TacticalCard(
            modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall),
            compact = true
        ) {
            Row(
                modifier = Modifier.padding(AppSpacing.itemGap),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                TacticalFramedIcon(
                    Icons.Outlined.WifiOff,
                    size = TacticalStyle.compactIconFrameSize,
                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    strings.getString(R.string.ui_no_connection),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private val ResourceSearchFailure.titleRes: Int
    get() = when (mode) {
        SearchMode.FILE_SEARCH -> R.string.ui_file_search_failed
        SearchMode.PORTRAIT -> R.string.ui_artwork_search_failed
        SearchMode.VOICE_ONLY, SearchMode.ALL_CATEGORIES -> R.string.ui_category_search_failed
    }
