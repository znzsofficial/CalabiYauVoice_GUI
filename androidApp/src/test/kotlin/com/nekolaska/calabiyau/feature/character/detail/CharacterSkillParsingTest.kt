package com.nekolaska.calabiyau.feature.character.detail

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.articlePayload
import data.SharedJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CharacterSkillParsingTest {
    @Test fun renderedSkillIconUsesLiteralCharacterNameAndStopsAtTheNextHeading() {
        val name = "A[1]+"
        val html = """
            <h2><span id="角色技能">角色技能</span></h2>
            <div><img alt="A11技能1.png"><b>干扰项</b><p>不应识别</p></div>
            <section><div><img alt="a[1]+技能1.WEBP"><b>技能名称</b><p>第一行</p><p>第二行</p></div></section>
            <h3>更新记录</h3><div><img alt="A[1]+技能2.png"><b>其它标题</b><p>其它段落</p></div>
        """.trimIndent()
        val detail = assertNotNull(CharacterDetailApi.parseCharacterWikitext(name, "{{超弦体}}{{角色技能}}", html))
        val skill = detail.skills.single()
        assertEquals("Q", skill.slot)
        assertEquals("技能名称", skill.name)
        assertEquals("第一行\n第二行", skill.description)
    }

    @Test fun characterAndSkillTemplateNamesAreExact() {
        val detail = assertNotNull(CharacterDetailApi.parseCharacterWikitext("角色", """
            <!-- {{超弦体|定位=旧定位}} -->
            {{超弦体 说明|定位=错误}}
            {{ 超弦体 |定位=[[支援|辅助]]|角色简介=[[角色|显示=名称]]}}
            {{页顶导航|角色/设定=[[角色|设定]]}}
            {{角色技能|技能1解析=说明|技能1数值=
              {{角色技能/数值/说明|冷却=错误}}
              {{角色技能/数值|模式=[[一般爆破|爆破]]|冷却={{Color|red|3 秒}}}}
            }}
        """.trimIndent()))
        assertTrue(detail.isSuperstring)
        assertEquals("辅助", detail.role)
        assertEquals("显示=名称", detail.summary)
        assertEquals("设定", detail.subPages.single().displayName)
        val group = detail.skills.single().valueGroups.single()
        assertEquals("爆破", group.mode)
        assertEquals("3 秒", group.values.single().value)
    }

    @Test fun explicitCrystalTemplateSuppliesPositionWhenSuperstringPositionIsBlank() {
        val source = "{{超弦体|定位=}}{{晶源体|简介=说明}}"
        assertEquals("晶源体", CharacterDetailApi.parseCharacterPositionFromWikitext(source))
        val detail = assertNotNull(CharacterDetailApi.parseCharacterWikitext("角色", source))
        assertEquals("晶源体", detail.role)
        assertFalse(detail.isSuperstring)
    }

    @Test fun trendEligibilityDoesNotDependOnTheWidget() {
        val oldSource = "{{超弦体|简介=说明}}"
        assertTrue(assertNotNull(CharacterDetailApi.parseCharacterWikitext("米雪儿·李", oldSource)).isSuperstring)

        val crystalWithWidget = "{{晶源体|简介=说明}}\n{{#widget:HeroBalanceTrend|hero={{PAGENAME}}}}"
        assertFalse(assertNotNull(CharacterDetailApi.parseCharacterWikitext("莉莉丝", crystalWithWidget)).isSuperstring)
    }

    @Test fun detailAcceptsLingFromLegacyDiskAndRejectsIncompleteOrWrongNewPages() = runBlocking {
        val name = "令"
        val legacy = checkNotNull(javaClass.getResource("/fixtures/weapon_ling_parse.json"))
            .readText(Charsets.UTF_8).removePrefix("\uFEFF")
        val oldPage = SharedJson.parseToJsonElement(legacy).jsonObject.getValue("parse").jsonObject
        assertEquals(name, oldPage.getValue("title").jsonPrimitive.content)
        assertFalse("text" in oldPage)
        val wikitext = oldPage.getValue("wikitext").jsonObject.getValue("*").jsonPrimitive.content
        val html = "<div class='mw-parser-output'><p>角色介绍</p></div>"
        val store = ArticlePublicationFixture(legacy)

        suspend fun read() = CharacterDetailApi.readDetailArticle(name, forceRefresh = true) { request, valid ->
            assertEquals(name, request.page)
            assertEquals(name, request.key)
            assertEquals(OfflineCache.Type.CHARACTER_DETAIL, request.type)
            assertEquals("wikitext|text", request.prop)
            assertTrue(request.force)
            store.load(request, valid)
        }

        assertFailsWith<UnusableWikiHtml> { read() }
        assertNull(store.disk)
        store.disk = legacy
        val cached = assertNotNull(read())
        assertTrue(cached.isFromCache)
        assertEquals(123L, cached.ageMs)
        assertEquals("控场", cached.value.role)
        assertTrue(cached.value.isSuperstring)
        assertTrue(cached.value.augmentationModes.any { it.mode == "弦区争夺模式" })
        assertEquals(legacy, store.disk)

        val emptyHtml = articlePayload(name, wikitext, html = "")
        store.disk = emptyHtml
        val rejected = listOf(
            emptyHtml,
            articlePayload("另一角色", wikitext, html),
            articlePayload(name, "建设中", html)
        )
        for (bad in rejected) {
            store.response = bad
            assertEquals(cached, read())
            assertEquals(emptyHtml, store.disk)
        }
        store.disk = null
        assertFailsWith<UnusableWikiHtml> { read() }
        assertNull(store.disk)

        val full = articlePayload(name, wikitext, html)
        store.response = full
        assertFalse(assertNotNull(read()).isFromCache)
        assertEquals(full, store.disk)
        assertFailsWith<CancellationException> {
            CharacterDetailApi.readDetailArticle(name, forceRefresh = true) { _, _ -> throw CancellationException() }
        }
        Unit
    }

    @Test fun missingPositionCannotReplaceGoodDisk() = runBlocking {
        val name = "角色"
        val good = articlePayload(name, "{{超弦体|定位=支援}}", null)
        val store = ArticlePublicationFixture(good)
        suspend fun read() = CharacterDetailApi.readCharacterPosition(name, forceRefresh = true, load = store.load)

        assertEquals("支援", read())
        store.response = articlePayload(name, "{{超弦体|定位=<!-- 支援 -->}} {{超弦体/说明|定位=决斗}}", null)
        assertEquals("支援", read())
        assertEquals(good, store.disk)

        store.disk = null
        assertFailsWith<UnusableWikiHtml> { read() }
        assertNull(store.disk)
    }
}
