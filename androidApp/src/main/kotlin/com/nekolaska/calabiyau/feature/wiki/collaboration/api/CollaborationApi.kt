package com.nekolaska.calabiyau.feature.wiki.collaboration.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.collaboration.model.CollaborationPage
import com.nekolaska.calabiyau.feature.wiki.collaboration.source.CollaborationRemoteSource

object CollaborationApi : CachedWikiApi<CollaborationPage>("CollaborationApi") {

    override suspend fun fetchFromCache() =
        CollaborationRemoteSource.article.read(false, true, WikiParseSource::loadArticle)

    override suspend fun fetchFromNetwork(forceRefresh: Boolean) =
        CollaborationRemoteSource.article.read(forceRefresh, false, WikiParseSource::loadArticle)
}
