package com.nekolaska.calabiyau.feature.wiki.meow.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.meow.model.MeowLanguageSection
import com.nekolaska.calabiyau.feature.wiki.meow.source.MeowLanguageRemoteSource

object MeowLanguageApi : CachedWikiApi<List<MeowLanguageSection>>("MeowLanguageApi") {

    override suspend fun fetchFromCache() =
        MeowLanguageRemoteSource.article.read(false, true, WikiParseSource::loadArticle)

    override suspend fun fetchFromNetwork(forceRefresh: Boolean) =
        MeowLanguageRemoteSource.article.read(forceRefresh, false, WikiParseSource::loadArticle)
}
