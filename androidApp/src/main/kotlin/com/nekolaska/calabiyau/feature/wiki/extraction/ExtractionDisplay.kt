package com.nekolaska.calabiyau.feature.wiki.extraction

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropTask
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntryType
import com.nekolaska.calabiyau.feature.wiki.extraction.model.dropCountProbability
import data.ErrorKind

internal val DropTask.displayRes: Int get() = when (this) {
    DropTask.ITEMS -> R.string.combat_by_items
    DropTask.SOURCES -> R.string.combat_by_sources
}

// Only exact structured labels are eligible. Wiki names, prose and search keys stay verbatim.
internal fun extractionLabelRes(raw: String): Int? = when (raw) {
    "物资图鉴" -> R.string.extract_loot
    "枪械图鉴" -> R.string.extract_guns
    "防具图鉴" -> R.string.extract_armor
    "配件图鉴" -> R.string.extract_mods
    "掉落图鉴" -> R.string.combat_drop_catalog
    "候选物品" -> R.string.combat_possible_items
    "物品品质" -> R.string.combat_item_rarity
    "分类" -> R.string.ui_category_tab
    "未公布" -> R.string.combat_unpublished
    "品质未标注" -> R.string.combat_unknown_rarity
    "基点" -> R.string.extraction_base
    "升变" -> R.string.extraction_rise
    "危峰" -> R.string.extraction_peak
    "旧版缓存" -> R.string.extraction_legacy
    "升变新增" -> R.string.extraction_rise_added
    "危峰新增" -> R.string.extraction_peak_added
    "优秀" -> R.string.extraction_fine
    "精致" -> R.string.extraction_refined
    "卓越" -> R.string.extraction_superior
    "完美" -> R.string.extraction_perfect
    "传说" -> R.string.extraction_legend
    "臻藏" -> R.string.extraction_prized
    "特殊" -> R.string.extraction_special
    "装备" -> R.string.extraction_equipment
    "默认" -> R.string.extraction_default
    "默认顺序" -> R.string.extraction_order
    "价值" -> R.string.extraction_value
    "出现率" -> R.string.extraction_rate
    "重量" -> R.string.extraction_weight
    "搜刮耗时" -> R.string.extraction_search_time
    "伤害" -> R.string.extraction_damage
    "护甲" -> R.string.extraction_armor
    "生命" -> R.string.extraction_health
    "占格" -> R.string.extraction_space
    "售价" -> R.string.extraction_price
    "叠加上限" -> R.string.extraction_stack
    "实际效果" -> R.string.extraction_effect
    "适用" -> R.string.extraction_compatible
    "使用效果" -> R.string.extraction_use_effect
    "掉落信息" -> R.string.extraction_info
    "材料标签" -> R.string.extraction_materials
    "标签" -> R.string.extraction_tags
    "描述" -> R.string.extraction_description
    "用途" -> R.string.extraction_usage
    "来源" -> R.string.extraction_source
    "名称" -> R.string.extraction_name
    "说明" -> R.string.extraction_notes
    "子类" -> R.string.extraction_subtype
    "档次" -> R.string.extraction_tier
    "专属池" -> R.string.extraction_exclusive
    "掉落件数" -> R.string.extraction_count
    "件数概率" -> R.string.extraction_probabilities
    "阈值" -> R.string.extraction_threshold
    "候选池" -> R.string.extraction_pool
    "必掉物" -> R.string.extraction_guaranteed
    "掉落材料（按权重抽）" -> R.string.extraction_weighted
    "掉落材料（按概率抽）" -> R.string.extraction_chance
    "来源信息" -> R.string.extraction_source_info
    "本节掉落说明" -> R.string.extraction_section
    "池规模" -> R.string.extraction_pool_size
    "物品池说明" -> R.string.extraction_pool_notes
    "抽中率最高" -> R.string.extraction_highest
    "掉落池内最高权重" -> R.string.extraction_highest_weight
    "掉落池构成" -> R.string.extraction_composition
    "共用说明" -> R.string.extraction_shared
    "出现方式" -> R.string.extraction_spawn
    "掉落物品" -> R.string.extraction_drops
    "共用掉落池" -> R.string.extraction_shared_pool
    "来源类别" -> R.string.extraction_source_type
    "掉落档次" -> R.string.extraction_drop_tier
    "阶段" -> R.string.extraction_stage
    "容器" -> R.string.extraction_container
    "地图场景容器" -> R.string.extraction_map_containers
    "野怪掉落容器" -> R.string.extraction_wild_containers
    "保险箱 / 特殊箱" -> R.string.extraction_safe_special
    "晶源体" -> R.string.extraction_crystalline
    "地面散落" -> R.string.extraction_ground
    "首领" -> R.string.extraction_boss
    "精英" -> R.string.extraction_elite
    "配方" -> R.string.extraction_recipes
    "舱室" -> R.string.extraction_rooms
    "派驻" -> R.string.extraction_staff
    "装修与收藏" -> R.string.extraction_decor
    "未给出" -> R.string.extraction_missing
    "未确认" -> R.string.extraction_unverified
    "原文件数分布无效" -> R.string.extraction_invalid
    "限定池" -> R.string.extraction_limited
    "品质占比" -> R.string.extraction_share
    "首领阶段掉落分布" -> R.string.extraction_boss_distribution
    "通用掉落" -> R.string.extraction_common
    "精致及以下" -> R.string.extraction_low
    "Q2及以下" -> R.string.extraction_low_code
    "射速" -> R.string.extraction_fire_rate
    "弹匣" -> R.string.extraction_magazine
    "散射控制" -> R.string.extraction_spread
    "后坐力控制" -> R.string.extraction_recoil
    "操控速度" -> R.string.extraction_handling
    "对怪物减伤" -> R.string.extraction_pve
    else -> null
}

