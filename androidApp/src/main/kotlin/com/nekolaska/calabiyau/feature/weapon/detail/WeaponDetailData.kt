package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients

internal enum class WeaponSection(val label: Int) {
    OVERVIEW(R.string.combat_overview_tab),
    DATA(R.string.combat_data_tab),
    UPGRADES(R.string.combat_upgrades_tab),
    EXTRACTION(R.string.combat_extraction_tab)
}

/** Keep section availability and platform identities independent of the display language. */
internal class WeaponDetailData(detail: WeaponDetail) {
    val stats = weaponStats(detail)
    private val distances = detail.damageTable.filter { it.distance.contains("米") &&
        (it.upper.isNotBlank() || it.lower.isNotBlank() || it.head.isNotBlank()) }
    val simpleRows = detail.damageTable.filter { !it.distance.contains("米") && it.upper.isBlank() && it.lower.isBlank() }
        .map(::parseSimpleDamageRow)
    val tables = distances.groupBy { if (it.distance.startsWith("移动端·")) "移动端" else "PC" }
    val multipliers = mapOf(
        "PC" to WeaponDamageCoefficients(detail.baseDamage, detail.headMultiplier, detail.upperMultiplier, detail.lowerMultiplier),
        "移动端" to detail.mobileDamageCoefficients
    ).mapValues { [_, coefficients] -> coefficients?.displayValues().orEmpty() }
    val platforms = multipliers.keys.filter { it in tables || multipliers[it].orEmpty().isNotEmpty() }
    val sections = buildList {
        add(WeaponSection.OVERVIEW)
        if (stats.isNotEmpty() || platforms.isNotEmpty() || simpleRows.isNotEmpty() ||
            detail.damageDescription.isNotBlank() || detail.cooldowns.isNotEmpty() || detail.performanceData.isNotEmpty()
        ) add(WeaponSection.DATA)
        if (detail.augmentations.isNotEmpty()) add(WeaponSection.UPGRADES)
        if (detail.extraction != null) add(WeaponSection.EXTRACTION)
    }

    fun current(selection: WeaponSection) = selection.takeIf { it in sections } ?: WeaponSection.OVERVIEW
}
