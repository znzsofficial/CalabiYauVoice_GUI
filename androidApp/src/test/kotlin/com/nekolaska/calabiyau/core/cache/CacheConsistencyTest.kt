package com.nekolaska.calabiyau.core.cache

import com.nekolaska.calabiyau.core.network.NetworkMonitor.Route
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.core.wiki.articlePayload
import data.ApiResult
import kotlinx.coroutines.*
import kotlin.test.*

class CacheConsistencyTest {
    @Test fun timedMemoryHitsNeverRenewTheSourceAge() = runBlocking {
        var time = 5L
        var calls = 0
        val api = object : CachedWikiApi<Int>("timed-test", 100, { time }) {
            override suspend fun fetchFromNetwork(forceRefresh: Boolean) = ApiResult.Success(++calls)
        }
        api.fetch()
        time = 104
        api.fetch()
        assertEquals(1, calls)
        time = 105
        api.fetch()
        assertEquals(2, calls)
        time = 10
        api.fetch()
        assertEquals(3, calls)
    }

    @Test fun onlyPublicCatalogsKeepExpiredCopiesForOneExtraWeek() {
        for (type in OfflineCache.Type.entries) {
            val extra = when (type) {
                OfflineCache.Type.CHARACTER_LIST, OfflineCache.Type.WEAPON_LIST, OfflineCache.Type.MAP_LIST -> 7L * 86_400_000
                else -> 0L
            }
            assertEquals(type.maxAgeMs + extra, OfflineCache.retentionMs(type))
        }
    }

    @Test fun recentListHitKeepsDiskAgeAndNeverPublishesOrLooksOffline() = runBlocking {
        val disk = OfflineCache.CacheResult("cards", true, OfflineCache.LIST_FRESH_MS - 1)
        val result = assertNotNull(fetchValidatedCachePayload(
            online = true, network = { error("recent lists need no refresh") }, read = { disk },
            publish = { error("must not refresh disk age") }, validate = { it == "cards" }, preferRecentList = true
        ))
        assertTrue(result.isFromCache)
        assertFalse(result.isFallback)
        assertEquals(disk.ageMs, result.ageMs)
        assertFalse(disk.freshListHit)
        assertEquals(1L, result.copy(ageMs = 0).listAgeMs)
        assertEquals(0L, OfflineCache.CacheResult("network", false, 0).listAgeMs)
    }

    @Test fun listPreferenceStillValidatesDiskAndRespectsExpiryForceAndOfflineFallback() = runBlocking {
        var calls = 0
        var writes = 0
        suspend fun open(age: Long, body: String = "cards", online: Boolean = true,
                         prefer: Boolean = true, response: String? = "updated") =
            fetchValidatedCachePayload(online, network = { calls++; response },
                read = { OfflineCache.CacheResult(body, true, age) }, publish = { writes++ },
                validate = { it in listOf("cards", "updated") }, preferRecentList = prefer)
        assertEquals("updated", open(0, "broken")?.payload)
        assertEquals("updated", open(-1)?.payload)
        assertEquals("updated", open(OfflineCache.LIST_FRESH_MS)?.payload)
        assertEquals("updated", open(1, prefer = false)?.payload)
        assertTrue(assertNotNull(open(1, prefer = false, response = null)).isFallback)
        assertTrue(assertNotNull(open(1, online = false)).isFallback)
        val old = assertNotNull(open(OfflineCache.LIST_FRESH_MS, response = "broken"))
        assertTrue(old.isFallback)
        assertEquals(OfflineCache.LIST_FRESH_MS, old.ageMs)
        assertEquals(6, calls)
        assertEquals(4, writes)
    }

