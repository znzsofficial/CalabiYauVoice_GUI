package com.nekolaska.calabiyau.core.navigation

import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.capsule.ContinuousRoundedRectangle
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.ui.LocalHighReadabilityDrawer
import com.nekolaska.calabiyau.core.ui.LocalLiquidGlassEnabled
import com.nekolaska.calabiyau.core.ui.LocalSnackbarHostState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.wiki.WikiAccountState
import com.nekolaska.calabiyau.feature.download.DownloadViewModel
import com.nekolaska.calabiyau.feature.download.PortraitViewModel
import com.nekolaska.calabiyau.feature.download.SearchViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun MainScreen(
    searchVM: SearchViewModel,
    downloadVM: DownloadViewModel,
    portraitVM: PortraitViewModel,
    shortcutTarget: String? = null,
    shortcutRequestKey: Int = 0
) {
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

    val destinationState = rememberSaveableStateHolder()
    val nav = rememberSaveable(saver = Saver<MainNavigationState, List<Any>>(
        save = { ArrayList(it.snapshot()) },
        restore = { MainNavigationState.restore(it, destinationState::removeState) }
    )) {
        MainNavigationState(shortcutTarget, shortcutRequestKey, destinationState::removeState)
    }
    val drawerNavigation = remember(coroutineScope) { DrawerNavigationQueue(coroutineScope) }
    var pendingDrawerNavigation by remember { mutableStateOf<Any?>(null) }
    var drawerWidthPx by remember { mutableIntStateOf(0) }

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

    LaunchedEffect(shortcutTarget, shortcutRequestKey) {
        if (nav.shortcut(shortcutTarget, shortcutRequestKey)) {
            cancelDrawerNavigation()
            coroutineScope.launch { drawerState.close() }
        }
    }

    val modalDrawerVisible by remember(useExpandedLayout, drawerState, drawerWidthPx) {
        androidx.compose.runtime.derivedStateOf {
            modalDrawerCoversContent(useExpandedLayout, drawerState.isOpen || drawerState.targetValue == DrawerValue.Open,
                drawerState.isAnimationRunning, drawerState.currentOffset, drawerWidthPx)
        }
    }
    val backTarget = nav.backTarget(modalDrawerVisible, drawerState.isOpen)
    val visit = nav.visit
    val picker = nav.picker
    // ── 预测性返回：手势驱动当前页缩小/平移/淡出，可取消 ──
    var predictiveActive by remember { mutableStateOf(false) }
    var predictiveProgress by remember { mutableFloatStateOf(0f) }
    var drawerOpening by remember { mutableStateOf(false) }

    fun performBack() {
        if (visit !== nav.visit || picker !== nav.picker) return
        cancelDrawerNavigation()
        if (backTarget == MainBackTarget.CloseDrawer) {
            coroutineScope.launch { drawerState.close() }
        } else {
            nav.back(visit, backTarget, picker)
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
            // 手势取消时仅复位动画。
        } finally {
            predictiveActive = false
            predictiveProgress = 0f
        }
    }

    LaunchedEffect(nav.destination) { AudioPlayerManager.stop() }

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
            targetState = nav.destination,
            transitionSpec = {
                fadeIn(tween(200, easing = FastOutSlowInEasing))
                    .togetherWith(fadeOut(tween(100, easing = FastOutLinearInEasing)))
            },
            label = "MainPageTransition"
        ) { destination ->
            destinationState.SaveableStateProvider(mainDestinationStateKey(destination, nav.generation)) {
                MainDestinationPage(
                    destination, nav, account, searchVM, downloadVM, portraitVM,
                    openDrawer = openDrawer,
                    showDrawerButton = !useExpandedLayout,
                    modalDrawerVisible = modalDrawerVisible,
                    downloadInteractive = {
                        !predictiveActive && !drawerOpening && !modalDrawerVisible && pendingDrawerNavigation == null
                    }
                )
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
        if (visit !== nav.visit) return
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
                try {
                    if (visit === nav.visit && pendingDrawerNavigation === navigation) action()
                }
                finally { finishNavigation() }
            }
        )
    }

    val drawerContent: @Composable () -> Unit = {
        AppDrawerContent(
            account = account,
            currentDestination = nav.destination,
            onDestinationSelected = { dest -> afterDrawerClosed { nav.select(dest) } },
            onLoginRequested = { afterDrawerClosed { nav.login() } },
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
                        gesturesEnabled = nav.destination != DrawerDestination.WIKI && nav.webUrl == null,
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
