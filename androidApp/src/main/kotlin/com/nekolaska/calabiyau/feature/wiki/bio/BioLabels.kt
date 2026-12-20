package com.nekolaska.calabiyau.feature.wiki.bio

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName

// Localize only the displayed field. Queries, saved selections and share codes use Wiki keys.
internal fun Resources.bioFactionName(source: String): String = when (source) {
    "超弦体" -> getString(R.string.combat_bio_superstring)
    "晶源体" -> getString(R.string.combat_bio_crystal)
    "超弦体卡组" -> getString(R.string.bio_superstring_deck)
    "晶源体卡组" -> getString(R.string.bio_crystal_deck)
    "卡组" -> getString(R.string.combat_deck)
    else -> source
}

@Composable
internal fun bioCategoryName(category: String): String {
    val texts = LocalResources.current
    return when (category) {
        "进攻" -> texts.getString(R.string.combat_bio_attack)
        "防御" -> texts.getString(R.string.combat_bio_defense)
        "天赋" -> texts.getString(R.string.combat_bio_talent)
        "辅助" -> texts.getString(R.string.combat_bio_support)
        "武器" -> texts.getString(R.string.search_weapon)
        "超弦体", "晶源体" -> texts.bioFactionName(category)
        else -> gameName(category)
    }
}

internal fun Resources.bioDefaultTag(source: String): String = when (source) {
    "默认" -> getString(R.string.ui_default)
    "非默认" -> getString(R.string.bio_non_default)
    else -> source
}

internal fun Resources.bioAcquisition(source: String): String = when (source) {
    "商城" -> getString(R.string.bio_shop)
    "默认", "非默认" -> bioDefaultTag(source)
    else -> source
}

internal fun bioQualityLevel(quality: String): Int = when (quality) {
    "完美" -> 4
    "卓越" -> 3
    "精致" -> 2
    else -> 0
}

internal fun Resources.bioRarityName(level: Int): String = when (level) {
    2 -> getString(R.string.quality_refined)
    3 -> getString(R.string.quality_rare)
    4 -> getString(R.string.quality_epic)
    else -> ""
}

internal fun Resources.bioQualityName(quality: String): String = bioRarityName(bioQualityLevel(quality)).ifBlank { quality }
