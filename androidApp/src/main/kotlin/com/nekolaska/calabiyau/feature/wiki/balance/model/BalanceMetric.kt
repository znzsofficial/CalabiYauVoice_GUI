package com.nekolaska.calabiyau.feature.wiki.balance.model

import java.util.Locale
import kotlin.math.pow

enum class BalanceMetric(val label: String, private val decimals: Int) {
    WIN_RATE("胜率", 2), SELECT_RATE("选取率", 2), KD("K/D", 2),
    DAMAGE("回合均伤", 1), SCORE("表现分", 1);

    internal val isPercent: Boolean get() = this == WIN_RATE || this == SELECT_RATE
    internal val displayStep: Double get() = 10.0.pow(-decimals)
    internal val referenceBaseline: Double?
        get() = when (this) {
            WIN_RATE -> 50.0
            KD -> 1.0
            else -> null
        }

    fun format(value: Double?): String {
        if (value == null || !value.isFinite()) return "—"
        return String.format(Locale.ROOT, "%.${decimals}f", value) + if (isPercent) "%" else ""
    }

    internal fun formatTick(value: Double): String {
        val label = String.format(Locale.ROOT, "%.${decimals}f", value).trimEnd('0').trimEnd('.')
        return label + if (isPercent) "%" else ""
    }

    /** Percentages are compared in percentage points, never relative percentage change. */
    fun difference(current: Double?, baseline: Double?): String? {
        if (current == null || baseline == null) return null
        val delta = (current - baseline).takeIf(Double::isFinite) ?: return null
        val rounded = String.format(Locale.ROOT, "%.${decimals}f", delta).toDouble()
        if (rounded == 0.0) return "持平"
        val sign = if (rounded > 0) "+" else "−"
        val value = String.format(Locale.ROOT, "%.${decimals}f", kotlin.math.abs(rounded))
        return sign + value + if (isPercent) " pp" else ""
    }
}
