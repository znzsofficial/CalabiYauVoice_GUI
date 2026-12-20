package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropCountState
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionContainerParser
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionCatalogRemoteSource
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionDropPage
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.*

class ExtractionSplitContainerTest {
    // Reduced from revision 121777, with declarations scaled to the retained rows and chips.
    private val peakTable = """
        <h2><span class="mw-headline">危峰难度掉落全表（3 个容器）</span><span class="mw-editsection">[编辑]</span></h2>
        <table class="klbqtable"><tbody>
        <tr><th>名称</th><th>来源类别</th><th>子类</th><th>件数概率</th><th>掉落池</th></tr>
        <tr><td>加强型弦元保险箱</td><td>地图场景容器</td><td>保险箱 / 特殊箱</td><td>1 件 50%、2 件 50%</td>
        <td><span class="mw-customtoggle-sec-peak-10003 sec-drop-tog">展开 1 项</span></td></tr>
        <tr><td colspan="5"><div class="mw-collapsible mw-collapsed" id="mw-customcollapsible-sec-peak-10003">
          <div class="sec-drop-pool__q"><span class="sec-drop-pool__tag sec-q5">Q5 臻藏</span><span class="sec-drop-pool__cnt">1 项</span></div>
          <div class="sec-drop-pool__chips"><span class="sec-drop-chip" title="0.11%">香水</span></div>
        </div></td></tr>
        <tr><td>加强型弦元保险箱</td><td>地图场景容器</td><td>保险箱 / 特殊箱</td><td>1 件 30%、2 件 50%、3 件 20%</td>
        <td><span class="mw-customtoggle-sec-peak-10005 sec-drop-tog">展开 2 项</span></td></tr>
        <tr><td colspan="5"><div class="mw-collapsible mw-collapsed" id="mw-customcollapsible-sec-peak-10005">
          <div class="sec-drop-pool__q"><span class="sec-drop-pool__tag sec-q5">Q5 臻藏</span><span class="sec-drop-pool__cnt">2 项</span></div>
          <div class="sec-drop-pool__chips"><span class="sec-drop-chip">香水</span><span class="sec-drop-chip" title="0.0013%">「银河」</span></div>
        </div></td></tr>
        <tr><td>战车</td><td>野怪掉落容器</td><td>精英档晶骸</td><td>3 件 47.5%、4 件 50%、5 件 2.5%、6 件 2.5%（合计 102.5%，超出 100%）</td>
        <td><span class="mw-customtoggle-sec-peak-20204 sec-drop-tog">展开 2 项（新增 1）</span></td></tr>
        <tr><td colspan="5"><div class="mw-collapsible mw-collapsed" id="mw-customcollapsible-sec-peak-20204">
          <div class="sec-drop-pool__q"><span class="sec-drop-pool__tag sec-q5">Q5 臻藏</span><span class="sec-drop-pool__cnt">2 项</span></div>
          <div class="sec-drop-pool__chips"><span class="sec-drop-chip">香水</span><span class="sec-drop-chip sec-drop-chip--ex" title="0.06%">阵列臻藏礼盒</span></div>
        </div></td></tr>
        </tbody></table>
        <h2><span class="mw-headline">危峰专属物资（1 件）</span></h2>
        <div class="sec-drop-pool__q"><span class="sec-drop-pool__tag sec-q8">Q8 特殊</span><span class="sec-drop-pool__cnt">1 项</span></div>
        <div class="sec-drop-pool__chips"><span class="sec-drop-chip sec-drop-chip--ex">适应性超弦装甲</span></div>
        <div class="sec-drop-note">金色描边 = <b>危峰专属</b>：上一档掉不到、本档才有的物资。</div>
    """.trimIndent()

    private fun parse(html: String, difficulty: DropDifficulty = DropDifficulty.PEAK) =
        ExtractionContainerParser.parseResult(html, difficulty)

    private fun ExtractionEntry.countField() = fields.single { it.label == "件数概率" }.value

