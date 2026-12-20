package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind
import kotlin.test.*

class WikiLibraryTest {
    @Test fun dropFavoritesResolveTheDirectoryAndDifficultySeparately() {
        val titles = listOf(R.string.extraction_base, R.string.extraction_rise, R.string.extraction_peak)
        val keys = DropDifficulty.entries.map { WikiRoute.ExtractionCatalog(ExtractionCatalogKind.DROPS, it).libraryEntry()!!.key }
        val library = WikiLibrary(savedFavorites = keys.joinToString("\n"))
        assertEquals(keys, library.favorites.map { it.key })
        assertEquals(titles, library.favorites.map { it.difficultyRes })
        assertTrue(library.favorites.all { it.pageTitleRes == R.string.hub_extraction_drops })
        val restored = WikiLibrary(savedHistory = "page|extractionCatalog|DROPS|legacy\npage|extractionCatalog|DROPS|invalid")
        assertEquals(keys.first(), restored.history.single().key)
    }

    private val root = "https://wiki.biligame.com/klbq/"

    @Test fun modeHistoryResolvesThePickerLabelWithoutChangingTheStoredTemplate() {
        val entry = WikiLibrary(savedHistory = "mode|一般爆破").history.single()
        val route = assertIs<WikiRoute.ModeMaps>(entry.route)
        assertEquals("爆破/团队乱斗", route.modeDisplayName())
        assertEquals("一般爆破", entry.title)
        assertEquals("mode|一般爆破", route.libraryEntry()?.key)
        assertEquals("旧模式", WikiRoute.ModeMaps("旧模式").modeDisplayName())
    }

    @Test fun recentDestinationsRoundTripWithoutArtworkOrTransitionIdentity() {
        val saved = mutableMapOf<String, String>()
        val library = WikiLibrary { key, text -> saved[key] = text }
        val portrait = "https://example.org/art?token=secret"
        val character = assertNotNull(WikiRoute.CharDetail("星绘", portrait, "home").libraryEntry())
        library.visit(character)
        library.toggle(character)
        val other = listOf(WikiRoute.WeaponDetail("静风", portrait), WikiRoute.MapDetail("风场", portrait),
            WikiRoute.BeginnerGuide, WikiRoute.Mechanics(MechanicsKind.ROLES))
        other.forEach { library.visit(assertNotNull(it.libraryEntry())) }
        library.visit(assertNotNull(WikiRoute.CharDetail("星绘", null).libraryEntry()))
        assertTrue(saved.values.none { "secret" in it || "home" in it })
        val restored = WikiLibrary(saved.getValue("favorites"), "bad\npage|home\n" + saved.getValue("history") + "\n" + character.key)
        assertEquals(listOf(WikiRoute.CharDetail("星绘", null), WikiRoute.Mechanics(MechanicsKind.ROLES),
            WikiRoute.BeginnerGuide, WikiRoute.MapDetail("风场", null), WikiRoute.WeaponDetail("静风")), restored.history.map { it.route })
        restored.forget(character)
        assertEquals(4, restored.history.size)
        restored.clearHistory()
        assertTrue(restored.history.isEmpty())
        assertEquals(listOf(character), restored.favorites)
        restored.toggle(character)
        assertTrue(restored.favorites.isEmpty())
    }

    @Test fun historyEvictsOldestButFullFavoritesKeepEverySavedPage() {
        val library = WikiLibrary()
        val entries = (0..MAX_WIKI_FAVORITES).map { assertNotNull(WikiRoute.MapDetail("地图$it", null).libraryEntry()) }
        entries.forEach(library::visit)
        assertEquals(entries.takeLast(MAX_WIKI_HISTORY).reversed(), library.history)
        entries.dropLast(1).forEach { assertTrue(library.toggle(it)) }
        assertFalse(library.toggle(entries.last()))
        assertEquals(entries.dropLast(1).reversed(), library.favorites)
    }

    @Test fun onlyCommittedPublicWikiArticlesAreReopenable() {
        val url = root + "战斗模式/丘丘大作战#玩法"
        val loading = WikiWebLoadState().begin(url).started(url)
        assertNull(loading.libraryEntry())
        val visible = loading.committed(url)
        val entry = assertNotNull(visible.libraryEntry())
        assertEquals("战斗模式/丘丘大作战", entry.title)
        assertEquals(entry, wikiOriginalEntry(assertNotNull(entry.articleUrl)))
        assertNull(visible.begin(root + "另一页").libraryEntry())
        assertNull(visible.copy(problem = WikiWebProblem.Blocked(url)).libraryEntry())
        assertNull(entry.route)
        listOf("https://passport.bilibili.com/login", "https://wiki.biligame.com.evil.com/klbq/页面",
            "https://user@wiki.biligame.com/klbq/页面", "https://wiki.biligame.com/other/页面", "http://wiki.biligame.com/klbq/页面",
            root + "页面?token=secret", root + "index.php?title=页面", root + "Special%3AUserLogin", root + "特殊:用户登录",
            root + "登录", root + "首页", root + "../页面", root + "%2e%2e/页面", root + "页面%3ftoken%3dsecret",
            root + "页面%2523token", root + "页面%0A登录").forEach { assertNull(wikiOriginalEntry(it), it) }
        assertTrue(WikiLibrary(savedHistory = "web|特殊:用户登录\nweb|文章?token=secret\npage|charDetail|secret").history.isEmpty())
    }
}
