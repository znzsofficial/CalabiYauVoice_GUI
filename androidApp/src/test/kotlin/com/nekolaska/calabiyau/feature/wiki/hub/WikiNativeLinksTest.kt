package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl
import com.nekolaska.calabiyau.feature.wiki.game.api.GameModeApi
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.game.parser.GameModeParsers
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind
import kotlin.test.*

class WikiNativeLinksTest {
    @Test fun resolvesOnlyExactKnownArticleDestinations() {
        assertEquals(WikiRoute.PcGameSettings, nativeWikiRoute("https://wiki.biligame.com/klbq/游戏设置PC端"))
        assertEquals(WikiRoute.BeginnerGuide, nativeWikiRoute("/klbq/index.php?title=%E6%96%B0%E4%BA%BA%E5%85%A5%E5%9D%91%E6%8C%87%E5%8D%97"))
        assertEquals(WikiRoute.Mechanics(MechanicsKind.STRINGIFY), nativeWikiRoute("/klbq/%E5%BC%A6%E5%8C%96"))
        assertEquals(WikiRoute.CharDetail("奥黛丽·格罗夫", null), nativeWikiRoute("/klbq/奥黛丽·格罗夫", characters = setOf("奥黛丽·格罗夫")))
        assertNull(nativeWikiRoute("/klbq/奥黛丽", characters = setOf("奥黛丽·格罗夫")))
        assertEquals(WikiRoute.MapDetail("测试地图", null), nativeWikiRoute("/klbq/测试地图", maps = setOf("测试地图")))
        assertEquals(WikiRoute.WeaponDetail("静风"), nativeWikiRoute("/klbq/静风", weapons = setOf("静风")))
        assertNull(nativeWikiRoute("/klbq/静风"))
    }
    @Test fun anchorsActionsOldRevisionsAndOtherHostsStayWeb() {
        listOf("/klbq/游戏设置PC端#画面", "/klbq/游戏设置PC端?oldid=123", "/klbq/index.php?title=游戏设置PC端&action=edit",
            "/klbq/index.php?title=游戏设置PC端&title=弦化", "https://example.com/klbq/弦化", "https://wiki.biligame.com.evil.com/klbq/弦化",
            "https://user@wiki.biligame.com/klbq/弦化", "javascript:alert(1)", "/other/弦化", "/klbq/好友",
            "/klbq/战斗模式/超弦推进", "/klbq/特别行动", "/klbq/Special:UserLogin", "/klbq/游戏设置PC端/未知")
            .forEach { assertNull(nativeWikiRoute(it), it) }
    }
    @Test fun mechanicsRouteRoundTripsAndUnknownKindsFailClosed() {
        MechanicsKind.entries.forEach { kind -> assertEquals(WikiRoute.Mechanics(kind), decodeRoute(WikiRoute.Mechanics(kind).encode())) }
        assertNull(decodeRoute("mechanics|UNKNOWN"))
        assertEquals(WikiRoute.GameTips, decodeRoute("gameTips"))
    }

    @Test fun chatBubblePlatformsHaveSeparateNativeLinksAndSavedRoutes() {
        assertEquals(WikiRoute.ChatBubbles, nativeWikiRoute("/klbq/聊天气泡"))
        assertEquals(WikiRoute.MobileChatBubbles, nativeWikiRoute("/klbq/聊天气泡移动端"))
        assertEquals(WikiRoute.ChatBubbles, decodeRoute("chatBubbles"))
        assertEquals(WikiRoute.MobileChatBubbles, decodeRoute(WikiRoute.MobileChatBubbles.encode()))
    }

    @Test fun medalPlatformsHaveSeparateNativeLinksAndSavedRoutes() {
        assertEquals(WikiRoute.Medals, nativeWikiRoute("/klbq/勋章"))
        assertEquals(WikiRoute.MobileMedals, nativeWikiRoute("/klbq/勋章移动端"))
        assertEquals(WikiRoute.Medals, decodeRoute("medals"))
        assertEquals(WikiRoute.MobileMedals, decodeRoute(WikiRoute.MobileMedals.encode()))
        assertEquals(WikiRoute.MobileMedals, matchingHubEntries("勋章移动端").first().targetRoute)
    }

