package com.nekolaska.calabiyau.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.wiki.WikiAccountState
import com.nekolaska.calabiyau.feature.community.MessageBoardScreen
import com.nekolaska.calabiyau.feature.download.DownloadHistoryScreen
import com.nekolaska.calabiyau.feature.download.DownloaderScreen
import com.nekolaska.calabiyau.feature.settings.SettingsScreen
import com.nekolaska.calabiyau.feature.tools.FileManagerScreen
import com.nekolaska.calabiyau.feature.wiki.hub.WikiHubScreen
import com.nekolaska.calabiyau.feature.wiki.hub.WikiLoginScreen
import com.nekolaska.calabiyau.feature.wiki.hub.WikiWebViewScreen

@Composable
internal fun MainDestinationPage(
    destination: DrawerDestination,
    nav: MainNavigationState,
    account: WikiAccountState,
    openDrawer: () -> Unit,
    showDrawerButton: Boolean,
    modalDrawerVisible: Boolean,
    downloadInteractive: () -> Boolean
) {
    // AnimatedContent still composes outgoing pages; they cannot acquire the incoming visit.
    val owner = if (destination == nav.destination) nav.visit else remember { Any() }
    val goHome = { nav.back(owner, MainBackTarget.GoHome) }
    when (destination) {
        DrawerDestination.DOWNLOADER -> {
            DownloaderScreen(
                searchVM = viewModel(),
                downloadVM = viewModel(),
                portraitVM = viewModel(),
                onOpenDrawer = { if (nav.owns(destination, owner)) openDrawer() },
                showDrawerButton = showDrawerButton,
                isActive = { nav.owns(destination, owner) && downloadInteractive() },
                onOpenFileManager = {
                    if (nav.owns(destination, owner)) nav.select(DrawerDestination.FILE_MANAGER)
                },
                onOpenDownloadHistory = {
                    if (nav.owns(destination, owner)) nav.select(DrawerDestination.DOWNLOAD_HISTORY)
                }
            )
        }
        DrawerDestination.WIKI -> {
            val exitWiki = { nav.back(owner, MainBackTarget.ExitWikiToPrevious) }
            if (nav.signingIn) {
                LaunchedEffect(owner) {
                    if (nav.owns(destination, owner)) account.beginLogin()
                }
                LaunchedEffect(owner, account.userInfo) {
                    if (nav.owns(destination, owner) && nav.signingIn && account.userInfo != null) {
                        account.syncAccount()
                        if (account.userInfo != null) exitWiki()
                    }
                }
                WikiLoginScreen(onExit = exitWiki)
            } else {
                WikiWebViewScreen(onExitWiki = exitWiki)
            }
        }
        DrawerDestination.WIKI_HUB -> {
            val url = nav.webUrl
            Box {
                WikiHubScreen(
                    onOpenDrawer = { if (nav.owns(destination, owner)) openDrawer() },
                    showDrawerButton = showDrawerButton,
                    isOverlaid = url != null || modalDrawerVisible || !nav.owns(destination, owner),
                    initialPage = nav.hubStart,
                    resetKey = nav.generation,
                    onOpenWikiUrl = { nav.showWeb(owner, it) }
                )
                if (url != null) {
                    WikiWebViewScreen(
                        onExitWiki = { nav.back(owner, MainBackTarget.CloseHubWebView) },
                        initialUrl = url,
                        useTopBarMode = true
                    )
                }
            }
        }
        DrawerDestination.MESSAGE_BOARD -> MessageBoardScreen(
            onBack = goHome,
            onLogin = { if (nav.owns(destination, owner)) nav.login() },
            onSessionExpired = account::sessionExpired,
            active = nav.owns(destination, owner),
            onProfileSaved = { account.acceptSavedProfile(it) }
        )
        DrawerDestination.FILE_MANAGER -> FileManagerScreen(rootPath = AppPrefs.savePath, onBack = goHome)
        DrawerDestination.TOOLS -> MainToolsPage(nav, owner)
        DrawerDestination.DOWNLOAD_HISTORY -> DownloadHistoryScreen(
            downloadVM = viewModel(),
            onBack = { nav.back(owner, MainBackTarget.BackToDownloader) }
        )
        DrawerDestination.SETTINGS -> SettingsScreen(
            isActive = { nav.owns(destination, owner) && !modalDrawerVisible },
            onBack = goHome
        )
    }
}
