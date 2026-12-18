package com.nekolaska.calabiyau.feature.wiki.balance

import com.nekolaska.calabiyau.core.export.csvText
import com.nekolaska.calabiyau.feature.wiki.balance.model.*

internal data class BalanceCsvScope(val mode: String, val map: String, val ranks: String, val attack: Boolean) {
    val side get() = if (attack) "进攻方" else "防守方"
    val fields get() = listOf(mode, map, ranks, side)
}

private val scopeHeader = listOf("模式", "地图", "段位", "阵营")
private val metricHeader = listOf("胜率(%)", "选取率(%)", "K/D", "回合均伤", "表现分")
private val rankHeader = listOf("赛季", "排序", "排名", "角色ID", "角色")
private val compareHeader = listOf("对比赛季") + metricHeader.map { "对比$it" }
private val trendHeader = listOf("赛季", "角色ID", "角色", "数据状态")

private fun FilterOption.csvSeason() = "S$code · $name"

internal enum class BalanceColumnGroup { SCOPE, AGENTS, METRICS, COMPARISON }

internal fun balanceCsvGroups(trend: Boolean, comparison: Boolean) = buildList {
    add(BalanceColumnGroup.SCOPE to scopeHeader)
    add(BalanceColumnGroup.AGENTS to if (trend) trendHeader else rankHeader)
    add(BalanceColumnGroup.METRICS to metricHeader)
    if (!trend && comparison) add(BalanceColumnGroup.COMPARISON to compareHeader)
}

private fun metrics(hero: HeroBalanceData?, code: String) =
    BalanceMetric.entries.map { hero?.valueFor(it, code) }

/** Keep only an in-memory descriptor. Materialize bytes on save, never in saved activity state. */
internal data class BalanceExport(
    val filename: String,
    val scope: BalanceCsvScope,
    val seasons: String?,
    val selection: ExportSelection,
    val rows: Int,
    val snapshot: () -> String,
) {
    val trend get() = selection is ExportSelection.Trend
    val groups get() = balanceCsvGroups(trend, (selection as? ExportSelection.Ranking)?.comparisonCode != null)
}

internal sealed interface ExportSelection {
    data class Ranking(val metric: BalanceMetric, val order: BalanceSortOrder, val comparisonCode: String?) : ExportSelection
    data class Trend(val agentCount: Int) : ExportSelection
}

internal fun BalanceCsvScope.rankingExport(
    season: FilterOption, metric: BalanceMetric, order: BalanceSortOrder, heroes: List<HeroBalanceData>,
    comparison: FilterOption?, previous: CompareSideData?
) = BalanceExport(
    filename = "平衡排名-S${season.code}-$side",
    scope = this,
    seasons = "S${season.code}",
    selection = ExportSelection.Ranking(metric, order, comparison?.code),
    rows = heroes.size,
    snapshot = {
        val sort = metric.label + if (order == BalanceSortOrder.DESC) "降序" else "升序"
        balanceRankingCsv(this, season, sort, heroes, comparison, previous)
    }
)

internal fun BalanceCsvScope.trendExport(
    seasons: List<FilterOption>, results: Map<String, BalanceTrendSeason>, selected: List<BalanceTrendHero>
) = BalanceExport(
    filename = "平衡趋势-$side",
    scope = this,
    seasons = trendSeasonRangeLabel(seasons),
    selection = ExportSelection.Trend(selected.size),
    rows = seasons.size * selected.size,
    snapshot = { balanceTrendCsv(this, seasons, results, selected) }
)

internal fun balanceRankingCsv(
    scope: BalanceCsvScope, season: FilterOption, sort: String, heroes: List<HeroBalanceData>,
    comparison: FilterOption?, previous: CompareSideData?
): String {
    val other = if (scope.attack) previous?.attackers else previous?.defenders
    return csvText(buildList<List<Any?>> {
        add(balanceCsvGroups(trend = false, comparison = comparison != null).flatMap { it.second })
        heroes.forEachIndexed { index, hero ->
            val current = scope.fields + listOf(season.csvSeason(), sort, index + 1, hero.id, hero.heroName) +
                metrics(hero, season.code)
            add(if (comparison == null) current else current + comparison.csvSeason() +
                metrics(other?.get(hero.id), comparison.code))
        }
    })
}

internal fun balanceTrendCsv(
    scope: BalanceCsvScope, seasons: List<FilterOption>, results: Map<String, BalanceTrendSeason>,
    selected: List<BalanceTrendHero>
) = csvText(buildList<List<Any?>> {
    add(balanceCsvGroups(trend = true, comparison = false).flatMap { it.second })
    for (season in seasons) {
        val result = results[season.code]
        val heroes = if (scope.attack) result?.data?.attackers else result?.data?.defenders
        for ((id, name) in selected) {
            val values = metrics(heroes?.find { it.id == id }, season.code)
            val state = when {
                result?.error != null -> "加载失败"
                values.all { it == null } -> "无数据"
                else -> "正常"
            }
            add(scope.fields + listOf(season.csvSeason(), id, name, state) + values)
        }
    }
})
