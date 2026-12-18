package com.nekolaska.calabiyau.core.navigation

import com.nekolaska.calabiyau.feature.wiki.hub.WikiRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MainNavigationStateTest {
    @Test fun recreationResumesTheSelectedPageUntilANewShortcutArrives() {
        val removed = mutableListOf<String>()
        val nav = MainNavigationState("characters", 7) { removed.add(it) }
        nav.select(DrawerDestination.SETTINGS)
        val restored = MainNavigationState.restore(nav.snapshot()) { removed.add(it) }
        assertFalse(restored.shortcut("characters", 7))
        assertEquals(DrawerDestination.SETTINGS, restored.destination)
        restored.back(restored.visit, MainBackTarget.GoHome)
        assertEquals(WikiRoute.Characters, restored.hubStart)
        assertTrue(removed.isEmpty())
        restored.select(DrawerDestination.WIKI_HUB)
        assertEquals(WikiRoute.Home, restored.hubStart)
        assertTrue(restored.shortcut("characters", 8))
        assertEquals(WikiRoute.Characters, restored.hubStart)
        assertEquals(listOf("WIKI_HUB:0", "WIKI_HUB:1"), removed)
    }

    @Test fun lateLoginExitCannotPopANewerBrowserOrLoseHistoryReturnPoint() {
        val nav = MainNavigationState("downloader", 1) {}
        nav.select(DrawerDestination.DOWNLOAD_HISTORY)
        nav.login()
        val restored = MainNavigationState.restore(nav.snapshot()) {}
        assertTrue(restored.signingIn)
        val login = restored.visit
        restored.shortcut("wiki", 2)
        restored.back(login, MainBackTarget.ExitWikiToPrevious)
        assertEquals(DrawerDestination.WIKI, restored.destination)
        assertFalse(restored.signingIn)
        restored.back(restored.visit, MainBackTarget.ExitWikiToPrevious)
        assertEquals(DrawerDestination.DOWNLOAD_HISTORY, restored.destination)
        restored.back(restored.visit, MainBackTarget.BackToDownloader)
        assertEquals(DrawerDestination.DOWNLOADER, restored.destination)
    }

    @Test fun sameUrlReopenedBelongsToANewOverlay() {
        val nav = MainNavigationState(null, 0) {}
        val url = "https://wiki.biligame.com/klbq/"
        nav.showWeb(nav.visit, url)
        val restored = MainNavigationState.restore(nav.snapshot()) {}
        assertEquals(url, restored.webUrl)
        val first = restored.visit
        restored.back(first, MainBackTarget.CloseHubWebView)
        restored.showWeb(restored.visit, url)
        restored.back(first, MainBackTarget.CloseHubWebView)
        assertEquals(url, restored.webUrl)
        restored.shortcut("downloader", 1)
        assertNull(restored.webUrl)
        assertEquals(MainBackTarget.GoHome, restored.backTarget(false, false))
    }

    @Test fun pickerIsConsumedBeforeDeliveryAndNeverRestoredOrReplayed() {
        val nav = MainNavigationState(null, 0) {}
        nav.select(DrawerDestination.TOOLS)
        val first = ToolFileManagerOverlayState()
        val second = ToolFileManagerOverlayState()
        val owner = nav.visit
        nav.showPicker(owner, first)
        assertEquals(MainBackTarget.CloseDrawer, nav.backTarget(true, true))
        assertNull(MainNavigationState.restore(nav.snapshot()) {}.picker)
        var deliveries = 0
        nav.consume(first) {
            deliveries++
            nav.showPicker(owner, second)
        }
        nav.consume(first) { deliveries++ }
        nav.back(owner, MainBackTarget.CloseToolOverlay, first)
        assertSame(second, nav.picker)
        nav.select(DrawerDestination.SETTINGS)
        nav.select(DrawerDestination.TOOLS)
        nav.consume(second) { deliveries++ }
        nav.showPicker(owner, first)
        assertNull(nav.picker)
        assertEquals(1, deliveries)
    }
}
