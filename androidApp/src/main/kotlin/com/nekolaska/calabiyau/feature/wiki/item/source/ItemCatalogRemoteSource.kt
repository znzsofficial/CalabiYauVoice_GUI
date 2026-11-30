package com.nekolaska.calabiyau.feature.wiki.item.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.item.model.ItemCatalogPlatform
import com.nekolaska.calabiyau.feature.wiki.item.parser.ItemCatalogParsers

internal object ItemCatalogRemoteSource {
    suspend fun readItems(platform: ItemCatalogPlatform, forceRefresh: Boolean, cacheOnly: Boolean,
        load: WikiArticleLoader) = WikiParseSource.readArticle(
        WikiArticleRequest(platform.pageName, OfflineCache.Type.ITEMS, platform.cacheKey, forceRefresh, cacheOnly, prop = "text"),
        load
    ) { _, html -> html?.let(ItemCatalogParsers::parseCompleteItems) }
}
