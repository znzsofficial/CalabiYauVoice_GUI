package com.nekolaska.calabiyau.feature.wiki.extraction.model

import java.math.BigDecimal

enum class DropCountState { POSITIVE, ZERO, UNKNOWN }

internal val dropCountProbability = Regex("""(\d+)\s*件\s*(\d+(?:\.\d+)?)%""")

/** Validate the entire distribution before using it to exclude a source. No derived item rates. */
internal fun dropCountState(text: String): DropCountState {
    val parts = text.trim().split('、')
    val values = parts.map { part ->
        val match = dropCountProbability.matchEntire(part.trim()) ?: return DropCountState.UNKNOWN
        val count = match.groupValues[1].toIntOrNull() ?: return DropCountState.UNKNOWN
        val probability = match.groupValues[2].toBigDecimalOrNull() ?: return DropCountState.UNKNOWN
        if (probability > BigDecimal.valueOf(100)) return DropCountState.UNKNOWN
        count to probability
    }
    if (values.map { it.first }.distinct().size != values.size ||
        values.sumOf { it.second }.compareTo(BigDecimal.valueOf(100)) != 0) return DropCountState.UNKNOWN
    return if (values.any { it.first > 0 && it.second.signum() > 0 }) DropCountState.POSITIVE else DropCountState.ZERO
}

data class ExtractionDropItem(val name: String, val qualityLabel: String, val qualityCode: Int?) {
    val key: String get() = "${name.length}:$name:${qualityLabel.length}:$qualityLabel"
}

data class ExtractionDropHit(val item: ExtractionDropItem, val source: ExtractionEntry)

/** Name + source quality label is the strongest identity exposed by these HTML chips, not an item ID. */
internal fun buildDropLookup(containers: List<ExtractionEntry>): Map<ExtractionDropItem, List<ExtractionDropHit>> {
    val hits = linkedMapOf<ExtractionDropItem, MutableList<ExtractionDropHit>>()
    containers.forEach { source ->
        val seen = mutableSetOf<ExtractionDropItem>()
        source.dropPoolGroups.forEach { group ->
            group.items.forEach { name ->
                val item = ExtractionDropItem(name, group.label, group.qualityCode)
                if (seen.add(item)) hits.getOrPut(item) { mutableListOf() }.add(ExtractionDropHit(item, source))
            }
        }
    }
    return hits
}

/** Fail closed on ambiguous IDs. No names, row offsets, or numerical transformations participate. */
internal fun linkedDropContainer(source: ExtractionEntry, containers: List<ExtractionEntry>): ExtractionEntry? =
    source.containerId?.let { id -> containers.singleOrNull { it.containerId == id } }

/** A shared list does not supply source-specific weights, counts, or a container ID. */
internal fun linkedDropSharedPool(source: ExtractionEntry, catalog: List<ExtractionEntry>): ExtractionEntry? =
    source.sharedPoolId?.let { id -> catalog.singleOrNull { it.type == ExtractionEntryType.DROP_POOL && it.id == id } }

private val q8QualityLabels = setOf("Q8", "Q8 装备", "Q8 特殊", "Q8 臻藏")
private val q5ItemQualityLabels = setOf("Q5 臻藏", "Q5 传说")
private val plainQualityNames = mapOf(
    "Q1 优秀" to "优秀", "Q2 精致" to "精致", "Q3 卓越" to "卓越", "Q4 完美" to "完美",
    "Q5 臻藏" to "臻藏", "Q5 传说" to "传说", "Q8" to "臻藏", "Q8 装备" to "臻藏", "Q8 特殊" to "臻藏", "Q8 臻藏" to "臻藏"
)

/** Restore explicit old labels against the current name-only headings, without merging two numbered grades. */
internal fun resolveDropQualityLabel(saved: String?, labels: Collection<String>): String? {
    if (saved == null || saved in labels) return saved
    return labels.distinct().singleOrNull { label ->
        (saved in q8QualityLabels && label in q8QualityLabels) ||
            plainQualityNames[saved] == label || plainQualityNames[label] == saved
    }
}

/** Both Q5 labels are real filters. Only resolve their known rename within one exact item name. */
private fun resolveDropItemQualityLabel(saved: String?, itemLabels: Collection<String>): String? {
    // If the same item now has a 传说 group, it owns the old Q5 identity even beside the combined 臻藏 heading.
    if (saved == "Q5 臻藏" && saved !in itemLabels && "传说" in itemLabels) return "传说"
    return resolveDropQualityLabel(saved, itemLabels) ?: if (saved in q5ItemQualityLabels) {
        itemLabels.distinct().singleOrNull { it in q5ItemQualityLabels }
    } else null
}

internal fun resolveDropItem(items: Collection<ExtractionDropItem>, name: String?, savedQuality: String?): ExtractionDropItem? {
    if (name == null || savedQuality == null) return null
    val matches = items.filter { it.name == name }
    val label = resolveDropItemQualityLabel(savedQuality, matches.map { it.qualityLabel }) ?: return null
    return matches.singleOrNull { it.qualityLabel == label }
}

internal fun resolveDropPoolQualityLabel(saved: String?, groups: List<ExtractionDropPoolGroup>, itemName: String?): String? {
    if (saved == null) return null
    if (itemName != null) {
        val itemLabels = groups.filter { itemName in it.items }.map { it.label }
        return resolveDropItemQualityLabel(saved, itemLabels)
    }
    return resolveDropQualityLabel(saved, groups.map { it.label })
}
