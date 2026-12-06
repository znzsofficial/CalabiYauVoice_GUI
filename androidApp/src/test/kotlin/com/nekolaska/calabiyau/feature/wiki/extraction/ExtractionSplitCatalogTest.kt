package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropCountState
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntryType
import com.nekolaska.calabiyau.feature.wiki.extraction.model.linkedDropSharedPool
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionCatalogParsers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.*

class ExtractionSplitCatalogTest {
    private fun parse(html: String, difficulty: DropDifficulty) =
        ExtractionCatalogParsers.parseResult(html, ExtractionCatalogKind.DROPS, difficulty)

    private fun ExtractionEntry.field(label: String) = fields.single { it.label == label }.value
    private fun ExtractionEntry.poolItems() = dropPoolGroups.flatMap { it.items }

    @Test fun duplicateMapNamesRequireSeparateExplicitlyDeclaredGroups() {
        val html = """
            <h2>地图场景容器（2 个）</h2>
            <p>物品清单相同的容器归为一组，组下方是该组的完整物品清单。</p>
            ${cardGrid("加强型弦元保险箱", "1 件 100%", 2)}
            ${pool("加强型弦元保险箱", "sec-cpool-8", "竹笛", "巧克力")}
            ${cardGrid("加强型弦元保险箱", "2 件 100%", 1)}
            ${pool("加强型弦元保险箱", "sec-cpool-9", "竹笛")}
        """.trimIndent()
        val result = parse(html, DropDifficulty.PEAK)
        assertTrue(result.canCache, result.issues.toString())
        val sources = result.entries.filter { it.type == ExtractionEntryType.DROP_SOURCE }
        assertEquals(2, sources.map { it.id }.distinct().size)
        assertTrue(sources.all { it.containerId == null })
        assertEquals(listOf(2, 1), sources.map { linkedDropSharedPool(it, result.entries)!!.poolItems().size })
        val renamed = parse(html.replaceFirst("加强型弦元保险箱", "保险箱甲")
            .replaceFirst("物品清单 · 加强型弦元保险箱", "物品清单 · 保险箱甲"), DropDifficulty.PEAK)
        assertTrue(renamed.canCache, renamed.issues.toString())
        assertEquals(sources.last().id, renamed.entries.single { it.name == "加强型弦元保险箱" }.id)
        assertFalse(parse(html, DropDifficulty.LEGACY).canCache)
        assertFalse(parse(html.replace("组下方是该组的完整物品清单", "以下是部分物品"), DropDifficulty.PEAK).canCache)
        assertFalse(parse(html.replace("sec-cpool-9", "sec-cpool-8"), DropDifficulty.PEAK).canCache)
        assertFalse(parse(html.replace("2 项", "1 项"), DropDifficulty.PEAK).canCache)
    }

    @Test fun redactionsDoNotRelaxPublishedChipCountsOrBecomeItems() {
        val html = """
            <h2>地图场景容器（1 个）</h2>
            <p>物品清单相同的容器归为一组，组下方是该组的完整物品清单。</p>
            ${cardGrid("装备箱", "1 件 100%", 4)}
            ${pool("装备箱", "sec-cpool-1", "竹笛", "【敬请期待】")}
        """.trimIndent().replace("sec-drop-chip\">竹笛", "sec-drop-chip sec-drop-chip--ex\">竹笛")
        val result = parse(html, DropDifficulty.RISE)
        assertTrue(result.canCache, result.issues.toString())
        assertTrue(result.entries.none { it.isDropPool || it.sharedPoolId != null })
        val matching = parse(html.replace("4 项", "2 项"), DropDifficulty.RISE)
        val retained = matching.entries.single { it.isDropPool }.dropPoolGroups.single()
        assertEquals(listOf("竹笛"), retained.items)
        assertEquals(setOf("竹笛"), retained.exclusiveItems)
        assertFalse(parse(html.replace("【敬请期待】", "巧克力"), DropDifficulty.RISE).canCache)
        assertFalse(parse(html.replace("<span class=\"sec-drop-chip\">【敬请期待】</span>", ""), DropDifficulty.RISE).canCache)
    }

