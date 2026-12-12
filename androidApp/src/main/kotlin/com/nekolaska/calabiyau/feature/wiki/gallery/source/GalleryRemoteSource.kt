package com.nekolaska.calabiyau.feature.wiki.gallery.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.core.wiki.fetchBatchImageUrls
import com.nekolaska.calabiyau.feature.wiki.gallery.parser.GalleryParsers

object GalleryRemoteSource {

    internal suspend fun readGallery(
        pageName: String,
        forceRefresh: Boolean,
        cacheOnly: Boolean,
        load: WikiArticleLoader = WikiParseSource::loadArticle
    ) = WikiParseSource.readArticle(
        WikiArticleRequest(pageName, OfflineCache.Type.GALLERY, "gallery_$pageName", forceRefresh, cacheOnly, prop = "text"),
        load
    ) { _, html ->
        html?.let { GalleryParsers.parseHtml(pageName, it).takeIf { sections -> sections.isNotEmpty() } }
    }

    suspend fun fetchImageUrls(
        fileNames: List<String>,
        forceRefresh: Boolean,
        cacheOnly: Boolean = false
    ): Map<String, String> {
        return fetchBatchImageUrls(fileNames) { url ->
            val cacheKey = "gallery_image_urls_${url.hashCode().toString(16)}"
            if (cacheOnly) {
                OfflineCache.getEntry(OfflineCache.Type.GALLERY, cacheKey)?.content
            } else {
                OfflineCache.fetchWithCache(
                    type = OfflineCache.Type.GALLERY,
                    key = cacheKey,
                    forceRefresh = forceRefresh
                ) { WikiEngine.readImageMetadata(url) }?.payload
            }
        }
    }
}
