package com.nekolaska.calabiyau.core.wiki

import com.nekolaska.calabiyau.core.cache.OfflineCache
import java.net.SocketTimeoutException
import data.WikiMetadataCooldown
import data.ErrorKind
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

    @Test fun transportFailuresPreserveValidDiskOrReachTheCallerWithTheirType() = runBlocking {
        val saved = OfflineCache.CacheResult("complete", true, 321L)
        suspend fun lookup(failure: Exception, disk: OfflineCache.CacheResult?) =
            WikiParseSource.fetchArticlePayload(page, { raw, _ -> raw == "complete" }, true, false,
                network = { throw failure }, read = { disk }, publish = { error("Unexpected write") })

        assertEquals(saved.copy(fallbackKind = ErrorKind.TIMEOUT), lookup(SocketTimeoutException(), saved))
        assertEquals(saved.copy(fallbackKind = ErrorKind.CDN_BLOCKED), lookup(WikiMetadataCooldown(12), saved))
        assertFailsWith<SocketTimeoutException> { lookup(SocketTimeoutException(), saved.copy(payload = "partial")) }
        assertEquals(12L, assertFailsWith<WikiMetadataCooldown> { lookup(WikiMetadataCooldown(12), null) }.retryAfterSeconds)
    }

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

    @Test fun rawHtmlChecksBodyAndIdentityOnEveryReadIncludingLegacyDisk() = runBlocking {
        val good = articlePayload(page, null, "<p>完整</p>")
        val titleless = """{"parse":{"text":{"*":"<p>完整</p>"}}}"""
        val fixture = ArticlePublicationFixture(good)
        suspend fun read(only: Boolean, legacy: Set<String?> = emptySet()) = WikiParseSource.readHtml(
            request.copy(cacheOnly = only, legacyDiskTitles = legacy), fixture.load
        ) { it == "<p>完整</p>" }
        assertEquals("<p>完整</p>", read(false)?.html)
        for (bad in listOf(titleless, articlePayload(page, null, "<p>占位</p>"), articlePayload("错页", null, "<p>完整</p>"))) {
            fixture.response = bad
            val fallback = assertNotNull(read(false, setOf(null)))
            assertEquals(ErrorKind.PARSE, fallback.fallbackKind)
            assertEquals(123L, fallback.ageMs)
            assertEquals(good, fixture.disk)
            fixture.disk = bad
            assertFailsWith<UnusableWikiHtml> { read(true) }
            fixture.disk = good
        }
        fixture.disk = titleless
        assertTrue(assertNotNull(read(true, setOf(null))).isFromCache)
        assertEquals(4, fixture.requests)
    }

    @Test fun defaultStillRequiresBothViewsFromNetworkButAllowsLegacyDisk() = runBlocking {
        val old = articlePayload(page, null, "<p>旧目录</p>")
        val fixture = ArticlePublicationFixture(old).also { it.disk = old }
        val result = WikiParseSource.readArticle(request.copy(prop = "wikitext|text"), fixture.load) { _, html -> html }
        assertTrue(assertNotNull(result).isFromCache)
    }
}