    @Test fun sameNamesKeepTheirOwnPoolsAndMarkedItems() {
        val document = Jsoup.parse(peakTable)
        val firstPanel = document.getElementById("mw-customcollapsible-sec-peak-10003")!!.closest("tr")!!
        document.selectFirst("tbody")!!.appendChild(firstPanel)
        val result = parse(document.html())
        assertTrue(result.canCache, result.issues.toString())
        val (first, second, enemy) = result.entries
        assertEquals(listOf("peak:10003", "peak:10005", "peak:20204"), result.entries.map { it.containerId })
        assertEquals(result.entries.map { "container:${it.containerId}" }, result.entries.map { it.id })
        assertEquals(first.name, second.name)
        assertEquals(listOf("香水"), first.dropPoolGroups.single().items)
        assertEquals(listOf("香水", "「银河」"), second.dropPoolGroups.single().items)
        assertEquals(DropCountState.POSITIVE, first.dropCountState)
        assertEquals("1 件 50%、2 件 50%", first.countField())
        assertEquals(DropCountState.UNKNOWN, enemy.dropCountState)
        assertEquals("暂不可用", enemy.countField())
        val group = enemy.dropPoolGroups.single()
        assertEquals("Q5 臻藏", group.label)
        assertEquals(listOf("香水", "阵列臻藏礼盒"), group.items)
        assertEquals(setOf("阵列臻藏礼盒"), group.exclusiveItems)
        assertTrue(result.entries.all { it.numericValues.isEmpty() })

        val uncounted = parse(peakTable.replace("（新增 1）", ""))
        assertTrue(uncounted.canCache, uncounted.issues.toString())
        assertEquals(result.entries, uncounted.entries)

        val joined = peakTable.replace("sec-drop-chip sec-drop-chip--ex", "sec-drop-chipsec-drop-chip--ex")
        val inline = parse(joined)
        assertTrue(inline.canCache, inline.issues.toString())
        assertEquals(result.entries, inline.entries)
        assertFalse(parse(joined.replace("（新增 1）", "（新增 2）")).canCache)
    }

    @Test fun headingToggleAndPanelMustAgreeWithRequestedDifficulty() {
        for (difficulty in DropDifficulty.current.filterNot { it == DropDifficulty.PEAK }) {
            assertFalse(parse(peakTable, difficulty).canCache, difficulty.label)
        }
        val mismatches = mapOf(
            "危峰难度掉落全表" to "升变难度掉落全表",
            "mw-customtoggle-sec-peak-10003" to "mw-customtoggle-sec-rise-10003",
            "mw-customcollapsible-sec-peak-10003" to "mw-customcollapsible-sec-rise-10003",
            "sec-peak-10003" to "sec-rise-10003"
        )
        for ((current, wrong) in mismatches) {
            assertFalse(parse(peakTable.replace(current, wrong)).canCache, wrong)
        }
    }

    @Test fun truncatedOrContradictoryDeclarationsDoNotPublish() {
        val changes: Map<String, (Document) -> Unit> = mapOf(
            "missing header count" to { it.selectFirst("h2")!!.remove() },
            "ambiguous header count" to { it.body().appendChild(it.selectFirst("h2")!!.clone()) },
            "missing container pair" to {
                val panelRow = it.getElementById("mw-customcollapsible-sec-peak-10005")!!.closest("tr")!!
                panelRow.previousElementSibling()!!.remove()
                panelRow.remove()
            },
            "duplicate scoped identity" to {
                it.selectFirst(".mw-customtoggle-sec-peak-10005")!!
                    .removeClass("mw-customtoggle-sec-peak-10005").addClass("mw-customtoggle-sec-peak-10003")
                it.getElementById("mw-customcollapsible-sec-peak-10005")!!.id("mw-customcollapsible-sec-peak-10003")
            },
            "invalid pool total" to { it.selectFirst(".mw-customtoggle-sec-peak-20204")!!.text("展开 3 项（新增 1）") },
            "invalid exclusive total" to { it.selectFirst(".mw-customtoggle-sec-peak-20204")!!.text("展开 2 项（新增 2）") },
            "invalid group total" to { it.selectFirst(".sec-drop-pool__cnt")!!.text("9 项") },
            "missing chip" to { it.selectFirst(".sec-drop-chip")!!.remove() }
        )
        for ((case, change) in changes) {
            assertFalse(parse(Jsoup.parse(peakTable).also(change).html()).canCache, case)
        }
    }

    @Test fun invalidOrFlaggedCountDistributionsKeepCandidatesWithoutNumericValues() {
        val values = mapOf(
            "1 件 60%、2 件 60%" to "暂不可用",
            "1 件 100%（数据不完整）" to "暂不可用",
            "—" to "—"
        )
        for ((published, displayed) in values) {
            val result = parse(peakTable.replace("1 件 50%、2 件 50%", published))
            assertTrue(result.canCache, result.issues.toString())
            val entry = result.entries.single { it.containerId == "peak:10003" }
            assertEquals(DropCountState.UNKNOWN, entry.dropCountState, published)
            assertEquals(displayed, entry.countField())
            assertEquals(listOf("香水"), entry.dropPoolGroups.single().items)
        }
    }