    @Test fun oldSingletonRequestCannotOverwriteForceRefresh() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val api = object : CachedWikiApi<String>("test.singleton.race") {
            override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<String> {
                if (forceRefresh) return ApiResult.Success("new")
                started.complete(Unit); finish.await()
                return ApiResult.Success("old")
            }
        }
        val old = async { api.fetch() }
        started.await(); api.fetch(forceRefresh = true)
        finish.complete(Unit); old.await()
        assertEquals("new", (api.fetch() as ApiResult.Success).value)
    }

    @Test fun oldKeyedRequestCannotOverwriteRefreshAndKeysRemainIndependent() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val api = object : KeyedCachedWikiApi<String, String>("test.keyed.race") {
            override suspend fun fetchFromNetwork(key: String, forceRefresh: Boolean): ApiResult<String> {
                if (key == "B") return ApiResult.Success("B")
                if (forceRefresh) return ApiResult.Success("new")
                started.complete(Unit); finish.await()
                return ApiResult.Success("old")
            }
        }
        val old = async { api.fetch("A") }
        started.await(); api.fetch("A", forceRefresh = true); api.fetch("B")
        finish.complete(Unit); old.await()
        assertEquals("new", (api.fetch("A") as ApiResult.Success).value)
        assertEquals("B", (api.fetch("B") as ApiResult.Success).value)
    }

    @Test fun clearPreventsPendingWritersFromRefillingEitherCache() = runBlocking {
        val finish = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        var calls = 0
        val api = object : KeyedCachedWikiApi<String, String>("test.keyed.clear") {
            override suspend fun fetchFromNetwork(key: String, forceRefresh: Boolean): ApiResult<String> {
                calls++; started.complete(Unit); finish.await()
                return ApiResult.Success("value")
            }
        }
        val pending = async { api.fetch("A") }
        started.await(); MemoryCacheRegistry.clearAll()
        finish.complete(Unit); pending.await(); api.fetch("A")
        assertEquals(2, calls)
        val cache = VersionedMemoryCache<String, String>()
        val token = cache.begin("A"); cache.clear(); cache.publish("A", token, "stale")
        assertNull(cache.get("A"))
    }

    @Test fun offlineFallbackDoesNotPreventReconnectFetchForBothApis() = runBlocking {
        var online = false
        var singletonCalls = 0
        var keyedCalls = 0
        val singleton = object : CachedWikiApi<String>("test.singleton.offline") {
            override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<String> {
                singletonCalls++; return ApiResult.Success(if (online) "fresh" else "disk", isOffline = !online)
            }
        }
        val keyed = object : KeyedCachedWikiApi<String, String>("test.keyed.offline") {
            override suspend fun fetchFromNetwork(key: String, forceRefresh: Boolean): ApiResult<String> {
                keyedCalls++; return ApiResult.Success(if (online) "fresh" else "disk", isOffline = !online)
            }
        }
        singleton.fetch(); keyed.fetch("A"); online = true
        assertEquals("fresh", (singleton.fetch() as ApiResult.Success).value)
        assertEquals("fresh", (keyed.fetch("A") as ApiResult.Success).value)
        singleton.fetch(); keyed.fetch("A")
        assertEquals(2, singletonCalls); assertEquals(2, keyedCalls)
    }

    @Test fun invalidParseResponsesPreserveGoodDiskPayloadAndFallBack() = runBlocking {
        val good = articlePayload("成就", null, "old")
        val request = WikiArticleRequest("成就", OfflineCache.Type.ACHIEVEMENTS, "test", true, false, "text")
        for (bad in listOf("""{"error":{"code":"maxlag"}}""", "{}", "<html>blocked</html>", "not json",
            articlePayload("成就", "wrong prop", null), articlePayload("成就", null, ""),
            """{"parse":{"title":"成就","text":{"*":123}}}""", """{"parse":[]}""")) {
            val fixture = ArticlePublicationFixture(bad).also { it.disk = good }
            val result = WikiParseSource.readArticle(request, fixture.load) { _, html -> html }
            assertEquals(good, fixture.disk); assertEquals("old", result?.value)
            assertEquals(true, result?.isFromCache)
        }
    }

    @Test fun failedRefreshAndOfflineReadRetainTheLastDiskCopy() = runBlocking {
        var disk = "old"
        for (online in listOf(true, false)) {
            val result = fetchValidatedCachePayload(online, { null },
                { OfflineCache.CacheResult(disk, true, 10) }, { disk = it }, { it.isNotEmpty() })
            assertEquals("old", result?.payload); assertEquals("old", disk)
        }
        val fresh = fetchValidatedCachePayload(true, { "new" },
            { OfflineCache.CacheResult(disk, true, 10) }, { disk = it }, { true })
        assertEquals("new", disk); assertEquals(false, fresh?.isFromCache)
    }

    @Test fun forceRefreshOnUnvalidatedRouteReplacesOnlyWithValidData() = runBlocking {
        var disk = OfflineCache.CacheResult("old", true, 1234)
        var calls = 0
        suspend fun open(route: Route, force: Boolean, response: String?) = fetchValidatedCachePayload(
            online = route.networkFirst(force), tryNetworkOnMiss = route == Route.UNVALIDATED,
            network = { calls++; response }, read = { disk },
            publish = { disk = OfflineCache.CacheResult(it, true, 0) }, validate = { it == "old" || it == "new" }
        )
        val original = disk
        assertEquals(original, open(Route.NONE, true, "new"))
        assertEquals(original, open(Route.UNVALIDATED, false, "new"))
        assertEquals(0, calls)
        assertEquals(original, open(Route.UNVALIDATED, true, null))
        assertEquals(original, open(Route.UNVALIDATED, true, "invalid"))
        assertEquals(2, calls)
        assertEquals(original, disk)
        assertEquals(false, open(Route.UNVALIDATED, true, "new")?.isFromCache)
        assertEquals("new", disk.payload)
        assertEquals(3, calls)
        assertEquals(false, open(Route.VALIDATED, false, "new")?.isFromCache)
        assertEquals(4, calls)
    }

    @Test fun unvalidatedNetworkWithNoDiskStillReadsOnFirstOpen() = runBlocking {
        var disk: String? = null
        var calls = 0
        suspend fun open() = fetchValidatedCachePayload(false, { calls++; "cards" },
            { disk?.let { OfflineCache.CacheResult(it, true, 12) } }, { disk = it }, { it == "cards" }, tryNetworkOnMiss = true)
        assertEquals(false, open()?.isFromCache)
        assertEquals(true, open()?.isFromCache)
        assertEquals(1, calls)
    }
}
