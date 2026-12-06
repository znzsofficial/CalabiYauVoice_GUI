package com.nekolaska.calabiyau.core.cache

import data.ApiResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

class KeyedCachedWikiApiTest {

    @Test fun incompleteKeyIsRetriedWithoutEvictingAnotherCompleteKey() = runBlocking {
        val calls = mutableListOf<String>()
        val api = object : KeyedCachedWikiApi<String, String>("partial-keyed-list") {
            override fun shouldCache(value: String) = value == "complete"
            override suspend fun fetchFromNetwork(key: String, forceRefresh: Boolean): ApiResult<String> {
                calls += key
                return ApiResult.Success(if (key == "a" && !forceRefresh) "complete" else "partial")
            }
        }
        repeat(2) { api.fetch("a"); api.fetch("b") }
        assertEquals(ApiResult.Success("partial"), api.fetch("a", forceRefresh = true))
        assertEquals(ApiResult.Success("complete"), api.fetch("a"))
        assertEquals(listOf("a", "b", "b", "a"), calls)
    }

    @Test
    fun optedInIncompleteRefreshOnlyEvictsItsKeyWhileItOwnsTheRequest() = runBlocking {
        val old = CompletableDeferred<ApiResult<String>>()
        var read: suspend (String) -> ApiResult<String> = { key -> ApiResult.Success("complete-$key") }
        val api = object : KeyedCachedWikiApi<String, String>("partial-evicting-list") {
            override fun shouldCache(value: String) = value.startsWith("complete-")
            override fun shouldEvictUncacheableSuccess(value: String) = value.startsWith("partial-")
            override suspend fun fetchFromNetwork(key: String, forceRefresh: Boolean) = read(key)
            fun cachedValue(key: String) = getCachedValue(key)
        }
        api.fetch("a")
        api.fetch("b")

        read = { old.await() }
        val pending = async(start = CoroutineStart.UNDISPATCHED) { api.fetch("a", forceRefresh = true) }
        read = { key -> ApiResult.Success("complete-new-$key") }
        api.fetch("a", forceRefresh = true)
        old.complete(ApiResult.Success("partial-old-a", isOffline = true))
        pending.await()
        assertEquals("complete-new-a", api.cachedValue("a"))

        read = { key -> ApiResult.Success("partial-$key", isOffline = true) }
        api.fetch("a", forceRefresh = true)
        assertNull(api.cachedValue("a"))
        assertEquals("complete-b", api.cachedValue("b"))
    }

    @Test
    fun cacheOnlyDoesNotReadMemory() = runBlocking {
        val api = TestKeyedCachedWikiApi()
        api.primeMemory("a", "memory-a")

        val result = api.fetch("a", cacheOnly = true)

        assertTrue(result is ApiResult.Success)
        assertEquals("disk-a", result.value)
        assertEquals(1, api.cacheFetchCount)
        assertEquals(0, api.networkFetchCount)
    }

    @Test
    fun cacheOnlyDoesNotUpdateMemory() = runBlocking {
        val api = TestKeyedCachedWikiApi()
        api.primeMemory("a", "memory-a")

        val result = api.fetch("a", cacheOnly = true)

        assertTrue(result is ApiResult.Success)
        assertEquals("disk-a", result.value)
        assertEquals("memory-a", api.cachedValue("a"))
    }

    @Test
    fun allowMemoryCacheFalseBypassesMemory() = runBlocking {
        val api = TestKeyedCachedWikiApi()
        api.primeMemory("a", "memory-a")

        val result = api.fetch("a", allowMemoryCache = false)

        assertTrue(result is ApiResult.Success)
        assertEquals("network-a", result.value)
        assertEquals(0, api.cacheFetchCount)
        assertEquals(1, api.networkFetchCount)
    }

    @Test
    fun forceRefreshBypassesMemory() = runBlocking {
        val api = TestKeyedCachedWikiApi()
        api.primeMemory("a", "memory-a")

        val result = api.fetch("a", forceRefresh = true)

        assertTrue(result is ApiResult.Success)
        assertEquals("network-a", result.value)
        assertEquals(0, api.cacheFetchCount)
        assertEquals(1, api.networkFetchCount)
    }

    @Test
    fun successUpdatesMemoryPerKey() = runBlocking {
        val api = TestKeyedCachedWikiApi()

        val resultA = api.fetch("a")
        val resultB = api.fetch("b")

        assertTrue(resultA is ApiResult.Success)
        assertTrue(resultB is ApiResult.Success)
        assertEquals("network-a", resultA.value)
        assertEquals("network-b", resultB.value)
        assertEquals("network-a", api.cachedValue("a"))
        assertEquals("network-b", api.cachedValue("b"))
    }

    @Test
    fun cancellationIsNotWrapped() = runBlocking {
        val api = object : KeyedCachedWikiApi<String, String>("CancelledKeyedApi") {
            override suspend fun fetchFromNetwork(key: String, forceRefresh: Boolean): ApiResult<String> {
                throw CancellationException("cancel-$key")
            }
        }

        try {
            api.fetch("a")
        } catch (e: CancellationException) {
            assertEquals("cancel-a", e.message)
            return@runBlocking
        }

        error("CancellationException was not thrown")
    }

    private class TestKeyedCachedWikiApi : KeyedCachedWikiApi<String, String>("TestKeyedCachedWikiApi") {
        var cacheFetchCount = 0
        var networkFetchCount = 0

        fun primeMemory(key: String, value: String) {
            updateCache(key, value)
        }

        fun cachedValue(key: String): String? = getCachedValue(key)

        override suspend fun fetchFromCache(key: String): ApiResult<String> {
            cacheFetchCount++
            return ApiResult.Success("disk-$key")
        }

        override suspend fun fetchFromNetwork(key: String, forceRefresh: Boolean): ApiResult<String> {
            networkFetchCount++
            return ApiResult.Success("network-$key")
        }
    }
}
