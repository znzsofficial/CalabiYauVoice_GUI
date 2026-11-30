package com.nekolaska.calabiyau.feature.wiki.gallery.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.articlePayload
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GalleryRemoteSourceTest {
    @Test
    fun rejectedHtmlOrWrongTitleFallsBackToEstablishedFragmentCache() = runBlocking {
        val page = "官方四格漫画"
        val html = """<div class="mw-parser-output"><p><a class="image" href="/klbq/文件:漫画.png">
            <img src="https://example.com/comic.png"></a></p></div>"""
        val good = articlePayload(page, null, html)
        val store = ArticlePublicationFixture(null).apply { disk = good }
        suspend fun read(cacheOnly: Boolean) = GalleryRemoteSource.readGallery(page, !cacheOnly, cacheOnly) { request, valid ->
            assertEquals("text", request.prop)
            assertEquals("gallery_$page", request.key)
            assertEquals(OfflineCache.Type.GALLERY, request.type)
            store.load(request, valid)
        }

        val cached = assertNotNull(read(cacheOnly = true))
        assertEquals(page, cached.value.single().first)
        assertEquals("漫画.png", cached.value.single().second.single().fileName)
        assertEquals(0, store.requests)

        for (bad in listOf(articlePayload(page, null, "<div class='mw-parser-output'><p>没有图片</p></div>"),
            articlePayload("壁纸", null, html))) {
            store.response = bad
            val fallback = assertNotNull(read(cacheOnly = false))
            assertEquals(cached.value, fallback.value)
            assertTrue(fallback.isFromCache)
            assertEquals(123L, fallback.ageMs)
            assertEquals(good, store.disk)
        }

        store.disk = null
        assertFailsWith<UnusableWikiHtml> { read(cacheOnly = false) }
        assertNull(store.disk)
    }
}
