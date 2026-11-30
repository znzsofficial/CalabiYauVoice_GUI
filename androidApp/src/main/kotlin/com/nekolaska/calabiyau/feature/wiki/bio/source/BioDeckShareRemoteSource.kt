package com.nekolaska.calabiyau.feature.wiki.bio.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import com.nekolaska.calabiyau.core.wiki.WikiParseSource

object BioDeckShareRemoteSource {

    private const val API = "https://wiki.biligame.com/klbq/api.php"

    fun getWikiCookies(): String? {
        return WikiAuthHelper.getWikiCookies()
    }

    suspend fun fetchCsrfToken(cookies: String): String? {
        return WikiAuthHelper.fetchCsrfToken(API, cookies)
    }

    suspend fun httpGet(url: String): String? {
        return WikiAuthHelper.httpGet(url, expectJson = true)
    }

    suspend fun httpGetWithCache(
        url: String,
        cacheKey: String,
        forceRefresh: Boolean,
        validate: (String) -> Boolean
    ): OfflineCache.CacheResult? = fetchIndexWithCache(cacheKey, forceRefresh, validate) { httpGet(url) }

    internal suspend fun fetchIndexWithCache(
        cacheKey: String, forceRefresh: Boolean, validate: (String) -> Boolean, network: suspend () -> String?
    ): OfflineCache.CacheResult? {
        val type = OfflineCache.Type.BIO_CARDS
        return OfflineCache.fetchWithPolicy(type, cacheKey, forceRefresh, validate) { ticket ->
            val route = OfflineCache.defaultRoute()
            WikiParseSource.fetchArticlePayload("晶源感染卡组索引", { payload, _ -> validate(payload) },
                online = route == NetworkMonitor.Route.VALIDATED,
                tryNetworkOnMiss = route == NetworkMonitor.Route.UNVALIDATED,
                network = network,
                read = { OfflineCache.getEntry(type, cacheKey)?.let { OfflineCache.CacheResult(it.content, true, it.ageMs) } },
                publish = { OfflineCache.put(ticket, it) })
        }
    }

}
