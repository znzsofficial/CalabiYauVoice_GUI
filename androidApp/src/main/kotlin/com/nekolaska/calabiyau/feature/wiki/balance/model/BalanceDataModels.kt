package com.nekolaska.calabiyau.feature.wiki.balance.model

import data.BalanceSeasons

/** 筛选选项（code + 显示名） */
data class FilterOption(val code: String, val name: String)

/** 角色元信息 */
data class CharacterMeta(
    val code: String,
    val name: String,
    val positionCode: String,
    val campCode: Int,
    val imageUrl: String
)

/** 职业元信息 */
data class PositionMeta(
    val code: String,
    val name: String,
    val imageUrl: String
)

/** 设置选项集合 */
data class BalanceSettings(
    val modes: List<FilterOption>,
    val maps: List<FilterOption>,
    val ranks: List<FilterOption>,
    val seasons: List<FilterOption>,
    val positions: List<PositionMeta>,
    val characters: List<CharacterMeta>
)

/** 单个角色的平衡数据 */
data class HeroBalanceData(
    val id: Int,
    val heroName: String,
    val winRate: Double?,
    val selectRate: Double?,
    val kd: Double?,
    val damageAve: Double?,
    val score: Double?
) {
    // Only a complete, explicitly all-zero row is the service's no-match placeholder.
    internal val isPlaceholder = winRate == 0.0 && selectRate == 0.0 && kd == 0.0 &&
        damageAve == 0.0 && score == 0.0

    internal fun valueFor(metric: BalanceMetric, seasonCode: String): Double? {
        if (isPlaceholder) return null
        return when (metric) {
            BalanceMetric.WIN_RATE -> winRate
            BalanceMetric.SELECT_RATE -> selectRate
            BalanceMetric.KD -> kd
            BalanceMetric.DAMAGE -> damageAve
            BalanceMetric.SCORE -> score?.takeIf { BalanceSeasons.supportsScore(seasonCode) }
        }?.takeIf(Double::isFinite)
    }
}

/** 对比赛季的同侧数据 */
data class CompareSideData(
    val attackers: Map<Int, HeroBalanceData>,
    val defenders: Map<Int, HeroBalanceData>
)

/** 平衡数据结果（进攻方/防守方） */
data class BalanceResult(
    val attackers: List<HeroBalanceData>,
    val defenders: List<HeroBalanceData>,
    val compareData: CompareSideData? = null
)
