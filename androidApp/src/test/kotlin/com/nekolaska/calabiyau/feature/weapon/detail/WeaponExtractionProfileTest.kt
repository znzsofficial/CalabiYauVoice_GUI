package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import data.SharedJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import java.io.File
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeaponExtractionProfileTest {
    private val regular = """
        == 常规模式 ==
        === 武器数据 ===
        {{武器|类型=突击步枪|射速=695|弹匣容量=30}}
    """.trimIndent()

    @Test
    fun readsOnlyTheExtractionSectionAndKeepsUnlistedPricesDistinctFromZero() {
        val source = regular + "\n" + """
            == 弦溯战线模式 ==
            === 武器数据 ===
            {{弦溯战线武器
            |射速=800
            |弹匣=25
            |弹种=轻型弹药
            |槽位=8
            |耐久消耗=3
            |伤害优秀=15
            |价值=700
            |价值优秀=
            |售价=0
            |伤害传说=37.3
            |售价传说=254520
            |搜索时间=1.00s
            |枪械增幅器配件=超压导气、超载核心【警探】
            }}
            === 武器改造预览 ===
            {{#widget:弦溯战线武器改装预览|page={{PAGENAME}}}}
            == 更新历史 ==
            {{弦溯战线武器|射速=1000|价值传说=777}}
        """.trimIndent()
        val html = """
            <div class="mw-parser-output">
              <h2><span class="mw-headline" id="常规模式">常规模式</span></h2>
              <h3><span class="mw-headline" id="武器改造预览">武器改造预览</span></h3>
              <h2><span class="mw-headline" id="弦溯战线模式">弦溯战线模式</span></h2>
              <h3><span class="mw-headline" id="武器改造预览_2">武器改造预览</span></h3>
              <div id="sec-wm-root" class="sec-wm" data-page-name="警探"></div>
            </div>
        """.trimIndent()

        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("警探", source, renderedHtml = html))
        assertEquals("695", detail.fireRate)
        assertEquals("30", detail.magCapacity)
        val extraction = assertNotNull(detail.extraction)
        val attributes = extraction.attributes.associate { it.label to it.value }
        assertEquals("800 发/分", attributes["射速"])
        assertEquals("25 发", attributes["弹匣"])
        assertEquals("1.00 s", attributes["搜刮耗时"])
        assertEquals("3 / 发", attributes["耐久消耗"])
        assertEquals("8", extraction.attachmentSlotCount)
        assertNull(attributes["配件槽位"])
        assertEquals(listOf(1, 5), extraction.grades.map { it.code })
        assertNull(extraction.grades.first().referencePrice)
        assertEquals("0", extraction.grades.first().systemPrice)
        assertNull(extraction.grades.last().referencePrice)
        assertEquals("254520", extraction.grades.last().systemPrice)
        assertEquals(listOf("超压导气", "超载核心【警探】"), extraction.attachments.single().options)
        val preview = URI(assertNotNull(extraction.previewUrl))
        assertEquals("wiki.biligame.com", preview.host)
        assertEquals("/klbq/警探", preview.path)
        assertEquals("武器改造预览_2", preview.fragment)
        assertTrue(WeaponDetailApi.parseWeaponWikitext("警探", source)?.extraction?.previewUrl.orEmpty().endsWith("#sec-wm-root"))
    }

    @Test
    fun previewRequiresAnUnambiguousWidgetForTheCurrentWeapon() {
        fun profile(target: String, html: String = "") = assertNotNull(WeaponDetailApi.parseWeaponWikitext("伏闪", regular + "\n" + """
            == 弦溯战线模式 ==
            === 武器改造预览 ===
            {{#widget:弦溯战线武器改装预览|page=$target}}
        """.trimIndent(), renderedHtml = html)).extraction
        val heading = "<h2>弦溯战线模式</h2><h3 id='武器改造预览'>武器改造预览</h3>"
        val widget = "<div id='sec-wm-root' class='sec-wm' data-page-name='伏闪'></div>"
        val current = "{{PAGENAME}}"

        assertEquals("/klbq/伏闪", URI(assertNotNull(profile(current)?.previewUrl)).path)
        assertEquals("武器改造预览", URI(assertNotNull(profile(current, heading + widget)?.previewUrl)).fragment)
        assertNull(profile("警探"))
        assertNull(profile(current, heading))
        assertNull(profile(current, heading + widget.replace("伏闪", "警探")))
        assertNull(profile(current, widget + heading + widget))
    }

    @Test
    fun ordinaryWeaponsDoNotGainAnEmptyTabFromACommentOrAnotherMode() {
        val hidden = regular + "\n<!--\n== 弦溯战线模式 ==\n=== 武器数据 ===\n{{弦溯战线武器|射速=800}}\n-->"
        assertNull(assertNotNull(WeaponDetailApi.parseWeaponWikitext("警探", hidden)).extraction)
        val missing = regular + "\n== 弦溯战线模式 ==\n=== 武器数据 ===\n{{弦溯战线武器|射速=}}"
        assertNull(assertNotNull(WeaponDetailApi.parseWeaponWikitext("警探", missing)).extraction)
        val unrelated = regular + "\n{{弦溯战线武器|射速=800}}"
        assertNull(assertNotNull(WeaponDetailApi.parseWeaponWikitext("警探", unrelated)).extraction)
    }

    @Test
    fun readsPublishedDataForAllThirtyWeaponPagesAndFourRenderedPreviews() = runBlocking {
        val path = System.getenv("WIKI_WEAPON_MODES_AUDIT_DIR")
        assumeTrue("Set WIKI_WEAPON_MODES_AUDIT_DIR to the December 6 afternoon capture", !path.isNullOrBlank())
        val directory = File(checkNotNull(path))
        val revisionNames = SharedJson.parseToJsonElement(directory.resolve("revisions.json").readText())
            .jsonObject.getValue("query").jsonObject.getValue("pages").jsonArray
            .flatMap { page ->
                val row = page.jsonObject
                val title = row.getValue("title").jsonPrimitive.content
                row.getValue("revisions").jsonArray.map {
                    it.jsonObject.getValue("revid").jsonPrimitive.content.toInt() to title
                }
            }.toMap()
        for (revision in 122104..122133) {
            val name = revisionNames.getValue(revision)
            val source = directory.resolve("$revision.wiki").readText()
            val parameters = source.lineSequence().dropWhile { it.trim() != "{{弦溯战线武器" }.drop(1)
                .takeWhile { it.trim() != "}}" }.map(String::trim).filter { it.startsWith('|') }
                .associate { it.substringAfter('|').substringBefore('=') to it.substringAfter('=') }
            val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext(name, source), name)
            val extraction = assertNotNull(detail.extraction, name)
            assertEquals(12, extraction.attributes.size, name)
            assertEquals(parameters.getValue("槽位"), extraction.attachmentSlotCount, name)
            assertEquals(listOf(1, 2, 3, 4, 8, 5), extraction.grades.map { it.code }, name)
            for (grade in extraction.grades) {
                val label = "$name ${grade.name}"
                assertEquals(parameters.getValue("伤害${grade.name}"), grade.damage, label)
                assertEquals(parameters["价值${grade.name}"], grade.referencePrice, label)
                assertEquals(parameters.getValue("售价${grade.name}"), grade.systemPrice, label)
            }
            assertTrue(extraction.attachments.any { it.name == "枪械增幅器" }, name)
            assertNotNull(extraction.previewUrl, name)
        }
        for (label in listOf("primary", "fushan", "secondary", "bee")) {
            val payload = directory.resolve("$label.json").readText()
            val article = SharedJson.parseToJsonElement(payload).jsonObject.getValue("parse").jsonObject
            val name = article.getValue("title").jsonPrimitive.content
            val store = ArticlePublicationFixture(payload)
            val detail = assertNotNull(WeaponDetailApi.readDetailArticle(name, forceRefresh = true, load = store.load)).value.detail
            val preview = URI(assertNotNull(detail.extraction?.previewUrl, name))
            assertEquals("/klbq/$name", preview.path)
            assertEquals("武器改造预览", preview.fragment)
        }
    }
}
