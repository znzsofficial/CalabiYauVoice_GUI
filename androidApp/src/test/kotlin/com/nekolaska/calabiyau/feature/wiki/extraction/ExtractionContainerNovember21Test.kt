package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionContainerParser
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import kotlin.test.*

class ExtractionContainerNovember21Test {
    // Reuse the five-column item sample with the current BASE heading and scoped panel IDs.
    private fun fixture() =
        checkNotNull(javaClass.getResource("/fixtures/extraction/drop_containers_20261121.html")).readText(Charsets.UTF_8)
            .replace("容器掉落全表", "基点难度掉落全表")
            .replace("-sec-c-", "-sec-base-")

    private fun parse(html: String) = ExtractionContainerParser.parseResult(html, DropDifficulty.BASE).also {
        assertTrue(it.canCache, it.issues.toString())
    }.entries

    private fun validPayload(html: String) = ExtractionContainerParser.parseResult(html, DropDifficulty.BASE).canCache

    @Test fun scopedRowsKeepMetadataAndFlagIncompleteDistributions() {
        val rows = parse(fixture())
        assertTrue(validPayload(fixture()))
        assertEquals(listOf("base:15001", "base:20101", "base:80001"), rows.map { it.containerId })
        val scatter = rows.first()
        assertEquals(listOf("地面散落"), scatter.tags)
        assertEquals(listOf(ExtractionField("子类", "地面散落"), ExtractionField("件数概率", "暂不可用")), scatter.fields)
        assertEquals(DropCountState.UNKNOWN, scatter.dropCountState)
        assertEquals(DropCountState.POSITIVE, rows[1].dropCountState)
        assertEquals("空投", rows.last().name)
        assertEquals(DropCountState.POSITIVE, rows.last().dropCountState)
        assertEquals(4, rows.last().dropPoolGroups.sumOf { it.items.size })
    }

    @Test fun unknownCountIsNotExcludedAndLookupIdentityIncludesQuality() {
        val lookup = buildDropLookup(parse(fixture()))
        assertEquals(5, lookup.keys.distinctBy { it.name }.size)
        assertEquals(6, lookup.size)
        val detective = lookup.filterKeys { it.name == "警探" }
        assertEquals(setOf("Q8 特殊" to 8, "Q2 精致" to 2), detective.keys.map { it.qualityLabel to it.qualityCode }.toSet())
        detective.values.forEach { hits ->
            assertEquals(listOf("散点", "空投"), hits.filter { it.source.dropCountState != DropCountState.ZERO }.map { it.source.name })
            assertTrue(hits.all { it.source.numericValues.isEmpty() })
        }
        assertEquals(listOf("刺针晶骸"), lookup.getValue(ExtractionDropItem("激化晶体", "Q3 卓越", 3)).map { it.source.name })
        assertEquals(DropCountState.UNKNOWN, dropCountState("0 件 99.9999%"))
        assertEquals(DropCountState.POSITIVE, dropCountState("0 件 99.9999%、1 件 0.0001%"))
    }

    @Test fun zeroCountKeepsCandidatesButNeverIntroducesAWeight() {
        val rows = parse(fixture().replace("0 件 30%（合计 30%，数据不完整）", "0 件 100%"))
        val matches = buildDropLookup(rows).filterKeys { it.name == "警探" }
        assertEquals(setOf(2, 8), matches.keys.map { it.qualityCode }.toSet())
        for (hits in matches.values) {
            assertEquals(2, hits.size)
            assertEquals("散点", hits.single { it.source.dropCountState == DropCountState.ZERO }.source.name)
            assertEquals("空投", hits.single { it.source.dropCountState == DropCountState.POSITIVE }.source.name)
            assertTrue(hits.all { it.source.numericValues.isEmpty() })
        }
    }

    @Test fun explicitlyPublishedEmptyPoolStillHasAnIdentity() {
        val document = Jsoup.parse(fixture())
        document.getElementById("mw-customcollapsible-sec-base-15001")!!.empty()
        document.selectFirst(".mw-customtoggle-sec-base-15001")!!.text("展开 0 项")
        val row = parse(document.html()).single { it.containerId == "base:15001" }
        assertTrue(row.dropPoolGroups.isEmpty())
        assertEquals(0, dropCandidateCount(row, isContainer = true))
    }

    @Test fun reorderedFiveColumnsAndMovedPanelsPreserveData() {
        val doc = Jsoup.parse(fixture())
        doc.select("tr").filter { it.childrenSize() == 5 }.forEach { it.prependChild(it.child(4)) }
        doc.selectFirst("tbody")!!.appendChild(doc.getElementById("mw-customcollapsible-sec-base-15001")!!.closest("tr")!!)
        assertEquals(parse(fixture()), parse(doc.html()))
    }

    @Test fun blankRequiredMetadataIsNotAnExplicitUnknownCount() {
        val doc = Jsoup.parse(fixture())
        val headers = doc.select("tr").first()!!.children().eachText()
        val cell = doc.select("tr").first { row -> row.child(0).text() == "空投" }.child(headers.indexOf("件数概率"))
        cell.text("—")
        val unknown = parse(doc.html()).single { it.name == "空投" }
        assertEquals(DropCountState.UNKNOWN, unknown.dropCountState)
        assertEquals("—", unknown.fields.single { it.label == "件数概率" }.value)
        cell.html("&nbsp;<br>")
        assertFalse(validPayload(doc.html()))
    }

    @Test fun partialOrAmbiguousFiveColumnTablesCannotReplaceCache() {
        assertTrue(validPayload(fixture()))
        val damage: Map<String, (Document) -> Unit> = mapOf(
            "partial return of retired columns" to { it.selectFirst("tr")!!.appendElement("th").text("专属池") },
            "duplicate semantic column" to { it.select("th")[2].text("名称") },
            "missing metadata cell" to { it.select("tr")[1].child(2).remove() },
            "missing pair" to { it.select("tr").takeLast(2).forEach { row -> row.remove() } },
            "missing published airdrop panel" to { it.getElementById("mw-customcollapsible-sec-base-80001")!!.closest("tr")!!.remove() },
            "panel of wrong width" to { it.selectFirst("td[colspan]")!!.attr("colspan", "7") },
            "panels incorrectly combined into one row" to {
                val panel = it.getElementById("mw-customcollapsible-sec-base-80001")!!
                val row = panel.closest("tr")!!
                it.selectFirst("td[colspan]")!!.appendChild(panel)
                row.remove()
            },
            "wrong toggle total" to { it.selectFirst(".mw-customtoggle-sec-base-80001")!!.text("展开 8 项") },
            "chip outside panel" to { it.selectFirst("td[colspan]")!!.appendElement("span").addClass("sec-drop-chip").text("切割器") },
            "ambiguous quality" to { it.selectFirst(".sec-drop-pool__q")!!.appendElement("span").addClass("sec-drop-pool__tag").text("Q1 优秀") },
            "truncated group" to { it.select(".sec-drop-chip").last()!!.remove() }
        )
        damage.forEach { (case, mutation) ->
            val html = Jsoup.parse(fixture()).also(mutation).html()
            assertFalse(validPayload(html), case)
        }
    }
}
