package com.nekolaska.calabiyau.feature.character.detail

import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail
import data.SharedJson
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Live-audit: runs the full character parser against real action=parse
 * captures (wikitext + rendered HTML). The September captures live under build/char-audit/;
 * the December regression uses WIKI_DEC02_AUDIT_DIR.
 *
 * Capture: api.php?action=parse&page=<名>&prop=wikitext|text (2026-09-23).
 */
class CharacterDetailLiveAuditTest {

    private fun audit(name: String, block: (CharacterDetail) -> Unit) {
        val path = Paths.get("build/char-audit", "$name.json")
        assumeTrue("Missing local character capture for $name", Files.isRegularFile(path))
        val article = SharedJson.parseToJsonElement(
            Files.readString(path, Charsets.UTF_8).removePrefix("\uFEFF")
        ).jsonObject["parse"]!!.jsonObject
        val wikitext = article.getValue("wikitext").jsonPrimitive.content
        val html = article.getValue("text").jsonPrimitive.content
        val detail = CharacterDetailApi.parseCharacterWikitext(name, wikitext, html)
        assertNotNull(detail, "$name: parseCharacterWikitext returned null")
        block(detail)
    }

    @Test
    fun auditSuperstringMichelle() = audit("米雪儿·李") { d ->
        assertEquals("米雪儿·李", d.name)
        assertEquals("欧泊", d.faction)
        assertTrue(d.role in setOf("决斗", "守护", "支援", "突击", "先锋", "控场"), "role=${d.role}")
        assertTrue(d.summary.isNotBlank(), "summary blank")
        assertTrue(d.quote.isNotBlank(), "quote blank")
        assertTrue(d.weaponName.isNotBlank(), "weaponName blank")
        assertTrue(d.cnVoiceActor.isNotBlank(), "cn voice actor blank: '${d.cnVoiceActor}'")
        assertEquals(4, d.skills.size, "skills=${d.skills.map { it.slot to it.name }}")
        d.skills.forEach { assertTrue(it.description.isNotBlank(), "skill ${it.slot} desc blank") }
        // 技能名应来自渲染页（如 喵喵卫士），而非 Q/P/X/E 占位
        assertTrue(d.skills.none { it.name in setOf("技能1", "技能2", "技能3", "技能4") },
            "skill names still placeholders: ${d.skills.map { it.name }}")
        // 数值组：喵喵卫士应有 模式/冷却时间 等数值组
        assertTrue(d.skills.any { it.valueGroups.isNotEmpty() },
            "no value groups parsed: ${d.skills.map { it.slot to it.valueGroups.size }}")
        assertTrue(d.augmentationModes.isNotEmpty(), "augmentation modes empty")
        // 线上确认：显式双模式（爆破/极限推进）+ 页面声明"完全一致"克隆出的弦区争夺模式
        assertEquals(
            listOf("爆破模式", "极限推进模式", "弦区争夺模式"),
            d.augmentationModes.map { it.mode },
            "modes=${d.augmentationModes.map { it.mode }}"
        )
        d.augmentationModes.forEach { mode ->
            assertTrue(mode.entries.isNotEmpty(), "mode ${mode.mode} has no entries")
        }
        assertTrue(d.stories.isNotEmpty(), "stories empty")
        // 线上确认：1 个角色故事 + 3 个相关剧情条目
        assertEquals(
            listOf("米雪儿·李：《超级玩家》", "玩玩闹闹沐春大聚餐", "同沐春风共此时", "甜梦游乐园"),
            d.stories.map { it.title },
            "stories=${d.stories.map { it.title }}"
        )
        assertTrue(d.subPages.isNotEmpty(), "subPages empty")
    }

    @Test
    fun auditSuperstringXilai() = audit("汐") { d ->
        assertEquals("乌尔比诺", d.faction)
        assertTrue(d.role in setOf("决斗", "守护", "支援", "突击", "先锋", "控场"), "role=${d.role}")
        assertEquals(4, d.skills.size, "skills=${d.skills.map { it.slot to it.name }}")
        assertTrue(d.skills.any { it.valueGroups.isNotEmpty() },
            "no value groups: ${d.skills.map { it.slot to it.valueGroups.size }}")
        // 线上确认：显式双模式 + 弦区争夺模式（完全一致克隆）
        assertEquals(
            listOf("爆破模式", "极限推进模式", "弦区争夺模式"),
            d.augmentationModes.map { it.mode },
            "modes=${d.augmentationModes.map { it.mode }}"
        )
        d.augmentationModes.forEach { mode ->
            assertTrue(mode.entries.isNotEmpty(), "mode ${mode.mode} has no entries")
        }
        assertTrue(d.stories.isNotEmpty(), "stories empty")
    }

    @Test
    fun auditCrystalLilith() = audit("莉莉丝") { d ->
        assertEquals("晶源体", d.faction)
        assertEquals("晶源体", d.role)
        assertEquals(2, d.skills.size, "skills=${d.skills.map { it.slot to it.name }}")
        assertEquals(setOf("Q", "X"), d.skills.map { it.slot }.toSet())
        d.skills.forEach { assertTrue(it.description.isNotBlank(), "crystal skill ${it.slot} desc blank") }
        // 晶源体声优：中文/日文拆分
        assertTrue(d.cnVoiceActor.isNotBlank() || d.jpVoiceActor.isNotBlank(),
            "voice actors blank: cn='${d.cnVoiceActor}' jp='${d.jpVoiceActor}'")
    }

    @Test
    fun decemberTrendWidgetLeavesTheDetailAndHistoryIntact() {
        val path = System.getenv("WIKI_DEC02_AUDIT_DIR")
        assumeTrue("Set WIKI_DEC02_AUDIT_DIR to the December 2 captures", !path.isNullOrBlank())
        val directory = File(checkNotNull(path))
        val article = SharedJson.parseToJsonElement(directory.resolve("hero-trend-article.json").readText()).jsonObject
            .getValue("parse").jsonObject
        val revisions = SharedJson.parseToJsonElement(directory.resolve("revision-texts.json").readText()).jsonObject
        val name = article.getValue("title").jsonPrimitive.content
        val html = article.getValue("text").jsonPrimitive.content
        val before = revisions.getValue("117785").jsonPrimitive.content
        val after = article.getValue("wikitext").jsonPrimitive.content
        val trendStart = html.lastIndexOf("<h2>", html.indexOf("id=\"角色平衡数据变化趋势\""))
        val historyStart = html.lastIndexOf("<h2>", html.indexOf("id=\"更新改动历史\""))
        assertTrue(trendStart in 0 until historyStart)
        assertTrue("{{#widget:HeroBalanceTrend|hero={{PAGENAME}}}}" in after)
        val htmlWithoutWidget = html.removeRange(trendStart, historyStart)

        val detail = assertNotNull(CharacterDetailApi.parseCharacterWikitext(name, after, html))
        assertTrue(detail.isSuperstring)
        assertEquals(4, detail.skills.size)
        assertTrue(detail.stories.isNotEmpty())
        assertEquals(CharacterDetailApi.parseCharacterWikitext(name, before, htmlWithoutWidget), detail)

        val history = detail.updateHistory
        assertEquals("2026年9月15日赛季更新", history.first().date)
        assertTrue("主动技能冷却时间由45秒调整为30秒。" in history.first().changes)
    }
}