    @Test fun anOverfullStageCountDoesNotHideValidQualitySharesOrPermitMalformedRows() {
        val table = """
            <table><tr><th>阶段</th><th>阈值</th><th>件数概率</th><th>Q5 臻藏</th><th>Q4 完美</th>
            <th>Q3 卓越</th><th>Q2 及以下</th></tr>
            <tr><td>1</td><td>0</td><td>2件60%、3件50%</td><td>1.0%</td><td>10.6%</td><td>42.8%</td><td>45.6%</td></tr></table>
        """.trimIndent()
        val result = parse(table, DropDifficulty.RISE)
        assertTrue(result.canCache, result.issues.toString())
        val stage = result.entries.single()
        assertEquals("10.6%", stage.field("Q4 完美"))
        assertEquals(DropCountState.UNKNOWN, stage.dropCountState)
        assertFalse('%' in stage.field("件数概率"))
        val named = table.replace("Q5 臻藏", "臻藏").replace("Q4 完美", "完美")
            .replace("Q3 卓越", "卓越").replace("Q2 及以下", "精致及以下")
        val updated = parse(named, DropDifficulty.RISE)
        assertTrue(updated.canCache, updated.issues.toString())
        assertEquals("10.6%", updated.entries.single().field("完美"))
        assertEquals(DropCountState.UNKNOWN, updated.entries.single().dropCountState)
        assertFalse(parse(named.replace("<th>臻藏</th>", "<th>Q4 完美</th>"), DropDifficulty.RISE).canCache)
        for (invalidCounts in listOf("2件60%、3件50%（合计 110%，超出 100%）", "2件300000%", "2件60%、3件39%", "2件50%、2件50%")) {
            val split = parse(table.replace("2件60%、3件50%", invalidCounts), DropDifficulty.RISE)
            assertTrue(split.canCache, split.issues.toString())
            assertFalse('%' in split.entries.single().field("件数概率"))
            assertEquals("10.6%", split.entries.single().field("Q4 完美"))
        }
        for (changed in listOf(table.replace("45.6%", "0.0%"), table.replace("<td>0</td>", ""),
            table.replace("2件60%、3件50%", ""))) {
            assertFalse(parse(changed, DropDifficulty.RISE).canCache)
        }
        assertFalse(parse(table, DropDifficulty.LEGACY).canCache)

        val card = parse(cardGrid("容器", "1 件 200%", 1), DropDifficulty.RISE).entries.single()
        assertEquals(DropCountState.UNKNOWN, card.dropCountState)
        assertFalse('%' in card.field("掉落件数"))
    }

    @Test fun currentCatalogsKeepScopedCardsAndOnlyVerifiedSharedMembership() {
        for ((prefix, difficulty, revision) in listOf(Triple("base", DropDifficulty.BASE, 121772),
            Triple("elevated", DropDifficulty.RISE, 121773), Triple("danger", DropDifficulty.PEAK, 121774))) {
            val html = capture("WIKI_DEC04_SPLIT_DIR", prefix, revision)
            val result = ExtractionCatalogParsers.parseSplitArticle(html, difficulty)
            assertTrue(result.canCache, "$prefix: ${result.issues}")
            val base = difficulty == DropDifficulty.BASE
            val sources = result.entries.filter { it.type == ExtractionEntryType.DROP_SOURCE }
            val pools = result.entries.filter { it.isDropPool }
            val stages = result.entries.filter { it.type == ExtractionEntryType.DROP_STAGE }
            assertEquals(if (base) 46 else 54, sources.size)
            assertEquals(if (base) 0 else 6, stages.size)
            assertTrue(result.entries.all { it.id.startsWith("${difficulty.key}:") && it.containerId == null })
            assertTrue(pools.none { "【敬请期待】" in it.poolItems() })

            val ordinary = sources.single { it.name == "刺针" }
            val ordinaryPool = linkedDropSharedPool(ordinary, result.entries)
            if (base) assertEquals(160, assertNotNull(ordinaryPool).poolItems().size) else assertNull(ordinaryPool)
            val elite = sources.single { it.name == "战车" }
            assertNull(elite.sharedPoolId)
            assertEquals(DropCountState.UNKNOWN, elite.dropCountState)
            assertTrue(elite.fields.none { it.label == "掉落件数" })
            assertContains(elite.sectionIntroduction, "本难度掉落表格")

            val equipment = sources.single { it.name == "标准装备箱" }
            val equipmentPool = linkedDropSharedPool(equipment, result.entries)
            if (base) assertEquals(312, assertNotNull(equipmentPool).poolItems().size) else {
                assertNull(equipmentPool)
                assertContains(equipment.sectionIntroduction, "本难度掉落表格")
            }
            assertEquals(DropCountState.ZERO, sources.single { it.name == "散点" }.dropCountState)
            if (!base) {
                assertUnknownStageCounts(stages)
                val raw = Jsoup.parse(html)
                val invalid = raw.clone().apply { getElementById("sec-cpool-1")!!.selectFirst(".sec-drop-pool__sec")!!.text("高价值部分 · 1 项") }
                assertFalse(parse(invalid.outerHtml(), difficulty).canCache)
            }
            if (difficulty == DropDifficulty.PEAK) {
                val safes = sources.filter { it.name == "加强型弦元保险箱" }
                val safePools = safes.map { assertNotNull(linkedDropSharedPool(it, result.entries)).poolItems() }
                assertEquals(listOf(118, 119), safePools.map { it.size }.sorted())
                assertEquals(1, safePools.count { "「银河」" in it })
                val lastStage = sources.single { it.name == "阶段 6" }
                assertEquals(101, assertNotNull(linkedDropSharedPool(lastStage, result.entries)).poolItems().size)
                assertFalse('%' in lastStage.field("掉落件数"))
            }
        }
    }

