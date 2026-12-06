package data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BalanceRequestCacheTest {
    @Test
    fun canonicalKeyTreatsRanksAsASetButKeepsBothSeasonRoles() {
        val key = BalanceQueryKey.of("5", "2", listOf("3", "1", "3"), "18", "17")
        assertEquals(listOf("1", "3"), key.ranks)
        assertEquals(key, BalanceQueryKey.of("5", "2", listOf("1", "3"), "18", "17"))
        assertNotEquals(key, BalanceQueryKey.of("5", "2", listOf("1", "3"), "17", "18"))
        assertNotEquals(key, BalanceQueryKey.of("5", "2", listOf("1", "3"), "18"))
        assertNotEquals(key, BalanceQueryKey.of("6", "2", listOf("1", "3"), "18", "17"))
        assertNotEquals(key, BalanceQueryKey.of("5", "3", listOf("1", "3"), "18", "17"))
        assertEquals(
            BalanceQueryKey.of("5", "-255", listOf("-255"), "18", "0"),
            BalanceQueryKey.of("5", "", emptyList(), "18", "")
        )
    }

    @Test
    fun explicitEmptyIsCachedButErrorsAreRetriedAndRefreshBypassesTheTtl(): Unit = runBlocking {
        var now = 0L
        val cache = BalanceRequestCache<String, BalanceResponse>(ttlMillis = 60L, nowMillis = { now })
        suspend fun read(force: Boolean = false, body: String) = cache.load("same", force) {
            try {
                ApiResult.Success(BalanceResponse.parse(body))
            } catch (e: IllegalStateException) {
                ApiResult.Error(e.message.orEmpty(), ErrorKind.PARSE)
            }
        }
        val missing = """{"jData":{"iRet":0,"data1":{}}}"""
        val empty = """{"jData":{"iRet":0,"data1":{"side1":[],"side2":[]}}}"""
        assertIs<ApiResult.Error>(read(body = missing))
        val first = assertIs<ApiResult.Success<BalanceResponse>>(read(body = empty))
        assertEquals(emptyList(), first.value.attackers)
        now = 59L
        assertSame(first, read(body = missing))
        assertIs<ApiResult.Error>(read(force = true, body = missing))
        assertSame(first, read(body = missing))
        now = 60L
        assertIs<ApiResult.Error>(read(body = missing))
        assertIs<ApiResult.Success<BalanceResponse>>(read(body = empty))
        assertIs<ApiResult.Error>(read(force = true, body = missing))
    }

    @Test
    fun partialRefreshReplacesPrimaryWithoutDiscardingOrMislabelingThePreviousComparison() = runBlocking {
        data class Seasons(val primary: Int, val comparison: Int?, val comparisonFailed: Boolean = false)
        val cache = BalanceRequestCache<String, Seasons>(
            nowMillis = { 0L },
            mergeSuccess = { next, old -> if (next.comparisonFailed) next.copy(comparison = old?.comparison) else next },
            isComplete = { !it.comparisonFailed }
        )
        val first = ApiResult.Success(Seasons(48, 40))
        assertSame(first, cache.load("same") { first })
        val next = cache.load("same", forceRefresh = true) { ApiResult.Success(Seasons(50, null, true)) }
        assertEquals(ApiResult.Success(Seasons(50, 40, true)), next)
        var reopenedReads = 0
        val reopened = cache.load("same") {
            reopenedReads++
            ApiResult.Error("offline")
        }
        assertEquals(1, reopenedReads)
        assertEquals(ApiResult.Success(Seasons(50, 40, true), isOffline = true), reopened)
        val other = ApiResult.Success(Seasons(52, null, true))
        assertEquals(other, cache.load("other") { other })
        val recovered = ApiResult.Success(Seasons(51, 45))
        assertSame(recovered, cache.load("same", forceRefresh = true) { recovered })
    }

    @Test
    fun lastGoodSettingsSurviveExpiryWithoutHidingManualRefreshFailure() = runBlocking {
        var now = 0L
        val cache = BalanceRequestCache<Unit, String>(
            maxEntries = 1, ttlMillis = 60L, nowMillis = { now }, reuseLastGoodOnError = true
        )
        val first = cache.load(Unit) { ApiResult.Success("old catalog") }
        val failure = ApiResult.Error("settings unavailable")
        now = 59L
        assertSame(first, cache.load(Unit) { error("settings are still fresh") })

        now = 60L
        assertEquals(ApiResult.Success("old catalog", isOffline = true, cacheAgeMs = 60), cache.load(Unit) { failure })
        assertSame(failure, cache.load(Unit, forceRefresh = true) { failure })
        now = 61L
        val replacement = cache.load(Unit) { ApiResult.Success("updated catalog") }
        assertEquals(ApiResult.Success("updated catalog"), replacement)
        assertSame(replacement, cache.load(Unit) { error("the new settings are still fresh") })

        cache.clear()
        assertSame(failure, cache.load(Unit) { failure })
    }

    @Test
    fun rankingAndTrendReuseASingleSeasonButComparisonsCacheSeparately() = runBlocking {
        val cache = BalanceRequestCache<BalanceQueryKey, String>()
        var reads = 0
        suspend fun read(ranks: List<String>, main: String, compare: String, force: Boolean = false) =
            cache.load(BalanceQueryKey.of("5", "206", ranks, main, compare), force) {
                ApiResult.Success("response ${++reads}")
            }

        val ranking = read(listOf("3", "1", "3"), "18", "0")
        assertSame(ranking, read(listOf("1", "3"), "18", "0"))
        assertEquals(ApiResult.Success("response 2"), read(listOf("1", "3"), "18", "17"))
        assertEquals(ApiResult.Success("response 3"), read(listOf("1", "3"), "17", "18"))
        val refreshed = read(listOf("3", "1"), "18", "0", force = true)
        assertEquals(ApiResult.Success("response 4"), refreshed)
        assertSame(refreshed, read(listOf("1", "3"), "18", "0"))
    }

    @Test
    fun boundsSuccessfulEntriesAndKeepsRecentlyReusedResults() = runBlocking {
        val cache = BalanceRequestCache<String, String>(maxEntries = 2)
        val first = cache.load("first") { ApiResult.Success("first") }
        cache.load("second") { ApiResult.Success("second") }
        assertSame(first, cache.load("first") { error("must reuse the fresh result") })
        cache.load("third") { ApiResult.Success("third") }

        assertSame(first, cache.load("first") { error("must keep the recently used entry") })
        assertEquals(ApiResult.Success("replacement"), cache.load("second") { ApiResult.Success("replacement") })
    }

    @Test
    fun cancellingTheFirstWaiterKeepsTheSharedCallAlive() = runBlocking {
        withTimeout(5_000) {
            val cache = BalanceRequestCache<String, String>()
            val started = CompletableDeferred<Unit>()
            val released = CompletableDeferred<String>()
            val response = ApiResult.Success("shared")
            val owner = async(start = CoroutineStart.UNDISPATCHED) {
                cache.load("a") {
                    started.complete(Unit)
                    assertEquals("go", released.await())
                    response
                }
            }
            started.await()
            val follower = async(start = CoroutineStart.UNDISPATCHED) {
                cache.load("a", forceRefresh = true) { error("must join the existing request") }
            }
            owner.cancelAndJoin()
            assertFalse(follower.isCompleted)
            released.complete("go")
            assertSame(response, follower.await())
            assertSame(response, cache.load("a") { error("must reuse the validated response") })
        }
    }

    @Test
    fun cancellingTheLastWaiterCancelsTheUnderlyingReadAndAllowsAReplacement() = runBlocking {
        withTimeout(5_000) {
            val cache = BalanceRequestCache<String, String>()
            val started = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            val owner = async(start = CoroutineStart.UNDISPATCHED) {
                cache.load("a") {
                    try {
                        started.complete(Unit)
                        awaitCancellation()
                    } finally {
                        cancelled.complete(Unit)
                    }
                }
            }
            started.await()
            val follower = async(start = CoroutineStart.UNDISPATCHED) {
                cache.load("a") { error("must join the existing request") }
            }
            follower.cancelAndJoin()
            assertFalse(cancelled.isCompleted)
            owner.cancelAndJoin()
            cancelled.await()

            assertEquals(ApiResult.Success("replacement"), cache.load("a") { ApiResult.Success("replacement") })
        }
    }

    @Test
    fun clearingDoesNotLetALateResponseReplaceTheNewCacheEntry() = runBlocking {
        withTimeout(5_000) {
            val cache = BalanceRequestCache<String, String>()
            val started = CompletableDeferred<Unit>()
            val released = CompletableDeferred<Unit>()
            val old = async {
                cache.load("a") {
                    started.complete(Unit)
                    released.await()
                    ApiResult.Success("old")
                }
            }
            started.await()
            cache.clear()
            val fresh = cache.load("a") { ApiResult.Success("new") }
            released.complete(Unit)
            assertEquals(ApiResult.Success("old"), old.await())
            assertSame(fresh, cache.load("a") { error("late response must not replace the entry") })
        }
    }
}
