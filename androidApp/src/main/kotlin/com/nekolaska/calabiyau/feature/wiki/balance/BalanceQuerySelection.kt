package com.nekolaska.calabiyau.feature.wiki.balance

import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceResult
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceSettings
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData

/** Draft filters never influence the displayed data, labels, sort, or export. */
internal class BalanceQuerySelection(
    settings: BalanceSettings?,
    private val filters: BalanceFilterState
) {
    private val applied = filters.applied
    val mode = settings?.modes?.find { it.code == applied.mode }
    val map = settings?.maps?.find { it.code == applied.map }
    val season = settings?.seasons?.find { it.code == applied.season }
    val comparison = settings?.seasons?.find { it.code == applied.compareSeason }
    val ranks = settings?.ranks?.filter { it.code in applied.ranks }.orEmpty()
    val query = settings?.let { applied.queryOrNull() }
    private val scope = BalanceCsvScope(
        mode?.name.orEmpty(), map?.name ?: "全地图",
        ranks.joinToString("、") { it.name }.ifEmpty { "全段位" }, filters.showAttackers
    )

    fun ranking(result: BalanceResult?): List<HeroBalanceData> {
        val heroes = if (filters.showAttackers) result?.attackers else result?.defenders
        return filters.rankHeroes(heroes.orEmpty())
    }

    fun rankingExport(result: BalanceResult?, rows: List<HeroBalanceData>): BalanceExport? {
        if (query == null || season == null || rows.isEmpty() || result == null || result.comparisonMalformed) return null
        if (applied.compareSeason != null && (comparison == null || result.compareData == null)) return null
        val sort = filters.sortField.label + if (filters.sortOrder == BalanceSortOrder.DESC) "降序" else "升序"
        return scope.rankingExport(season, sort, rows, comparison, result.compareData)
    }

    fun trendExport(projection: BalanceTrendProjection): BalanceExport? =
        if (query == null) null else projection.export(scope)
}
