package com.nekolaska.calabiyau.feature.wiki.extraction.model

import com.nekolaska.calabiyau.core.ui.catalogKeys
import java.math.BigDecimal
import java.math.RoundingMode

internal data class DropRateShard(val number: Int, val names: Set<String>)

internal data class DropRate(
    val source: String, val type: String, val quality: Int?, val pool: String, val percent: BigDecimal,
    val exclusiveLabel: String? = null
) {
    val displayPercent: String get() =
        if (percent.signum() > 0 && percent < minDisplayedRate) "<0.001%"
        else "${percent.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()}%"
}

internal data class DropRateRow(val key: String, val rate: DropRate)
internal data class DropRateSelection(val rows: List<DropRateRow>, val total: Int, val allBelowThreshold: Boolean)

/** The rates belong to this exact item name and difficulty. Other displayed grades keep their codes. */
internal fun ratedQuality(item: ExtractionDropItem, available: Collection<ExtractionDropItem>, rates: List<DropRate>): Int? {
    if (item.qualityLabel != "臻藏") return item.qualityCode
    val occupied = available.mapNotNullTo(mutableSetOf()) { variant ->
        variant.qualityCode.takeIf { variant.name == item.name && variant.qualityLabel != item.qualityLabel }
    }
    return rates.mapNotNull { it.quality }.distinct().singleOrNull { (it == 5 || it == 8) && it !in occupied }
}

/** The Widget's rates are already percentages. Apply its threshold and top-five fallback *within* the selected quality. */
internal fun selectDropRates(rates: List<DropRate>, quality: Int?, showAll: Boolean): DropRateSelection {
    val keys = catalogKeys(rates) { row ->
        listOf(row.source, row.type, row.quality.toString(), row.pool).joinToString("") { "${it.length}:$it" }
    }
    val sorted = rates.mapIndexedNotNull { i, row ->
        if (row.quality == quality) DropRateRow(keys[i], row) else null
    }.sortedByDescending { it.rate.percent } // Stable on ties; never merge equal names or pool records.
    val visible = sorted.takeWhile { it.rate.percent >= minDropRate }
    return DropRateSelection(when {
        showAll -> sorted
        visible.isEmpty() -> sorted.take(5)
        else -> visible
    }, sorted.size, sorted.isNotEmpty() && visible.isEmpty())
}

private val minDropRate = BigDecimal("0.005")
private val minDisplayedRate = BigDecimal("0.001")
