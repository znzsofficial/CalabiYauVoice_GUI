package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionDropPage
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionCatalogParsers
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionCatalogRemoteSource
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.*

class ExtractionDropCatalogCompletenessTest {
    private val kind = ExtractionCatalogKind.DROPS
    private fun parse(html: String) = ExtractionCatalogParsers.parseResult(html, kind)
    private val mapPage = """<h2>地图场景容器（2 个）</h2>
        <p>物品清单相同的容器归为一组，组下方是该组的完整物品清单；各容器的概率并不相同。</p>
        <div class="sec-drop-grid"><div class="sec-drop-card"><span class="sec-drop-card__title">弹药仓</span><div class="sec-drop-card__meta-item"><b class="sec-drop-card__meta-label">掉落池规模</b><span class="sec-drop-card__meta-val">2 项</span></div></div>
        <div class="sec-drop-card"><span class="sec-drop-card__title">标准装备箱</span></div></div>
        <div class="sec-drop-pool" id="sec-cpool-1"><div class="sec-drop-pool__head">共用物品清单 · 弹药仓、标准装备箱<b>2 项</b></div>
        <div class="sec-drop-pool__q"><span class="sec-drop-pool__tag">Q1 优秀</span><span class="sec-drop-pool__cnt">2 项</span></div>
        <div class="sec-drop-pool__chips"><span class="sec-drop-chip">轻型弹药</span><span class="sec-drop-chip">重型弹药</span></div></div>"""

    @Test fun structuralLossNeverPublishesEvenWhenTheRemainingPoolIsInternallyConsistent() = runBlocking {
        val good = baseDropArticle(mapSection = mapPage)
        val store = ArticlePublicationFixture(good)
        suspend fun read() = assertNotNull(store.readBaseDropCatalog())
        assertFalse(read().isFromCache)
        assertEquals(good, store.disk)
        val damaged = listOf(
            Jsoup.parse(mapPage).apply { select(".sec-drop-pool").remove() },
            Jsoup.parse(mapPage).apply { selectFirst(".sec-drop-pool")!!.replaceWith(Element("strong").addClass("error").text("模板展开失败")) },
            Jsoup.parse(mapPage).apply { selectFirst(".sec-drop-card")!!.remove() },
            Jsoup.parse(mapPage).apply { selectFirst(".sec-drop-chip")!!.remove(); select(".sec-drop-pool__cnt, .sec-drop-pool__head b").forEach { it.text("1 项") } },
            Jsoup.parse(mapPage).apply { selectFirst(".sec-drop-card__title")!!.text("标准装备箱") },
            Jsoup.parse(mapPage).apply { selectFirst(".sec-drop-pool__head")!!.text("物品清单 · 标准装备箱").appendElement("b").text("2 项") },
            Jsoup.parse(mapPage).apply { selectFirst(".sec-drop-card")!!.appendElement("span").addClass("scribunto-error").text("Lua 错误") }
        )
        for ((index, doc) in damaged.withIndex()) {
            store.response = baseDropArticle(mapSection = doc.body().html())
            val fallback = read()
            assertTrue(fallback.isFromCache, "published damaged drop catalog $index")
            assertEquals(123L, fallback.ageMs)
            assertEquals(good, store.disk)
        }
    }

    @Test fun aSourceSizeWithoutAnExplicitPageListPromiseDoesNotInventAMissingPool() {
        val original = """<h2>首领（Boss）</h2><div class="sec-drop-card"><div class="sec-drop-card__title">莉莉丝 ／ KONG</div>
            <div class="sec-drop-card__meta-item"><span class="sec-drop-card__meta-label">掉落池规模</span><span class="sec-drop-card__meta-val">166 项</span></div></div>
            <h2>据点箱与空投</h2><p>空投的逐项掉落尚未解析，这里只给件数。</p><div class="sec-drop-card"><div class="sec-drop-card__title">空投</div></div>"""
        val result = parse(original)
        assertTrue(result.canCache, result.issues.toString())
        assertTrue(result.entries.all { it.sharedPoolId == null })
        // On older pages the source's count can refer to weighted entries, not the number of distinct item chips.
        val legacy = mapPage.replace("共用物品清单 ·", "共用掉落池 ·").replace("meta-val\">2 项", "meta-val\">25 项")
            .replace("物品清单相同的容器归为一组，组下方是该组的完整物品清单", "共用同一掉落池的容器归为一组，组下方即该组的完整掉落池")
        assertTrue(parse(legacy).canCache)
    }