    @Test fun mobileBattleModesOpenTheRightNativePageAndKeepWikiChapterLinks() {
        val entries = mapOf(
            "战斗模式" to (WikiRoute.GameModes to "gameModes"),
            "战斗模式移动端" to (WikiRoute.MobileGameModes to "mobileGameModes"),
            "战斗模式/丘丘大作战" to (WikiRoute.QiuqiuBattle to "qiuqiuBattle"),
            "战斗模式/个人乱斗" to (WikiRoute.SoloBattle to "soloBattle")
        )
        entries.forEach { (title, saved) ->
            val (route, key) = saved
            assertEquals(route, nativeWikiRoute("/klbq/$title"))
            assertEquals(key, route.encode())
            assertEquals(route, decodeRoute(key))
        }
        val detailRoutes = mapOf(MobileGameModes.SOLO to WikiRoute.SoloBattle, MobileGameModes.QIUQIU to WikiRoute.QiuqiuBattle)
        detailRoutes.forEach { (mode, route) ->
            assertSame(mode, mobileBattleMode(route))
            val directoryMode = GameModeApi.MODES.single { it == mode }
            val directoryLink = GameModeParsers.parseModeWikitext(directoryMode, "模式说明", emptyList()).wikiUrl
            assertEquals(route, mobileBattleRoute(directoryLink))
            assertEquals(route, mobileBattleRoute(mode.articleUrl))
        }
        assertEquals(WikiRoute.MobileGameModes, mobileBattleRoute(MobileGameModes.overviewUrl))
        assertNull(mobileBattleRoute("/klbq/战斗模式/超弦推进"))
        listOf(
            "/klbq/战斗模式移动端#赛季奖励_2", "/klbq/战斗模式/丘丘大作战#催化能力",
            "/klbq/index.php?title=战斗模式/个人乱斗&oldid=121612", "https://example.com/klbq/战斗模式/个人乱斗"
        ).forEach { link ->
            assertNull(nativeWikiRoute(link), link)
            assertNull(mobileBattleRoute(link), link)
        }
        assertEquals(WikiRoute.QiuqiuBattle, matchingHubEntries("丘丘大作战").first().targetRoute)
        assertEquals(WikiRoute.MobileGameModes, matchingHubEntries("战斗模式移动端").first().targetRoute)
    }

    @Test fun nativeTrendSearchAndWikiAppIndexHaveSeparateDestinations() {
        val trend = WikiRoute.BalanceTrend()
        assertEquals(trend, matchingHubEntries("平衡数据趋势").first().targetRoute)
        assertEquals(trend, decodeRoute(trend.encode()))
        assertEquals(WikiRoute.BalanceData, decodeRoute("balanceData"))
        // The full Wiki trend and app index retain their web content.
        assertNull(nativeWikiRoute("/klbq/角色平衡数据变化趋势"))
        val wikiAppUrl = "https://wiki.biligame.com/klbq/WIKI%20APP"
        assertNull(nativeWikiRoute(wikiAppUrl))
        assertTrue(WikiNavigationPolicy.mayLoadDocument(wikiAppUrl))
    }

    @Test fun dropGuideLinksAndSavedRoutesKeepTheSelectedDifficulty() {
        for (difficulty in DropDifficulty.current) {
            val expected = WikiRoute.ExtractionCatalog(ExtractionCatalogKind.DROPS, difficulty)
            val guide = extractionArticleUrl(difficulty.catalogPage)
            assertEquals(expected, nativeWikiRoute(guide))
            assertEquals(expected, decodeRoute(expected.encode()))
            assertNull(nativeWikiRoute("$guide#反向查询"))
            assertNull(nativeWikiRoute(extractionArticleUrl(difficulty.containersPage)))
        }
        val existing = WikiRoute.ExtractionCatalog(ExtractionCatalogKind.DROPS)
        assertEquals(existing, nativeWikiRoute(extractionArticleUrl(DropDifficulty.LEGACY.catalogPage)))
        assertEquals(existing, decodeRoute("extractionCatalog|DROPS"))
        assertNull(decodeRoute("extractionCatalog|DROPS|unknown"))
        assertNull(decodeRoute("extractionCatalog|LOOT|peak"))
    }
}
