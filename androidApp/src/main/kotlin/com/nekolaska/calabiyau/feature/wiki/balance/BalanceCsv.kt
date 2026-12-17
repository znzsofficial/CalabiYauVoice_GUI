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

internal fun balanceCsvGroups(trend: Boolean, comparison: Boolean) = buildList {
    add("统计范围" to scopeHeader)
    add("角色与赛季" to if (trend) trendHeader else rankHeader)
    add("表现指标" to metricHeader)
    if (!trend && comparison) add("赛季对比" to compareHeader)
}
private fun metrics(hero: HeroBalanceData?, code: String) =
    BalanceMetric.entries.map { hero?.valueFor(it, code) }

/** Keep only an in-memory descriptor. Materialize bytes on save, never in saved activity state. */
internal data class BalanceExport(
    val filename: String,
    val summary: List<String>,
    val rows: Int,
    val snapshot: () -> String,
    val trend: Boolean = false,
    val comparison: Boolean = false
) {
    val groups get() = balanceCsvGroups(trend, comparison)
}

internal fun BalanceCsvScope.rankingExport(
    season: FilterOption, sort: String, heroes: List<HeroBalanceData>,
    comparison: FilterOption?, previous: CompareSideData?
) = BalanceExport(
    filename = "平衡排名-S${season.code}-$side",
    summary = listOfNotNull("S${season.code}", comparison?.let { "含对比 S${it.code}" }) + fields + sort,
    rows = heroes.size,
    snapshot = { balanceRankingCsv(this, season, sort, heroes, comparison, previous) },
    comparison = comparison != null
)

internal fun BalanceCsvScope.trendExport(
    seasons: List<FilterOption>, results: Map<String, BalanceTrendSeason>, selected: List<BalanceTrendHero>
) = BalanceExport(
    filename = "平衡趋势-$side",
    summary = listOfNotNull(trendSeasonRangeLabel(seasons)) + fields +
        listOf("已选 ${selected.size} 位角色", "含全部指标，另列加载失败和无数据状态"),
    rows = seasons.size * selected.size,
    snapshot = { balanceTrendCsv(this, seasons, results, selected) },
    trend = true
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
        for (hero in selected) {
            val values = metrics(heroes?.find { it.id == hero.id }, season.code)
            val state = when {
                result?.error != null -> "加载失败"
                values.all { it == null } -> "无数据"
                else -> "正常"
            }
            add(scope.fields + listOf(season.csvSeason(), hero.id, hero.name, state) + values)
        }
    }
})
