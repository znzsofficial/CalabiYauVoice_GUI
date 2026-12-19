package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.runtime.mutableStateOf
import com.nekolaska.calabiyau.feature.wiki.balance.model.*
import data.ApiResult
import kotlinx.coroutines.*
import kotlin.test.*

class BalanceScreenRequestsTest {
    private fun catalog(vararg seasons: String) = BalanceSettings(
        modes = listOf(FilterOption("mode", "Mode")), maps = emptyList(), ranks = emptyList(),
        seasons = seasons.map { FilterOption(it, "S$it") }, positions = emptyList(), characters = emptyList()
    )

    private val result = BalanceResult(emptyList(), emptyList())
    private suspend fun BalanceScreenState.start() = runSettings(assertNotNull(settingsRequest))

    @Test fun restoredDraftAndDisplayEditsDoNotChangeTheRequestUntilConfirmed() = runBlocking {
        val applied = BalanceFilterCodes(mode = "mode", season = "18")
        val saved = BalanceFilterState(applied, draft = applied.copy(season = "17"))
        val filters = mutableStateOf(assertNotNull(BalanceFilterState.restore(saved.savedValues())))
        val calls = mutableListOf<String>()
        val state = BalanceScreenState(
            savedFilters = filters, fetchSettings = { ApiResult.Success(catalog("18", "17")) },
            fetchData = { calls += it.season; ApiResult.Success(result) }
        )
        assertNull(state.rankingRequest)
        state.start()
        val first = assertNotNull(state.rankingRequest)
        state.runRanking(first)
        state.cancelDraft()
        state.selectSide(true)
        state.sortBy(BalanceMetric.WIN_RATE)
        state.openFilters()
        state.applyDraft()
        state.openFilters()
        state.changeDraft(applied.copy(season = "17"))
        assertEquals(first, state.rankingRequest)
        state.applyDraft()
        assertEquals("17", filters.value.applied.season)
        state.runRanking(assertNotNull(state.rankingRequest))
        assertEquals(listOf("18", "17"), calls)
    }

    @Test fun refreshHandsOffExactlyOneForcedPostToReconciledQuery() = runBlocking {
        val settingsCalls = mutableListOf<Boolean>()
        val posts = mutableListOf<Pair<String, Boolean>>()
        val state = BalanceScreenState(
            fetchSettings = { force ->
                settingsCalls += force
                ApiResult.Success(catalog(if (force) "19" else "18"))
            },
            fetchRanking = { query, force -> posts += query.season to force; ApiResult.Success(result) }
        )
        state.start()
        state.runRanking(assertNotNull(state.rankingRequest))
        state.refreshCurrentTab()
        val refresh = assertNotNull(state.rankingRequest)
        state.refreshCurrentTab()
        assertEquals(refresh, state.rankingRequest)
        state.runRanking(refresh)
        assertTrue(state.isRefreshing)
        assertEquals(1, posts.size)
        state.runRanking(refresh)
        state.runRanking(assertNotNull(state.rankingRequest))
        state.selectTab(true)
        state.selectTab(false)
        state.runRanking(assertNotNull(state.rankingRequest))
        assertEquals(listOf(false, true), settingsCalls)
        assertEquals(listOf("18" to false, "19" to true), posts)
        assertFalse(state.isRefreshing)
    }

    @Test fun leavingAndReturningBeforeRecompositionInvalidatesLateRefresh() = runBlocking {
        val pending = CompletableDeferred<ApiResult<BalanceSettings>>()
        val state = BalanceScreenState(
            fetchSettings = { if (it) pending.await() else ApiResult.Success(catalog("18")) },
            fetchRanking = { _, force -> assertFalse(force); ApiResult.Success(result) }
        )
        state.start()
        state.runRanking(assertNotNull(state.rankingRequest))
        state.refreshCurrentTab()
        val old = assertNotNull(state.rankingRequest)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { state.runRanking(old) }
        state.selectTab(true)
        state.selectTab(false)
        pending.complete(ApiResult.Success(catalog("19")))
        job.join()
        assertNotEquals(old, state.rankingRequest)
        assertEquals("18", state.settings?.seasons?.single()?.code)
        assertSame(result, state.resultFor(state.selection.query))
        assertFalse(state.isRefreshing)
    }

    @Test fun reapplyingOriginalSeasonRejectsLatePostEvenBeforeNextLoadStarts() = runBlocking {
        val pending = CompletableDeferred<ApiResult<BalanceResult>>()
        val state = BalanceScreenState(
            fetchSettings = { ApiResult.Success(catalog("18", "17")) },
            fetchData = { pending.await() }
        )
        state.start()
        val old = assertNotNull(state.rankingRequest)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { state.runRanking(old) }
        for (season in listOf("17", "18")) {
            state.openFilters()
            state.changeDraft(state.filters.applied.copy(season = season))
            state.applyDraft()
        }
        pending.complete(ApiResult.Success(result))
        job.join()
        assertEquals(old.query, state.selection.query)
        assertNotEquals(old, state.rankingRequest)
        assertNull(state.result)
        assertFalse(state.isRefreshing)
    }

    @Test fun cancelledRefreshReleasesBusyStateAndKeepsVerifiedRows() = runBlocking {
        val state = BalanceScreenState(
            fetchSettings = { ApiResult.Success(catalog("18")) },
            fetchRanking = { _, force -> if (force) throw CancellationException() else ApiResult.Success(result) }
        )
        state.start()
        state.runRanking(assertNotNull(state.rankingRequest))
        state.refreshCurrentTab()
        assertFailsWith<CancellationException> { state.runRanking(assertNotNull(state.rankingRequest)) }
        assertFalse(state.isRefreshing)
        assertNull(state.dataError)
        assertSame(result, state.resultFor(state.selection.query))
    }

    @Test fun initialSettingsSurviveTabChangeAndTrendRetryOnlyRevalidatesFailedSeason() = runBlocking {
        val calls = mutableListOf<Pair<String, Boolean>>()
        val state = BalanceScreenState(
            fetchSettings = { force -> assertFalse(force); ApiResult.Success(catalog("18", "17")) },
            trend = BalanceTrendState.withSeasonLoader { query, force ->
                calls += query.season to force
                if (query.season == "17" && !force) ApiResult.Error("offline") else ApiResult.Success(result)
            }
        )
        val initial = state.settingsRequest
        state.selectTab(true)
        assertSame(initial, state.settingsRequest)
        state.start()
        assertNull(state.rankingRequest)
        val first = assertNotNull(state.trendRequest)
        state.runTrend(first)
        state.selectTab(true)
        state.selectSide(true)
        assertEquals(first, state.trendRequest)
        state.retryTrendFailures(retrySettings = false, retrySeasons = true)
        assertNull(state.settingsRequest)
        state.runTrend(assertNotNull(state.trendRequest))
        state.selectTab(false)
        state.selectTab(true)
        state.runTrend(assertNotNull(state.trendRequest))
        assertEquals(listOf("18" to false, "17" to false, "17" to true), calls)
    }
}