    @Test fun liveTableChecksTitleAndScopeBeforeReplacingTheSameDifficultyCache() = runBlocking {
        val title = DropDifficulty.PEAK.containersPage
        val page = articlePayload(title, wt = null, html = peakTable)
        val fixture = ArticlePublicationFixture(page)
        suspend fun read(cacheOnly: Boolean = false) = ExtractionCatalogRemoteSource.readDropPage(
            DropDifficulty.PEAK, ExtractionDropPage.TABLE, force = !cacheOnly, cacheOnly = cacheOnly
        ) { request, accept ->
            assertEquals(title, request.page)
            assertEquals("extraction_drop_table_peak_v1", request.key)
            assertEquals("text", request.prop)
            fixture.load(request, accept)
        }
        val fresh = assertNotNull(read())
        assertFalse(fresh.isFromCache)
        assertEquals(page, fixture.disk)
        fixture.response = articlePayload(DropDifficulty.RISE.containersPage, wt = null, html = peakTable)
        val previous = assertNotNull(read())
        assertEquals(fresh.value, previous.value)
        assertEquals(123L, previous.ageMs)
        assertTrue(previous.isFromCache)
        assertEquals(page, fixture.disk)
        val requests = fixture.requests
        assertTrue(assertNotNull(read(cacheOnly = true)).isFromCache)
        assertEquals(requests, fixture.requests)

        val damaged = Jsoup.parse(peakTable).apply { selectFirst(".sec-drop-chip")!!.remove() }
        fixture.response = articlePayload(title, wt = null, html = damaged.html())
        val retained = assertNotNull(read())
        assertTrue(retained.isFromCache)
        assertEquals(fresh.value, retained.value)
        assertEquals(page, fixture.disk)

        fixture.disk = null
        fixture.response = articlePayload(title, wt = null, html = peakTable.replace("sec-peak-", "sec-rise-"))
        assertFailsWith<UnusableWikiHtml> { read() }
        assertNull(fixture.disk)
    }

    @Test fun fullDecember4SplitCaptures() = verifyCaptures("WIKI_DEC04_SPLIT_DIR", listOf(121775, 121776, 121777))

    @Test fun fullStageRecheckSplitCaptures() = verifyCaptures("WIKI_STAGE_RECHECK_DIR", listOf(121761, 121770, 121771))

    private fun verifyCaptures(environment: String, revisions: List<Int>) {
        val directory = System.getenv(environment)?.let(::File)
        assumeTrue("Set $environment to the local split-table captures", directory?.isDirectory == true)
        val captures = listOf(
            Triple("base-table.json", DropDifficulty.BASE, 46),
            Triple("elevated-table.json", DropDifficulty.RISE, 53),
            Triple("danger-table.json", DropDifficulty.PEAK, 53)
        )
        for ((index, capture) in captures.withIndex()) {
            val (file, difficulty, count) = capture
            val payload = File(directory!!, file).readText(Charsets.UTF_8)
            val page = Json.parseToJsonElement(payload).jsonObject.getValue("parse").jsonObject
            assertEquals(revisions[index], page.getValue("revid").jsonPrimitive.int)
            val html = page.getValue("text").jsonPrimitive.content
            val result = parse(html, difficulty)
            assertTrue(result.canCache, "$file: ${result.issues}")
            assertEquals(count, result.entries.size)
            val prefix = "mw-customcollapsible-sec-${difficulty.key}-"
            val panels = Jsoup.parse(html).select("[id^=$prefix]").associateBy {
                difficulty.containerId(it.id().removePrefix(prefix))
            }
            assertEquals(panels.keys, result.entries.mapNotNull { it.containerId }.toSet())
            for (entry in result.entries) {
                val panel = panels.getValue(assertNotNull(entry.containerId))
                val chipGroups = panel.select(".sec-drop-pool__chips")
                assertEquals(panel.select(".sec-drop-pool__tag").eachText(), entry.dropPoolGroups.map { it.label })
                assertEquals(chipGroups.map { it.select(".sec-drop-chip").eachText() }, entry.dropPoolGroups.map { it.items })
                assertEquals(chipGroups.map { it.select(".sec-drop-chip--ex").eachText().toSet() }, entry.dropPoolGroups.map { it.exclusiveItems })
            }
            val unknown = result.entries.filter { it.dropCountState == DropCountState.UNKNOWN }
            assertEquals(listOf(0, 6, 8)[index], unknown.size, file)
            assertTrue(unknown.all { it.countField() == "暂不可用" })
            val zero = result.entries.single { it.dropCountState == DropCountState.ZERO }
            assertEquals(difficulty.containerId("15001"), zero.containerId)
        }
    }
}
