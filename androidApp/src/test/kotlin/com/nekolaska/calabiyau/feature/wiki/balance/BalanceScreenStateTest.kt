package com.nekolaska.calabiyau.feature.wiki.balance

import com.nekolaska.calabiyau.feature.wiki.balance.model.*
import data.ApiResult
import kotlinx.coroutines.*
import kotlin.test.*

class BalanceScreenStateTest {
    private fun settings(name: String) = BalanceSettings(listOf(FilterOption(name, name)), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    private fun query(name: String) = BalanceDataQuery(name, "-255", listOf("-255"), "S8", "0")

    @Test fun olderSettingsCannotOverwriteNewerRequest() = runBlocking {
        val old = CompletableDeferred<ApiResult<BalanceSettings>>()
        val state = BalanceScreenState(fetchSettings = { force -> if (force) ApiResult.Success(settings("new")) else old.await() })
        val job = launch(start = CoroutineStart.UNDISPATCHED) { state.loadSettings(false) }
        state.loadSettings(true)
        old.complete(ApiResult.Success(settings("old")))
        job.join()
        assertEquals("new", state.settings?.modes?.single()?.code)
        assertFalse(state.isLoadingSettings)
    }

    @Test fun aFailedReadDoesNotDestroyGoodSettingsOrRequestDataAutomatically() = runBlocking {
        var calls = 0
        var fail = false
        val settingsFailure = ApiResult.Error("offline")
        val ranking = BalanceResult(emptyList(), emptyList())
        val state = BalanceScreenState(
            fetchSettings = { if (fail) settingsFailure else ApiResult.Success(settings("ok")) },
            fetchData = {
                calls++
                ApiResult.Success(ranking)
            }
        )
        state.loadSettings(false)
        fail = true
        state.loadSettings(true)
        assertEquals("ok", state.settings?.modes?.single()?.code)
        assertSame(settingsFailure, state.settingsError)
        assertEquals(0, calls)
        state.loadData(query("applied"))
        assertEquals(1, calls)
        assertSame(ranking, state.result)
        assertSame(settingsFailure, state.settingsError)
    }

    @Test fun openingOnCachedSettingsStillShowsTheRevalidationFailure() = runBlocking {
        val lastSettings = settings("old")
        val revalidated = CompletableDeferred<ApiResult<BalanceSettings>>()
        var fresh = false
        val state = BalanceScreenState(fetchSettings = {
            if (fresh) revalidated.await() else ApiResult.Success(lastSettings, isOffline = true)
        })
        assertSame(lastSettings, state.loadSettings(false))
        val failure = assertNotNull(state.settingsError)

        fresh = true
        val retry = async(start = CoroutineStart.UNDISPATCHED) { state.loadSettings(true) }
        assertTrue(state.isLoadingSettings)
        assertSame(lastSettings, state.settings)
        assertSame(failure, state.settingsError)
        revalidated.complete(ApiResult.Success(settings("new")))
        assertEquals("new", retry.await()?.modes?.single()?.code)
        assertNull(state.settingsError)
    }

    @Test fun clearingQueryInvalidatesAnOlderInFlightResult() = runBlocking {
        val pending = CompletableDeferred<ApiResult<BalanceResult>>()
        val state = BalanceScreenState(fetchData = { pending.await() })
        val job = launch(start = CoroutineStart.UNDISPATCHED) { state.loadData(query("old")) }
        state.loadData(null)
        pending.complete(ApiResult.Success(BalanceResult(emptyList(), emptyList())))
        job.join()
        assertNull(state.result)
        assertFalse(state.isLoadingData)
    }

    @Test fun cancellationResetsBusyStateWithoutBecomingAnError() = runBlocking {
        val state = BalanceScreenState(fetchData = { throw CancellationException("closed") })
        assertFailsWith<CancellationException> { state.loadData(query("x")) }
        assertFalse(state.isLoadingData)
        assertNull(state.dataError)
    }

    @Test fun failedManualRefreshKeepsOnlyTheResultForItsOwnQuery() = runBlocking {
        val data = BalanceResult(emptyList(), emptyList())
        val failure = ApiResult.Error("offline")
        val calls = mutableListOf<Boolean>()
        val applied = query("applied")
        val other = query("other")
        val state = BalanceScreenState(fetchRanking = { query, refresh ->
            calls += refresh
            if (query == applied && !refresh) ApiResult.Success(data) else failure
        })

        state.loadData(applied)
        state.loadData(applied, forceRefresh = true)
        assertSame(data, state.resultFor(applied))
        assertSame(failure, state.dataErrorFor(applied))
        assertNull(state.resultFor(other))
        assertNull(state.dataErrorFor(other))

        state.loadData(other)
        assertNull(state.resultFor(applied))
        assertSame(failure, state.dataErrorFor(other))
        assertEquals(listOf(false, true, false), calls)
    }

    @Test fun rankingRetryKeepsThePreviousFailureAndResultUntilItSucceeds() = runBlocking {
        val hero = HeroBalanceData(101, "米雪儿", 49.0, null, null, null, null)
        val original = BalanceResult(emptyList(), listOf(hero))
        val updated = original.copy(defenders = listOf(hero.copy(winRate = 50.0)))
        val failure = ApiResult.Error("请求超时")
        val refreshed = CompletableDeferred<ApiResult<BalanceResult>>()
        var calls = 0
        val state = BalanceScreenState(fetchData = {
            when (calls++) {
                0 -> ApiResult.Success(original)
                1 -> failure
                else -> refreshed.await()
            }
        })
        val query = query("applied")
        state.loadData(query)
        state.loadData(query, forceRefresh = true)
        val retry = launch(start = CoroutineStart.UNDISPATCHED) { state.loadData(query, forceRefresh = true) }
        assertTrue(state.isLoadingData)
        assertSame(original, state.resultFor(query))
        assertSame(failure, state.dataErrorFor(query))

        refreshed.complete(ApiResult.Success(updated))
        retry.join()
        assertSame(updated, state.resultFor(query))
        assertNull(state.dataErrorFor(query))
    }

    @Test fun matchingRankingAndTrendShareRefreshesWithoutRequestingAgainOrUpdatingComparisons() = runBlocking {
        val query = query("applied").copy(season = "18")
        val scope = query.trendScope()
        val window = listOf(FilterOption("18", "S18"))
        val hero = HeroBalanceData(101, "米雪儿", 46.81, null, null, null, null)
        val initial = BalanceResult(emptyList(), listOf(hero))
        val rankingUpdate = initial.copy(defenders = listOf(hero.copy(winRate = 47.0)))
        val trendUpdate = initial.copy(defenders = listOf(hero.copy(winRate = 48.0)))
        val rankingRequests = mutableListOf<Pair<BalanceDataQuery, Boolean>>()
        val trendRequests = mutableListOf<Pair<BalanceDataQuery, Boolean>>()
        val state = BalanceScreenState(
            fetchRanking = { request, refresh ->
                rankingRequests += request to refresh
                ApiResult.Success(if (refresh) rankingUpdate else initial)
            },
            trend = BalanceTrendState.withSeasonLoader { request, refresh ->
                trendRequests += request to refresh
                ApiResult.Success(if (refresh) trendUpdate else initial)
            }
        )

        state.loadData(query)
        state.loadTrend(scope, window)
        state.loadData(query, forceRefresh = true)
        assertSame(rankingUpdate, state.trend.seasonsFor(scope).getValue("18").data)
        state.loadTrend(scope, window)
        assertEquals(listOf(query to false), trendRequests)

        state.trend.requestRefresh()
        state.loadTrend(scope, window)
        assertSame(trendUpdate, state.resultFor(query))
        assertEquals(listOf(query to false, query to true), rankingRequests)

        val compare = query.copy(compareSeason = "17")
        state.loadData(compare, forceRefresh = true)
        assertSame(trendUpdate, state.trend.seasonsFor(scope).getValue("18").data)
        state.trend.requestRefresh()
        state.loadTrend(scope, window)
        assertSame(rankingUpdate, state.resultFor(compare))
    }

    @Test fun malformedComparisonKeepsValidPrimaryAndOnlyTheMatchingLastBaseline() = runBlocking {
        val hero = HeroBalanceData(101, "米雪儿", 49.0, null, null, null, null)
        val baseline = CompareSideData(emptyMap(), mapOf(101 to hero))
        val valid = BalanceResult(emptyList(), listOf(hero), baseline)
        val partial = BalanceResult(emptyList(), listOf(hero.copy(winRate = 50.0)), comparisonMalformed = true)
        val state = BalanceScreenState(fetchRanking = { _, refresh -> ApiResult.Success(if (refresh) partial else valid) })
        val query = query("applied").copy(compareSeason = "17")

        state.loadData(query)
        state.loadData(query, forceRefresh = true)
        assertEquals(partial.copy(compareData = baseline), state.resultFor(query))
        val other = query.copy(compareSeason = "16")
        state.loadData(other, forceRefresh = true)
        assertSame(partial, state.resultFor(other))
    }

    @Test fun aResultThatArrivesBeforeTheNextEffectStartsDoesNotPublish() = runBlocking {
        val pending = CompletableDeferred<ApiResult<BalanceResult>>()
        var current = true
        val state = BalanceScreenState(fetchData = { pending.await() })
        val job = launch(start = CoroutineStart.UNDISPATCHED) { state.loadData(query("old")) { current } }
        current = false
        pending.complete(ApiResult.Success(BalanceResult(emptyList(), emptyList())))
        job.join()
        assertNull(state.result)
        assertFalse(state.isLoadingData)
    }
}
