package com.nekolaska.calabiyau.core.cache

import data.ApiResult
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Wiki API 的参数化缓存基类。
 *
 * 适用于以 pageName / category 之类键值区分结果的 API。
 * 负责统一内存缓存、离线缓存与网络请求的顺序。
 */
abstract class KeyedCachedWikiApi<K, T>(private val name: String, lifetimeMs: Long? = null) {

    private val cache = VersionedMemoryCache<K, ApiResult.Success<T>>(lifetimeMs)

    init {
        MemoryCacheRegistry.register(name) { clearMemoryCache() }
    }

    protected fun getCachedValue(key: K): T? = cache.get(key)?.value

    protected fun updateCache(key: K, value: T) {
        cache.put(key, ApiResult.Success(value))
    }

    protected fun clearMemoryCache() {
        cache.clear()
    }

    suspend fun fetch(
        key: K,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false,
        allowMemoryCache: Boolean = true
    ): ApiResult<T> {
        val context = currentCoroutineContext()
        context.ensureActive()
        if (!forceRefresh && !cacheOnly && allowMemoryCache) {
            cache.get(key)?.let { return it }
        }
        val token = if (cacheOnly) null else cache.begin(key)
        val result = if (cacheOnly) fetchFromCache(key) else fetchFromNetwork(key, forceRefresh)
        context.ensureActive()
        if (token != null && result is ApiResult.Success) {
            when {
                !result.isOffline && !result.isPartial && shouldCache(result.value) -> cache.publish(key, token, ApiResult.Success(result.value))
                shouldEvictUncacheableSuccess(result.value) -> cache.publish(key, token, null)
            }
        }
        return result
    }

    protected open suspend fun fetchFromCache(key: K): ApiResult<T> =
        ApiResult.Error("暂无离线资料")

    protected abstract suspend fun fetchFromNetwork(key: K, forceRefresh: Boolean): ApiResult<T>

    protected open fun shouldCache(value: T): Boolean = true

    /** Opt in when the primary data is fresh even though missing or cached dependencies prevent publication. */
    protected open fun shouldEvictUncacheableSuccess(value: T): Boolean = false
}
