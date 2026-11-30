package com.nekolaska.calabiyau.feature.wiki.stringer.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.feature.wiki.stringer.model.CardPage
import com.nekolaska.calabiyau.feature.wiki.stringer.parser.StringerPushCardParsers
import com.nekolaska.calabiyau.feature.wiki.stringer.source.StringerPageSourceResult
import com.nekolaska.calabiyau.feature.wiki.stringer.source.StringerRemoteSource
import data.ApiResult
import data.ErrorKind
import data.ioApiCall

object StringerPushCardApi : CachedWikiApi<CardPage>("StringerPushCardApi") {

    private const val PAGE_NAME = "战斗模式/超弦推进"
    private const val CACHE_KEY = "stringer_push_cards"

    override suspend fun fetchFromCache(): ApiResult<CardPage> = loadCache(StringerRemoteSource::loadCachedPageHtml)

    internal suspend fun loadCache(fetch: suspend (String, String) -> StringerPageSourceResult?): ApiResult<CardPage> =
        ioApiCall("获取超弦推进卡牌失败") {
            val result = try {
                fetch(PAGE_NAME, CACHE_KEY)
            } catch (e: UnusableWikiHtml) {
                return@ioApiCall ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            } ?: return@ioApiCall ApiResult.Error("无离线缓存", kind = ErrorKind.NETWORK)
            parseResult(result)
        }

    override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<CardPage> =
        loadNetwork(forceRefresh, StringerRemoteSource::fetchPageHtml)

    internal suspend fun loadNetwork(
        forceRefresh: Boolean,
        fetch: suspend (String, String, Boolean) -> StringerPageSourceResult?
    ): ApiResult<CardPage> =
        ioApiCall("获取超弦推进卡牌失败") {
            val result = try {
                fetch(PAGE_NAME, CACHE_KEY, forceRefresh)
            } catch (e: UnusableWikiHtml) {
                return@ioApiCall ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            } ?: return@ioApiCall ApiResult.Error("获取超弦推进卡牌失败，且无离线缓存", kind = ErrorKind.NETWORK)
            parseResult(result)
        }

    private fun parseResult(result: StringerPageSourceResult): ApiResult<CardPage> {
        val page = StringerPushCardParsers.parseHtml(result.html)
        return if (page.cards.isEmpty()) {
            ApiResult.Error("超弦推进卡牌内容不完整", kind = ErrorKind.PARSE)
        } else {
            ApiResult.Success(page, isOffline = result.isFromCache, cacheAgeMs = result.ageMs)
        }
    }
}