    @Test fun splitArticlesRequireTheDifficultyMarkerAndTheFinalSourceSection() {
        val html = capture("WIKI_DEC04_SPLIT_DIR", "danger", 121774)
        val missingMarker = Jsoup.parse(html).also { it.select(".sec-rev__nav").remove() }.outerHtml()
        assertFalse(ExtractionCatalogParsers.parseSplitArticle(missingMarker, DropDifficulty.PEAK).canCache)
        assertFalse(ExtractionCatalogParsers.parseSplitArticle(missingMarker, DropDifficulty.RISE).canCache)
        val truncated = Jsoup.parse(html).also { page ->
            val heading = page.select("h2").single { it.text().startsWith("据点箱与空投") }
            generateSequence(heading.nextElementSibling()) { it.nextElementSibling() }.toList().forEach { it.remove() }
        }
        assertFalse(ExtractionCatalogParsers.parseSplitArticle(truncated.outerHtml(), DropDifficulty.PEAK).canCache)
    }

    @Test fun earlierStageRecheckAlsoKeepsPublishedQualityRowsWithUnknownCounts() {
        for ((prefix, difficulty, revision) in listOf(Triple("elevated", DropDifficulty.RISE, 121768),
            Triple("danger", DropDifficulty.PEAK, 121769))) {
            val html = capture("WIKI_STAGE_RECHECK_DIR", prefix, revision)
            val result = parse(html, difficulty)
            assertTrue(result.canCache, "$prefix: ${result.issues}")
            val stages = result.entries.filter { it.type == ExtractionEntryType.DROP_STAGE }
            assertUnknownStageCounts(stages)
            assertEquals(if (difficulty == DropDifficulty.RISE) "10.6%" else "16.2%", stages.first().field("Q4 完美"))
        }
    }

    private fun assertUnknownStageCounts(stages: List<ExtractionEntry>) {
        assertEquals(listOf("0", "10", "20", "30", "40", "50"), stages.map { it.field("阈值") })
        assertTrue(stages.all { it.dropCountState == DropCountState.UNKNOWN && '%' !in it.field("件数概率") })
        assertTrue(stages.none { it.description.contains("物品与件数完全相同") })
    }

    private fun capture(environment: String, prefix: String, revision: Int): String {
        val directory = System.getenv(environment)?.let(::File)
        assumeTrue("Set $environment to the local captures", directory?.isDirectory == true)
        val payload = Json.parseToJsonElement(File(directory!!, "$prefix-drops.json").readText(Charsets.UTF_8))
            .jsonObject.getValue("parse").jsonObject
        assertEquals(revision, payload.getValue("revid").jsonPrimitive.int)
        return payload.getValue("text").jsonPrimitive.content
    }

    private fun cardGrid(name: String, counts: String, size: Int) = """
        <div class="sec-drop-grid"><div class="sec-drop-card"><span class="sec-drop-card__title">$name</span>
        <div class="sec-drop-card__meta-item"><span class="sec-drop-card__meta-label">掉落件数</span><span class="sec-drop-card__meta-val">$counts</span></div>
        <div class="sec-drop-card__meta-item"><span class="sec-drop-card__meta-label">掉落池规模</span><span class="sec-drop-card__meta-val">$size 项</span></div>
        </div></div>
    """.trimIndent()

    private fun pool(name: String, id: String, vararg items: String) = """
        <div class="sec-drop-pool" id="$id"><div class="sec-drop-pool__head">物品清单 · $name<b>${items.size} 项</b></div>
        <div class="sec-drop-pool__q"><span class="sec-drop-pool__tag">Q1 优秀</span><span class="sec-drop-pool__cnt">${items.size} 项</span></div>
        <div class="sec-drop-pool__chips">${items.joinToString("") { "<span class=\"sec-drop-chip\">$it</span>" }}</div></div>
    """.trimIndent()
}
