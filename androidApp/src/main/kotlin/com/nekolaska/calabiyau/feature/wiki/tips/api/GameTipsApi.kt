package com.nekolaska.calabiyau.feature.wiki.tips.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.tips.model.GameTipsSection
import com.nekolaska.calabiyau.feature.wiki.tips.source.GameTipsRemoteSource

object GameTipsApi : CachedWikiApi<List<GameTipsSection>>("GameTipsApi") {

    override suspend fun fetchFromCache() =
        GameTipsRemoteSource.article.read(false, true, WikiParseSource::loadArticle)

    override suspend fun fetchFromNetwork(forceRefresh: Boolean) =
        GameTipsRemoteSource.article.read(forceRefresh, false, WikiParseSource::loadArticle)
}
