package com.nekolaska.calabiyau.core.wiki

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.OfflineCache.CacheResult
import com.nekolaska.calabiyau.core.cache.fetchValidatedCachePayload
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import com.nekolaska.calabiyau.core.usage.UsageStats
import com.nekolaska.calabiyau.core.usage.WikiMetric
import data.WikiMetadataCooldown
import data.WikiQueryFailure
import data.toErrorKind
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException

/** Per-read memoization only. Never reuse a parsed list after cache invalidation. */
internal class WikiListReader<T>(private val decode: (String) -> List<T>?) {
    private val decoded = mutableMapOf<String, List<T>?>()

    private fun entries(raw: String): List<T>? {
        if (raw !in decoded) decoded[raw] = decode(raw)?.takeIf { it.isNotEmpty() }
        return decoded[raw]
    }

    suspend fun read(
        type: OfflineCache.Type,
        key: String,
        cacheOnly: Boolean,
        force: Boolean,
        preview: suspend (List<T>, Long) -> Unit = { _, _ -> },
        network: suspend () -> String
    ): WikiListResult<T>? {
        suspend fun disk() = OfflineCache.getEntry(type, key)?.let { CacheResult(it.content, true, it.ageMs) }
        val selected = if (cacheOnly) disk() else {
            OfflineCache.fetchWithPolicy(type, key, force, { entries(it) != null }) { ticket ->
                val route = OfflineCache.defaultRoute()
                select(route, force, ::disk, network, preview) { OfflineCache.put(ticket, it) }
            }
        } ?: return null
        return WikiListResult(entries(selected.payload) ?: throw WikiQueryFailure("列表结构不完整"), selected)
    }

    internal suspend fun select(
        route: NetworkMonitor.Route, force: Boolean,
        disk: suspend () -> CacheResult?, network: suspend () -> String,
        preview: suspend (List<T>, Long) -> Unit, publish: suspend (String) -> Unit
    ): CacheResult? {
        var failure: IOException? = null
        val selected = fetchValidatedCachePayload(
            online = route.networkFirst(force),
            tryNetworkOnMiss = route == NetworkMonitor.Route.UNVALIDATED,
            preferRecentList = !force,
            read = {
                val cached = disk()
                if (!force && route == NetworkMonitor.Route.VALIDATED && cached != null &&
                    cached.ageMs !in 0L until OfflineCache.LIST_FRESH_MS) {
                    entries(cached.payload)?.let { preview(it, cached.ageMs) }
                }
                cached
            },
            network = {
                try {
                    network().also {
                        if (entries(it) == null) throw WikiQueryFailure("列表结构不完整")
                    }
                } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    failure = e
                    null
                }
            },
            validate = { entries(it) != null },
            publish = publish
        )
        if (selected?.freshListHit == true) UsageStats.wiki(WikiMetric.FRESH_LIST)
        val cause = failure ?: return selected
        UsageStats.wiki(if (selected == null) WikiMetric.LIST_FAILED else WikiMetric.LIST_FALLBACK)
        return selected?.copy(fallbackKind = cause.toErrorKind(),
            retryAfterSeconds = (cause as? WikiMetadataCooldown)?.retryAfterSeconds) ?: throw cause
    }
}

internal data class WikiListResult<T>(val items: List<T>, val source: CacheResult) {
    fun refreshError(force: Boolean, label: String): String? {
        if (!force || !source.isFallback) return null
        return source.retryAfterSeconds?.let { "Wiki 暂时限制访问，已读取缓存，请在 ${it} 秒后重试" }
            ?: "刷新 $label 时未取得有效名单，已读取缓存"
    }
}
