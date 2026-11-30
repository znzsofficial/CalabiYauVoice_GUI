package com.nekolaska.calabiyau.core.wiki

import com.nekolaska.calabiyau.core.cache.OfflineCache
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikiArticleRequestTest {
    private val page = "功能道具图鉴PC端"
    private val request = WikiArticleRequest(page, OfflineCache.Type.ITEMS, "test", true, false, prop = "text")

    @Test fun htmlOnlyResponseUsesTheValidatedValueAndRejectsUnusableUpdates() = runBlocking {
        val good = articlePayload(page, null, "<p>完整目录</p>")
        val fixture = ArticlePublicationFixture(good)
        var parses = 0
        suspend fun read() = WikiParseSource.readArticle(request, fixture.load) { wikitext, html ->
            assertNull(wikitext)
            parses++
            html
        }

        assertEquals("<p>完整目录</p>", assertNotNull(read()).value)
        assertEquals(1, parses)
        for (bad in listOf(articlePayload("功能道具图鉴移动端", null, "<p>错页</p>"),
            articlePayload(page, "仅有源码", null), articlePayload(page, null, " "))) {
            fixture.response = bad
            val fallback = assertNotNull(read())
            assertTrue(fallback.isFromCache)
            assertEquals(123L, fallback.ageMs)
            assertEquals(good, fixture.disk)
        }
        assertEquals(4, parses)
        fixture.disk = null
        assertFailsWith<UnusableWikiHtml> { read() }
        fixture.response = null
        assertNull(read())
    }

    @Test fun defaultStillRequiresBothViewsFromNetworkButAllowsLegacyDisk() = runBlocking {
        val old = articlePayload(page, null, "<p>旧目录</p>")
        val fixture = ArticlePublicationFixture(old).also { it.disk = old }
        val result = WikiParseSource.readArticle(request.copy(prop = "wikitext|text"), fixture.load) { _, html -> html }
        assertTrue(assertNotNull(result).isFromCache)
    }
}
