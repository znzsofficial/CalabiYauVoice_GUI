package com.nekolaska.calabiyau.feature.wiki.bgm.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.bgm.model.BgmPage
import com.nekolaska.calabiyau.feature.wiki.bgm.source.BgmRemoteSource

object BgmApi : CachedWikiApi<BgmPage>("BgmApi") {

    override suspend fun fetchFromCache() =
        BgmRemoteSource.article.read(false, true, WikiParseSource::loadArticle)

    override suspend fun fetchFromNetwork(forceRefresh: Boolean) =
        BgmRemoteSource.article.read(forceRefresh, false, WikiParseSource::loadArticle)
}
