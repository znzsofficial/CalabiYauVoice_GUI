package com.nekolaska.calabiyau.feature.wiki.game.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModesPage
import com.nekolaska.calabiyau.feature.wiki.game.source.GameModeRemoteSource
import data.ApiResult
import data.ErrorKind
import data.ioApiCall

internal object MobileGameModesApi : CachedWikiApi<MobileGameModesPage>("MobileGameModesApi") {
    override suspend fun fetchFromCache() = read(forceRefresh = false, cacheOnly = true)

    override suspend fun fetchFromNetwork(forceRefresh: Boolean) = read(forceRefresh, cacheOnly = false)

    internal suspend fun read(
        forceRefresh: Boolean,
        cacheOnly: Boolean,
        load: WikiArticleLoader = WikiParseSource::loadArticle
    ): ApiResult<MobileGameModesPage> = ioApiCall("获取移动端战斗模式失败") {
        try {
            val snapshot = GameModeRemoteSource.readMobileModes(forceRefresh, cacheOnly, load)
                ?: return@ioApiCall ApiResult.Error("暂时无法获取移动端战斗模式", kind = ErrorKind.NETWORK)
            ApiResult.Success(snapshot.value, isOffline = snapshot.isFromCache, cacheAgeMs = snapshot.ageMs)
        } catch (error: UnusableWikiHtml) {
            ApiResult.Error(error.message.orEmpty(), kind = ErrorKind.PARSE)
        }
    }
}
