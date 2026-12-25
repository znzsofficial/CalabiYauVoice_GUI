package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.core.cache.OfflineCache.ReadTrace
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.SkillInfo
import com.nekolaska.calabiyau.feature.wiki.activity.model.ActivityEntry
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationItem
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationSection
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HubSearchLocalTest {
    @Test fun onlyConfirmedMissingFilesCanBeReusedAsEmpty() = runBlocking {
        suspend fun attempt(mark: ReadTrace.() -> Unit): Boolean {
            val slice = LocalSearchRead()
            assertNull(slice.read<String> {
                requireNotNull(currentCoroutineContext()[ReadTrace]).mark()
                ApiResult.Error("", ErrorKind.NETWORK)
            })
            return slice.reusable
        }
        assertTrue(attempt { missing = true })
        assertFalse(attempt { })
        assertFalse(attempt { missing = true; found = true })
        assertFalse(attempt { missing = true; failed = true })
    }

    @Test fun incompleteReadsRemainVisibleButCannotBeReusedAcrossSearches() = runBlocking {
        val slice = LocalSearchRead()
        assertEquals("first", slice.read { ApiResult.Success("first") })
        assertTrue(slice.reusable)
        assertNull(slice.read<String> { ApiResult.Error("", ErrorKind.PARSE) })
        assertEquals("last", slice.read { ApiResult.Success("last") })
        assertFalse(slice.reusable)

        val partial = LocalSearchRead()
        assertEquals("subset", partial.read { ApiResult.Success("subset", isPartial = true) })
        assertFalse(partial.reusable)

        val fallback = LocalSearchRead()
        assertEquals("available", fallback.read {
            requireNotNull(currentCoroutineContext()[ReadTrace]).failed = true
            ApiResult.Success("available")
        })
        assertFalse(fallback.reusable)
    }

    @Test fun resultClosesOnlyThePanelAndRejectsLateClicksUntilReopened() {
        val panel = HubSearchPanelState()
        fun click(input: String = "  M4-A1 ", active: Boolean = true, generation: Long = 4L) =
            panel.acceptResult(active, input, "M4-A1", 4L, generation)
        panel.open()
        assertFalse(click(""))
        assertFalse(click("M4"))
        assertFalse(click(active = false))
        assertFalse(click(generation = 5L))
        assertTrue(click())
        assertFalse(panel.active)
        assertFalse(click())
        panel.open()
        assertTrue(click())
        panel.open()
        panel.collapse()
        assertFalse(click())
    }

    @Test fun favoriteReopensCanonicalCharacterWithoutReplayingSkillOrPersistingArtwork() {
        val image = "https://example.org/temporary.png?version=2"
        val result = skillSearchEntries("米雪儿·李", image, listOf(SkillInfo("Q", "喵·喵", "", null))).single()
        val navigation = HubSearchNavigation()
        navigation.prepare(result.selection)
        val selected = requireNotNull(navigation.forRoute(result.targetRoute))
        navigation.consume(selected)
        val entry = requireNotNull(result.targetRoute.libraryEntry())
        val stored = mutableMapOf<String, String>()
        val library = WikiLibrary { key, value -> stored[key] = value }
        library.visit(entry)
        assertTrue(library.toggle(entry))
        library.clearHistory()
        val restored = WikiLibrary(stored.getValue("favorites"), stored.getValue("history"))
        assertTrue(restored.history.isEmpty())
        val target = requireNotNull(restored.favorites.single().route)
        assertEquals(WikiRoute.CharDetail("米雪儿·李", null), target)
        assertNull(navigation.forRoute(target))
        assertTrue(stored.values.none { image in it || selected.key in it })
    }

    @Test fun historyIgnoresBadStorageAndOnlyPersistsMeaningfulChanges() {
        val writes = mutableListOf<String?>()
        val history = HubSearchHistory("{legacy}") { writes += it }
        history.submit(" - · ")
        history.submit("a".repeat(101))
        assertTrue(writes.isEmpty())
        history.submit("  M4-A1 ")
        history.submit("糖猫")
        history.submit("m4a1")
        assertEquals(listOf("m4a1", "糖猫"), history.terms)
        val restored = HubSearchHistory(writes.last()) { writes += it }
        restored.remove("糖猫")
        assertEquals(listOf("m4a1"), restored.terms)
        (1..10).forEach { restored.submit("活动$it") }
        assertEquals((10 downTo 3).map { "活动$it" }, restored.terms)
        restored.clear()
        assertNull(writes.last())
        assertTrue(restored.terms.isEmpty())
    }

    @Test fun exactSkillWinsOverIncidentalMatchesAndOpensItsOwner() {
        val skills = skillSearchEntries("米雪儿·李", "portrait", listOf(SkillInfo("Q", "喵·喵", "", null)))
        val loot = lootSearchEntries((1..8).map { ExtractionEntry("$it", "喵喵$it", "材料") })
        val matches = matchingLocalEntries("喵 喵", loot + skills)
        assertEquals(HubSubtitle.Skill("米雪儿·李", "Q"), matches.first().subtitle)
        assertEquals(HubSubtitle.Loot("材料"), matches[1].subtitle)
        assertEquals(WikiRoute.CharDetail("米雪儿·李", "portrait"), matches.first().targetRoute)
        assertEquals(HubSearchSelection(matches.first().targetRoute, "Q:喵·喵"), matches.first().selection)
        assertEquals(WikiRoute.ExtractionCatalog(ExtractionCatalogKind.LOOT), matches[1].targetRoute)
        assertEquals("1", matches[1].selection?.key)
        assertTrue(matchingLocalEntries("喵喵", emptyList()).isEmpty())
        assertTrue(matchingLocalEntries(" - · ", loot + skills).isEmpty())
    }

    @Test fun activitiesKeepNativeArticleOrExactSectionAndSkipDirectoryFallback() {
        val missing = ActivityEntry("签到奖励", "", "", "")
        val section = missing.copy(wikiUrl = "https://wiki.biligame.com/klbq/周年#签到奖励_2")
        val native = missing.copy(wikiUrl = "https://wiki.biligame.com/klbq/周年", detailPageTitle = "周年")
        val matches = matchingLocalEntries("签到", activitySearchEntries(listOf(missing, section, native)))
        assertEquals(listOf(section, native), matches.map { it.selection?.activity })
        assertTrue(matches.all { it.targetRoute == WikiRoute.Activities })
    }

    @Test fun decorationKeysDisambiguateRepeatedGroupsAndPlatforms() {
        val item = DecorationItem(1, "纪念", 3, "", "", "", "", "")
        val groups = List(2) { DecorationSection("活动", listOf(item)) }
        val pc = decorationSearchEntries("勋章", groups)
        val mobile = decorationSearchEntries("勋章移动端", groups)
        val matches = matchingLocalEntries("纪念", pc + mobile)
        assertEquals(4, matches.size)
        assertEquals(2, pc.map { it.selection?.key }.distinct().size)
        assertEquals(WikiRoute.Medals, pc.first().targetRoute)
        assertEquals(WikiRoute.MobileMedals, mobile.first().targetRoute)
        assertTrue(decorationSearchEntries("登场特效", groups).isEmpty())
    }

    @Test fun onlyMatchingRouteConsumesSelectionAndOldCallbacksCannotClearTheNextOne() {
        val navigation = HubSearchNavigation()
        val selection = HubSearchSelection(WikiRoute.Medals, "entry")
        navigation.prepare(selection)
        assertNull(navigation.forRoute(WikiRoute.MobileMedals))
        val next = selection.copy()
        navigation.prepare(next)
        navigation.consume(selection)
        assertSame(next, navigation.forRoute(WikiRoute.Medals))
        navigation.consume(next)
        assertNull(navigation.forRoute(WikiRoute.Medals))
        navigation.prepare(next)
        navigation.discardUnless(WikiRoute.Home)
        assertNull(navigation.forRoute(WikiRoute.Medals))
    }
}
