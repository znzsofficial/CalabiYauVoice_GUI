package com.nekolaska.calabiyau.feature.wiki.meow.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.meow.model.MEOW_LANGUAGE_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.meow.parser.MeowLanguageParsers

data class MeowLanguagePageSourceResult(
    val html: String,
    val isFromCache: Boolean,
    val ageMs: Long
)

object MeowLanguageRemoteSource {
    internal val article = ReadableWikiArticle(
        MEOW_LANGUAGE_PAGE_NAME, OfflineCache.Type.MEOW_LANGUAGE, "meow_language"
    ) { html ->
        MeowLanguageParsers.parseSections(html).takeIf { sections -> sections.any { it.groups.isNotEmpty() } }
    }

    suspend fun fetchPage(forceRefresh: Boolean): MeowLanguagePageSourceResult? =
        article.readHtml(forceRefresh, false, ::MeowLanguagePageSourceResult)

    suspend fun loadCachedPage(): MeowLanguagePageSourceResult? =
        article.readHtml(false, true, ::MeowLanguagePageSourceResult)
}
