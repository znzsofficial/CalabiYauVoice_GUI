package com.nekolaska.calabiyau.feature.wiki.game.parser

import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.wiki.game.api.GameModeApi
import com.nekolaska.calabiyau.feature.wiki.game.model.GameModeDetail
import com.nekolaska.calabiyau.feature.wiki.game.model.ModeEntry
import com.nekolaska.calabiyau.feature.wiki.game.source.GameModeRemoteSource
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrdinaryModePublicationTest {
    @Test fun nowikiPreservesVisibleCommandsAndDoesNotStartOrEndSections() {
        val mode = ModeEntry("一般爆破", "战斗模式/一般爆破")
        val source = """
            <nowiki />
            输入<NoWiki>/ready</NoWiki>开始。
            <nowiki>
            == 获胜条件 ==
            这是示例标题。
            </nowiki>
            == 模式设定 ==
            * 用<nowiki>/ready</nowiki>准备，按{{按键|B}}换武器。
            * 示例：<nowiki>{{按键|F}} [[文件:例子.png]]</nowiki>
            <nowiki>
            == 其他章节 ==
            </nowiki>
            * 此行仍属于模式设定。
            == 获胜条件 ==
            * 获得 5 分。
        """.trimIndent()
        val detail = assertNotNull(GameModeParsers.validatedOrdinaryMode(mode, source, emptyList()))
        assertEquals("输入/ready开始。", detail.summary)
        assertEquals("• 获得 5 分。", detail.winCondition)
        assertTrue(detail.settings.startsWith("• 用/ready准备，按B换武器。"))
        assertTrue("{{按键|F}} [[文件:例子.png]]" in detail.settings)
        assertTrue(detail.settings.endsWith("• 此行仍属于模式设定。"))
    }

    @Test fun nowikiLinksAndTemplatesDoNotJoinRealModeMapDeclarations() {
        val source = """
            <nowiki>{{Navbox|group1=[[战斗模式/一般爆破]]|list1=[[假地图]]}}</nowiki>
            {{Navbox
            |group1=[[战斗模式/一般爆破]]
            |list1=<nowiki>[[假地图]]</nowiki> [[4<nowiki/>04基地]] [[404基地]]
            }}
        """.trimIndent()
        assertEquals(mapOf("一般爆破" to listOf("404基地")), GameModeParsers.parseModeMapMapping(source))
    }

    @Test fun mappingPublishesWithAbsentModesButRejectsDuplicateDeclarations() = runBlocking {
        val goodSource = "{{Navbox|group1=[[战斗模式/一般爆破]]|list1=[[404基地]]|group2=[[战斗模式/个人乱斗]]}}"
        fun payload(source: String) = articlePayload("模板:卡拉彼丘", source, null)
        val good = payload(goodSource)
        val fixture = ArticlePublicationFixture(good)
        suspend fun read() = GameModeRemoteSource.readModeMapMapping(forceRefresh = true, cacheOnly = false, load = fixture.load)

        val fresh = assertNotNull(read())
        val expected = mapOf("一般爆破" to listOf("404基地"))
        assertEquals(expected, fresh.value)
        assertEquals(emptySet(), ModeMapMappingParser.parse(goodSource).duplicateModes)

        val duplicates = listOf(
            "{{Navbox|group1=[[战斗模式/个人乱斗]]|list1=[[88区]]|group2=[[战斗模式/个人乱斗]]|list2=[[莱特园区]]}}",
            "{{Navbox|group1=[[战斗模式/个人乱斗]]|list1=[[88区]]|list1=[[莱特园区]]}}",
            "{{Navbox|group1=[[战斗模式/个人乱斗]]|group1=无|list1=[[88区]]}}",
            "{{Navbox|group1=[[战斗模式/个人乱斗]]|list1=[[88区]]|group2=[[战斗模式/个人乱斗]]|list2=[[88区]]}}"
        )
        for (duplicate in duplicates) {
            val source = "$goodSource\n$duplicate"
            assertEquals(setOf("个人乱斗"), ModeMapMappingParser.parse(source).duplicateModes)
            fixture.response = payload(source)
            val fallback = assertNotNull(read())
            assertTrue(fallback.isFromCache)
            assertEquals(123L, fallback.ageMs)
            assertEquals(expected, fallback.value)
            assertEquals(good, fixture.disk)
        }
        fixture.disk = null
        assertFailsWith<UnusableWikiHtml> { read() }
        assertNull(fixture.disk)
    }

    @Test fun mappingFallbackKeepsItsAgeAndDoesNotMakeAnEmptyArticleValid() = runBlocking {
        val mode = ModeEntry("一般爆破", "战斗模式/一般爆破")
        val goodArticle = articlePayload(mode.pageName, "模式介绍\n==模式设定==\n* 按{{ 按键 |B}}换武器", null)
        val goodMapping = articlePayload("模板:卡拉彼丘", "{{Navbox|group1=[[战斗模式/一般爆破|爆破]]|list1=[[404基地|别名=基地]]}}", null)
        val articles = ArticlePublicationFixture(goodArticle)
        val maps = ArticlePublicationFixture(goodMapping)
        suspend fun read() = GameModeApi.fetchFromSource(forceRefresh = true, focusedMode = mode) { request, valid ->
            assertEquals("wikitext", request.prop)
            if (request.page == mode.pageName) articles.load(request, valid) else maps.load(request, valid)
        }

        val fresh = assertIs<ApiResult.Success<List<GameModeDetail>>>(read())
        assertEquals("• 按B换武器", fresh.value.single().settings)
        maps.response = articlePayload("模板:卡拉彼丘", "<!-- $goodMapping -->", null)
        val fallback = assertIs<ApiResult.Success<List<GameModeDetail>>>(read())
        assertTrue(fallback.isOffline)
        assertEquals(123L, fallback.cacheAgeMs)
        assertEquals(listOf("404基地"), fallback.value.single().maps)
        assertEquals(goodMapping, maps.disk)

        articles.response = articlePayload(mode.pageName, "<!-- 未发布的介绍 -->{{面包屑|战斗模式}}\n==模式设定==\n* 模式地图：", null)
        assertEquals(fresh.value, assertIs<ApiResult.Success<List<GameModeDetail>>>(read()).value)
        assertEquals(goodArticle, articles.disk)
        articles.disk = null
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(read()).kind)
        assertNull(articles.disk)

        maps.disk = null
        articles.response = goodArticle
        assertTrue(assertIs<ApiResult.Success<List<GameModeDetail>>>(read()).value.single().maps.isEmpty())
    }
}
