package com.nekolaska.calabiyau.core.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.feature.wiki.hub.WikiRoute
import com.nekolaska.calabiyau.feature.wiki.hub.decodeRoute
import com.nekolaska.calabiyau.feature.wiki.hub.encode

internal sealed interface MainBackTarget {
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

/** Only the route and shortcut cursor survive recreation. Visits and picker callbacks never do. */
internal class MainNavigationState(
    shortcut: String?,
    private var handledRequest: Int,
    private val removeSavedPage: (String) -> Unit
) {
    var destination by mutableStateOf(when (shortcut) {
        "downloader" -> DrawerDestination.DOWNLOADER
        "wiki" -> DrawerDestination.WIKI
        else -> DrawerDestination.WIKI_HUB
    })
        private set
    var hubStart by mutableStateOf(shortcutTargetToHubPage(shortcut))
        private set
    var generation by mutableIntStateOf(0)
        private set
    var signingIn by mutableStateOf(false)
        private set
    private var previous = DrawerDestination.WIKI_HUB
    var webUrl by mutableStateOf<String?>(null)
        private set
    var picker by mutableStateOf<ToolFileManagerOverlayState?>(null)
        private set
    var visit by mutableStateOf(Any())
        private set

    fun owns(page: DrawerDestination, owner: Any) = destination == page && visit === owner

    private fun move(page: DrawerDestination, login: Boolean = false) {
        if (page == DrawerDestination.WIKI) previous = wikiReturnDestination(destination, previous)
        visit = Any()
        picker = null
        webUrl = null
        // Keep the outgoing login view until its fade finishes, without creating a browser.
        if (page == DrawerDestination.WIKI) signingIn = login
        destination = page
    }

    private fun resetHub(start: WikiRoute) {
        removeSavedPage(mainDestinationStateKey(DrawerDestination.WIKI_HUB, generation))
        generation++
        hubStart = start
        move(DrawerDestination.WIKI_HUB)
    }

    fun select(page: DrawerDestination) {
        if (shouldResetHubOnSelection(destination, page)) resetHub(WikiRoute.Home)
        else if (destination != page || page == DrawerDestination.WIKI) move(page)
    }

    fun login() = move(DrawerDestination.WIKI, login = true)

    fun shortcut(target: String?, request: Int): Boolean {
        if (target == null || request == handledRequest) return false
        handledRequest = request
        when (target) {
            "downloader" -> move(DrawerDestination.DOWNLOADER)
            "wiki" -> move(DrawerDestination.WIKI)
            else -> resetHub(shortcutTargetToHubPage(target))
        }
        return true
    }

    fun showWeb(owner: Any, url: String) {
        if (!owns(DrawerDestination.WIKI_HUB, owner) || webUrl != null) return
        visit = Any()
        webUrl = url
    }

    fun showPicker(owner: Any, request: ToolFileManagerOverlayState) {
        if (owns(DrawerDestination.TOOLS, owner) && picker == null) picker = request
    }

    fun consume(request: ToolFileManagerOverlayState, deliver: () -> Unit = {}) {
        if (picker !== request) return
        picker = null
        deliver()
    }

    fun backTarget(covered: Boolean, drawerOpen: Boolean): MainBackTarget? = when {
        covered -> MainBackTarget.CloseDrawer
        picker != null -> MainBackTarget.CloseToolOverlay
        webUrl != null -> MainBackTarget.CloseHubWebView
        drawerOpen -> null
        destination == DrawerDestination.WIKI -> MainBackTarget.ExitWikiToPrevious
        destination == DrawerDestination.DOWNLOAD_HISTORY -> MainBackTarget.BackToDownloader
        destination != DrawerDestination.WIKI_HUB -> MainBackTarget.GoHome
        else -> null
    }

    fun back(owner: Any, target: MainBackTarget?, request: ToolFileManagerOverlayState? = null) {
        if (owner !== visit || target != backTarget(false, false)) return
        when (target) {
            MainBackTarget.CloseToolOverlay -> request?.let { consume(it) }
            MainBackTarget.CloseHubWebView -> move(DrawerDestination.WIKI_HUB)
            MainBackTarget.ExitWikiToPrevious -> move(previous)
            MainBackTarget.BackToDownloader -> move(DrawerDestination.DOWNLOADER)
            MainBackTarget.GoHome -> move(DrawerDestination.WIKI_HUB)
            MainBackTarget.CloseDrawer, null -> Unit
        }
    }

    fun snapshot(): List<Any> = listOf(
        destination.name, handledRequest, hubStart.encode(), generation, previous.name,
        destination == DrawerDestination.WIKI && signingIn, webUrl.orEmpty()
    )

    companion object {
        fun restore(saved: List<Any>, removeSavedPage: (String) -> Unit): MainNavigationState =
            MainNavigationState(null, saved[1] as Int, removeSavedPage).apply {
                destination = DrawerDestination.valueOf(saved[0] as String)
                hubStart = decodeRoute(saved[2] as String) ?: WikiRoute.Home
                generation = saved[3] as Int
                previous = DrawerDestination.valueOf(saved[4] as String)
                signingIn = saved[5] as Boolean
                webUrl = (saved[6] as String).takeIf { it.isNotEmpty() }
            }
    }
}
