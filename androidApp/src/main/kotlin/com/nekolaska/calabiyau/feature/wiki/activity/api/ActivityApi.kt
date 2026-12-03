package com.nekolaska.calabiyau.feature.wiki.activity.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.feature.wiki.activity.model.ActivityEntry
import com.nekolaska.calabiyau.feature.wiki.activity.source.ActivityRemoteSource
import data.ApiResult
import data.ErrorKind
import data.ioApiCall
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

object ActivityApi : CachedWikiApi<List<ActivityEntry>>("ActivityApi") {

    override suspend fun fetchFromCache(): ApiResult<List<ActivityEntry>> =
        read(forceRefresh = false, cacheOnly = true)

    override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<List<ActivityEntry>> =
        read(forceRefresh, cacheOnly = false)

    private suspend fun read(forceRefresh: Boolean, cacheOnly: Boolean): ApiResult<List<ActivityEntry>> =
        ioApiCall("获取活动失败") {
            val result = try {
                ActivityRemoteSource.readActivities(forceRefresh, cacheOnly)
            } catch (e: UnusableWikiHtml) {
                return@ioApiCall ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            } ?: return@ioApiCall ApiResult.Error(
                if (cacheOnly) "没有活动缓存" else "请求失败，且无离线缓存",
                kind = ErrorKind.NETWORK
            )
            val activities = withHighResImages(
                result.value,
                forceRefresh,
                cacheOnly = result.isFromCache
            )
            ApiResult.Success(activities, isOffline = result.isFromCache, cacheAgeMs = result.ageMs)
        }

    private suspend fun withHighResImages(
        entries: List<ActivityEntry>,
        forceRefresh: Boolean,
        cacheOnly: Boolean
    ): List<ActivityEntry> = coroutineScope {
        entries.map { entry ->
            async {
                val directOriginal = WikiImageUrls.originalFromThumbnail(entry.imageUrl)
                val detailImage = if (!cacheOnly && directOriginal == null) {
                    entry.detailPageTitle?.let { ActivityRemoteSource.resolveHighResImageUrl(it, forceRefresh) }
                } else null
                entry.copy(imageUrl = directOriginal ?: detailImage ?: entry.imageUrl)
            }
        }.awaitAll()
    }
}
