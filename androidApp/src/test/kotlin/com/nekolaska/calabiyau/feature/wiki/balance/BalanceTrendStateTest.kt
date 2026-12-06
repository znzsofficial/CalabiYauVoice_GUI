package com.nekolaska.calabiyau.feature.wiki.balance

import com.nekolaska.calabiyau.core.usage.BalanceTrendLoadOutcome
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceResult
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceSettings
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData
import com.nekolaska.calabiyau.feature.wiki.balance.parser.BalanceDataParsers
import data.ApiResult
import data.SharedJson
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BalanceTrendStateTest {
    private val scope = BalanceDataQuery("5", "2", listOf("3", "4"), "0", "0")
    private fun character(code: String, name: String) = CharacterMeta(code, name, "", 0, "")
    private fun season(code: Int) = FilterOption(code.toString(), "S$code")
    private fun settings(seasons: List<FilterOption>) = BalanceSettings(
        modes = emptyList(), maps = emptyList(), ranks = emptyList(), seasons = seasons,
        positions = emptyList(), characters = emptyList()
    )

    @Test
    fun trendUsageWaitsForPendingSeasonsUnlessThereIsAlreadyAChart() {
        val seasons = listOf(season(17), season(18))
        val empty = BalanceTrendSeason(BalanceResult(emptyList(), emptyList()))
        val firstSeason = mapOf("18" to empty)
        assertNull(balanceTrendLoadOutcome(seasons, firstSeason, isLoading = true, hasChart = false, selectionCleared = false))
        assertNull(balanceTrendLoadOutcome(seasons, firstSeason, isLoading = false, hasChart = false, selectionCleared = false))
        assertEquals(
            BalanceTrendLoadOutcome.READY,
            balanceTrendLoadOutcome(seasons, firstSeason, isLoading = true, hasChart = true, selectionCleared = false)
        )
    }

    @Test
    fun trendUsageSeparatesMissingChartFromFailedLoadsAndExplicitlyClearedSelection() {
        val seasons = listOf(season(17), season(18))
        val empty = BalanceTrendSeason(BalanceResult(emptyList(), emptyList()))
        val completed = mapOf("17" to empty, "18" to empty)
        val partialFailure = completed + ("17" to BalanceTrendSeason(null, error = ApiResult.Error("超时")))
        fun outcome(results: Map<String, BalanceTrendSeason>, hasChart: Boolean = false, selectionCleared: Boolean = false) =
            balanceTrendLoadOutcome(seasons, results, isLoading = false, hasChart, selectionCleared)

        assertEquals(BalanceTrendLoadOutcome.EMPTY, outcome(completed))
        assertEquals(BalanceTrendLoadOutcome.FAILED, outcome(partialFailure))
        assertEquals(BalanceTrendLoadOutcome.READY, outcome(partialFailure, hasChart = true))
        assertNull(outcome(completed, selectionCleared = true))
    }

    @Test
    fun resolvesOnlyExactNamesAndVerifiedAliases() {
        val characters = listOf(
            character("101", "米雪儿"), character("105", "奥黛丽"), character("107", "玛德蕾娜"),
            character("205", "加拉蒂亚"), character("130", "汐")
        )
        assertEquals(101, resolveBalanceTrendHeroId("米雪儿·李", characters))
        assertEquals(105, resolveBalanceTrendHeroId("奥黛丽·格罗夫", characters))
        assertEquals(107, resolveBalanceTrendHeroId("玛德蕾娜·利里", characters))
        assertEquals(205, resolveBalanceTrendHeroId("加拉蒂亚·利里", characters))
        assertEquals(130, resolveBalanceTrendHeroId("汐", characters))
        assertNull(resolveBalanceTrendHeroId("奥黛丽·利里", characters))
        assertNull(resolveBalanceTrendHeroId("加拉蒂", characters))
        assertNull(resolveBalanceTrendHeroId("米雪儿·李二世", characters))
        assertNull(resolveBalanceTrendHeroId("莉莉丝", characters))
    }

    @Test
    fun refusesAmbiguousNamesAndCodes() {
        val michelle = character("101", "米雪儿")
        assertNull(resolveBalanceTrendHeroId("米雪儿·李", listOf(michelle, character("900", "米雪儿·李"))))
        assertNull(resolveBalanceTrendHeroId("米雪儿·李", listOf(michelle, character("0101", "其他角色"))))
        assertNull(resolveBalanceTrendHeroId("米雪儿·李", listOf(michelle.copy(code = "0"))))
        assertNull(resolveBalanceTrendHeroId("米雪儿·李", listOf(michelle.copy(code = "invalid"))))
    }

    @Test
    fun selectedResultOnlyHeroStaysNamedAndRemovableInItsSlotAfterChangingScope() {
        val initial = BalanceTrendHero(101, "米雪儿")
        val resultOnly = BalanceTrendHero(999, "仅旧范围有数据")
        val other = BalanceTrendHero(104, "明")
        val selected = BalanceTrendSelection().withDefault(initial).toggle(resultOnly).toggle(initial)
        val restored = assertNotNull(BalanceTrendSelection.restore(selected.savedValues()))

        assertEquals(listOf(null, resultOnly, null, null), restored.slots)
        assertEquals(mapOf(resultOnly.id to resultOnly.name), restored.candidateNames(emptyMap()))
        val newNames = mapOf(other.id to other.name)
        assertEquals(newNames + (resultOnly.id to resultOnly.name), restored.candidateNames(newNames))
        assertEquals(restored, restored.withDefault(other))

        val cleared = restored.toggle(resultOnly)
        val restoredEmpty = assertNotNull(BalanceTrendSelection.restore(cleared.savedValues()))
        assertEquals(List(MAX_TREND_HEROES) { null }, restoredEmpty.slots)
        assertEquals(newNames, restoredEmpty.candidateNames(newNames))
        assertEquals(restoredEmpty, restoredEmpty.withDefault(other))
    }

    @Test
    fun decemberWikiTitlesMatchAllOfficialCharacterCodes() {
        val path = System.getenv("WIKI_DEC02_AUDIT_DIR")
        assumeTrue("Set WIKI_DEC02_AUDIT_DIR to the December 2 captures", !path.isNullOrBlank())
        val directory = File(checkNotNull(path))
        val settings = BalanceDataParsers.parseSettings(directory.resolve("balance-settings.json").readText())
        val titles = SharedJson.parseToJsonElement(directory.resolve("contrib.json").readText()).jsonArray
            .map { it.jsonObject }
            .filter { it.getValue("revid").jsonPrimitive.int in 121565..121588 }
            .map { it.getValue("title").jsonPrimitive.content }
        assertEquals(24, titles.distinct().size)
        val codes = titles.associateWith { assertNotNull(resolveBalanceTrendHeroId(it, settings.characters), it) }
        assertEquals(settings.characters.map { it.code.toInt() }.toSet(), codes.values.toSet())
        assertEquals(101, codes["米雪儿·李"])
        assertEquals(105, codes["奥黛丽·格罗夫"])
        assertEquals(107, codes["玛德蕾娜·利里"])
        assertEquals(205, codes["加拉蒂亚·利里"])
    }

    @Test
    fun retriesOnlyFailedSeasonsAndPreservesLoadedPointsWithoutReadingSettings() = runBlocking {
        val requests = mutableListOf<BalanceDataQuery>()
        val settingsRequests = mutableListOf<Boolean>()
        var fail = true
        val trend = BalanceTrendState { query ->
            requests += query
            when {
                query.season == "17" && fail -> ApiResult.Error("超时")
                query.season == "16" && fail -> awaitCancellation()
                else -> ApiResult.Success(BalanceResult(emptyList(), emptyList()))
            }
        }
        val screen = BalanceScreenState(
            fetchSettings = { force ->
                settingsRequests += force
                ApiResult.Success(settings((18 downTo 16).map(::season)))
            },
            trend = trend
        )
        screen.loadSettings(force = false)
        // S16 was interrupted; the explicit retry only targets the failure in S17.
        val seasons = selectTrendSeasons(screen.trendSeasonOptions)
        val initial = launch(start = CoroutineStart.UNDISPATCHED) { screen.trend.load(scope, seasons) }
        initial.cancelAndJoin()
        val first = trend.seasonsFor(scope).getValue("18")
        assertTrue(trend.seasonsFor(scope).getValue("17").failed)

        fail = false
        screen.trend.requestFailedRetry()
        screen.trend.load(scope, seasons)
        assertSame(first, trend.seasonsFor(scope)["18"])
        assertFalse(trend.seasonsFor(scope).getValue("17").failed)
        assertNull(trend.seasonsFor(scope)["16"])

        screen.trend.requestFailedRetry()
        screen.trend.load(scope, seasons)
        assertEquals(listOf(false), settingsRequests)
        assertEquals(listOf("18", "17", "16", "17").map { scope.copy(season = it) }, requests)
    }

    @Test
    fun aLongerHistoricalRangeLoadsOnlyNewSeasonsAndReusesTheOverlap() = runBlocking {
        val requests = mutableListOf<String>()
        val trend = BalanceTrendState { query ->
            requests += query.season
            ApiResult.Success(BalanceResult(emptyList(), emptyList()))
        }
        val catalog = (18 downTo 1).filterNot { it == 9 }.map(::season) + season(0)
        val screen = BalanceScreenState(fetchSettings = { ApiResult.Success(settings(catalog)) }, trend = trend)
        screen.loadSettings(force = false)
        val options = screen.trendSeasonOptions
        trend.load(scope, selectTrendSeasons(options))
        val latest = trend.seasonsFor(scope).getValue("18")

        val expanded = selectTrendSeasons(options, 8..18)
        assertEquals((8..18).filterNot { it == 9 }.map(::season), expanded)
        trend.load(scope, expanded)
        assertEquals((18 downTo 8).filterNot { it == 9 }.map(Int::toString), requests)
        assertSame(latest, trend.seasonsFor(scope).getValue("18"))

        trend.load(scope, selectTrendSeasons(options, 12..12))
        assertEquals(setOf("12"), trend.seasonsFor(scope).keys)
        assertEquals(10, requests.size)
    }

    @Test
    fun unsuccessfulRefreshKeepsPreviouslyLoadedSeason() = runBlocking {
        val options = listOf(season(18))
        val data = BalanceResult(emptyList(), emptyList())
        val failure = ApiResult.Error("超时")
        var fail = false
        val state = BalanceTrendState { if (fail) failure else ApiResult.Success(data) }
        state.load(scope, options)
        fail = true
        state.requestRefresh()
        assertSame(data, state.seasonsFor(scope).getValue("18").data)
        state.load(scope, options)
        assertSame(data, state.seasonsFor(scope).getValue("18").data)
        assertSame(failure, state.seasonsFor(scope).getValue("18").error)
    }

    @Test
    fun onlyExplicitRefreshAndFailedRetryBypassTheSharedResponseCache() = runBlocking {
        val calls = mutableListOf<Pair<String, Boolean>>()
        val data = BalanceResult(emptyList(), emptyList())
        var fail = false
        val state = BalanceTrendState.withSeasonLoader { query, refresh ->
            assertEquals("0", query.compareSeason)
            calls += query.season to refresh
            if (fail && query.season == "17") ApiResult.Error("超时") else ApiResult.Success(data)
        }
        val initial = listOf(season(18))
        val expanded = (17..18).map(::season)
        state.load(scope, initial)
        state.load(scope, expanded)
        fail = true
        state.requestRefresh()
        state.load(scope, expanded)
        fail = false
        state.requestFailedRetry()
        state.load(scope, expanded)

        assertEquals(listOf("18" to false, "17" to false, "18" to true, "17" to true, "17" to true), calls)
    }

    @Test
    fun trendRefreshRetainsSettingsOnFailureAndKeepsOverlapWhenLatestSixShift() = runBlocking {
        val original = settings((18 downTo 12).map(::season) + season(0))
        val updated = original.copy(seasons = listOf(season(19)) + original.seasons)
        val settingsRequests = mutableListOf<Boolean>()
        val firstRefresh = CompletableDeferred<ApiResult<BalanceSettings>>()
        val requests = mutableListOf<BalanceDataQuery>()
        val newSeason = CompletableDeferred<ApiResult<BalanceResult>>()
        val data = BalanceResult(emptyList(), emptyList())
        val trend = BalanceTrendState { query ->
            requests += query
            when {
                query.season == "19" -> newSeason.await()
                query.season == "17" && !settingsRequests.last() -> ApiResult.Error("超时")
                else -> ApiResult.Success(data)
            }
        }
        val screen = BalanceScreenState(
            fetchSettings = { force ->
                settingsRequests += force
                when (settingsRequests.size) {
                    1 -> ApiResult.Success(original)
                    2 -> firstRefresh.await()
                    else -> ApiResult.Success(updated)
                }
            },
            trend = trend
        )
        screen.loadSettings(force = false)
        assertEquals((13..18).map(::season), selectTrendSeasons(screen.trendSeasonOptions))
        trend.load(scope, selectTrendSeasons(screen.trendSeasonOptions))
        val loaded = trend.seasonsFor(scope)
        val trigger = trend.loadTrigger

        val validation = async(start = CoroutineStart.UNDISPATCHED) { screen.refreshTrendSettings() }
        assertTrue(screen.isLoadingSettings)
        assertSame(original, screen.settings)
        assertEquals(loaded, trend.seasonsFor(scope))
        firstRefresh.complete(ApiResult.Error("超时"))
        assertNull(validation.await())
        assertSame(original, screen.settings)
        assertNotNull(screen.settingsError)
        assertEquals((13..18).map(::season), selectTrendSeasons(screen.trendSeasonOptions))
        assertEquals(trigger, trend.loadTrigger)
        assertEquals(loaded, trend.seasonsFor(scope))

        assertSame(updated, screen.refreshTrendSettings())
        assertNull(screen.settingsError)
        val refreshed = selectTrendSeasons(screen.trendSeasonOptions)
        assertEquals((14..19).map(::season), refreshed)
        assertEquals((12..15).map(::season), selectTrendSeasons(screen.trendSeasonOptions, 12..15))
        assertEquals(trigger + 1, trend.loadTrigger)
        val reload = launch(start = CoroutineStart.UNDISPATCHED) { trend.load(scope, refreshed) }
        assertTrue(trend.isLoading)
        assertEquals("19", requests.last().season)
        val overlap = trend.seasonsFor(scope)
        assertEquals((14..18).map(Int::toString).toSet(), overlap.keys)
        overlap.forEach { (code, entry) -> assertSame(loaded[code], entry) }
        newSeason.complete(ApiResult.Success(data))
        reload.join()

        assertEquals((14..19).map(Int::toString).toSet(), trend.seasonsFor(scope).keys)
        assertFalse(trend.seasonsFor(scope).getValue("17").failed)
        assertEquals(listOf(false, true, true), settingsRequests)
        assertEquals(((18 downTo 13).toList() + (19 downTo 14)).map { scope.copy(season = it.toString()) }, requests)
    }

    @Test
    fun lateSameScopeResponseCannotReplaceNewerPointOrClearItsLoadingState() = runBlocking {
        val late = CompletableDeferred<ApiResult<BalanceResult>>()
        val remaining = CompletableDeferred<ApiResult<BalanceResult>>()
        val oldData = BalanceResult(emptyList(), emptyList())
        val fresh = oldData.copy(defenders = listOf(HeroBalanceData(101, "米雪儿", 47.0, 12.0, 1.0, 200.0, 220.0)))
        var startedNewest = false
        val trend = BalanceTrendState { query ->
            when {
                query.season == "17" -> remaining.await()
                startedNewest -> ApiResult.Success(fresh)
                else -> {
                    startedNewest = true
                    late.await()
                }
            }
        }
        val old = launch(start = CoroutineStart.UNDISPATCHED) { trend.load(scope, listOf(season(18))) }
        trend.requestRefresh()
        val newer = launch(start = CoroutineStart.UNDISPATCHED) { trend.load(scope, (17..18).map(::season)) }
        late.complete(ApiResult.Success(oldData))
        old.join()

        assertSame(fresh, trend.seasonsFor(scope).getValue("18").data)
        assertTrue(trend.isLoading)
        remaining.complete(ApiResult.Success(fresh))
        newer.join()
        assertFalse(trend.isLoading)
    }

    @Test
    fun cancelledBatchDoesNotPublishAndChangedScopeHidesOldPoints() = runBlocking {
        val late = CompletableDeferred<ApiResult<BalanceResult>>()
        val oldData = BalanceResult(emptyList(), emptyList())
        val fresh = oldData.copy(defenders = listOf(HeroBalanceData(104, "明", 49.0, 15.0, 1.0, 250.0, 240.0)))
        val newScope = scope.copy(map = "3")
        val trend = BalanceTrendState { query ->
            when {
                query.map == newScope.map -> ApiResult.Success(fresh)
                query.season == "18" -> ApiResult.Success(oldData)
                else -> withContext(NonCancellable) { late.await() }
            }
        }
        val options = (17..18).map(::season)
        val old = launch(start = CoroutineStart.UNDISPATCHED) { trend.load(scope, options) }
        old.cancel()
        late.complete(ApiResult.Success(oldData))
        old.join()
        assertEquals(setOf("18"), trend.seasonsFor(scope).keys)
        assertFalse(trend.isLoading)

        assertTrue(trend.seasonsFor(newScope).isEmpty())
        trend.load(newScope, options)
        assertTrue(trend.seasonsFor(scope).isEmpty())
        assertSame(fresh, trend.seasonsFor(newScope).getValue("18").data)
        assertSame(fresh, trend.seasonsFor(newScope).getValue("17").data)
        assertFalse(trend.isLoading)
    }

    @Test
    fun chartTicksUseReadableStepsAndKeepFlatOrZeroSeriesInRange() {
        val winRate = BalanceTrendScale.fromValues(listOf(43.41, 49.06, 50.03), BalanceMetric.WIN_RATE.displayStep)
        assertEquals(listOf(52.0, 50.0, 48.0, 46.0, 44.0, 42.0), winRate.ticks)
        assertEquals(0.5f, winRate.fraction(47.0))

        val flat = BalanceTrendScale.fromValues(listOf(0.0, 0.0), BalanceMetric.KD.displayStep)
        assertEquals(1f, flat.fraction(0.0))
        assertTrue(flat.ticks.first() > flat.ticks.last())
        assertEquals(flat.ticks.size, flat.ticks.map(BalanceMetric.KD::format).distinct().size)
        assertEquals(50.0, BalanceMetric.WIN_RATE.referenceBaseline)
        assertEquals(1.0, BalanceMetric.KD.referenceBaseline)
        assertNull(BalanceMetric.DAMAGE.referenceBaseline)
    }

    @Test
    fun distinguishesRealZeroMissingMetricAndEmptyRoleRow() {
        val heroes = BalanceDataParsers.parseBalanceResult(
            """{"jData":{"iRet":0,"data1":{"side2":[
                {"id":101,"heroName":"米雪儿","winRate":0,"selectRate":20,"score":230},
                {"id":102,"heroName":"无数据","winRate":0,"selectRate":0,"kd":0,"damageAve":0,"score":0},
                {"id":103,"heroName":"部分指标","winRate":0,"selectRate":null,"kd":{},"damageAve":"NaN","score":0}
            ]}}}"""
        ).defenders
        val (played, placeholder, partial) = heroes
        assertEquals(0.0, played.valueFor(BalanceMetric.WIN_RATE, "18"))
        assertNull(played.valueFor(BalanceMetric.KD, "18"))
        assertNull(played.valueFor(BalanceMetric.SCORE, "7"))
        assertEquals(230.0, played.valueFor(BalanceMetric.SCORE, "18"))
        assertTrue(placeholder.isPlaceholder)
        assertNull(placeholder.valueFor(BalanceMetric.WIN_RATE, "18"))
        assertEquals(0.0, partial.valueFor(BalanceMetric.WIN_RATE, "18"))
        assertNull(partial.valueFor(BalanceMetric.SELECT_RATE, "18"))
        assertNull(partial.valueFor(BalanceMetric.KD, "18"))
        assertNull(partial.valueFor(BalanceMetric.DAMAGE, "18"))
        assertEquals(0.0, partial.valueFor(BalanceMetric.SCORE, "18"))
        assertNull(partial.valueFor(BalanceMetric.SCORE, "7"))
    }
}
