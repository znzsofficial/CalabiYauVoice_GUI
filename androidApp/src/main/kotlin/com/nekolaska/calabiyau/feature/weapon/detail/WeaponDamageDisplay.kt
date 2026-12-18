package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients

internal fun WeaponDamageCoefficients.displayValues(): List<Pair<String, String>> = buildList {
    if (!baseDamage.isMissingDamage()) add("基础伤害" to baseDamage)
    listOf("头部倍率" to head, "上肢倍率" to upper, "下肢倍率" to lower).forEach { [label, value] ->
        if (!value.isMissingDamage()) add(label to if (BareStatNumber.matches(value)) "×$value" else value)
    }
}

internal fun String.isMissingDamage(): Boolean = isBlank() || trim() in listOf("-", "—", "–", "未公布")

internal data class SimpleDamageDisplayRow(
    val sectionTitle: String,
    val groupTitle: String?,
    val actionTitle: String,
    val value: String
)

internal fun parseSimpleDamageRow(row: WeaponDetailApi.DamageRow): SimpleDamageDisplayRow {
    val parts = row.distance.split('·').map { it.trim() }.filter { it.isNotBlank() }
    return when {
        parts.size >= 3 -> SimpleDamageDisplayRow(
            sectionTitle = parts[0],
            groupTitle = parts[1],
            actionTitle = parts.drop(2).joinToString(", "),
            value = row.head
        )

        parts.size == 2 -> SimpleDamageDisplayRow(
            sectionTitle = parts[0],
            groupTitle = null,
            actionTitle = parts[1],
            value = row.head
        )

        else -> SimpleDamageDisplayRow(
            sectionTitle = "数据",
            groupTitle = null,
            actionTitle = row.distance,
            value = row.head
        )
    }
}
