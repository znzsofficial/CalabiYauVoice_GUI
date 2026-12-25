package com.nekolaska.calabiyau.feature.wiki.bio

import com.nekolaska.calabiyau.feature.wiki.bio.api.BioDeckShareApi
import com.nekolaska.calabiyau.feature.wiki.bio.api.BioTabLoader
import com.nekolaska.calabiyau.feature.wiki.bio.parser.BioCardParsers
import com.nekolaska.calabiyau.feature.wiki.bio.parser.BioDeckShareParsers
import kotlinx.serialization.json.*
import com.nekolaska.calabiyau.feature.wiki.bio.model.*
import com.nekolaska.calabiyau.feature.wiki.bio.source.BioCardPageSourceResult
import com.nekolaska.calabiyau.feature.wiki.bio.source.BioCardRemoteSource
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.articlePayload
import data.ApiResult
import java.io.File
import kotlinx.coroutines.*
import kotlin.test.*

class BioTabLoaderTest {
    @Test fun reservedPcSlotIsNotACardOrPermissionToPublishIncompletePages() = runBlocking {
        val slot = """<div class="gallerygrid-item zombie-card" data-param2="角色" data-param3="超弦体" data-param6="">
            <div class="zombie-card&#95;_imagebox"><img alt="生化卡牌 20251009.png"></div>
            <div class="zombie-card&#95;_name"></div>
            <div class="zombie-card&#95;_desc"><span class="zombie-card&#95;_value"></span></div></div>"""
        val page = "战斗模式/晶源感染/PC端卡牌筛选"
        val good = articlePayload(page, null, pc + slot)
        val store = ArticlePublicationFixture(good)
        suspend fun read() = assertNotNull(BioCardRemoteSource.read(page, "bio_cards_pc", true, store.load))
        assertEquals(listOf("测试卡"), BioCardParsers.parsePcCards(read().html, emptyMap()).map { it.name })
        for (bad in listOf(slot, pc + slot.replace("20251009", "20251010"), pc + slot.replace("</span>", "效果</span>"))) {
            store.response = articlePayload(page, null, bad)
            assertTrue(read().isFromCache)
            assertEquals(good, store.disk)
        }
        val named = slot.replace("_name\"></div>", "_name\">正式卡</div>")
        store.response = articlePayload(page, null, named)
        assertEquals("正式卡", BioCardParsers.parsePcCards(read().html, emptyMap()).single().name)
    }

    @Test fun december25CatalogReplay() = runBlocking {
        val dir = System.getenv("WIKI_BIO_DEC25_DIR")
        org.junit.Assume.assumeTrue(!dir.isNullOrBlank())
        fun raw(name: String) = File(dir, "$name.json").readText(Charsets.UTF_8)
        val loader = BioTabLoader(source = { page, key, force ->
            if (key == "bio_cards_mode") null else {
                val store = ArticlePublicationFixture(raw(key.removePrefix("bio_cards_")))
                BioCardRemoteSource.read(page, key, force, store.load).also { assertNotNull(store.disk) }
            }
        })
        val cards = assertIs<ApiResult.Success<CardPageData>>(loader.load(BioCatalogTab.PC, true)).value.pcCards
        assertEquals(295, cards.size)
        assertTrue(cards.none { it.cardId == "20251009" || it.name == "未知卡牌" })
        val mobileCards = assertIs<ApiResult.Success<CardPageData>>(loader.load(BioCatalogTab.MOBILE, true)).value.mobileCards
        assertEquals(75, mobileCards.size)
        val index = Json.parseToJsonElement(raw("index")).jsonObject.getValue("parse").jsonObject
            .getValue("wikitext").jsonObject.getValue("*").jsonPrimitive.content
        val official = BioDeckShareParsers.parseOfficialTable(Json.parseToJsonElement(index).jsonObject)
        val options = BioDeckShareParsers.completeFromPcCatalog(official, cards)
        assertTrue(options.getValue("超弦体").none { it.index == 72 || it.cardId == "20251009" })
    }

    private val pc = """<div class="gallerygrid-item zombie-card" data-param1="3" data-param2="防御" data-param3="晶源体"><div class="zombie-card__name">测试卡</div></div>"""
    private val mobile = """<div class="gallerygrid-item zombie-card-mobile" data-param1="超弦体" data-param2="进攻" data-param3="4"><div class="zombie-card-mobile__name">移动卡</div></div>"""
    private val deck = """<div class="mw-parser-output"><table class="klbqtable"><tr><th colspan="2">测试卡组</th></tr><tr><th>分享作者</th><td>测试作者</td></tr></table></div>"""

