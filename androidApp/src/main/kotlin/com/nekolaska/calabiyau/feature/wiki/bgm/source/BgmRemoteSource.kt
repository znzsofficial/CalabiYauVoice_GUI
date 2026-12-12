package com.nekolaska.calabiyau.feature.wiki.bgm.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.bgm.model.BGM_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.bgm.parser.BgmParsers

data class BgmPageSourceResult(
    val html: String,
    val isFromCache: Boolean,
    val ageMs: Long
)

object BgmRemoteSource {
    internal val article = ReadableWikiArticle(BGM_PAGE_NAME, OfflineCache.Type.BGM, "bgm_page") { html ->
        BgmParsers.parsePage(html).takeIf { it.tracks.isNotEmpty() }
    }

    suspend fun fetchPage(forceRefresh: Boolean): BgmPageSourceResult? =
        article.readHtml(forceRefresh, false, ::BgmPageSourceResult)

    suspend fun loadCachedPage(): BgmPageSourceResult? =
        article.readHtml(false, true, ::BgmPageSourceResult)
}
