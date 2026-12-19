package com.nekolaska.calabiyau.core.cache

import data.ApiResult
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Wiki API 对象的通用缓存基类。
 *
 * 封装了 [MemoryCacheRegistry] 注册、带请求版本保护的线程安全内存缓存、
 * 以及 fetch 的缓存优先策略。子类只需实现 [fetchFromNetwork]，
 * 需要离线缓存支持时额外实现 [fetchFromCache]。
 */
abstract class CachedWikiApi<T>(
    private val name: String,
    lifetimeMs: Long? = null,
    now: () -> Long = System::currentTimeMillis
) {

    private val cache = VersionedMemoryCache<Unit, ApiResult.Success<T>>(lifetimeMs, now)

    init {
        MemoryCacheRegistry.register(name) { cache.clear() }
    }

    protected fun getCachedValue(): T? = cache.get(Unit)?.value

    protected fun updateCache(value: T?) {
        cache.put(Unit, value?.let { ApiResult.Success(it) })
    }

    /**
     * 带缓存优先策略的 fetch 方法。
     *
     * @param forceRefresh 忽略内存缓存，强制从网络获取
     * @param cacheOnly 仅从离线缓存加载，不发起网络请求
     * @param allowMemoryCache 是否允许内存缓存；cacheOnly 为 true 时始终跳过内存缓存
     */
    suspend fun fetch(
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false,
        allowMemoryCache: Boolean = true
    ): ApiResult<T> {
        if (!forceRefresh && !cacheOnly && allowMemoryCache) {
            cache.get(Unit)?.let { return it }
        }
        if (cacheOnly) return fetchFromCache()
        return fetchAndCache { fetchFromNetwork(forceRefresh) }
    }

    /** Preview callbacks stay local to the reader. Only the final response may update memory. */
    protected suspend fun fetchAndCache(read: suspend () -> ApiResult<T>): ApiResult<T> {
        val token = cache.begin(Unit)
        val result = read()
        currentCoroutineContext().ensureActive()
        // A time-limited disk hit must not turn into a process-lifetime snapshot.
        if (result is ApiResult.Success && !result.isOffline && !result.isPartial && result.cacheAgeMs == 0L && shouldCache(result.value)) {
            cache.publish(Unit, token, ApiResult.Success(result.value))
        }
        return result
    }

    /**
     * 从离线缓存加载数据。默认返回不支持 cacheOnly 的错误结果。
     * 需要 cacheOnly 支持的子类应覆写此方法。
     */
    protected open suspend fun fetchFromCache(): ApiResult<T> =
        ApiResult.Error("暂无离线资料")

    protected abstract suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<T>

    /** Incomplete grouped responses may be displayed but must remain retryable. */
    protected open fun shouldCache(value: T): Boolean = true
}