    @Test fun wrongTabAndPlaceholderCannotReplaceUsableOfflineCards() = runBlocking {
        for ((key, stored, wrongTab) in listOf(Triple("bio_cards_pc", pc, mobile), Triple("bio_cards_mobile", mobile, pc))) {
            val page = if (stored == mobile) "战斗模式/晶源感染/移动端卡牌筛选" else "战斗模式/晶源感染/PC端卡牌筛选"
            val good = articlePayload(page, null, stored)
            val store = ArticlePublicationFixture(good)
            suspend fun read() = assertNotNull(BioCardRemoteSource.read(page, key, true, store.load))
            assertFalse(read().isFromCache)
            val nameless = stored.replace("测试卡", "").replace("移动卡", "")
            for (bad in listOf(wrongTab, "<div class='mw-parser-output'>建设中</div>", stored + nameless)) {
                store.response = articlePayload(page, null, bad)
                val result = read()
                assertEquals(stored, result.html)
                assertTrue(result.isFromCache)
                assertEquals(123L, result.ageMs)
                assertEquals(good, store.disk)
            }
        }
    }

    @Test fun deckRequiresReadableContentsEvenIfAnotherDeckOrTheTitleSurvives() = runBlocking {
        val page = "晶源感染卡组分享"
        val cards = "<tr><th>卡牌列表</th><td><div class='zombie-card-item'><span class='card-name'>护盾</span></div></td></tr>"
        val complete = deck.replace("</table>", "$cards</table>")
        val good = articlePayload(page, null, complete)
        val store = ArticlePublicationFixture(good)
        suspend fun read() = BioCardRemoteSource.read(page, "bio_cards_decks", true, store.load)
        assertFalse(assertNotNull(read()).isFromCache) // The deck has no share ID.
        val damaged = deck.substringAfter("<div class=\"mw-parser-output\">").substringBefore("</div>")
        for (body in listOf(deck, complete.replace("护盾", ""), complete.replace("</table>", "</table>$damaged"))) {
            store.response = articlePayload(page, null, body)
            assertTrue(assertNotNull(read()).isFromCache)
            assertEquals(good, store.disk)
        }
        store.disk = null
        assertFailsWith<UnusableWikiHtml> { read() }
        assertNull(store.disk)
    }

    @Test fun optionalRefreshTableRejectsDamagedRowsAndKeepsPreviousValues() = runBlocking {
        val page = "战斗模式/晶源感染"
        val row = "<tr><td>护盾</td><td>10%</td><td>20%</td><td>30%</td><td>40%</td></tr>"
        val body = "<h2><span id='卡牌刷新概率表'>概率</span></h2><table class='klbqtable'><tr><th>名称</th></tr>$row</table>"
        val good = articlePayload(page, null, body)
        val store = ArticlePublicationFixture(good)
        suspend fun read() = assertNotNull(BioCardRemoteSource.read(page, "bio_cards_mode", true, store.load))
        assertFalse(read().isFromCache)
        for (extra in listOf("<tr><td>残行</td></tr>", row.replace("10%", "90%"))) {
            store.response = articlePayload(page, null, body.replace("</table>", "$extra</table>"))
            assertTrue(read().isFromCache)
            assertEquals(good, store.disk)
        }
    }

    @Test fun savedDeckPagePassesWithoutLoadingEditorIndexes() = runBlocking {
        val file = File("src/test/resources/fixtures/pages/deck_share.html")
        org.junit.Assume.assumeTrue("No saved deck page", file.isFile)
        val page = "晶源感染卡组分享"
        val raw = articlePayload(page, null, file.readText())
        val store = ArticlePublicationFixture(raw)
        assertFalse(assertNotNull(BioCardRemoteSource.read(page, "bio_cards_decks", true, store.load)).isFromCache)
        assertEquals(raw, store.disk)
    }

    @Test fun pcAndMobileNeverLoadDeckIndexesOrEachOthersPages() = runBlocking {
        for (tab in listOf(BioCatalogTab.PC, BioCatalogTab.MOBILE)) {
            val keys = mutableListOf<String>()
            val loader = BioTabLoader(source = { _, key, _ -> keys += key
                BioCardPageSourceResult(if (key == "bio_cards_pc") pc else if (key == "bio_cards_mobile") mobile else "", false, 0) },
                cardMap = { error("indexes loaded outside deck tab") })
            val result = assertIs<ApiResult.Success<CardPageData>>(loader.load(tab, false))
            assertEquals(tab, result.value.loadedTab)
            assertEquals(if (tab == BioCatalogTab.PC) listOf("bio_cards_pc", "bio_cards_mode") else listOf("bio_cards_mobile"), keys)
        }
    }

