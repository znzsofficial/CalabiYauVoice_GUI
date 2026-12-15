package com.nekolaska.calabiyau.core.cache

import data.ApiResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class CachedWikiApiTest {
    @Test fun recentDiskHitDoesNotLoseAgeInPermanentMemory() = runBlocking {
        val api = TestCachedWikiApi()
        api.nextResult = ApiResult.Success("recent", isOffline = false, cacheAgeMs = 1L)
        assertEquals(api.nextResult, api.fetch())
        api.nextResult = ApiResult.Success("updated")
        assertEquals(api.nextResult, api.fetch())
        assertEquals(2, api.networkFetchCount)
    }

    @Test fun incompleteResponseRemainsRetryableAndDoesNotReplaceLastCompleteMemory() = runBlocking {
        var calls = 0
        var complete = false
        val api = object : CachedWikiApi<String>("partial-list") {
            override fun shouldCache(value: String) = value == "complete"
            override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<String> {
                calls++
                return ApiResult.Success(if (complete) "complete" else "partial")
            }
        }
        repeat(2) { assertEquals("partial", (api.fetch() as ApiResult.Success).value) }
        assertEquals(2, calls)
        complete = true
        api.fetch()
        complete = false
        assertEquals("partial", (api.fetch(forceRefresh = true) as ApiResult.Success).value)
        assertEquals("complete", (api.fetch() as ApiResult.Success).value)
        assertEquals(4, calls)
    }

    @Test
    fun cacheOnlyDoesNotReadMemory() = runBlocking {
        val api = TestCachedWikiApi()
        api.primeMemory("memory")

        val result = api.fetch(cacheOnly = true)

        assertTrue(result is ApiResult.Success)
        assertEquals("disk", result.value)
        assertEquals(1, api.cacheFetchCount)
        assertEquals(0, api.networkFetchCount)
    }

    @Test
    fun cacheOnlyDoesNotUpdateMemory() = runBlocking {
        val api = TestCachedWikiApi()
        api.primeMemory("memory")

        val result = api.fetch(cacheOnly = true)

        assertTrue(result is ApiResult.Success)
        assertEquals("disk", result.value)
        assertEquals("memory", api.cachedValue())
    }

    @Test
    fun allowMemoryCacheFalseBypassesMemory() = runBlocking {
        val api = TestCachedWikiApi()
        api.primeMemory("memory")

        val result = api.fetch(allowMemoryCache = false)

        assertTrue(result is ApiResult.Success)
        assertEquals("network", result.value)
        assertEquals(0, api.cacheFetchCount)
        assertEquals(1, api.networkFetchCount)
    }

    @Test
    fun forceRefreshBypassesMemory() = runBlocking {
        val api = TestCachedWikiApi()
        api.primeMemory("memory")

        val result = api.fetch(forceRefresh = true)

        assertTrue(result is ApiResult.Success)
        assertEquals("network", result.value)
        assertEquals(0, api.cacheFetchCount)
        assertEquals(1, api.networkFetchCount)
    }

    @Test
    fun successUpdatesMemory() = runBlocking {
        val api = TestCachedWikiApi()

        val result = api.fetch()

        assertTrue(result is ApiResult.Success)
        assertEquals("network", result.value)
        assertEquals("network", api.cachedValue())
    }

    @Test
    fun offlineMetadataIsReturnedWithoutBecomingAPermanentMemoryHit() = runBlocking {
        val api = TestCachedWikiApi()
        api.nextResult = ApiResult.Success("disk-fallback", isOffline = true, cacheAgeMs = 1234L)

        val first = api.fetch()
        val second = api.fetch()

        assertTrue(first is ApiResult.Success)
        assertTrue(second is ApiResult.Success)
        assertTrue(second.isOffline)
        assertEquals(1234L, second.cacheAgeMs)
        assertEquals(2, api.networkFetchCount)
        assertEquals(null, api.cachedValue())
    }

    @Test
    fun cancellationIsNotWrapped() = runBlocking {
        val api = object : CachedWikiApi<String>("CancelledApi") {
            override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<String> {
                throw CancellationException("cancel")
            }
        }

        val exception = assertFailsWith<CancellationException> { api.fetch() }
        assertEquals("cancel", exception.message)
    }

    private class TestCachedWikiApi : CachedWikiApi<String>("TestCachedWikiApi") {
        var cacheFetchCount = 0
        var networkFetchCount = 0
        var nextResult: ApiResult<String> = ApiResult.Success("network")

        fun primeMemory(value: String) {
            updateCache(value)
        }

        fun cachedValue(): String? = getCachedValue()

        override suspend fun fetchFromCache(): ApiResult<String> {
            cacheFetchCount++
            return ApiResult.Success("disk")
        }

        override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<String> {
            networkFetchCount++
            return nextResult
        }
    }
}
