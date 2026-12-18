package com.nekolaska.calabiyau.feature.wiki.balance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BalanceFilterSummaryTest {
    private val labels = ScopeLabels("全地图", "全段位", { "$it 个段位" }, { "对比 $it" })

    @Test
    fun defaultsProvideIndependentLabels() {
        val summary = balanceFilterSummary(
            labels = labels,
            mode = "排位爆破",
            season = "敕魂命途",
            map = null,
            rankNames = emptyList(),
            compareSeason = null
        )

        assertEquals(listOf("敕魂命途", "排位爆破", "全地图", "全段位"), summary.scopeLabels)
        assertNull(summary.compareLabel)
    }

    @Test
    fun namedMapAndSeveralRanksCollapseInsteadOfListingEveryChip() {
        val summary = balanceFilterSummary(
            labels = labels,
            mode = "排位爆破",
            season = "敕魂命途",
            map = "404基地",
            rankNames = listOf("传说", " 神话 ", ""),
            compareSeason = " 赤刃行动 "
        )

        assertEquals(listOf("敕魂命途", "排位爆破", "404基地", "2 个段位"), summary.scopeLabels)
        assertEquals("对比 赤刃行动", summary.compareLabel)
    }
}
