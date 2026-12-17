package com.nekolaska.calabiyau.feature.wiki.balance

import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption

internal fun FilterOption.trendSeasonLabel(): String = "S$code  $name"

internal fun trendSeasonRangeLabel(seasons: List<FilterOption>): String? = when (seasons.size) {
    0 -> null
    1 -> "S${seasons.first().code}"
    else -> "S${seasons.first().code}–S${seasons.last().code}"
}

/** 平衡数据页顶部显示当前查询摘要，段位明细留在筛选弹层。 */
internal data class BalanceFilterSummary(
    val scopeLabels: List<String>,
    val compareLabel: String?
)

internal fun balanceFilterSummary(
    mode: String?,
    season: String?,
    map: String?,
    rankNames: List<String>,
    compareSeason: String?
): BalanceFilterSummary {
    val namedRanks = rankNames.map { it.trim() }.filter { it.isNotEmpty() }
    val rankLabel = when (namedRanks.size) {
        0 -> "全段位"
        1 -> namedRanks.single()
        else -> "${namedRanks.size} 个段位"
    }
    val scopeLabels = listOfNotNull(
        season?.trim()?.takeIf { it.isNotEmpty() },
        mode?.trim()?.takeIf { it.isNotEmpty() },
        map?.trim()?.takeIf { it.isNotEmpty() } ?: "全地图",
        rankLabel
    )
    return BalanceFilterSummary(
        scopeLabels = scopeLabels,
        compareLabel = compareSeason?.trim()?.takeIf { it.isNotEmpty() }?.let { "对比 $it" }
    )
}
