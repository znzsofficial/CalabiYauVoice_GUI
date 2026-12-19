package com.nekolaska.calabiyau.feature.wiki.stringer.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.feature.wiki.stringer.model.TalentPage
import com.nekolaska.calabiyau.feature.wiki.stringer.parser.StringerTalentParsers
import com.nekolaska.calabiyau.feature.wiki.stringer.source.StringerPageSourceResult
import com.nekolaska.calabiyau.feature.wiki.stringer.source.StringerRemoteSource
import data.ApiResult
import data.ErrorKind
import data.ioApiCall

object StringerTalentApi : CachedWikiApi<TalentPage>("StringerTalentApi") {

    private const val PAGE_NAME = "超弦体天赋"
    private const val CACHE_KEY = "stringer_talent_page"

    override suspend fun fetchFromCache(): ApiResult<TalentPage> =
        ioApiCall("读取超弦体天赋缓存失败") {
            val result = try {
                StringerRemoteSource.loadCachedPageHtml(PAGE_NAME, CACHE_KEY)
            } catch (e: UnusableWikiHtml) {
                return@ioApiCall ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            } ?: return@ioApiCall ApiResult.Error("没有超弦体天赋缓存", kind = ErrorKind.NETWORK)
            parseResult(result)
        }

    override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<TalentPage> =
        loadNetwork(forceRefresh, StringerRemoteSource::fetchPageHtml)

    internal suspend fun loadNetwork(
        forceRefresh: Boolean,
        fetch: suspend (String, String, Boolean) -> StringerPageSourceResult?
    ): ApiResult<TalentPage> =
        ioApiCall("获取超弦体天赋失败") {
            val result = try {
                fetch(PAGE_NAME, CACHE_KEY, forceRefresh)
            } catch (e: UnusableWikiHtml) {
                return@ioApiCall ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            } ?: return@ioApiCall ApiResult.Error("获取超弦体天赋失败，且无离线缓存", kind = ErrorKind.NETWORK)
            parseResult(result)
        }

    private fun parseResult(result: StringerPageSourceResult): ApiResult<TalentPage> {
        val page = StringerTalentParsers.parseCompleteHtml(result.html)
            ?: return ApiResult.Error("超弦体天赋内容不完整", kind = ErrorKind.PARSE)
        return ApiResult.Success(page, result.isFromCache, result.ageMs)
    }
}
