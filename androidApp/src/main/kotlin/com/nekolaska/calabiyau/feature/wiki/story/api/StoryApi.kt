package com.nekolaska.calabiyau.feature.wiki.story.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.story.model.StorySection
import com.nekolaska.calabiyau.feature.wiki.story.source.StoryIndexSource
import com.nekolaska.calabiyau.feature.wiki.story.source.StoryRemoteSource
import data.ApiResult
import data.ErrorKind
import data.ioApiCall

internal object StoryApi : StoryIndexApi("StoryApi", StoryRemoteSource)

internal abstract class StoryIndexApi(name: String, private val source: StoryIndexSource) :
    CachedWikiApi<List<StorySection>>(name) {

    val page: String get() = source.page

    override suspend fun fetchFromCache() = read(false, true, WikiParseSource::loadArticle)

    override suspend fun fetchFromNetwork(forceRefresh: Boolean) = read(forceRefresh, false, WikiParseSource::loadArticle)

    internal suspend fun read(
        forceRefresh: Boolean, cacheOnly: Boolean, load: WikiArticleLoader
    ): ApiResult<List<StorySection>> {
        return ioApiCall(if (cacheOnly) "读取${page}缓存失败" else "获取${page}失败") {
            val result = try {
                source.read(forceRefresh, cacheOnly, load)
            } catch (_: UnusableWikiHtml) {
                val message = if (cacheOnly) "未找到${page}缓存数据" else "未找到${page}数据"
                return@ioApiCall ApiResult.Error(message, kind = ErrorKind.PARSE)
            } ?: return@ioApiCall ApiResult.Error(
                if (cacheOnly) "没有${page}缓存" else "请求失败，且无离线缓存", kind = ErrorKind.NETWORK
            )
            ApiResult.Success(result.value, result.isFromCache, result.ageMs, result.fallbackKind)
        }
    }
}
