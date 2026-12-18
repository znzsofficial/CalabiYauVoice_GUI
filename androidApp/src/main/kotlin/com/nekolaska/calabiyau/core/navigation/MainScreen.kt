package com.nekolaska.calabiyau.core.navigation

import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BuildCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemColors
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.capsule.ContinuousRoundedRectangle
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.LiquidGlassTuning
import com.nekolaska.calabiyau.core.ui.LocalHighReadabilityDrawer
import com.nekolaska.calabiyau.core.ui.LocalLiquidGlassEnabled
import com.nekolaska.calabiyau.core.ui.LocalSnackbarHostState
import com.nekolaska.calabiyau.core.ui.liquidGlass
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.CookieSessionGuard
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import com.nekolaska.calabiyau.core.wiki.CustomProfileEditDialog
import com.nekolaska.calabiyau.core.wiki.WikiAccountState
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import com.nekolaska.calabiyau.core.wiki.WikiUserApi
import com.nekolaska.calabiyau.feature.download.DownloadHistoryScreen
import com.nekolaska.calabiyau.feature.download.DownloadViewModel
import com.nekolaska.calabiyau.feature.download.DownloaderScreen
import com.nekolaska.calabiyau.feature.download.PortraitViewModel
import com.nekolaska.calabiyau.feature.download.SearchViewModel
import com.nekolaska.calabiyau.feature.settings.SettingsScreen
import com.nekolaska.calabiyau.feature.tools.FileManagerDirectoryPickerConfig
import com.nekolaska.calabiyau.feature.tools.FileManagerPickerMode
import com.nekolaska.calabiyau.feature.tools.FileManagerScreen
import com.nekolaska.calabiyau.feature.tools.ToolsHomeScreen
import com.nekolaska.calabiyau.feature.tools.toolBrowserLocation
import com.nekolaska.calabiyau.feature.wiki.hub.WikiHubScreen
import com.nekolaska.calabiyau.feature.wiki.hub.WikiLoginScreen
import com.nekolaska.calabiyau.feature.wiki.hub.WikiRoute
import com.nekolaska.calabiyau.feature.wiki.hub.WikiWebViewScreen
import com.nekolaska.calabiyau.feature.wiki.hub.decodeRoute
import com.nekolaska.calabiyau.feature.wiki.hub.encode
import data.ApiResult
import data.CustomUserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private data class ToolFileManagerOverlayState(
    val initialPath: String? = null,
    val directoryPickerConfig: FileManagerDirectoryPickerConfig? = null,
    val onDirectoryPicked: ((String) -> Unit)? = null,
    val onFilesPicked: ((List<String>) -> Unit)? = null
)

private sealed interface MainBackTarget {
    data object CloseDrawer : MainBackTarget
    data object CloseToolOverlay : MainBackTarget
    data object CloseHubWebView : MainBackTarget
    data object ExitWikiToPrevious : MainBackTarget
    data object BackToDownloader : MainBackTarget
    data object GoHome : MainBackTarget
}

/** 侧栏导航目的地 */
enum class DrawerDestination {
    WIKI_HUB,          // 首页（Wiki 主页）
    WIKI,              // Wiki 浏览器（从侧栏进入）
    DOWNLOADER,        // 资源下载
    FILE_MANAGER,      // 文件管理
    TOOLS,             // 素材工具
    DOWNLOAD_HISTORY,  // 下载历史（仅从资源下载页打开）
    MESSAGE_BOARD,     // 留言板（登录用户）
    SETTINGS           // 设置
}

