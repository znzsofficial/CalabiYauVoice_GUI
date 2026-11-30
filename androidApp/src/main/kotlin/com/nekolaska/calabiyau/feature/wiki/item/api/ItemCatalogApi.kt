package com.nekolaska.calabiyau.feature.wiki.item.api

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.item.model.ItemCatalogPlatform
import com.nekolaska.calabiyau.feature.wiki.item.model.ItemInfo
import com.nekolaska.calabiyau.feature.wiki.item.source.ItemCatalogRemoteSource
import data.ApiResult
import data.ErrorKind
import data.ioApiCall

object ItemCatalogApi {
    private val catalogs = ItemCatalogPlatform.entries.associateWith { PlatformCatalogApi(it) }

    suspend fun fetch(
        platform: ItemCatalogPlatform,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false,
        allowMemoryCache: Boolean = true
    ): ApiResult<List<ItemInfo>> = catalogs.getValue(platform).fetch(forceRefresh, cacheOnly, allowMemoryCache)
}

internal class PlatformCatalogApi(
    private val platform: ItemCatalogPlatform,
    private val load: WikiArticleLoader = WikiParseSource.articleLoader
) :
    CachedWikiApi<List<ItemInfo>>("ItemCatalogApi.${platform.name}") {

    override suspend fun fetchFromCache(): ApiResult<List<ItemInfo>> =
        read(forceRefresh = false, cacheOnly = true)

    override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<List<ItemInfo>> =
        read(forceRefresh, cacheOnly = false)

    private suspend fun read(forceRefresh: Boolean, cacheOnly: Boolean): ApiResult<List<ItemInfo>> =
        ioApiCall("获取道具图鉴失败") {
            val snapshot = try {
                ItemCatalogRemoteSource.readItems(platform, forceRefresh, cacheOnly, load)
            } catch (e: UnusableWikiHtml) {
                return@ioApiCall ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            }
            if (snapshot == null) return@ioApiCall ApiResult.Error(
                if (cacheOnly) "无离线缓存" else "请求失败，且无离线缓存", kind = ErrorKind.NETWORK
            )
            ApiResult.Success(snapshot.value, isOffline = snapshot.isFromCache, cacheAgeMs = snapshot.ageMs)
        }
}
