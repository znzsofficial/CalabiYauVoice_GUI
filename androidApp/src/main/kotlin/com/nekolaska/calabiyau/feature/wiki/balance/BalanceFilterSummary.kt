package com.nekolaska.calabiyau.feature.wiki.balance

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption

internal fun BalanceMetric.displayName(strings: Resources): String = when (this) {
    BalanceMetric.WIN_RATE -> strings.getString(R.string.page_win)
    BalanceMetric.SELECT_RATE -> strings.getString(R.string.page_pick)
    BalanceMetric.KD -> label
    BalanceMetric.DAMAGE -> strings.getString(R.string.page_damage)
    BalanceMetric.SCORE -> strings.getString(R.string.page_score)
}

internal class ScopeLabels(
    val allMaps: String,
    val allRanks: String,
    val count: (Int) -> String,
    val versus: (String) -> String
) {
    constructor(strings: Resources) : this(
        strings.getString(R.string.page_maps_all),
        strings.getString(R.string.page_ranks_all),
        { strings.getString(R.string.page_rank_count, it) },
        { strings.getString(R.string.page_vs, it) }
    )
}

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
    compareSeason: String?,
    labels: ScopeLabels
): BalanceFilterSummary {
    val namedRanks = rankNames.map { it.trim() }.filter { it.isNotEmpty() }
    val rankLabel = when (namedRanks.size) {
        0 -> labels.allRanks
        1 -> namedRanks.single()
        else -> labels.count(namedRanks.size)
    }
    val scopeLabels = listOfNotNull(
        season?.trim()?.takeIf { it.isNotEmpty() },
        mode?.trim()?.takeIf { it.isNotEmpty() },
        map?.trim()?.takeIf { it.isNotEmpty() } ?: labels.allMaps,
        rankLabel
    )
    return BalanceFilterSummary(
        scopeLabels = scopeLabels,
        compareLabel = compareSeason?.trim()?.takeIf { it.isNotEmpty() }?.let(labels.versus)
    )
}
