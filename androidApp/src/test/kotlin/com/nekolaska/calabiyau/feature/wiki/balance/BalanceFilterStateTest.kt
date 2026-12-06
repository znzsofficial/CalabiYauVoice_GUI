package com.nekolaska.calabiyau.feature.wiki.balance

import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceSettings
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BalanceFilterStateTest {
    private val settings = BalanceSettings(
        modes = listOf(FilterOption("casual", "匹配"), FilterOption("ranked", "排位爆破")),
        maps = listOf(FilterOption("map-a", "地图甲"), FilterOption("map-b", "地图乙")),
        ranks = listOf(FilterOption("gold", "黄金"), FilterOption("diamond", "钻石")),
        seasons = listOf(FilterOption("18", "当前赛季"), FilterOption("17", "上个赛季"), FilterOption("7", "旧赛季")),
        positions = emptyList(),
        characters = emptyList()
    )
    private val chosen = BalanceFilterCodes("casual", "map-b", "17", "18", listOf("diamond"))

    @Test
    fun firstLoadUsesDefaultsAndRefreshPreservesValidCodesDespiteNewLabelsAndNewSeason() {
        assertEquals(
            BalanceFilterCodes(mode = "ranked", season = "18"),
            BalanceFilterState().reconcile(settings).applied
        )
        val state = BalanceFilterState(chosen, showAttackers = true, sortField = BalanceMetric.KD, sortOrder = BalanceSortOrder.ASC)
        val refreshed = settings.copy(
            modes = settings.modes.map { it.copy(name = "新名称 ${it.code}") },
            seasons = listOf(FilterOption("19", "新赛季")) + settings.seasons,
            maps = settings.maps.reversed()
        )
        assertEquals(state, state.reconcile(refreshed))
        assertEquals(chosen.queryOrNull(), state.reconcile(refreshed).applied.queryOrNull())
    }

    @Test
    fun savedStateRoundTripsAppliedDraftSideAndSortBeforeSettingsAreLoaded() {
        val state = BalanceFilterState(
            applied = chosen.copy(trendSeasonRange = 1..12),
            draft = chosen.copy(map = "map-a", ranks = listOf("gold", "diamond"), trendSeasonRange = 7..18),
            showAttackers = true,
            sortField = BalanceMetric.DAMAGE,
            sortOrder = BalanceSortOrder.ASC
        )
        val restored = assertNotNull(BalanceFilterState.restore(state.savedValues()))
        assertEquals(state, restored)
        assertEquals(state, restored.reconcile(settings))
        assertEquals(state.copy(draft = null), restored.cancelDraft())
        assertEquals(BalanceFilterState(), BalanceFilterState.restore(BalanceFilterState().savedValues()))
    }

    @Test
    fun restoresThePreviousFormatWithRankingSelectionsAndTheDefaultTrendRange() {
        val previous = listOf(
            "1", "true", "KD", "ASC", "true",
            "casual", "map-b", "17", "18", "1", "diamond",
            "ranked", "map-a", "7", "", "1", "gold"
        )
        assertEquals(
            BalanceFilterState(
                applied = chosen,
                draft = BalanceFilterCodes("ranked", "map-a", "7", null, listOf("gold")),
                showAttackers = true,
                sortField = BalanceMetric.KD,
                sortOrder = BalanceSortOrder.ASC
            ),
            BalanceFilterState.restore(previous)
        )
    }

    @Test
    fun applyingOrResettingATrendRangeKeepsTheRankingSeasons() {
        val original = BalanceFilterState(chosen)
        val edited = original.beginEditing(settings).changeDraft(chosen.copy(trendSeasonRange = 7..12), settings)
        assertNull(edited.applied.trendSeasonRange)
        assertEquals(original, edited.cancelDraft())

        val applied = edited.applyDraft(settings)
        assertEquals(7..12, applied.applied.trendSeasonRange)
        assertEquals(chosen.queryOrNull(), applied.applied.queryOrNull())

        val rankingReset = applied.beginEditing(settings).resetDraft(settings).applyDraft(settings)
        assertEquals(7..12, rankingReset.applied.trendSeasonRange)
        val trendReset = applied.beginEditing(settings).resetDraft(settings, forTrend = true).applyDraft(settings)
        assertNull(trendReset.applied.trendSeasonRange)
        assertEquals(chosen.season, trendReset.applied.season)
        assertEquals(chosen.compareSeason, trendReset.applied.compareSeason)
    }

    @Test
    fun invalidCodesAreCorrectedIndividuallyAndValidRanksAreDeduplicated() {
        val filters = BalanceFilterCodes("gone", "gone", "gone", "18", listOf("diamond", "gone", "gold", "diamond"))
        val corrected = BalanceFilterState(filters, draft = chosen.copy(compareSeason = "gone")).reconcile(settings)
        assertEquals(BalanceFilterCodes("ranked", null, "18", null, listOf("gold", "diamond")), corrected.applied)
        assertEquals(chosen.copy(compareSeason = null), corrected.draft)
        // Removing one option must not clear unrelated, still-valid conditions.
        val removed = BalanceFilterState(chosen).reconcile(settings.copy(maps = emptyList(), ranks = emptyList()))
        assertEquals(chosen.copy(map = null, ranks = emptyList()), removed.applied)
    }

    @Test
    fun missingMandatoryOptionsCannotProduceARequest() {
        val corrected = BalanceFilterState(chosen).reconcile(settings.copy(modes = emptyList(), seasons = emptyList()))
        assertNull(corrected.applied.queryOrNull())
        assertNull(corrected.applied.compareSeason)
        assertEquals(listOf("diamond"), corrected.applied.ranks)
        assertNull(BalanceFilterCodes().queryOrNull())
    }

    @Test
    fun dismissingOrResettingDraftDoesNotApplyChangesOrChangeDisplayState() {
        val original = BalanceFilterState(chosen, showAttackers = true, sortField = BalanceMetric.SCORE, sortOrder = BalanceSortOrder.ASC)
        val edited = original.beginEditing(settings).changeDraft(chosen.copy(season = "7", ranks = listOf("gold")), settings)
        assertEquals(original.applied, edited.applied)
        assertEquals(BalanceMetric.SCORE, edited.sortField)
        // All dismissal paths (cancel, outside click, system back, swipe) call cancelDraft.
        assertEquals(original, edited.cancelDraft())
        assertEquals(chosen, edited.cancelDraft().beginEditing(settings).draft)
        val reset = edited.resetDraft(settings)
        assertEquals(original.applied, reset.applied)
        assertEquals(BalanceFilterCodes(mode = "ranked", season = "18"), reset.draft)
        assertEquals(original, reset.cancelDraft())
        assertEquals(original.copy(applied = reset.draft!!), reset.applyDraft(settings))
    }

    @Test
    fun comparisonIsMutuallyExclusiveAndOldSeasonScoreIsCorrectedOnlyOnApply() {
        val original = BalanceFilterState(chosen, sortField = BalanceMetric.SCORE, sortOrder = BalanceSortOrder.ASC)
        val conflict = original.beginEditing(settings).changeDraft(chosen.copy(season = "18"), settings)
        assertNull(conflict.draft?.compareSeason)
        val applied = conflict.changeDraft(conflict.draft!!.copy(season = "7", compareSeason = "17"), settings).applyDraft(settings)
        assertEquals("17", applied.applied.compareSeason)
        assertEquals(BalanceMetric.WIN_RATE, applied.sortField)
        assertEquals(BalanceSortOrder.DESC, applied.sortOrder)
        assertNull(applied.draft)
        assertEquals(BalanceMetric.WIN_RATE, original.copy(applied = chosen.copy(season = "7")).reconcile(settings).sortField)
        assertEquals(original, original.reconcile(settings))
    }

    @Test
    fun rankingKeepsMeasuredZeroAndSortsUnavailableValuesLastInBothDirections() {
        val missing = HeroBalanceData(1, "缺胜率", null, 10.0, 1.0, 200.0, 120.0)
        val zero = missing.copy(id = 2, heroName = "零胜率", winRate = 0.0, kd = Double.NaN)
        val measured = missing.copy(id = 3, heroName = "有胜率", winRate = 50.0, kd = 0.8)
        val nonFinite = missing.copy(id = 4, heroName = "异常胜率", winRate = Double.POSITIVE_INFINITY, kd = 1.2)
        val placeholder = HeroBalanceData(5, "无比赛", 0.0, 0.0, 0.0, 0.0, 0.0)
        val statless = HeroBalanceData(6, "没有指标", null, null, null, null, null)
        val scoreOnly = statless.copy(id = 7, score = 230.0)
        val heroes = listOf(nonFinite, placeholder, zero, missing, measured, statless)
        val state = BalanceFilterState(applied = chosen)

        assertEquals(listOf(3, 2, 4, 1), state.rankHeroes(heroes).map { it.id })
        assertEquals(listOf(2, 3, 4, 1), state.copy(sortOrder = BalanceSortOrder.ASC).rankHeroes(heroes).map { it.id })
        assertEquals(listOf(4, 1, 3, 2), state.copy(sortField = BalanceMetric.KD).rankHeroes(heroes).map { it.id })
        assertEquals(listOf(scoreOnly), state.rankHeroes(listOf(scoreOnly)))
        assertTrue(state.copy(applied = chosen.copy(season = "7")).rankHeroes(listOf(scoreOnly)).isEmpty())
    }

    @Test
    fun batchDraftEditsProduceOneQueryChangeAndNeverIntermediateRequests() {
        var state = BalanceFilterState().reconcile(settings)
        val fake = FakeRequests()
        fake.observe(state)
        assertEquals(1, fake.requests.size)
        state = state.beginEditing(settings)
        fake.observe(state)
        val edits = listOf(
            state.draft!!.copy(mode = "casual"),
            chosen.copy(ranks = listOf("gold")),
            chosen.copy(ranks = listOf("diamond", "gold"))
        )
        edits.forEach { draft ->
            state = state.changeDraft(draft, settings)
            fake.observe(state)
        }
        assertEquals(1, fake.requests.size)
        state = state.applyDraft(settings)
        fake.observe(state)
        assertEquals(2, fake.requests.size)
        assertEquals(chosen.copy(ranks = listOf("gold", "diamond")).queryOrNull(), fake.requests.last())
        fake.observe(state.applyDraft(settings)) // Duplicate apply is inert once draft is closed.
        fake.observe(state.copy(showAttackers = true, sortField = BalanceMetric.KD))
        assertEquals(2, fake.requests.size)
        // Applying unchanged filters, including a different rank selection order, is also inert.
        fake.observe(state.beginEditing(settings).changeDraft(state.applied.copy(ranks = listOf("diamond", "gold")), settings).applyDraft(settings))
        assertEquals(2, fake.requests.size)
        fake.observe(state.beginEditing(settings).changeDraft(chosen, settings).cancelDraft())
        assertEquals(2, fake.requests.size)
    }

    @Test
    fun refreshHasOneExplicitReloadEvenWhenReconciliationChangesRequestCodes() {
        val original = BalanceFilterState(chosen)
        val fake = FakeRequests()
        fake.observe(original)
        fake.observe(original.reconcile(settings), retry = 1)
        assertEquals(2, fake.requests.size)
        val refreshed = original.reconcile(settings.copy(maps = emptyList()))
        fake.observe(refreshed, retry = 2)
        assertEquals(3, fake.requests.size)
        assertEquals("-255", fake.requests.last().map)
    }

    @Test
    fun malformedSavedStateFailsClosedAndUnknownSortFallsBack() {
        val saved = BalanceFilterState(chosen).savedValues()
        assertNull(BalanceFilterState.restore(emptyList()))
        assertNull(BalanceFilterState.restore(saved.dropLast(1)))
        assertNull(BalanceFilterState.restore(saved + "unexpected"))
        assertNull(BalanceFilterState.restore(saved.toMutableList().also { it[9] = "-1" }))
        val fallback = assertNotNull(BalanceFilterState.restore(saved.toMutableList().also { it[2] = "REMOVED"; it[3] = "REMOVED" }))
        assertEquals(BalanceMetric.WIN_RATE, fallback.sortField)
        assertEquals(BalanceSortOrder.DESC, fallback.sortOrder)
        assertFalse(fallback.showAttackers)
        assertTrue(fallback.savedValues().all { it.length < 64 })
    }

    /** Local fake of the screen's LaunchedEffect(query, retry) key; no API/network/live fixtures. */
    private class FakeRequests {
        private var previous: Pair<BalanceDataQuery?, Int>? = null
        val requests = mutableListOf<BalanceDataQuery>()

        fun observe(state: BalanceFilterState, retry: Int = 0) {
            val next = state.applied.queryOrNull() to retry
            if (next != previous) next.first?.let(requests::add)
            previous = next
        }
    }
}