private fun shortcutTargetToHubPage(shortcutTarget: String?): WikiRoute = when (shortcutTarget) {
    "characters" -> WikiRoute.Characters
    else -> WikiRoute.Home
}

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun MainScreen(
    searchVM: SearchViewModel,
    downloadVM: DownloadViewModel,
    portraitVM: PortraitViewModel,
    shortcutTarget: String? = null,
    shortcutRequestKey: Int = 0
) {
    val strings = LocalResources.current
    val coroutineScope = rememberCoroutineScope()
    val account = remember(coroutineScope) { WikiAccountState(coroutineScope) }
    val lifecycleOwner = LocalLifecycleOwner.current
    // Cookie 变化驱动身份，而不是“已有用户信息便不再刷新”。
    LaunchedEffect(account, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                account.syncAccount()
                kotlinx.coroutines.delay(500.milliseconds)
            }
        }
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    // 根据 Shortcut 目标决定初始页面
    val initialDestination = remember {
        when (shortcutTarget) {
            "characters" -> DrawerDestination.WIKI_HUB  // Hub 内再导航到角色列表
            "downloader" -> DrawerDestination.DOWNLOADER
            "wiki" -> DrawerDestination.WIKI
            else -> DrawerDestination.WIKI_HUB
        }
    }
    var currentDestination by rememberSaveable {
        mutableStateOf(initialDestination)
    }
    var hubStartPage by rememberSaveable(stateSaver = Saver<WikiRoute, String>(
        save = { it.encode() }, restore = { decodeRoute(it) ?: WikiRoute.Home }
    )) {
        mutableStateOf(shortcutTargetToHubPage(shortcutTarget))
    }
    var hubResetToken by rememberSaveable { mutableIntStateOf(0) }
    val destinationState = rememberSaveableStateHolder()
    val drawerNavigation = remember(coroutineScope) { DrawerNavigationQueue(coroutineScope) }
    var pendingDrawerNavigation by remember { mutableStateOf<Any?>(null) }
    var drawerWidthPx by remember { mutableIntStateOf(0) }
    var lastHandledShortcutRequestKey by rememberSaveable { mutableIntStateOf(shortcutRequestKey) }

    fun cancelDrawerNavigation() {
        pendingDrawerNavigation = null
        drawerNavigation.cancel()
    }

    // ── 自适应布局：平板/折叠屏使用常驻侧栏 ──
    val activity = LocalActivity.current
    val windowSizeClass = activity?.let { calculateWindowSizeClass(it) }
    val useExpandedLayout = windowSizeClass?.widthSizeClass == WindowWidthSizeClass.Expanded
    LaunchedEffect(useExpandedLayout) {
        cancelDrawerNavigation()
        if (useExpandedLayout) drawerState.snapTo(DrawerValue.Closed)
    }
    var toolFileManagerOverlay by remember { mutableStateOf<ToolFileManagerOverlayState?>(null) }
    // 记录 Wiki 浏览器是从哪里打开的（Hub 或侧栏）
    var wikiEnteredFromHub by rememberSaveable { mutableStateOf(false) }
    var wikiSigningIn by rememberSaveable { mutableStateOf(false) }
    // 记录进入侧栏 Wiki 前的页面，退出时回到该页面
    var previousDestination by rememberSaveable { mutableStateOf(DrawerDestination.WIKI_HUB) }
    // 子页面内嵌 WebView 可见时禁用 Drawer 手势
    var childWebViewVisible by remember { mutableStateOf(false) }
    // Hub 内打开的子 WebView（叠加在 Hub 之上，不参与导航枚举）
    var hubWebViewUrl by rememberSaveable { mutableStateOf<String?>(null) }

    fun openWikiHub(page: WikiRoute = WikiRoute.Home, resetStack: Boolean = true) {
        wikiEnteredFromHub = false
        hubStartPage = page
        if (resetStack) {
            destinationState.removeState(mainDestinationStateKey(DrawerDestination.WIKI_HUB, hubResetToken))
            hubResetToken++
        }
        hubWebViewUrl = null
        currentDestination = DrawerDestination.WIKI_HUB
    }

    LaunchedEffect(shortcutTarget, shortcutRequestKey) {
        val target = shortcutTarget ?: return@LaunchedEffect
        if (shortcutRequestKey == lastHandledShortcutRequestKey) return@LaunchedEffect

        cancelDrawerNavigation()
        coroutineScope.launch { drawerState.close() }
        toolFileManagerOverlay = null
        when (target) {
            "characters" -> openWikiHub(page = WikiRoute.Characters)
            "downloader" -> currentDestination = DrawerDestination.DOWNLOADER
            "wiki" -> {
                wikiEnteredFromHub = false
                wikiSigningIn = false
                previousDestination = wikiReturnDestination(currentDestination, previousDestination)
                currentDestination = DrawerDestination.WIKI
            }
            else -> openWikiHub()
        }
        lastHandledShortcutRequestKey = shortcutRequestKey
    }

    val modalDrawerVisible by remember(useExpandedLayout, drawerState, drawerWidthPx) {
        androidx.compose.runtime.derivedStateOf {
            modalDrawerCoversContent(useExpandedLayout, drawerState.isOpen || drawerState.targetValue == DrawerValue.Open,
                drawerState.isAnimationRunning, drawerState.currentOffset, drawerWidthPx)
        }
    }
    val backTarget = when {
        modalDrawerVisible -> MainBackTarget.CloseDrawer
        toolFileManagerOverlay != null -> MainBackTarget.CloseToolOverlay
        hubWebViewUrl != null -> MainBackTarget.CloseHubWebView
        currentDestination == DrawerDestination.WIKI && !drawerState.isOpen -> MainBackTarget.ExitWikiToPrevious
        currentDestination == DrawerDestination.DOWNLOAD_HISTORY && !drawerState.isOpen -> MainBackTarget.BackToDownloader
        currentDestination != DrawerDestination.WIKI_HUB
                && currentDestination != DrawerDestination.WIKI
                && !drawerState.isOpen -> MainBackTarget.GoHome
        else -> null
    }
    // ── 预测性返回：手势驱动当前页缩小/平移/淡出，可取消 ──
    var predictiveActive by remember { mutableStateOf(false) }
    var predictiveProgress by remember { mutableFloatStateOf(0f) }
    var drawerOpening by remember { mutableStateOf(false) }

    fun performBack() {
        cancelDrawerNavigation()
        when (backTarget) {
            MainBackTarget.CloseDrawer -> coroutineScope.launch { drawerState.close() }
            MainBackTarget.CloseToolOverlay -> toolFileManagerOverlay = null
            MainBackTarget.CloseHubWebView -> hubWebViewUrl = null
            MainBackTarget.ExitWikiToPrevious -> currentDestination = previousDestination
            MainBackTarget.BackToDownloader -> currentDestination = DrawerDestination.DOWNLOADER
            MainBackTarget.GoHome -> openWikiHub(resetStack = false)
            null -> Unit
        }
    }

    PredictiveBackHandler(enabled = backTarget != null) { progress ->
        try {
            progress.collect { event ->
                predictiveActive = true
                predictiveProgress = event.progress
            }
            performBack()
        } catch (e: CancellationException) {
            // 手势取消：恢复页面（状态复位由下方 LaunchedEffect/下一手势处理）
        } finally {
            predictiveActive = false
            predictiveProgress = 0f
        }
    }

    // 切换页面时停止音频播放；离开 Hub 时清掉残留的子 WebView 叠层
    LaunchedEffect(currentDestination) {
        AudioPlayerManager.stop()
        if (currentDestination != DrawerDestination.WIKI_HUB) hubWebViewUrl = null
    }

    val openDrawer: () -> Unit = {
        if (!useExpandedLayout && !drawerOpening) {
            drawerOpening = true
            coroutineScope.launch {
                try { drawerState.open() }
                finally { drawerOpening = false }
            }
        }
    }

    // ── 页面内容（Drawer 和 PermanentDrawer 共用） ──
    // Movable content keeps identity on resize; updated content keeps callbacks and VMs fresh.
    val latestPageContent by rememberUpdatedState<@Composable () -> Unit> {
        // 预测性返回手势期间，主内容区跟随手指缩小/淡出
        val predictiveBackModifier = Modifier.graphicsLayer {
            if (predictiveActive) {
                val p = predictiveProgress.coerceIn(0f, 1f)
                scaleX = 1f - 0.07f * p
                scaleY = 1f - 0.07f * p
                alpha = 1f - 0.25f * p
                shape = ContinuousRoundedRectangle((24 * p).dp)
                clip = p > 0.02f
            }
        }
        AnimatedContent(
            modifier = Modifier.fillMaxSize().then(predictiveBackModifier),
            targetState = currentDestination,
            transitionSpec = {
                fadeIn(tween(200, easing = FastOutSlowInEasing))
                    .togetherWith(fadeOut(tween(100, easing = FastOutLinearInEasing)))
            },
            label = "MainPageTransition"
        ) { destination ->
        // Only Bundle-safe UI state is retained. Inactive pages/WebViews are still disposed.
        destinationState.SaveableStateProvider(mainDestinationStateKey(destination, hubResetToken)) {
        when (destination) {
            DrawerDestination.DOWNLOADER -> {
                DownloaderScreen(
                    searchVM = searchVM,
                    downloadVM = downloadVM,
                    portraitVM = portraitVM,
                    onOpenDrawer = openDrawer,
                    showDrawerButton = !useExpandedLayout,
                    isActive = {
                        currentDestination == DrawerDestination.DOWNLOADER && !predictiveActive &&
                            !drawerOpening && !modalDrawerVisible && pendingDrawerNavigation == null
                    },
                    onOpenFileManager = { currentDestination = DrawerDestination.FILE_MANAGER },
                    onOpenDownloadHistory = { currentDestination = DrawerDestination.DOWNLOAD_HISTORY }
                )
            }

            DrawerDestination.WIKI -> {
                val exitWiki = {
                    wikiSigningIn = false
                    currentDestination = previousDestination
                }
                if (wikiSigningIn) {
                    // Only authenticated MediaWiki userinfo can complete a sign-in.
                    LaunchedEffect(account.userInfo) {
                        if (account.userInfo != null && currentDestination == DrawerDestination.WIKI && wikiSigningIn) {
                            exitWiki()
                        }
                    }
                    WikiLoginScreen(onExit = exitWiki)
                } else {
                    WikiWebViewScreen(onExitWiki = if (wikiEnteredFromHub) null else exitWiki)
                }
            }
            DrawerDestination.WIKI_HUB -> {
                // Hub 内子 WebView 直接叠加在 Hub 上（不切换导航目的地，保留 Hub 状态）
                Box {
                    WikiHubScreen(
                        onOpenDrawer = openDrawer,
                        showDrawerButton = !useExpandedLayout,
                        isOverlaid = hubWebViewUrl != null || modalDrawerVisible || currentDestination != DrawerDestination.WIKI_HUB,
                        initialPage = hubStartPage,
                        resetKey = hubResetToken,
                        onOpenWikiUrl = { url ->
                            hubWebViewUrl = url
                            wikiEnteredFromHub = true
                        }
                    )
                    if (hubWebViewUrl != null) {
                        WikiWebViewScreen(
                            onExitWiki = { hubWebViewUrl = null },
                            initialUrl = hubWebViewUrl!!,
                            useTopBarMode = true
                        )
                    }
                }
            }
            DrawerDestination.MESSAGE_BOARD -> {
                MessageBoardScreen(
                    onBack = { openWikiHub(resetStack = false) }
                )
            }
            DrawerDestination.FILE_MANAGER -> {
                FileManagerScreen(
                    rootPath = AppPrefs.savePath,
                    onBack = { openWikiHub(resetStack = false) }
                )
            }
            DrawerDestination.TOOLS -> {
                Box(Modifier.fillMaxSize()) {
                    ToolsHomeScreen(
                        onBack = { openWikiHub(resetStack = false) },
                        backEnabled = toolFileManagerOverlay == null,
                        onOpenFileManager = { path ->
                            toolFileManagerOverlay = ToolFileManagerOverlayState(initialPath = path)
                        },
                        onPickDirectoryFromFileManager = { initialPath, title, description, onPicked ->
                            toolFileManagerOverlay = ToolFileManagerOverlayState(
                                initialPath = initialPath,
                                directoryPickerConfig = FileManagerDirectoryPickerConfig(
                                    title = title,
                                    description = description
                                ),
                                onDirectoryPicked = onPicked
                            )
                        },
                        onPickFilesFromFileManager = { initialPath, title, description, allowMultiSelect, onOpenSystemPicker, onPicked ->
                            toolFileManagerOverlay = ToolFileManagerOverlayState(
                                initialPath = initialPath,
                                directoryPickerConfig = FileManagerDirectoryPickerConfig(
                                    title = title,
                                    description = description,
                                    actionLabel = if (allowMultiSelect) strings.getString(R.string.ui_confirm_selection) else strings.getString(R.string.ui_select_file),
                                    pickMode = FileManagerPickerMode.FILES,
                                    allowMultiSelect = allowMultiSelect,
                                    systemPickerLabel = strings.getString(R.string.ui_open_system_picker),
                                    onOpenSystemPicker = {
                                        toolFileManagerOverlay = null
                                        onOpenSystemPicker()
                                    }
                                ),
                                onFilesPicked = onPicked
                            )
                        }
                    )

                    AnimatedVisibility(
                        visible = toolFileManagerOverlay != null,
                        enter = fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 6 },
                        exit = fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { it / 6 }
                    ) {
                        val overlay = toolFileManagerOverlay
                        if (overlay != null) {
                            // FileManagerScreen checks initialPath against this root; a tool result
                            // is only an initial location and must never grant management authority.
                            val savedRoot = AppPrefs.savePath
                            val location = remember(savedRoot, overlay.initialPath) { toolBrowserLocation(savedRoot, overlay.initialPath) }
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                FileManagerScreen(
                                    rootPath = location.rootPath,
                                    initialPath = location.initialPath,
                                    onBack = { toolFileManagerOverlay = null },
                                    directoryPickerConfig = overlay.directoryPickerConfig,
                                    onDirectoryPicked = { file ->
                                        overlay.onDirectoryPicked?.invoke(file.absolutePath)
                                        toolFileManagerOverlay = null
                                    },
                                    onFilesPicked = { files ->
                                        overlay.onFilesPicked?.invoke(files.map { it.absolutePath })
                                        toolFileManagerOverlay = null
                                    }
                                )
                            }
                        }
                    }
                }
            }
            DrawerDestination.DOWNLOAD_HISTORY -> {
                DownloadHistoryScreen(
                    downloadVM = downloadVM,
                    onBack = { currentDestination = DrawerDestination.DOWNLOADER }
                )
            }

            DrawerDestination.SETTINGS -> {
                SettingsScreen(
                    isActive = { currentDestination == DrawerDestination.SETTINGS && !modalDrawerVisible },
                    onBack = { openWikiHub(resetStack = false) }
                )
            }
        }
        }
        }
    }
    val pageContent = remember { movableContentOf { latestPageContent() } }

    // 通用页面/侧栏提示；下载页自行消费 SharedFlow 错误并提供带底栏避让的宿主。
    val snackbarHostState = remember { SnackbarHostState() }

    val liquidGlassEnabled = LocalLiquidGlassEnabled.current.value
    val highReadabilityDrawer = LocalHighReadabilityDrawer.current.value
    val configuration = LocalConfiguration.current
    val useLiquidGlassDrawer = liquidGlassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    val recordDrawerBackdrop = shouldRecordDrawerBackdrop(useLiquidGlassDrawer, useExpandedLayout, modalDrawerVisible)
    val mainLayerBackdrop = rememberLayerBackdrop()
    val emptyBackdrop = remember { emptyBackdrop() }
    val drawerBackdrop = if (useLiquidGlassDrawer) mainLayerBackdrop else emptyBackdrop

    // Finish the drawer motion before constructing a potentially expensive destination.
    fun afterDrawerClosed(action: () -> Unit) {
        val navigation = Any()
        pendingDrawerNavigation = navigation
        fun finishNavigation() {
            if (pendingDrawerNavigation === navigation) pendingDrawerNavigation = null
        }
        drawerNavigation.navigate(
            closeDrawer = {
                try {
                    if (!useExpandedLayout) drawerState.close()
                } catch (e: CancellationException) {
                    finishNavigation()
                    throw e
                }
            },
            action = {
                try { action() }
                finally { finishNavigation() }
            }
        )
    }

    val drawerContent: @Composable () -> Unit = {
        AppDrawerContent(
            account = account,
            currentDestination = currentDestination,
            onDestinationSelected = { dest ->
                afterDrawerClosed {
                    if (dest == DrawerDestination.WIKI) {
                        wikiEnteredFromHub = false
                        wikiSigningIn = false
                        previousDestination = wikiReturnDestination(currentDestination, previousDestination)
                    }
                    if (dest == DrawerDestination.WIKI_HUB) {
                        openWikiHub(resetStack = shouldResetHubOnSelection(currentDestination, dest))
                    } else {
                        currentDestination = dest
                    }
                }
            },
            onLoginRequested = {
                afterDrawerClosed {
                    wikiEnteredFromHub = false
                    previousDestination = wikiReturnDestination(currentDestination, previousDestination)
                    currentDestination = DrawerDestination.WIKI
                    wikiSigningIn = true
                }
            },
            backdrop = drawerBackdrop,
            liquidGlassEnabled = useLiquidGlassDrawer,
            highReadabilityDrawer = highReadabilityDrawer,
            onDrawerWidthChanged = { drawerWidthPx = it }
        )
    }

    // ── 根据屏幕宽度选择布局 ──
    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                if (useExpandedLayout) {
                    PermanentNavigationDrawer(
                        drawerContent = drawerContent,
                        content = {
                            Box(modifier = Modifier.fillMaxSize().then(if (recordDrawerBackdrop) Modifier.layerBackdrop(mainLayerBackdrop) else Modifier)) {
                                pageContent()
                            }
                        }
                    )
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        gesturesEnabled = !childWebViewVisible
                                && currentDestination != DrawerDestination.WIKI
                                && hubWebViewUrl == null,
                        drawerContent = drawerContent,
                        content = {
                            Box(modifier = Modifier.fillMaxSize().then(if (recordDrawerBackdrop) Modifier.layerBackdrop(mainLayerBackdrop) else Modifier)) {
                                pageContent()
                            }
                        }
                    )
                }
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                ) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = smoothCornerShape(16.dp),
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        actionColor = MaterialTheme.colorScheme.inversePrimary
                    )
                }
            }
        }
    }
}

