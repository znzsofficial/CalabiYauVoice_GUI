package com.nekolaska.calabiyau.feature.wiki.oath.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.oath.parser.OathParsers

internal object OathRemoteSource {
    internal const val PAGE_NAME = "誓约"

    val article = ReadableWikiArticle(
        PAGE_NAME, OfflineCache.Type.OATH, "oath_page", prop = "text"
    ) { html, _ -> OathParsers.parseChecked(html) }
}
