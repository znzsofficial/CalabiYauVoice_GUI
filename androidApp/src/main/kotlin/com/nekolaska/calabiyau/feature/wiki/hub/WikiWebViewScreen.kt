package com.nekolaska.calabiyau.feature.wiki.hub

import android.content.Intent
import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Wiki 主页地址 */
const val WIKI_HOME_URL = "https://wiki.biligame.com/klbq/%E9%A6%96%E9%A1%B5"

private val WIKI_BOTTOM_TOOLBAR_SNACKBAR_OFFSET = 88.dp

/** Local hint only; the server verifies sign-in. */
fun hasWikiLoginCookie(): Boolean {
    return try {
        val cm = CookieManager.getInstance()
        val rootCookies = cm.getCookie("https://wiki.biligame.com").orEmpty()
        val klbqCookies = cm.getCookie("https://wiki.biligame.com/klbq/").orEmpty()
        "$rootCookies; $klbqCookies".split(";").any { it.trim().startsWith("DedeUserID=") }
    } catch (_: Exception) {
        false
    }
}

@Composable
internal fun WikiWebViewScreen(
    onExitWiki: (() -> Unit)? = null,
    initialUrl: String = WIKI_HOME_URL,
    onInitialUrlConsumed: (() -> Unit)? = null,
    loginMode: WikiLoginMode? = null,
    onChangeLoginMode: (WikiLoginMode) -> Unit = {},
    useTopBarMode: Boolean = false
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val allowedInitialUrl = remember(initialUrl) { WikiNavigationPolicy.documentUrl(initialUrl) }
    if (allowedInitialUrl == null) {
        LaunchedEffect(initialUrl) {
            handleWikiNavigation(context, initialUrl) {}
            onInitialUrlConsumed?.invoke()
            onExitWiki?.invoke()
        }
        return
    }
    val host = rememberWikiWebViewHost()
    // Passport can set cookies from a script without navigating the main document.
    if (loginMode != null) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle, host) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(500L)
                    WikiAuthHelper.refreshCookies()
                }
            }
        }
    }
    val viewLifetime = host.lifetime
    val currentUrl = host.currentUrl ?: allowedInitialUrl
    val pageTitle = host.pageTitle
    var showMenu by remember { mutableStateOf(false) }
    var textZoomLevel by remember { mutableIntStateOf(100) }
    val isToolbarVisible = host.isToolbarVisible
    val actionOwner = host.view
    val pageLoad = actionOwner?.pageLoad ?: WikiWebLoadState(problem = host.recoveryProblem)
    val library = rememberWikiLibrary()
    val article = remember(pageLoad.visibleUrl, pageLoad.problem, pageLoad.attempt?.committed) {
        pageLoad.libraryEntry()
    }
    fun articleVisible() = actionOwner != null && viewLifetime.isMain(actionOwner) &&
        actionOwner.pageLoad.libraryEntry() == article
    LaunchedEffect(actionOwner, article) {
        if (article != null && articleVisible()) library.visit(article)
    }
    val [canGoBack, canGoForward] = actionOwner?.historyControls ?: (false to false)
    val isLoading = pageLoad.isLoading || (actionOwner == null && pageLoad.problem == null)
    val pageAction = if (isLoading) WikiWebPageAction.STOP else pageLoad.action(canGoBack)
    val networkError = (pageLoad.problem as? WikiWebProblem.Network)?.error
    val pageAddress = pageLoad.visibleUrl.takeIf { pageLoad.problem == null && pageLoad.attempt == null } ?: currentUrl
    val displayUrl = networkError?.url ?: pageAddress
    val performPageAction: () -> Unit = perform@{
        val owner = actionOwner?.takeIf(viewLifetime::isMain) ?: return@perform
        val activeLoad = owner.pageLoad
        if (activeLoad.problem != pageLoad.problem || activeLoad.attempt?.url != pageLoad.attempt?.url) return@perform
        owner.performPageAction(pageAction, pageAddress)
    }
    val goBack: () -> Unit = { actionOwner?.takeIf(viewLifetime::isMain)?.navigateHistory(forward = false) }
    val goForward: () -> Unit = { actionOwner?.takeIf(viewLifetime::isMain)?.navigateHistory(forward = true) }
    val goHome: () -> Unit = { actionOwner?.takeIf(viewLifetime::isMain)?.loadWikiUrl(WIKI_HOME_URL, pageAddress) }
    val openInBrowser: (() -> Unit)? = if (networkError?.canRetry == false) null else {
        { context.startActivity(Intent(Intent.ACTION_VIEW, displayUrl.toUri())) }
    }

    // Snackbar
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val showSnack: (String) -> Unit = remember(snackbarScope, snackbarHostState) {
        { msg -> snackbarScope.launch { snackbarHostState.showSnackbar(msg) }; }
    }
    val copyText = rememberPlainTextClipboardCopier { showSnack(resources.getString(R.string.web_link_copied)) }
    val pendingApkDownloads = rememberWikiApkDownloads(snackbarHostState, showSnack)
    val showLoginReturnSnack: () -> Unit = remember(host, resources, snackbarScope, snackbarHostState) {
        {
            val passportOwner = host.view
            snackbarScope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = resources.getString(R.string.signin_return_hint),
                    actionLabel = resources.getString(R.string.signin_return),
                    withDismissAction = true,
                    duration = SnackbarDuration.Indefinite
                )
                if (result == SnackbarResult.ActionPerformed) {
                    passportOwner?.takeIf(viewLifetime::isMain)?.loadWikiUrl(WIKI_HOME_URL, null)
                }
            }
        }
    }
    LaunchedEffect(loginMode) {
        if (loginMode == WikiLoginMode.Wiki) {
            snackbarHostState.showSnackbar(resources.getString(R.string.drawer_login_hint))
        }
    }

    // 返回键拦截 —— 在 WebView 中可后退时拦截返回键
    BackHandler(enabled = canGoBack, onBack = goBack)
    // 顶栏模式：无法后退时按返回键退出 WebView
    BackHandler(enabled = useTopBarMode && !canGoBack && onExitWiki != null) {
        onExitWiki?.invoke()
    }

    // 侧栏模式 = 有退出回调且非顶栏模式（底部工具栏）
    // 顶栏模式 = useTopBarMode（仅顶栏，无底部工具栏）
    val isSidebarMode = onExitWiki != null && !useTopBarMode
    val overflowMenu: @Composable () -> Unit = {
        Box {
            IconButton(onClick = { showMenu = true }) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = resources.getString(R.string.web_more),
                    modifier = Modifier.size(if (isSidebarMode) 22.dp else 20.dp)
                )
            }
            WikiOverflowMenu(
                showMenu = showMenu,
                onDismiss = { showMenu = false },
                textZoomLevel = textZoomLevel,
                onZoomIn = { textZoomLevel = (textZoomLevel + 15).coerceAtMost(200) },
                onZoomOut = { textZoomLevel = (textZoomLevel - 15).coerceAtLeast(50) },
                onResetZoom = { textZoomLevel = 100 },
                onOpenInBrowser = openInBrowser,
                onShare = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, displayUrl)
                        putExtra(Intent.EXTRA_TITLE, pageTitle)
                    }
                    context.startActivity(Intent.createChooser(intent, null))
                },
                onGoBack = goBack.takeIf { useTopBarMode && canGoBack },
                onGoHome = goHome.takeIf { !isSidebarMode && !useTopBarMode },
                onGoForward = goForward.takeIf { !isSidebarMode && canGoForward }
            )
        }
    }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    if (loginMode != null) {
                        WikiLoginBar(loginMode, onChangeLoginMode, { onExitWiki?.invoke() }) {
                            actionOwner?.takeIf(viewLifetime::isMain)?.loadWikiUrl(WIKI_HOME_URL, null)
                        }
                    } else Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(
                                horizontal = if (isSidebarMode) 10.dp else 4.dp,
                                vertical = 4.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onExitWiki != null) {
                            // 有退出回调：显示退出按钮（侧栏模式 & 顶栏模式共用）
                            IconButton(onClick = { onExitWiki.invoke() }) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.ExitToApp,
                                            contentDescription = resources.getString(R.string.web_exit),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                        } else {
                            // 无退出回调：后退按钮
                            IconButton(
                                onClick = goBack,
                                enabled = canGoBack
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    resources.getString(R.string.web_back),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // 标题 + URL
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(smoothCornerShape(16.dp))
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                                        alpha = 0.5f
                                    )
                                )
                                .clickable {
                                    copyText("URL", displayUrl)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = pageTitle,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                 text = displayUrl.removePrefix("https://").removePrefix("http://"),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (article != null) WikiFavoriteButton(library, article, isActive = ::articleVisible)
                        if (!isSidebarMode) {
                            // 主页模式：刷新/停止 + 溢出菜单
                            IconButton(
                                onClick = performPageAction
                            ) {
                                Icon(
                                    pageAction.icon,
                                    resources.getString(pageAction.labelRes),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            overflowMenu()
                        } else {
                            // 侧栏模式：加载和错误时，也能从顶栏操作。
                            if (isLoading || pageLoad.problem != null) {
                                IconButton(
                                    onClick = performPageAction
                                ) {
                                    Icon(
                                        pageAction.icon,
                                        resources.getString(pageAction.labelRes),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 加载进度条
                    AnimatedVisibility(
                        visible = isLoading,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        LinearProgressIndicator(
                            progress = { pageLoad.progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                                alpha = 0.5f
                            )
                        )
                    }
                }
            }
        },
        bottomBar = {},
        snackbarHost = {
            val snackbarBottomPadding = if (isSidebarMode && isToolbarVisible) {
                WIKI_BOTTOM_TOOLBAR_SNACKBAR_OFFSET
            } else {
                0.dp
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = snackbarBottomPadding)
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = smoothCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.inversePrimary
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                host.Content(
                    allowedInitialUrl, loginMode, textZoomLevel, onInitialUrlConsumed,
                    showLoginReturnSnack, pendingApkDownloads, showSnack
                )
                WikiWebLoadOverlay(
                    pageLoad, isLoading, isSidebarMode, loginMode, pageAction, performPageAction, showSnack
                )
            } // content Box

            // 悬浮式底部工具栏，实现下滑隐藏，上滑出现
            if (isSidebarMode) {
                AnimatedVisibility(
                    visible = isToolbarVisible,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    WikiBottomToolbar(
                        canGoBack = canGoBack,
                        canGoForward = canGoForward,
                        pageAction = pageAction,
                        onGoBack = goBack,
                        onGoForward = goForward,
                        onPageAction = performPageAction,
                        onGoHome = goHome,
                        overflowMenu = overflowMenu
                    )
                }
            }
        } // outer Box
    }

    val imageUrl = host.imageUrl
    if (imageUrl != null && actionOwner != null) {
        WikiWebImageDialog(imageUrl, actionOwner, viewLifetime, host::dismissImage, showSnack)
    }
}