// ─────────────────────── 侧栏内容 ───────────────────────

private class ProfileEditor(
    val user: WikiUserApi.UserInfo,
    val profile: CustomUserProfile?,
    val session: CookieSessionGuard.Ticket,
    val accountRevision: Int
)

@Composable
private fun AppDrawerContent(
    account: WikiAccountState,
    currentDestination: DrawerDestination,
    onDestinationSelected: (DrawerDestination) -> Unit,
    onLoginRequested: () -> Unit,
    backdrop: Backdrop = emptyBackdrop(),
    liquidGlassEnabled: Boolean = LocalLiquidGlassEnabled.current.value,
    highReadabilityDrawer: Boolean = AppPrefs.highReadabilityDrawer,
    onDrawerWidthChanged: (Int) -> Unit = {}
) {
    // ── Wiki 用户信息状态（提升到 ModalDrawerSheet 外，底部弹窗也能访问） ──
    val wikiUserInfo = account.userInfo
    val customProfile = account.profile
    val isLoadingUserInfo = account.loading
    val accountRevision = account.revision
    var showUserInfoSheet by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<ProfileEditor?>(null) }
    val drawerContentShape = smoothCornerShape(28.dp)
    val useHighReadability = liquidGlassEnabled && highReadabilityDrawer
    val drawerItemColors = if (useHighReadability) {
        NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            unselectedContainerColor = Color.Transparent,
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedBadgeColor = MaterialTheme.colorScheme.onPrimaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurface,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface,
            unselectedBadgeColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        NavigationDrawerItemDefaults.colors()
    }
    val drawerSectionContainerColor = when {
        useHighReadability -> MaterialTheme.colorScheme.surface.copy(alpha = 0.35f)
        else -> Color.Transparent
    }

    ModalDrawerSheet(
        drawerShape = drawerContentShape,
        drawerContainerColor = if (liquidGlassEnabled) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(300.dp)
            .onSizeChanged { onDrawerWidthChanged(it.width) }
            .liquidGlass(
                backdrop = backdrop,
                shape = { drawerContentShape },
                blurRadius = if (useHighReadability) 8.dp else 5.dp,
                surfaceAlpha = if (useHighReadability) 0.42f else 0.26f,
                tuning = LiquidGlassTuning(
                    brightness = if (useHighReadability) 0.02f else -0.06f,
                    contrast = if (useHighReadability) 1.14f else 1.08f,
                    saturation = if (useHighReadability) 1.04f else 1.10f
                ),
                enabled = liquidGlassEnabled
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
        Spacer(Modifier.height(16.dp))

        // 标题 + 图标
        Row(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = smoothCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(6.dp)
                )
            }
            Text(
                text = stringResource(R.string.drawer_brand),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        LaunchedEffect(accountRevision) {
            showUserInfoSheet = false
            if (editor?.accountRevision != accountRevision) editor = null
        }

        // 打开用户信息弹窗时刷新自定义档案（同步其他端的修改）
        LaunchedEffect(showUserInfoSheet) {
            if (!showUserInfoSheet) return@LaunchedEffect
            account.refreshProfile()
        }

        if (wikiUserInfo != null) {
            WikiUserInfoCard(
                userInfo = wikiUserInfo,
                customProfile = customProfile,
                onClick = { showUserInfoSheet = true },
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
            )
        } else if (!isLoadingUserInfo) {
            WikiLoginPromptCard(
                onClick = onLoginRequested,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
            )
        } else if (isLoadingUserInfo) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 28.dp, vertical = 8.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Text(
                    text = stringResource(R.string.drawer_profile),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp))

        Spacer(Modifier.height(8.dp))

        DrawerSection(title = stringResource(R.string.drawer_discover), containerColor = drawerSectionContainerColor) {
            DrawerNavItem(
                icon = Icons.Outlined.Home,
                label = stringResource(R.string.drawer_home),
                selected = currentDestination == DrawerDestination.WIKI_HUB,
                onClick = { onDestinationSelected(DrawerDestination.WIKI_HUB) },
                colors = drawerItemColors
            )
            DrawerNavItem(
                icon = Icons.Outlined.Language,
                label = "Wiki",
                selected = currentDestination == DrawerDestination.WIKI,
                onClick = { onDestinationSelected(DrawerDestination.WIKI) },
                colors = drawerItemColors,
                badge = {
                    if (wikiUserInfo != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = smoothCornerShape(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.drawer_signed_in),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.drawer_signed_out),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
            DrawerNavItem(
                icon = Icons.Outlined.Forum,
                label = stringResource(R.string.drawer_board),
                selected = currentDestination == DrawerDestination.MESSAGE_BOARD,
                onClick = { onDestinationSelected(DrawerDestination.MESSAGE_BOARD) },
                colors = drawerItemColors
            )
        }

        DrawerSection(title = stringResource(R.string.drawer_tools), containerColor = drawerSectionContainerColor) {
            DrawerNavItem(
                icon = Icons.Outlined.Download,
                label = stringResource(R.string.drawer_download),
                selected = currentDestination == DrawerDestination.DOWNLOADER,
                onClick = { onDestinationSelected(DrawerDestination.DOWNLOADER) },
                colors = drawerItemColors
            )
            DrawerNavItem(
                icon = Icons.Outlined.FolderOpen,
                label = stringResource(R.string.drawer_files),
                selected = currentDestination == DrawerDestination.FILE_MANAGER,
                onClick = { onDestinationSelected(DrawerDestination.FILE_MANAGER) },
                colors = drawerItemColors
            )
            DrawerNavItem(
                icon = Icons.Outlined.BuildCircle,
                label = stringResource(R.string.drawer_media),
                selected = currentDestination == DrawerDestination.TOOLS,
                onClick = { onDestinationSelected(DrawerDestination.TOOLS) },
                colors = drawerItemColors
            )
        }

        DrawerSection(title = stringResource(R.string.drawer_system), containerColor = drawerSectionContainerColor) {
            DrawerNavItem(
                icon = Icons.Outlined.Settings,
                label = stringResource(R.string.settings_home),
                selected = currentDestination == DrawerDestination.SETTINGS,
                onClick = { onDestinationSelected(DrawerDestination.SETTINGS) },
                colors = drawerItemColors
            )
        }

        Spacer(Modifier.height(16.dp))
        } // Column
    }

    // ── 用户信息底部弹窗 ──
    if (showUserInfoSheet && wikiUserInfo != null) {
        WikiUserInfoBottomSheet(
            userInfo = wikiUserInfo,
            customProfile = customProfile,
            onDismiss = { showUserInfoSheet = false },
            profileReady = account.profileLoaded,
            profileLoading = account.loading,
            onEditProfile = {
                if (showUserInfoSheet && account.revision == accountRevision && editor == null) {
                    if (account.profileLoaded && !account.loading) {
                        val session = WikiAuthHelper.getWikiCookies()?.let(WikiAuthHelper::beginCookieRequest)
                        if (session != null && WikiAuthHelper.isCurrentRequest(session)) {
                            editor = ProfileEditor(wikiUserInfo, account.profile, session, accountRevision)
                        }
                    } else account.refreshProfile()
                }
            }
        )
    }

    editor?.takeIf { it.accountRevision == accountRevision }?.let { dialog ->
        key(dialog) {
            val isOpen = { editor === dialog && account.revision == dialog.accountRevision }
            CustomProfileEditDialog(
                currentProfile = dialog.profile,
                bid = dialog.user.name,
                wikiUserId = dialog.user.id,
                editorSession = dialog.session,
                isOpen = isOpen,
                onDismiss = { if (isOpen()) editor = null },
                onSaved = { saved ->
                    if (isOpen()) {
                        account.acceptSavedProfile(saved)
                        editor = null
                    }
                }
            )
        }
    }


}

