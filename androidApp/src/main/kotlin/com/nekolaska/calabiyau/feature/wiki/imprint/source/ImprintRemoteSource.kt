package com.nekolaska.calabiyau.feature.wiki.imprint.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.imprint.parser.ImprintParsers

internal object ImprintRemoteSource {
    internal const val PAGE_NAME = "印迹"

    val article = ReadableWikiArticle(
        PAGE_NAME, OfflineCache.Type.IMPRINTS, "imprint_page", prop = "text"
    ) { html, _ -> ImprintParsers.parseChecked(html) }
}
