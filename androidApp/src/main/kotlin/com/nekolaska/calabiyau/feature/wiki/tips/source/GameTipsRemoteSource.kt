package com.nekolaska.calabiyau.feature.wiki.tips.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.tips.model.GAME_TIPS_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.tips.parser.GameTipsParsers

data class GameTipsPageSourceResult(
    val html: String,
    val isFromCache: Boolean,
    val ageMs: Long
)

object GameTipsRemoteSource {
    internal val article = ReadableWikiArticle(GAME_TIPS_PAGE_NAME, OfflineCache.Type.GAME_TIPS, "game_tips") { html ->
        GameTipsParsers.parseSections(html).takeIf { sections -> sections.any { it.tips.isNotEmpty() } }
    }

    suspend fun fetchPage(forceRefresh: Boolean): GameTipsPageSourceResult? =
        article.readHtml(forceRefresh, false, ::GameTipsPageSourceResult)

    suspend fun loadCachedPage(): GameTipsPageSourceResult? =
        article.readHtml(false, true, ::GameTipsPageSourceResult)
}
