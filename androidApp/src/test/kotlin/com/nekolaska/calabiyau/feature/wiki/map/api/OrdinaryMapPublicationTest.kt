package com.nekolaska.calabiyau.feature.wiki.map.api

import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.wiki.map.model.MapDetail
import com.nekolaska.calabiyau.feature.wiki.map.model.UpdateEntry
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrdinaryMapPublicationTest {
    @Test fun acceptsEachRenderedMapSectionWithoutDemographics() = runBlocking {
        val name = "404基地"
        val source = "{{地图}}{{背景|地图-404基地.png}}"
        val image = "https://patchwiki.biligame.com/images/klbq/a/ab/map.png"
        val thumbnail = "//patchwiki.biligame.com/images/klbq/thumb/a/ab/map.png/100px-map.png"
        val empty = MapDetail(name, "", "", "", null, emptyList(), emptyList())
        val cases = listOf(
            "<style>body { background-image: url('$image'); }</style>" to
                empty.copy(overviewImageUrl = image),
            "<h2><span class='mw-headline'>地形图</span></h2><div><img src='broken.png'><img src='$thumbnail'></div>" to
                empty.copy(terrainMapUrl = image),
            "<h2><span class='mw-headline'>地图概览</span></h2><div><img src='$thumbnail'></div>" to
                empty.copy(galleryUrls = listOf(image)),
            "<h2><span class='mw-headline'>更新改动历史</span></h2><p>调整地图掩体。</p>" to
                empty.copy(updateHistory = listOf(UpdateEntry("历史记录", listOf("调整地图掩体。"))))
        )
        val store = ArticlePublicationFixture(null)
        suspend fun read() = MapDetailApi.read(name, forceRefresh = true, cacheOnly = false, load = store.load)
        for ((html, expected) in cases) {
            val payload = articlePayload(name, source, html)
            store.response = payload
            val fresh = assertIs<ApiResult.Success<MapDetail>>(read())
            assertEquals(expected, fresh.value)
            assertFalse(fresh.isOffline)
            assertEquals(payload, store.disk)
        }

        store.disk = null
        store.response = articlePayload(name, source, "<h2><span class='mw-headline'>地形图</span></h2><p><img src='broken.png'></p>")
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(read()).kind)
        assertNull(store.disk)
    }

    @Test fun nonMapAndEmptyMapTemplatesCannotReplaceGoodDisk() = runBlocking {
        val name = "404基地"
        val html = "<div class='mw-parser-output'>地图内容</div>"
        val good = articlePayload(name, """
            <!-- {{地图|简介=旧介绍}} -->
            {{地图 说明|简介=错误}}
            {{ 地图 |简介=[[基地|公开=简介]]|支持模式={{{模式|一般爆破}}}}}
        """.trimIndent(), html)
        val store = ArticlePublicationFixture(good)
        suspend fun read() = MapDetailApi.read(name, forceRefresh = true, cacheOnly = false, load = store.load)

        val detail = assertIs<ApiResult.Success<MapDetail>>(read()).value
        assertEquals("[[基地|公开=简介]]", detail.description)
        assertEquals("{{{模式|一般爆破}}}", detail.supportedModes)
        val invalidResponses = listOf(
            articlePayload(name, "{{地图 说明|简介=误判}}", html),
            articlePayload(name, "{{地图|简介=<!-- 隐藏 -->|不相关=内容}}", html),
            articlePayload(name, "{{地图|简介=基地}}", "<div class='mw-parser-output'><strong class='scribunto-error'>模板错误</strong></div>")
        )
        for (invalid in invalidResponses) {
            store.response = invalid
            val fallback = assertIs<ApiResult.Success<MapDetail>>(read())
            assertTrue(fallback.isOffline)
            assertEquals(123L, fallback.cacheAgeMs)
            assertEquals(detail, fallback.value)
            assertEquals(good, store.disk)
        }

        store.disk = null
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(read()).kind)
        assertNull(store.disk)
    }
}
