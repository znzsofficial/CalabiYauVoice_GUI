package com.nekolaska.calabiyau.feature.wiki.stringer.parser

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.fetchValidatedCachePayload
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.stringer.api.StringerPushCardApi
import com.nekolaska.calabiyau.feature.wiki.stringer.api.StringerTalentApi
import com.nekolaska.calabiyau.feature.wiki.stringer.model.CardPage
import com.nekolaska.calabiyau.feature.wiki.stringer.model.TalentPage
import com.nekolaska.calabiyau.feature.wiki.stringer.source.StringerPageSourceResult
import com.nekolaska.calabiyau.feature.wiki.stringer.source.StringerRemoteSource
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup
import org.junit.Assume.assumeNotNull
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StringerParsersTest {

    @Test fun renderedPushCatalogMatchesCapturedLuaDataModule() {
        val path = System.getenv("WIKI_PUSH_CARD_AUDIT_DIR")
        assumeNotNull(path)
        val dir = File(requireNotNull(path))
        val html = dir.resolve("push.html").readText(Charsets.UTF_8)
        val expected = assertNotNull(StringerPushCardParsers.expectedCards(dir.resolve("data-current.lua").readText(Charsets.UTF_8)))
        assertEquals(127, expected.values.sum())
        assertTrue(StringerPushCardParsers.matchesExpectedCards(html, expected))
    }

    @Test
    fun pushCatalogAcceptsOnlyCompleteCardCandidatesInsideItsSection() = runBlocking {
        val first = pushCard("火力全开")
        val second = pushCard("护盾强化")
        val laterSection = """<div class="mw-heading mw-heading2"><h2 id="其他">其他</h2></div>
            <div class="gallerygrid">${pushCard("不应出现")}</div>"""
        val full = pushPage("""<div class="gallerygrid"><div class="gallerygrid-item">非卡牌画廊</div></div>
            <h3>输出</h3><div><div class="gallerygrid">$first</div></div>
            <h3>守护</h3><div class="gallerygrid">$second</div>$laterSection""")
        val parsed = assertIs<ApiResult.Success<CardPage>>(StringerPushCardApi.loadNetwork(true) { page, key, force ->
            assertEquals("战斗模式/超弦推进", page)
            assertEquals("stringer_push_cards", key)
            assertTrue(force)
            StringerPageSourceResult(full, true, 42)
        })
        assertEquals(listOf("火力全开", "护盾强化"), parsed.value.cards.map { it.name })
        assertTrue(parsed.isOffline)
        assertEquals(42L, parsed.cacheAgeMs)

        val brokenCards = listOf(
            second.replace("护盾强化", ""),
            second.replace("data-param2=\"4\"", "data-param2=\"bogus\""),
            second.replace("data-param1=\"输出\"", ""),
            second.replace("提升伤害", ""),
            second.replace("gallerygrid-item mobile-card", "gallerygrid-item")
        )
        val brokenPages = brokenCards.map { full.replace(second, it) } + listOf(
            pushPage(laterSection),
            full.replace("<div class=\"gallerygrid\">$second</div>", "<div>$second</div>"),
            full.replace("<div class=\"gallerygrid\">$second</div>", "<div class='mobile-card-name'>护盾强化</div>"),
            full.replace(second, "<div>$second</div>")
        )
        var disk = full
        for (html in brokenPages) {
            val fallback = fetchValidatedCachePayload(true, { html }, { OfflineCache.CacheResult(disk, true, 42) },
                { disk = it }, StringerPushCardParsers::isComplete)
            assertEquals(OfflineCache.CacheResult(full, true, 42), fallback)
            assertEquals(full, disk)
            val error = assertIs<ApiResult.Error>(StringerPushCardApi.loadNetwork(true) { _, _, _ ->
                StringerPageSourceResult(html, false, 0)
            })
            assertEquals(ErrorKind.PARSE, error.kind)
        }
        assertTrue(StringerPushCardParsers.isComplete(pushPage("""<div class="gallerygrid">$first</div>""")))
    }

    private fun pushCard(name: String, category: String = "输出", quality: Int = 4): String =
        """<div class="gallerygrid-item mobile-card" data-param1="$category" data-param2="$quality">
            <div class="mobile-card-name">$name</div>
            <div class="mobile-card-desc"><span class="card-item-value">提升伤害</span></div></div>"""

    private fun pushPage(body: String): String = """<div class="mw-parser-output">
        <div class="mw-heading mw-heading2"><h2 id="卡牌">卡牌</h2></div>$body</div>"""

    @Test
    fun pushCatalogPublishesOnlyWhenFreshHtmlMatchesAllDataModuleRows() = runBlocking {
        val page = "战斗模式/超弦推进"
        val first = pushCard("弦能暴击", category = "敏捷", quality = 3)
        val second = pushCard("近距过载", category = "伤害", quality = 3)
        val full = pushPage("""<div class="gallerygrid">$first$second</div>""")
        // Reduced to identity fields from 模块:超弦推进卡牌/Data revision 98002.
        val lua = """return {
            { id = 10013001, name = '弦能暴击', category = '敏捷', quality = 3, icon = 100050 },
            { id = 10013002, name = '近距过载', category = '伤害', quality = 3, icon = 100050 },
        }"""
        fun listing(html: String, title: String = """"title":${JsonPrimitive(page)},""") =
            """{"parse":{$title"text":{"*":${JsonPrimitive(html)}}}}"""
        fun module(data: String, title: String = "模块:超弦推进卡牌/Data") =
            """{"query":{"pages":[{"title":${JsonPrimitive(title)},"revisions":[{"slots":{"main":{"content":${JsonPrimitive(data)}}}}]}]}}"""
        val old = listing(full, title = "")
        var disk: String? = old
        suspend fun load(html: String, data: String?) = StringerPushCardApi.loadNetwork(true) { pageName, key, force ->
            StringerRemoteSource.fetchPushCards(pageName, key, force, fetch = { url ->
                when {
                    "action=parse" in url -> html
                    "action=query" in url && "rvslots=main" in url -> data
                    else -> error("Unexpected request: $url")
                }
            }) { accept, network ->
                WikiParseSource.fetchArticlePayload(pageName, accept, online = true, tryNetworkOnMiss = false,
                    network = network, read = { disk?.let { OfflineCache.CacheResult(it, true, 42) } },
                    publish = { disk = it })
            }
        }

        val invalid = listOf(
            listing(full.replace(second, "")) to module(lua), // Complete-looking HTML with an entire card removed.
            listing(full.replace(second, first)) to module(lua), // Same count, wrong identities.
            listing(full.replace("data-param2=\"3\"", "data-param2=\"4\"")) to module(lua),
            listing(full, title = """"title":"其他", """) to module(lua),
            listing(full) to module(lua, title = "模块:其他"),
            listing(full) to module(lua + "\nrun()"),
            listing(full) to """{"error":{"code":"ratelimited"}}""",
            listing(full) to null
        )
        for ((pageResponse, dataResponse) in invalid) {
            val result = assertIs<ApiResult.Success<CardPage>>(load(pageResponse, dataResponse))
            assertTrue(result.isOffline)
            assertEquals(42L, result.cacheAgeMs)
            assertEquals(old, disk)
        }

        disk = null
        val error = assertIs<ApiResult.Error>(load(invalid.first().first, module(lua)))
        assertEquals(ErrorKind.PARSE, error.kind)
        assertEquals(null, disk)
        val reordered = listing(full.replace("$first$second", "$second$first"))
        val result = assertIs<ApiResult.Success<CardPage>>(load(reordered, module(lua)))
        assertFalse(result.isOffline)
        assertEquals(listOf("近距过载", "弦能暴击"), result.value.cards.map { it.name })
        assertEquals(reordered, disk)
    }

    @Test
    fun pushCacheOnlyAcceptsLegacyTitlelessHtmlAndRejectsADifferentDeclaredPage() = runBlocking {
        val html = pushPage("""<div class="gallerygrid">${pushCard("弦能暴击")}</div>""")
        suspend fun load(title: String?, present: Boolean = true) = StringerPushCardApi.loadCache { page, key ->
            val titleField = title?.let { """"title":${JsonPrimitive(it)},""" }.orEmpty()
            val payload = """{"parse":{$titleField"text":{"*":${JsonPrimitive(html)}}}}"""
            StringerRemoteSource.loadCachedPushCards(page, key) {
                if (present) OfflineCache.CacheEntry(payload, 57, expired = true) else null
            }
        }
        for (title in listOf(null, "战斗模式/超弦推进")) {
            val result = assertIs<ApiResult.Success<CardPage>>(load(title))
            assertEquals("弦能暴击", result.value.cards.single().name)
            assertTrue(result.isOffline)
            assertEquals(57L, result.cacheAgeMs)
        }
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(load("其他页面")).kind)
        assertEquals(ErrorKind.NETWORK, assertIs<ApiResult.Error>(load(null, present = false)).kind)
    }

    @Test
    fun parsesPushCardsAndSkipsMobileNotice() {
        val page = StringerPushCardParsers.parseHtml(
            """
            <div class="mw-parser-output">
              <p>此页面内容为【移动端】独有内容。</p>
              <p>超弦推进由极限推进升级而来。</p>
              <h2><span id="卡牌" class="mw-headline">卡牌</span></h2>
              <div class="gallerygrid">
                <div class="gallerygrid-item mobile-card" data-param1="输出" data-param2="4">
                  <img src="https://x/card.png"/>
                  <div class="mobile-card-name">火力全开</div>
                  <div class="mobile-card-item"><span class="card-item-key">分类：</span><span class="card-item-value">伤害</span></div>
                  <div class="mobile-card-role"><span class="card-item-key">适用角色：</span><span class="card-item-value">米雪儿、信</span></div>
                  <div class="mobile-card-desc"><span class="card-item-value">提升武器伤害</span></div>
                </div>
                <div class="gallerygrid-item mobile-card" data-param1="" data-param2="3">
                  <img src="https://x/card2.png"/>
                  <div class="mobile-card-name">护盾强化</div>
                  <div class="mobile-card-item"><span class="card-item-key">分类：</span><span class="card-item-value">守护</span></div>
                  <div class="mobile-card-role"><span class="card-item-key">适用角色：</span><span class="card-item-value">信</span></div>
                  <div class="mobile-card-desc"><span class="card-item-value">提升护盾值</span></div>
                </div>
              </div>
            </div>
            """.trimIndent()
        )

        assertEquals("超弦推进由极限推进升级而来。", page.summary)
        // data-param1（"输出"）与行内标签（"伤害"）刻意不同值：
        // 断言取的是属性值，若属性读取损坏而回退到行标签，此断言必须失败
        assertEquals(listOf("火力全开" to "输出", "护盾强化" to "守护"), page.cards.map { it.name to it.category })
        val card = page.cards.first()
        assertEquals(4, card.rarity)
        assertEquals("提升武器伤害", card.effect)
        assertEquals(listOf("米雪儿", "信"), card.roles)
        // data-param1 为空时回退到行内标签（分类：守护）
        assertEquals(3, page.cards[1].rarity)
        assertEquals(listOf("信"), page.cards[1].roles)
    }

    @Test
    fun parsesTalentTablesBySection() = runBlocking {
        val html =
            """
            <div class="mw-parser-output">
              <h2><span class="mw-headline">机能</span></h2>
              <table>
                <tr><th>天赋</th><th>解锁等级</th><th>最大等级</th><th>天赋等级详情</th></tr>
                <tr>
                  <td><img src="https://x/t.png"/>暴击强化.png暴击强化</td>
                  <td>1</td>
                  <td>3</td>
                  <td>1级:加5% 2级:加10%</td>
                </tr>
              </table>
              <h2><span class="mw-headline">其他</span></h2>
              <table>
                <tr><th>天赋</th><th>解锁等级</th><th>最大等级</th><th>天赋等级详情</th></tr>
                <tr><td>不该出现</td><td>1</td><td>1</td><td>忽略</td></tr>
              </table>
            </div>
            """.trimIndent()
        val page = assertIs<ApiResult.Success<TalentPage>>(StringerTalentApi.loadNetwork(false) { _, _, _ ->
            StringerPageSourceResult(html, true, 42)
        }).value

        val section = page.sections.single()
        assertEquals("机能", section.title)
        val talent = section.items.single()
        assertEquals("暴击强化", talent.name)
        assertEquals("1", talent.unlockLevel)
        assertEquals(listOf("1级:加5%", "2级:加10%"), talent.details)
    }

    @Test
    fun talentMapsRejectedWikiHtmlToParseInsteadOfNetwork() = runBlocking {
        val invalid = assertIs<ApiResult.Error>(StringerTalentApi.loadNetwork(true) { page, key, force ->
            assertEquals("超弦体天赋", page)
            assertEquals("stringer_talent_page", key)
            assertTrue(force)
            throw UnusableWikiHtml(page)
        })
        assertEquals(ErrorKind.PARSE, invalid.kind)
        val missing = assertIs<ApiResult.Error>(StringerTalentApi.loadNetwork(true) { _, _, _ -> null })
        assertEquals(ErrorKind.NETWORK, missing.kind)
    }

    @Test
    fun parsesTalentCardAndKeepsTheRenderedOrderOfValues() {
        val html = """<div class="mw-parser-output"><h2><span class="mw-headline">续航</span></h2>
            <div class="talent-gallery gallerygrid"><div class="gallerygrid-item talent-card">
              <div class="talent-card__imagebox"><img src="https://example.test/talent.png"></div>
              <div class="talent-card__name">弹匣扩容</div>
              <span class="talent-card__badge">解锁 Lv.12</span>
              <span class="talent-card__badge talent-card__badge--max">上限 Lv.2</span>
              <div class="talent-card__effect"><span class="talent-card__label">效果（逐级）</span>突击步枪弹匣子弹数增加 <span class="klbq-num">2</span> / <span class="klbq-num">3</span></div>
            </div></div></div>"""
        val item = StringerTalentParsers.parseHtml(html).sections.single().items.single()
        assertEquals("弹匣扩容", item.name)
        assertEquals("Lv.12", item.unlockLevel)
        assertEquals("Lv.2", item.maxLevel)
        assertEquals(listOf("突击步枪弹匣子弹数增加 2 / 3"), item.details)
        assertEquals("https://example.test/talent.png", item.imageUrl)
        assertTrue(StringerTalentParsers.parseHtml(html.replace("<span class=\"klbq-num\">3</span>", "")).sections.isEmpty())
        assertFalse(StringerTalentParsers.isComplete(html))
    }

    @Test
    fun fullTalentRevisionRejectsMissingCardAndMissingLevel() = runBlocking {
        val path = System.getenv("WIKI_TALENT_NOV28_AUDIT_FILE")
        assumeNotNull(path)
        val html = File(path!!).readText()
        assertTrue(StringerTalentParsers.isComplete(html))
        val sections = assertIs<ApiResult.Success<TalentPage>>(StringerTalentApi.loadNetwork(true) { _, _, _ ->
            StringerPageSourceResult(html, false, 0)
        }).value.sections
        assertEquals(listOf("机能", "生存", "续航", "输出"), sections.map { it.title })
        assertEquals(listOf(6, 6, 6, 6), sections.map { it.items.size })
        val first = sections.first().items.first()
        assertEquals("瞬时开镜", first.name)
        assertEquals("Lv.10", first.maxLevel)
        assertContains(first.details.single(), "0.8% / 1.6%")
        assertTrue(first.details.single().endsWith("8%"))
        assertTrue(sections.flatMap { it.items }.all { !it.imageUrl.isNullOrBlank() })
        val missingCard = Jsoup.parse(html).apply { selectFirst(".talent-card")!!.remove() }
        val missingValue = Jsoup.parse(html).apply { selectFirst(".talent-card .klbq-num")!!.remove() }
        for (incomplete in listOf(missingCard.outerHtml(), missingValue.outerHtml())) {
            assertFalse(StringerTalentParsers.isComplete(incomplete))
            val error = assertIs<ApiResult.Error>(StringerTalentApi.loadNetwork(true) { _, _, _ ->
                StringerPageSourceResult(incomplete, false, 0)
            })
            assertEquals(ErrorKind.PARSE, error.kind)
        }
    }
}