@Composable
private fun DrawerSection(
    title: String,
    containerColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 28.dp, top = 14.dp, bottom = 8.dp)
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = smoothCornerShape(24.dp),
        color = containerColor
    ) {
        Column(
            modifier = Modifier.padding(vertical = 4.dp),
            content = content
        )
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun DrawerNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    colors: NavigationDrawerItemColors,
    badge: (@Composable () -> Unit)? = null
) {
    NavigationDrawerItem(
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(label) },
        badge = badge,
        selected = selected,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        shape = smoothCornerShape(22.dp),
        colors = colors
    )
}

// ─────────────────────── Wiki 用户信息卡片（侧栏摘要） ───────────────────────

@Composable
private fun WikiLoginPromptCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = smoothCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.PersonOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.drawer_signed_out),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.drawer_sign_in),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.drawer_login),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun WikiUserInfoCard(
    userInfo: WikiUserApi.UserInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    customProfile: data.CustomUserProfile? = null
) {
    val strings = LocalResources.current
    Card(
        modifier = modifier,
        shape = smoothCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 头像圆圈（自定义头像优先，否则首字母）
            CustomProfileAvatar(
                profile = customProfile,
                fallbackText = userInfo.name,
                modifier = Modifier.size(36.dp)
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val displayName = customProfile?.customName?.takeIf { it.isNotBlank() } ?: userInfo.name
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (customProfile?.customName?.isNotBlank() == true) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "(${userInfo.name})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val cardBadge = customProfile?.badge
                    if (!cardBadge.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = smoothCornerShape(6.dp)
                        ) {
                            Text(
                                text = cardBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = strings.getString(R.string.ui_edit_count, userInfo.editCount),
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = strings.getString(R.string.page_details),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// ─────────────────────── Wiki 用户信息底部弹窗 ───────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WikiUserInfoBottomSheet(
    userInfo: WikiUserApi.UserInfo,
    customProfile: data.CustomUserProfile? = null,
    onDismiss: () -> Unit,
    profileReady: Boolean = true,
    profileLoading: Boolean = false,
    onEditProfile: () -> Unit = {}
) {
    val strings = LocalResources.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(strings.getString(R.string.ui_profile), strings.getString(R.string.ui_my_edits), strings.getString(R.string.ui_watchlist))

    // 编辑贡献状态
    var contributions by remember { mutableStateOf<List<WikiUserApi.UserContrib>>(emptyList()) }
    var isLoadingContribs by remember { mutableStateOf(false) }
    var contribError by remember { mutableStateOf<ApiResult.Error?>(null) }

    // 监视列表状态
    var watchlist by remember { mutableStateOf<List<WikiUserApi.WatchlistItem>>(emptyList()) }
    var isLoadingWatchlist by remember { mutableStateOf(false) }
    var watchlistError by remember { mutableStateOf<ApiResult.Error?>(null) }

    // 点赞状态
    var likeCount by remember { mutableIntStateOf(0) }
    var likedByMe by remember { mutableStateOf(false) }
    var isTogglingLike by remember { mutableStateOf(false) }

    val activityScope = rememberCoroutineScope()

    // 打开弹窗即拉取点赞状态（带 Cookie 以标记自己是否已赞）
    LaunchedEffect(userInfo.id, userInfo.name) {
        when (val result = data.CustomUserApi.fetchLikes(bid = userInfo.name, wikiCookie = WikiAuthHelper.getWikiCookies())) {
            is ApiResult.Success -> {
                likeCount = result.value.count
                likedByMe = result.value.likedByMe
            }
            is ApiResult.Error -> { /* 静默 */ }
        }
    }

    fun toggleLike() {
        val cookies = WikiAuthHelper.getWikiCookies()
        if (cookies.isNullOrBlank()) return
        activityScope.launch {
            isTogglingLike = true
            when (val result = data.CustomUserApi.setLike(targetBid = userInfo.name, liked = !likedByMe, wikiCookie = cookies)) {
                is ApiResult.Success -> {
                    likedByMe = result.value.liked
                    likeCount = result.value.count
                }
                is ApiResult.Error -> { /* 静默 */ }
            }
            isTogglingLike = false
        }
    }

    // 切到编辑贡献 Tab 时自动加载
    LaunchedEffect(selectedTab) {
        if (selectedTab == 1 && contributions.isEmpty() && !isLoadingContribs) {
            isLoadingContribs = true
            contribError = null
            activityScope.launch {
                when (val result = WikiUserApi.fetchContributions(userInfo.name, limit = 30)) {
                    is ApiResult.Success -> contributions = result.value
                    is ApiResult.Error -> contribError = result
                }
                isLoadingContribs = false
            }
        }
        if (selectedTab == 2 && watchlist.isEmpty() && !isLoadingWatchlist) {
            isLoadingWatchlist = true
            watchlistError = null
            activityScope.launch {
                when (val result = WikiUserApi.fetchWatchlist(limit = 30)) {
                    is ApiResult.Success -> watchlist = result.value
                    is ApiResult.Error -> watchlistError = result
                }
                isLoadingWatchlist = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = smoothCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            // 头像 + 用户名（始终可见）
            Row(
                modifier = Modifier.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CustomProfileAvatar(
                    profile = customProfile,
                    fallbackText = userInfo.name,
                    modifier = Modifier.size(48.dp),
                    textStyle = MaterialTheme.typography.titleMedium
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val displayName = customProfile?.customName?.takeIf { it.isNotBlank() } ?: userInfo.name
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sheetBadge = customProfile?.badge
                        if (!sheetBadge.isNullOrBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = smoothCornerShape(6.dp)
                            ) {
                                Text(
                                    text = sheetBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "Wiki ID: ${userInfo.id}",
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val sheetBio = customProfile?.bio
                    if (!sheetBio.isNullOrBlank()) {
                        Text(
                            text = sheetBio,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                FilledTonalButton(onClick = onEditProfile, enabled = !profileLoading) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (profileLoading) strings.getString(R.string.ui_loading_profile) else if (profileReady) strings.getString(R.string.ui_edit_profile) else strings.getString(R.string.ui_retry_loading_profile))
                }
            }

            // 点赞行
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                FilledTonalButton(
                    onClick = { toggleLike() },
                    enabled = !isTogglingLike
                ) {
                    Icon(
                        imageVector = if (likedByMe) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = if (likedByMe) MaterialTheme.colorScheme.primary else LocalContentColor.current
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("$likeCount", style = MaterialTheme.typography.labelLarge.tacticalTabular())
                }
            }

            Spacer(Modifier.height(12.dp))

            // Tab 栏
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.primary,
                divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)) }
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title, maxLines = 1) }
                    )
                }
            }

            // Tab 内容
            when (selectedTab) {
                0 -> UserInfoTabContent(userInfo = userInfo)
                1 -> ActivityListContent(
                    items = contributions.mapIndexed { idx, contrib ->
                        ActivityItem(
                            id = contrib.revId * 10000 + idx,
                            title = contrib.title,
                            summary = contrib.comment.ifBlank { null },
                            timestamp = contrib.timestamp,
                            badge = buildString {
                                if (contrib.isNewPage) append(strings.getString(R.string.ui_new))
                                if (contrib.isMinor) append(strings.getString(R.string.ui_minor_edit))
                                val diff = contrib.sizeDiff
                                if (diff > 0) append("+$diff") else if (diff < 0) append("$diff")
                            }.trim().ifBlank { null },
                            badgePositive = contrib.sizeDiff >= 0
                        )
                    },
                    isLoading = isLoadingContribs,
                    error = contribError?.let { strings.accountError(it) },
                    emptyIcon = Icons.Outlined.Edit,
                    emptyText = strings.getString(R.string.ui_no_edits_yet),
                    loadingText = strings.getString(R.string.ui_loading_edits),
                    onRetry = {
                        isLoadingContribs = true
                        contribError = null
                        activityScope.launch {
                            when (val result = WikiUserApi.fetchContributions(userInfo.name, limit = 30)) {
                                is ApiResult.Success -> contributions = result.value
                                is ApiResult.Error -> contribError = result
                            }
                            isLoadingContribs = false
                        }
                    }
                )
                2 -> ActivityListContent(
                    items = watchlist.mapIndexed { idx, wl ->
                        ActivityItem(
                            id = wl.revId * 10000 + idx,
                            title = wl.title,
                            summary = wl.comment.ifBlank { null },
                            timestamp = wl.timestamp,
                            badge = strings.watchTypeLabel(wl.type),
                            badgePositive = true,
                            subtitle = wl.user.ifBlank { null }
                        )
                    },
                    isLoading = isLoadingWatchlist,
                    error = watchlistError?.let { strings.accountError(it) },
                    emptyIcon = Icons.Outlined.Visibility,
                    emptyText = strings.getString(R.string.ui_watchlist_empty),
                    loadingText = strings.getString(R.string.ui_loading_watchlist),
                    onRetry = {
                        isLoadingWatchlist = true
                        watchlistError = null
                        activityScope.launch {
                            when (val result = WikiUserApi.fetchWatchlist(limit = 30)) {
                                is ApiResult.Success -> watchlist = result.value
                                is ApiResult.Error -> watchlistError = result
                            }
                            isLoadingWatchlist = false
                        }
                    }
                )
            }
        }
    }
}