    @Test fun realNovember21CatalogRejectsLossOfEachPromisedPoolAndTheReviewMutations() {
        val dir = System.getenv("WIKI_NOV21_AUDIT_DIR")?.let(::File)
        assumeTrue("Set WIKI_NOV21_AUDIT_DIR to the November 21 captures", dir != null)
        val original = Jsoup.parse(File(dir!!, "drops.html").readText(Charsets.UTF_8))
        val pools = original.select(".sec-drop-pool")
        assertTrue(pools.isNotEmpty())
        // No error node or broken group left to detect: remove each whole pool independently.
        for (index in pools.indices) {
            val copy = original.clone()
            copy.select(".sec-drop-pool")[index].remove()
            assertFalse(parse(copy.outerHtml()).canCache, "published without ${pools[index].selectFirst(".sec-drop-pool__head")!!.text()}")
        }
        val lostCard = original.clone().apply { select(".sec-drop-card").single { it.selectFirst(".sec-drop-card__title")!!.text() == "弹药仓" }.remove() }
        assertFalse(parse(lostCard.outerHtml()).canCache)
        val smaller = original.clone().apply {
            val pool = getElementById("sec-cpool-1")!!
            pool.selectFirst(".sec-drop-chip")!!.remove()
            val groupCount = pool.selectFirst(".sec-drop-pool__cnt")!!
            groupCount.text("${groupCount.text().substringBefore(' ').toInt() - 1} 项")
            pool.selectFirst(".sec-drop-pool__head b")!!.text("485 项")
        }
        val result = parse(smaller.outerHtml())
        assertTrue(result.issues.any { "486 项" in it && "485" in it }, result.issues.toString())
        assertFalse(parse(smaller.outerHtml()).canCache)
    }
}

internal suspend fun ArticlePublicationFixture.readBaseDropCatalog() =
    ExtractionCatalogRemoteSource.readDropPage(DropDifficulty.BASE, ExtractionDropPage.CATALOG, true, false, load)

/** Complete the reduced HTML under test with the mandatory sections of a 基点 article. */
internal fun baseDropArticle(
    ordinary: String? = null,
    mapSection: String? = null,
    additional: String = ""
): String {
    val sample = checkNotNull(ExtractionDropCatalogCompletenessTest::class.java
        .getResource("/fixtures/extraction/drop_distribution_120524.html")).readText(Charsets.UTF_8)
    fun pool(id: String, title: String) = """
        <div class="sec-drop-pool" id="$id"><div class="sec-drop-pool__head">$title<b>1 项</b></div>
        <div class="sec-drop-pool__q"><span class="sec-drop-pool__tag">Q1 优秀</span><span class="sec-drop-pool__cnt">1 项</span></div>
        <div class="sec-drop-pool__chips"><span class="sec-drop-chip">轻型弹药</span></div></div>
    """
    val body = buildString {
        append("""<div class="mw-parser-output"><div class="sec-rev__nav"><b>基点</b></div>""")
        append(ordinary ?: sample.substringBefore("<h2>晶源体 · 精英档"))
        append("<h2>晶源体 · 精英档</h2>")
        append("""<div class="sec-drop-note">本档 1 只晶源体共用同一套 1 项掉落池。</div>""")
        append("""<div class="sec-drop-card"><div class="sec-drop-card__title">锋爪</div></div>""")
        append(pool("elite", "本档共用掉落池"))
        append(mapSection ?: "<h2>地图场景容器（3 个）</h2>" + sample.substringAfter("<h2>地图场景容器</h2>"))
        append(additional)
        append("<h2>据点箱与空投</h2>")
        for (name in listOf("据点箱子", "空投")) {
            append("""<div class="sec-drop-card"><div class="sec-drop-card__title">$name</div></div>""")
            append(pool("tail-$name", "掉落池 · $name"))
        }
        append("</div>")
    }
    return articlePayload(DropDifficulty.BASE.catalogPage, null, body)
}
