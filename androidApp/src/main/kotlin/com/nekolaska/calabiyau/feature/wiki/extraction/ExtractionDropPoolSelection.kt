package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import data.SharedJson
import kotlinx.serialization.Serializable

/** Item-bound quality is resolved against the original item, even after editing the search. */
@Serializable
internal data class DropPoolSelection(
    val query: String = "",
    val quality: String? = null,
    val originItem: String? = null,
    val expanded: List<String> = emptyList()
) {
    fun selectQuality(label: String?) = copy(quality = label, originItem = null)
    fun toggle(key: String) = copy(expanded = if (key in expanded) expanded - key else expanded + key)
    fun effectiveQuality(groups: List<ExtractionDropPoolGroup>) = resolveDropPoolQualityLabel(quality, groups, originItem)

    companion object {
        fun initial(groups: List<ExtractionDropPoolGroup>, query: String, quality: String?) = DropPoolSelection(
            query = query.takeIf { filterDropPoolGroups(groups, it).isNotEmpty() }.orEmpty(),
            quality = quality, originItem = query.takeIf { quality != null && it.isNotBlank() }
        )
    }
}

private val poolSaver = Saver<DropPoolSelection, String>(
    save = { SharedJson.encodeToString(it) },
    restore = { runCatching { SharedJson.decodeFromString<DropPoolSelection>(it) }.getOrNull() }
)

@Composable
internal fun rememberPoolSelection(
    entry: ExtractionEntry, query: String, initialQuality: String?, authoritative: Boolean
): MutableState<DropPoolSelection> {
    val state = rememberSaveable(entry.id, stateSaver = poolSaver) {
        mutableStateOf(DropPoolSelection.initial(entry.dropPoolGroups, query, initialQuality))
    }
    // A cache preview must not discard a manual filter. An inherited filter always keeps its identity.
    LaunchedEffect(entry.dropPoolGroups, authoritative) {
        val current = state.value
        if (authoritative && current.originItem == null) {
            state.value = current.selectQuality(current.effectiveQuality(entry.dropPoolGroups))
        }
    }
    return state
}

internal fun LazyListScope.dropPoolItems(
    entry: ExtractionEntry, state: MutableState<DropPoolSelection>, sharedSourceList: Boolean,
    difficulty: DropDifficulty, artwork: DropArtworkIndex, onFindItem: (ExtractionDropItem) -> Unit
) {
    val groups = entry.dropPoolGroups
    if (groups.isEmpty()) return
    var selection by state
    val poolQuery = selection.query
    val effectiveQuality = selection.effectiveQuality(groups)
    val poolGroups = filterDropPoolGroups(groups, poolQuery).filter { effectiveQuality == null || it.label == effectiveQuality }
    val isFiltered = poolQuery.isNotBlank() || effectiveQuality != null
    val totalItems = entry.dropPoolGroups.sumOf { it.items.size }
    val matchingItems = poolGroups.sumOf { it.items.size }
    fun search(text: String) { selection = selection.copy(query = text) }
    fun select(label: String?) { selection = selection.selectQuality(label) }
    fun showAllItems() { selection = DropPoolSelection(expanded = groups.map { it.key }) }
    item(key = "pool-search", contentType = "pool-search") {
        val texts = LocalResources.current
        val colors = MaterialTheme.colorScheme
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TacticalSectionHeader(texts.getString(R.string.combat_possible_items))
            SearchBar(
                keyword = poolQuery,
                onKeywordChange = ::search,
                onClear = { search("") },
                isSearching = false,
                placeholder = texts.getString(R.string.combat_search_possible_items)
            )
            ExtractionPoolQualityFilter(
                qualities = entry.dropPoolGroups.distinctBy { it.label }.map { it.label to it.qualityCode },
                selectedQuality = effectiveQuality,
                onSelect = ::select,
                summary = if (isFiltered) texts.getString(R.string.combat_items_alt, matchingItems, totalItems) else texts.getString(R.string.ui_item_count, totalItems)
            )
            if (isFiltered) {
                val focus = LocalFocusManager.current
                TextButton(
                    onClick = { focus.clearFocus(); showAllItems() },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = TacticalStyle.tileShape
                ) { Text(texts.getString(R.string.combat_view_all_possible_items)) }
            }
            Text(
                if (sharedSourceList) texts.getString(R.string.combat_the_shared_list_is_not_ordered_by) else texts.getString(R.string.combat_the_list_shows_possible_items_only_without),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
    if (matchingItems == 0 && isFiltered) item(key = "pool-empty", contentType = "pool-empty") {
        val texts = LocalResources.current
        val onClear: () -> Unit = if (effectiveQuality != null) ({ select(null) }) else ({ search("") })
        TacticalEmptyResults(
            message = texts.getString(R.string.combat_no_matching_possible_items),
            actionLabel = if (effectiveQuality != null) texts.getString(R.string.combat_clear_filters) else texts.getString(R.string.ui_clear_search),
            onClear = onClear
        )
    }
    poolGroups.forEach { group ->
        extractionDropPoolSection(
            group,
            expanded = group.key in selection.expanded,
            artwork = artwork,
            exclusiveLabel = difficulty.exclusiveLabel,
            onItemClick = { name -> onFindItem(ExtractionDropItem(name, group.label, group.qualityCode)) },
            onToggle = { selection = selection.toggle(group.key) }
        )
    }
}

@Composable
private fun ExtractionPoolQualityFilter(qualities: List<Pair<String, Int?>>, selectedQuality: String?, onSelect: (String?) -> Unit, summary: String) {
    val texts = LocalResources.current
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DropFilterBar(
            summary = summary,
            label = texts.getString(R.string.combat_filter_by_rarity),
            onClick = { focus.clearFocus(); expanded = !expanded },
            conditions = if (selectedQuality == null) emptyList() else listOf(ExtractionFilterCondition(texts.extractionLabel(selectedQuality)) { onSelect(null) })
        )
        if (expanded) FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TacticalFilterChip(texts.getString(R.string.ui_rarity), selectedQuality == null, onClick = { onSelect(null); expanded = false })
            qualities.forEach { [label, code] ->
                val selected = selectedQuality == label
                TacticalFilterChip(texts.extractionLabel(label), selected, onClick = { onSelect(label); expanded = false },
                    colorDot = catalogQualityMark(code, extractionChoiceBackground(selected), label = label))
            }
        }
    }
}
