package com.nekolaska.calabiyau.feature.wiki.story

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.wiki.history.api.GameHistoryApi
import com.nekolaska.calabiyau.feature.wiki.story.api.StoryApi
import com.nekolaska.calabiyau.feature.wiki.story.model.StoryEntry
import com.nekolaska.calabiyau.feature.wiki.story.model.StorySection
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class StoryIndexTest {
    @Test
    fun bothIndexesKeepLegacyHtmlWhenNewPageIsWrongOrHasOnlyAnAlert() = runBlocking {
        val html = """<div class="mw-parser-output"><div class="wiki-jump-btn"><a href="/klbq/一">一</a></div></div>"""
        val alert = """<div class="mw-parser-output"><div class="alert">维护中</div></div>"""
        for ((api, page, key) in listOf(Triple(StoryApi, "剧情故事", "story_page"), Triple(GameHistoryApi, "游戏历史", "game_history"))) {
            val good = articlePayload(page, null, html)
            val fixture = ArticlePublicationFixture(good).also { it.disk = good }
            suspend fun read(cacheOnly: Boolean) = api.read(forceRefresh = !cacheOnly, cacheOnly = cacheOnly) { request, validate ->
                assertEquals(OfflineCache.Type.GAME_HISTORY, request.type)
                assertEquals(key, request.key)
                assertEquals("text", request.prop)
                fixture.load(request, validate)
            }

            val cached = assertIs<ApiResult.Success<List<StorySection>>>(read(true))
            assertEquals(0, fixture.requests)
            assertTrue(cached.isOffline)
            assertEquals(123L, cached.cacheAgeMs)
            assertEquals("一", cached.value.single().entries.single().title)
            for (bad in listOf(articlePayload("错页", null, html), articlePayload(page, null, alert))) {
                fixture.response = bad
                assertEquals(cached.copy(fallbackKind = ErrorKind.PARSE), read(false))
                assertEquals(good, fixture.disk)
            }
            fixture.disk = null
            assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(read(false)).kind)
            fixture.response = null
            assertEquals(ErrorKind.NETWORK, assertIs<ApiResult.Error>(read(false)).kind)
        }
    }

    @Test
    fun historyKeepsLinksAndRowsDistinctAcrossRepeatedHeadings() {
        val link = StoryEntry("说明", "intro")
        val file = StoryEntry("封面", "file", imageFileName = "file.png")
        val images = (1..3).map { StoryEntry("章节", "url$it", imageUrl = "image$it") }
        val section = StorySection("同名", entries = listOf(link, file) + images)
        val groups = storyIndexGroups(listOf(section, section), history = true, articleFromCache = true)
        assertEquals(listOf(images.take(2), images.drop(2), listOf(link, file)), groups.first().rows)
        val keys = groups.flatMap { group -> group.rows.map(group::rowKey) }
        assertEquals(6, keys.toSet().size)

        val online = storyIndexGroups(listOf(section), history = true, articleFromCache = false).single()
        assertEquals(listOf(file, images.first()), online.rows.first())
        assertEquals(listOf(link), online.rows.last())
        val story = storyIndexGroups(listOf(section), history = false, articleFromCache = false).single()
        assertEquals(section.entries, story.rows.flatten())
    }
}