    @Test fun deckBrowsingSurvivesEditorDependencyFailureWithoutLoadingMobile() = runBlocking {
        val keys = mutableListOf<String>()
        val loader = BioTabLoader(source = { _, key, _ -> keys += key; BioCardPageSourceResult(deck, true, 42) },
            cardMap = { force -> BioDeckShareApi.loadIndex(force) { _, _, _, accept ->
                val invalid = """{"query":{"pages":{}}}"""
                invalid.takeIf(accept)?.let { OfflineCache.CacheResult(it, false, 0) }
            } }, loadPc = { ApiResult.Error("PC unavailable") })
        val result = assertIs<ApiResult.Success<CardPageData>>(loader.load(BioCatalogTab.DECK, true))
        assertEquals(listOf("bio_cards_decks"), keys)
        assertEquals("测试卡组", result.value.decks.single().title)
        assertEquals("卡牌索引不完整", result.value.deckEditorError)
        assertTrue(result.value.deckCardMap.isEmpty())
        assertTrue(result.isOffline)
        assertEquals(42L, result.cacheAgeMs)
    }

    @Test fun pcListSurvivesFailureOfOptionalProbabilityPage() = runBlocking {
        val loader = BioTabLoader(source = { _, key, _ ->
            if (key == "bio_cards_mode") throw java.io.IOException("connection reset")
            BioCardPageSourceResult(pc, false, 0)
        })
        val card = assertIs<ApiResult.Success<CardPageData>>(loader.load(BioCatalogTab.PC, false)).value.pcCards.single()
        assertEquals("测试卡", card.name)
        assertNull(card.refreshProbability)
    }

    @Test fun emptyPcAndCancellationDoNotBecomeSuccessfulEmptyCatalogs() = runBlocking {
        val empty = BioTabLoader(source = { _, _, _ -> BioCardPageSourceResult("<p>建设中</p>", false, 0) })
        assertIs<ApiResult.Error>(empty.load(BioCatalogTab.PC, false))
        val cancelled = BioTabLoader(source = { _, _, _ -> throw CancellationException("closed") })
        assertFailsWith<CancellationException> { cancelled.load(BioCatalogTab.MOBILE, false) }
        Unit
    }

    @Test fun onlyOfficialIndexFallsBackAndRemainsRetryableOnOrdinaryNextRead() = runBlocking {
        var online = false
        var indexReads = 0
        val official = mapOf("晶源体" to listOf(DeckCardOption("卡", "id", "精致", false, 1)))
        val loader = BioTabLoader(source = { _, _, _ -> BioCardPageSourceResult(deck, false, 0) },
            cardMap = { indexReads++; ApiResult.Success(official, !online, if (online) 0 else 42) },
            loadPc = { ApiResult.Success(CardPageData(emptyList(), emptyList(), emptyList(), "", "", "")) })
        val api = object : com.nekolaska.calabiyau.core.cache.CachedWikiApi<CardPageData>("offlineDeckIndexTest") {
            override suspend fun fetchFromNetwork(forceRefresh: Boolean) = loader.load(BioCatalogTab.DECK, forceRefresh)
        }
        val first = assertIs<ApiResult.Success<CardPageData>>(api.fetch()); assertTrue(first.isOffline); assertEquals(42L, first.cacheAgeMs)
        online = true
        assertFalse(assertIs<ApiResult.Success<CardPageData>>(api.fetch()).isOffline); assertEquals(2, indexReads)
    }

    @Test fun deckEditorUsesOfficialMapAndPcDependencyOnceWithoutMobileRequests() = runBlocking {
        val keys = mutableListOf<String>()
        var mapCalls = 0
        var pcCalls = 0
        val official = mapOf("晶源体" to listOf(DeckCardOption("已知", "known", "精致", false, 1)))
        val loader = BioTabLoader(source = { _, key, force -> assertTrue(force); keys += key; BioCardPageSourceResult(deck, false, 0) },
            cardMap = { force -> assertTrue(force); mapCalls++; ApiResult.Success(official) },
            loadPc = { force -> assertTrue(force); pcCalls++
                ApiResult.Success(CardPageData(emptyList(), emptyList(), emptyList(), "", "", "")) })
        val result = assertIs<ApiResult.Success<CardPageData>>(loader.load(BioCatalogTab.DECK, true))
        assertEquals(official, result.value.deckCardMap)
        assertNull(result.value.deckEditorError)
        assertEquals(1, mapCalls)
        assertEquals(1, pcCalls)
        assertEquals(listOf("bio_cards_decks"), keys)
    }
}
