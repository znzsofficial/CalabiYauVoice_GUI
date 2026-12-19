package com.nekolaska.calabiyau.feature.wiki.bio.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.bio.parser.BioCardParsers
import util.wikiPathEncode

data class BioCardPageSourceResult(
    val html: String,
    val isFromCache: Boolean,
    val ageMs: Long
)

object BioCardRemoteSource {

    private const val WIKI_BASE = "https://wiki.biligame.com/klbq/"

    suspend fun fetchPageHtml(
        pageName: String,
        cacheKey: String,
        forceRefresh: Boolean
    ): BioCardPageSourceResult? = read(pageName, cacheKey, forceRefresh, WikiParseSource::loadArticle)

    internal suspend fun read(page: String, key: String, force: Boolean, load: WikiArticleLoader): BioCardPageSourceResult? {
        val accept: (String) -> Boolean = when (key) {
            "bio_cards_pc" -> { html -> BioCardParsers.hasNamedCards(html, mobile = false) }
            "bio_cards_mobile" -> { html -> BioCardParsers.hasNamedCards(html, mobile = true) }
            "bio_cards_mode" -> { html -> BioCardParsers.parseRefreshProbabilities(html).isNotEmpty() }
            "bio_cards_decks" -> BioCardParsers::hasCompleteDecks
            else -> error("Unknown bio catalog key: $key")
        }
        val request = WikiArticleRequest(page, OfflineCache.Type.BIO_CARDS, key, force, cacheOnly = false)
        val result = WikiParseSource.readHtml(request, load, accept) ?: return null
        return BioCardPageSourceResult(result.html, result.isFromCache, result.ageMs)
    }

    fun pageUrl(pageName: String): String {
        return WIKI_BASE + pageName.wikiPathEncode()
    }
}
