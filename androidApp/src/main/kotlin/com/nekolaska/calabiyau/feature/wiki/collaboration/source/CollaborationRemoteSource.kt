package com.nekolaska.calabiyau.feature.wiki.collaboration.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.collaboration.model.COLLABORATION_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.collaboration.parser.CollaborationParsers

data class CollaborationPageSourceResult(
    val html: String,
    val isFromCache: Boolean,
    val ageMs: Long
)

object CollaborationRemoteSource {
    internal val article = ReadableWikiArticle(
        COLLABORATION_PAGE_NAME, OfflineCache.Type.COLLABORATIONS, "collaboration_page"
    ) { html ->
        CollaborationParsers.parsePage(html).takeIf { page ->
            page.events.isNotEmpty() || page.timelineYears.any { year -> year.items.any { it.title.isNotBlank() } }
        }
    }

    suspend fun fetchPage(forceRefresh: Boolean): CollaborationPageSourceResult? =
        article.readHtml(forceRefresh, false, ::CollaborationPageSourceResult)

    suspend fun loadCachedPage(): CollaborationPageSourceResult? =
        article.readHtml(false, true, ::CollaborationPageSourceResult)
}
