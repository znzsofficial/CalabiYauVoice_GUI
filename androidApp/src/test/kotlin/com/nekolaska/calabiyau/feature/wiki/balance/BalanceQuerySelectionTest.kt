package com.nekolaska.calabiyau.feature.wiki.balance

import com.nekolaska.calabiyau.feature.wiki.balance.model.*
import kotlin.test.*

class BalanceQuerySelectionTest {
    private val first = FilterOption("17", "旧")
    private val last = FilterOption("18", "新")
    private val settings = BalanceSettings(listOf(FilterOption("1", "排位爆破")), emptyList(),
        emptyList(), listOf(last, first), emptyList(), emptyList())
    private val applied = BalanceFilterState(BalanceFilterCodes(mode = "1", season = "18"), showAttackers = true)
    private val attacker = HeroBalanceData(7, "米雪儿", 47.0, 1.0, null, 100.0, 80.0)
    private val defender = attacker.copy(id = 8, heroName = "信")
    private val result = BalanceResult(listOf(attacker), listOf(defender))

    @Test fun draftDoesNotChangeQueryAndSwitchingSidesCannotRetargetPreview() {
        val visible = BalanceQuerySelection(settings, applied.copy(draft = applied.applied.copy(season = "17")))
        assertEquals("18", visible.query?.season)
        val export = assertNotNull(visible.rankingExport(result, visible.ranking(result)))
        val next = BalanceQuerySelection(settings, applied.copy(showAttackers = false))
        assertEquals(listOf(defender), next.ranking(result))
        assertTrue(export.snapshot().contains("\"进攻方\",\"S18 · 新\""))
        assertFalse(export.snapshot().contains("信"))
        val compare = BalanceQuerySelection(settings, applied.copy(applied = applied.applied.copy(compareSeason = "17")))
        assertNull(compare.rankingExport(result, compare.ranking(result)))
    }

    @Test fun trendChartAndSnapshotShareSelectionAndRequireCompleteWindow() {
        val query = BalanceQuerySelection(settings, applied)
        val seasons = mapOf("18" to BalanceTrendSeason(result))
        fun project(selection: BalanceTrendSelection, all: Boolean = false, side: Boolean = true) =
            BalanceTrendProjection(listOf(first, last),
                if (all) seasons + ("17" to BalanceTrendSeason(null)) else seasons,
                side, emptyMap(), BalanceMetric.WIN_RATE, selection)
        val partial = project(BalanceTrendSelection())
        assertEquals(listOf(BalanceTrendHero(7, "米雪儿")), partial.heroes)
        assertNull(query.trendExport(partial))
        val complete = project(partial.selection, all = true)
        assertEquals(listOf(null, 47.0), complete.readings[7])
        val preview = assertNotNull(query.trendExport(complete))
        assertEquals(2, preview.rows)
        assertTrue(preview.snapshot().contains("无数据"))
        assertNull(query.trendExport(project(complete.selection.toggle(complete.heroes.single()), all = true)))
        assertNull(query.trendExport(project(BalanceTrendSelection(), all = true, side = false)))
    }
}
