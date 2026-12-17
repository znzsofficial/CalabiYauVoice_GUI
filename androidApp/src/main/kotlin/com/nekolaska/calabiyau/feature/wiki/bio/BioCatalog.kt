package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.runtime.saveable.listSaver
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.feature.wiki.bio.model.*

internal const val ALL_CATEGORIES = "全部分类"
internal val BioCatalogTab.allFactions get() = if (this == BioCatalogTab.DECK) "全部卡组" else "全部阵营"

// Saved within the existing per-tab scope, independently from the current network snapshot.
internal data class BioQuery(
    val keyword: String = "",
    val faction: String? = null,
    val category: String? = null,
    val rarity: Int = 0
) {
    val filtered get() = faction != null || category != null || rarity != 0
    val active get() = filtered || keyword.isNotBlank()

    fun resetFilters() = BioQuery(keyword = keyword)

    companion object {
        val Saver = listSaver<BioQuery, Any>(
            save = { listOf(it.keyword, it.faction.orEmpty(), it.category.orEmpty(), it.rarity) },
            restore = { BioQuery(it[0] as String, (it[1] as String).ifEmpty { null },
                (it[2] as String).ifEmpty { null }, it[3] as Int) }
        )
    }
}

internal data class BioRow(val key: String, val item: BioCatalogItem)

internal fun CardPageData.isUnavailable(tab: BioCatalogTab): Boolean = loadedTab != tab || when (tab) {
    BioCatalogTab.PC -> pcCards.isEmpty()
    BioCatalogTab.MOBILE -> mobileCards.isEmpty()
    // A valid sharing page with no posts must still expose the deck editor.
    BioCatalogTab.DECK -> deckWikiUrl.isBlank()
}

internal class BioCatalog(private val tab: BioCatalogTab, data: CardPageData) {
    private val rows: List<BioRow>
    val factions: List<String>
    val categories: List<String>
    val canFilter get() = if (tab == BioCatalogTab.DECK) factions.size > 1 else rows.isNotEmpty()

    init {
        val source: List<BioCatalogItem> = when (tab) {
            BioCatalogTab.PC -> data.pcCards
            BioCatalogTab.MOBILE -> data.mobileCards
            BioCatalogTab.DECK -> data.decks
        }
        // Assign occurrence suffixes before filtering so same-name variants never inherit each other's keys.
        val items = source.distinct()
        val keys = catalogKeys(items) {
            when (it) {
                is PcCard -> "${it.cardId}:${it.faction}:${it.category}:${it.name}"
                is MobileCard -> "${it.faction}:${it.category}:${it.name}"
                is SharedDeck -> "${it.faction}:${it.title}:${it.author}"
            }
        }
        val prefix = tab.name.lowercase()
        rows = items.mapIndexed { index, item -> BioRow("$prefix:${keys[index]}", item) }
        factions = listOf(tab.allFactions) + items.map { it.faction }.filter(String::isNotBlank).distinct()
        categories = listOf(ALL_CATEGORIES) + items.filterIsInstance<BioCard>()
            .map { it.category }.filter(String::isNotBlank).distinct()
    }

    fun results(query: BioQuery): List<BioRow> {
        if (!query.active) return rows
        val term = query.keyword.trim()
        fun matches(value: String) = value.contains(term, ignoreCase = true)
        return rows.filter { (_, item) ->
            if (query.faction != null && item.faction != query.faction) return@filter false
            when (item) {
                is BioCard -> (query.category == null || item.category == query.category) &&
                    (query.rarity == 0 || query.rarity == item.rarity) &&
                    (term.isEmpty() || matches(item.name) || matches(item.effect) ||
                        (item is PcCard && item.roles.any(::matches)))
                is SharedDeck -> term.isEmpty() || matches(item.title) || matches(item.author) ||
                    matches(item.intro) || item.cardNames.any(::matches)
            }
        }
    }

    fun summary(query: BioQuery, count: Int): String {
        if (tab == BioCatalogTab.DECK) return "${query.faction ?: tab.allFactions} · $count 个卡组"
        val parts = listOfNotNull(query.faction, query.category, query.rarity.takeIf { it != 0 }?.let(::bioRarityLabel))
        val prefix = if (parts.isEmpty()) "全部卡牌" else parts.joinToString(" · ")
        return "$prefix · $count 张"
    }
}