private val qualityPrefix = Regex("""^Q[0-9]+\s*""")

internal fun extractionLabel(raw: String, resolve: (Int) -> String): String {
    // Never infer a grade from its code: both Q5 and Q8 can accompany 臻藏.
    extractionLabelRes(raw)?.let { return resolve(it) }
    val prefix = qualityPrefix.find(raw)?.value ?: return raw
    val name = raw.removePrefix(prefix)
    val translated = extractionLabelRes(name)?.let(resolve) ?: return raw
    val gap = if (prefix.last().isDigit() && translated != name) " " else ""
    return prefix + gap + translated
}

internal fun Resources.extractionLabel(raw: String): String {
    if (raw.startsWith("阶段 ")) raw.removePrefix("阶段 ").toIntOrNull()?.let { return getString(R.string.combat_stage, it) }
    return extractionLabel(raw) { getString(it) }
}

internal fun Resources.dropHeading(entry: ExtractionEntry, parts: List<String>): String {
    val title = parts.lastOrNull() ?: entry.name
    return if (entry.type == ExtractionEntryType.DROP_STAGE || title == "共用掉落池") extractionLabel(title) else title
}

internal fun Resources.extractionValue(raw: String): String = when (raw) {
    "未公布", "未给出", "未确认", "原文件数分布无效" -> extractionLabel(raw)
    else -> raw
}

/** Keep the exact published digits. Incomplete rows and free text are not distributions. */
internal fun formatDropCounts(raw: String, separator: String, format: (String, String) -> String): String {
    val rows = raw.split('、').map { dropCountProbability.matchEntire(it.trim()) ?: return raw }
    return rows.joinToString(separator) { format(it.groupValues[1], it.groupValues[2]) }
}

internal fun Resources.extractionFieldValue(label: String, raw: String): String = when (label) {
    "件数概率", "掉落件数" -> when (raw) {
        "暂不可用" -> getString(R.string.combat_drop_count_probabilities_unavailable)
        else -> formatDropCounts(extractionValue(raw), getString(R.string.extraction_separator)) { count, chance ->
            getString(R.string.extraction_count_chance, count, chance)
        }
    }
    "物品品质", "来源类别", "子类", "分类", "标签" -> extractionLabel(raw)
    else -> extractionValue(raw)
}

internal fun Resources.extractionRefreshError(kind: ErrorKind): String = getString(when (kind) {
    ErrorKind.PARSE -> R.string.extraction_refresh_parse
    ErrorKind.TIMEOUT -> R.string.extraction_refresh_timeout
    ErrorKind.CDN_BLOCKED -> R.string.extraction_refresh_blocked
    ErrorKind.NETWORK -> R.string.extraction_refresh_network
    ErrorKind.NOT_FOUND -> R.string.extraction_refresh_missing
    ErrorKind.UNKNOWN -> R.string.extraction_refresh_failed
})
