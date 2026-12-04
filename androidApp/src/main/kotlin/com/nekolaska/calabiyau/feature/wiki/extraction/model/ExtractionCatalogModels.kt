package com.nekolaska.calabiyau.feature.wiki.extraction.model

import util.wikiPathEncode

const val EXTRACTION_MODE_PAGE = "战斗模式/弦溯战线"

internal fun extractionArticleUrl(page: String) = "https://wiki.biligame.com/klbq/" +
    page.split('/').joinToString("/") { it.wikiPathEncode() }

enum class ExtractionCatalogKind(val title: String, val pageSuffix: String) {
    LOOT("物资图鉴", "物资图鉴"),
    ATTACHMENTS("配件图鉴", "配件图鉴"),
    DROPS("掉落图鉴", "掉落图鉴");

    val pageName: String get() = "$EXTRACTION_MODE_PAGE/$pageSuffix"
    val cacheKey: String get() = "extraction_${name.lowercase()}_v1"
}

data class ExtractionField(val label: String, val value: String)

/** The source may use codes beyond Q1–Q5; keep its label rather than inventing a rarity name. */
data class ExtractionDropPoolGroup(
    val label: String, val items: List<String>, val qualityCode: Int? = null,
    val key: String = label,
    val exclusiveItems: Set<String> = emptySet()
)

@kotlinx.serialization.Serializable
enum class ExtractionDropView(val title: String) {
    SOURCES("掉落来源"), POOLS("完整掉落池"), STAGES("阶段对照")
}

enum class ExtractionEntryType { ITEM, DROP_SOURCE, DROP_POOL, DROP_STAGE }

data class ExtractionEntry(
    val id: String,
    val name: String,
    val category: String,
    val quality: Int? = null,
    val qualityLabel: String = "",
    val imageUrl: String? = null,
    val description: String = "",
    val fields: List<ExtractionField> = emptyList(),
    val tags: List<String> = emptyList(),
    val numericValues: Map<ExtractionSort, Double> = emptyMap(),
    val dropPoolGroups: List<ExtractionDropPoolGroup> = emptyList(),
    val type: ExtractionEntryType = ExtractionEntryType.ITEM,
    val sourceCategory: String? = null,
    /** Only an explicit container/core ID, never a converted drop-group ID. */
    val containerId: String? = null,
    val dropCountState: DropCountState = DropCountState.UNKNOWN,
    val dropImages: List<ExtractionDropImage> = emptyList(),
    /** A page-local pool explicitly named for this source; not a container identity. */
    val sharedPoolId: String? = null,
    /** Reading context for a source, not search evidence about what this particular source drops. */
    val sectionIntroduction: String = "",
    /** Supplies only: material identities, separate from usage, trade and other display tags. */
    val materialTags: List<String> = emptyList()
) {
    val isDropPool: Boolean get() = type == ExtractionEntryType.DROP_POOL
    val filterCategory: String get() = sourceCategory?.takeIf { it.isNotBlank() } ?: category

    internal fun matchesMetadata(term: String): Boolean = name.contains(term, true) || category.contains(term, true) ||
        description.contains(term, true) || tags.any { it.contains(term, true) } || fields.any { it.value.contains(term, true) }

    internal fun matchesPoolTerm(term: String): Boolean = dropPoolGroups.any { group ->
        group.label.contains(term, true) || group.items.any { it.contains(term, true) }
    }

    fun matches(query: String): Boolean {
        val term = query.trim()
        return term.isEmpty() || matchesMetadata(term) || matchesPoolTerm(term)
    }
}

internal fun extractionEntriesForView(entries: List<ExtractionEntry>, view: ExtractionDropView): List<ExtractionEntry> =
    entries.filter { it.type == when (view) {
        ExtractionDropView.SOURCES -> ExtractionEntryType.DROP_SOURCE
        ExtractionDropView.POOLS -> ExtractionEntryType.DROP_POOL
        ExtractionDropView.STAGES -> ExtractionEntryType.DROP_STAGE
    } }

internal fun filterDropPoolGroups(groups: List<ExtractionDropPoolGroup>, query: String): List<ExtractionDropPoolGroup> {
    val keyword = query.trim()
    if (keyword.isEmpty()) return groups
    return groups.mapNotNull { group ->
        val items = if (group.label.contains(keyword, true)) group.items
            else group.items.filter { it.contains(keyword, true) }
        items.takeIf { it.isNotEmpty() }?.let { group.copy(items = it) }
    }
}

enum class ExtractionSort(val label: String, val attribute: String) {
    DEFAULT("默认顺序", ""), VALUE("价值", "value"), RATE("出现率", "rate"),
    WEIGHT("重量", "weight"), SEARCH_TIME("搜刮耗时", "time")
}

/** Order of the Wiki's November 26 filter; older cards expose these names only on their face. */
internal val knownMaterialTags = listOf("弦质", "能量", "科技", "精械", "生化", "工艺", "贵重")

internal fun availableMaterialTags(entries: List<ExtractionEntry>): List<String> {
    val present = entries.flatMapTo(linkedSetOf()) { it.materialTags }
    return knownMaterialTags.filter { present.remove(it) } + present
}

/** Stable sort, with absent numbers always last rather than pretending unknown = zero. */
internal fun filterExtractionEntries(
    entries: List<ExtractionEntry>, query: String, category: String?, quality: Int?, materialTag: String?,
    sort: ExtractionSort, descending: Boolean
): List<ExtractionEntry> {
    val filtered = entries.filter {
        (category == null || it.filterCategory == category) && (quality == null || it.quality == quality) &&
            (materialTag == null || materialTag in it.materialTags) && it.matches(query)
    }
    if (sort == ExtractionSort.DEFAULT) return filtered
    return filtered.sortedWith { a, b ->
        val first = a.numericValues[sort]
        val second = b.numericValues[sort]
        when {
            first == null && second == null -> 0
            first == null -> 1
            second == null -> -1
            descending -> second.compareTo(first)
            else -> first.compareTo(second)
        }
    }
}
