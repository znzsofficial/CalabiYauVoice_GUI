package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.runtime.mutableStateOf
import kotlin.test.*

class HubNavigationTest {
    private val overlay = mutableStateOf(false)
    private val removed = mutableListOf<Long>()
    private val nav = HubNavigation(WikiRoute.Home, overlay) { removed += it }

    @Test fun repeatedRouteDoesNotShareStateOrReviveAStaleCallback() {
        val root = nav.current
        nav.push(root, WikiRoute.Home)
        assertSame(root, nav.current)
        nav.push(root, WikiRoute.Weapons)
        val first = nav.current
        nav.push(first, WikiRoute.WeaponRanking)
        nav.push(nav.current, WikiRoute.Weapons)
        val nested = nav.current
        assertTrue(nav.repeats(nested))
        assertFalse(nav.repeats(first))
        assertNotEquals(first.id, nested.id)
        nav.pop(nested)
        nav.push(nav.current, WikiRoute.Weapons)
        val replacement = nav.current
        assertEquals(replacement.target, nested.target)
        assertNotEquals(replacement.id, nested.id)
        nav.pop(nested)
        nav.push(nested, WikiRoute.Characters)
        assertSame(replacement, nav.current)
        assertNull(nav.previewTarget(nested))
        assertEquals(listOf(nested.id), removed)
    }

    @Test fun previewNeverMutatesStackAndOverlayBlocksCommit() {
        val home = nav.current
        nav.push(home, WikiRoute.Characters)
        val characters = nav.current
        assertEquals(home, nav.previewTarget(characters))
        assertFalse(nav.isActive(home))
        overlay.value = true
        assertNull(nav.previewTarget(characters))
        nav.pop(characters)
        assertSame(characters, nav.current)
        overlay.value = false
        nav.pop(characters)
        assertSame(home, nav.current)
        assertFalse(nav.handlesBack(home))
        nav.dispose()
        nav.push(home, WikiRoute.Weapons)
        assertSame(home, nav.current)
        assertFalse(nav.isActive(home))
    }

    @Test fun detailEdgesAndQuickEditorSkipSeeking() {
        nav.push(nav.current, WikiRoute.QuickEntryEditor)
        assertFalse(nav.handlesBack(nav.current))
        nav.pop(nav.current)
        nav.push(nav.current, WikiRoute.CharDetail("甲", null))
        assertTrue(nav.handlesBack(nav.current))
        assertNull(nav.previewTarget(nav.current))
        nav.push(nav.current, WikiRoute.Costumes())
        assertNull(nav.previewTarget(nav.current))
    }

    @Test fun openingEarlierWeaponUserDiscardsAllIntermediateVisits() {
        nav.push(nav.current, WikiRoute.CharDetail("甲", null))
        val original = nav.current
        nav.push(original, WikiRoute.WeaponDetail("甲武器"))
        val firstWeapon = nav.current
        nav.openWeaponUser(firstWeapon, "乙") { WikiRoute.CharDetail("乙", null) }
        val secondUser = nav.current
        nav.push(secondUser, WikiRoute.WeaponDetail("乙武器"))
        val secondWeapon = nav.current
        nav.openWeaponUser(secondWeapon, "甲") { error("already present") }
        assertSame(original, nav.current)
        assertEquals(listOf(firstWeapon.id, secondUser.id, secondWeapon.id), removed)
    }

    @Test fun restoresLegacyRouteOnlyHistory() {
        val old = listOf(WikiRoute.Home, WikiRoute.Weapons, WikiRoute.WeaponRanking)
        val restored = HubNavigation.restore(old.map { it.encode() }, overlay) {}
        assertEquals(old, restored.routes)
        assertEquals(2L, restored.current.id)
    }

    @Test fun restorationPreservesNonContiguousKeysAndRepeatedDestinations() {
        nav.push(nav.current, WikiRoute.Weapons)
        nav.push(nav.current, WikiRoute.WeaponRanking)
        nav.pop(nav.current)
        nav.push(nav.current, WikiRoute.Characters)
        nav.push(nav.current, WikiRoute.Weapons)
        val restored = HubNavigation.restore(nav.save(), overlay) {}
        assertEquals(nav.save(), restored.save())
        assertEquals(nav.current, restored.current)
        assertEquals(nav.previous, restored.previewTarget(restored.current))
        restored.push(restored.current, WikiRoute.WeaponRanking)
        assertTrue(restored.current.id > nav.current.id)
        assertEquals(WikiRoute.Home, HubNavigation.restore(emptyList(), overlay) {}.current.route)
    }
}