// ─────────────────────── 个人信息 Tab ───────────────────────

@Composable
private fun UserInfoTabContent(userInfo: WikiUserApi.UserInfo) {
    val strings = LocalResources.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 用户组标签
        if (userInfo.displayGroups.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                userInfo.displayGroups.forEach { group ->
                    Surface(
                        shape = smoothCapsuleShape(),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = strings.groupLabel(group),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // 详细信息
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            UserDetailRow(label = strings.getString(R.string.ui_edits), value = "${userInfo.editCount}")

            if (userInfo.registrationDate.isNotBlank()) {
                UserDetailRow(
                    label = strings.getString(R.string.ui_registered),
                    value = WikiUserApi.formatTimestamp(userInfo.registrationDate)
                )
            }

            if (userInfo.email.isNotBlank()) {
                UserDetailRow(label = strings.getString(R.string.ui_email), value = userInfo.email)
            }

            if (userInfo.realName.isNotBlank()) {
                UserDetailRow(label = strings.getString(R.string.ui_real_name), value = userInfo.realName)
            }
        }
    }
}

// ─────────────────────── 通用活动列表数据 ───────────────────────

private data class ActivityItem(
    val id: Long,
    val title: String,
    val summary: String? = null,
    val timestamp: String = "",
    val badge: String? = null,
    val badgePositive: Boolean = true,
    val subtitle: String? = null         // 操作者（监视列表用）
)

// ─────────────────────── 通用活动列表 Tab ───────────────────────

@Composable
private fun ActivityListContent(
    items: List<ActivityItem>,
    isLoading: Boolean,
    error: String?,
    emptyIcon: ImageVector,
    emptyText: String,
    loadingText: String,
    onRetry: () -> Unit
) {
    val strings = LocalResources.current
    when {
        isLoading -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = loadingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        error != null -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onRetry) {
                        Text(strings.getString(R.string.ui_retry))
                    }
                }
            }
        }
        items.isEmpty() -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = emptyIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = emptyText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        else -> {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    ActivityItemCard(item)
                }
            }
        }
    }
}

// ─────────────────────── 单条活动卡片 ───────────────────────

@Composable
private fun ActivityItemCard(item: ActivityItem) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
    val time = item.timestamp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(smoothCornerShape(12.dp))
            .background(bgColor)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // 页面标题 + 变更标签
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!item.badge.isNullOrBlank()) {
                    Surface(
                        shape = smoothCapsuleShape(),
                        color = if (item.badgePositive)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = item.badge,
                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                            color = if (item.badgePositive)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // 摘要/评论
            if (!item.summary.isNullOrBlank()) {
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 底部：操作者 + 时间
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (!item.subtitle.isNullOrBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (time.isNotBlank()) {
                    Text(
                        text = time,
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun UserDetailRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
