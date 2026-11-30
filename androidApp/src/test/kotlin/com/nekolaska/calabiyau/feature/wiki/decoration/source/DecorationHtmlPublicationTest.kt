package com.nekolaska.calabiyau.feature.wiki.decoration.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.articlePayload
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jsoup.Jsoup

class DecorationHtmlPublicationTest {
    private val page = "勋章移动端"

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/fixtures/decoration/$name.html")).readText(Charsets.UTF_8)

    @Test fun anIncompleteOrWrongArticleCannotReplaceGoodDisk() = runBlocking {
        val complete = fixture("modern-contract")
        val partial = Jsoup.parse(complete).apply {
            selectFirst(".gallerygrid-item")!!.select(".roomgrid__image-bg").remove()
        }.outerHtml()
        val good = articlePayload(page, null, complete)
        val store = ArticlePublicationFixture(good)
        suspend fun read() = PlayerDecorationRemoteSource.readHtmlCatalog(page, forceRefresh = true, cacheOnly = false) { request, validate ->
            assertEquals(page, request.page)
            assertEquals(OfflineCache.Type.DECORATIONS, request.type)
            assertEquals("decoration_$page", request.key)
            assertEquals("text", request.prop)
            store.load(request, validate)
        }

        val fresh = assertNotNull(read())
        assertFalse(fresh.isFromCache)
        assertEquals(good, store.disk)
        for (bad in listOf(articlePayload(page, null, ""), articlePayload(page, null, partial), articlePayload("勋章", null, complete))) {
            store.response = bad
            val fallback = assertNotNull(read())
            assertEquals(fresh.value, fallback.value)
            assertTrue(fallback.isFromCache)
            assertEquals(123L, fallback.ageMs)
            assertEquals(good, store.disk)
        }
        store.disk = null
        assertFailsWith<UnusableWikiHtml> { read() }
        assertNull(store.disk)
    }

    @Test fun oldCompleteAndMissingArtworkDirectoriesRemainPublishable() = runBlocking {
        for (name in listOf("legacy-gallery-room", "namecards", "missing-main-artwork")) {
            val good = articlePayload(page, null, fixture(name))
            val store = ArticlePublicationFixture(good)
            val fresh = assertNotNull(PlayerDecorationRemoteSource.readHtmlCatalog(page, false, false, store.load))
            assertFalse(fresh.isFromCache)
            assertEquals(good, store.disk)
            val cached = assertNotNull(PlayerDecorationRemoteSource.readHtmlCatalog(page, true, true, store.load))
            assertEquals(fresh.value, cached.value)
            assertTrue(cached.isFromCache)
            assertEquals(123L, cached.ageMs)
            assertEquals(1, store.requests)
        }
    }

    @Test fun cacheOnlyDistinguishesRefusedDiskFromMissingDiskAndMakesNoRequest() = runBlocking {
        val store = ArticlePublicationFixture(articlePayload(page, null, fixture("namecards")))
        suspend fun read() = PlayerDecorationRemoteSource.readHtmlCatalog(page, true, true, store.load)
        for (bad in listOf("{}", "<html>edge error</html>", """{"error":{},"parse":{}}""",
            """{"parse":{"title":123,"text":{"*":""}}}""",
            """{"parse":{"title":"$page","text":{"*":123}}}""",
            """{"parse":{"text":{"*":""}}}""", articlePayload(page, null, "<div class='mw-parser-output'></div>"))) {
            store.disk = bad
            assertFailsWith<UnusableWikiHtml> { read() }
        }
        store.disk = null
        assertNull(read())
        assertEquals(0, store.requests)
    }
}
