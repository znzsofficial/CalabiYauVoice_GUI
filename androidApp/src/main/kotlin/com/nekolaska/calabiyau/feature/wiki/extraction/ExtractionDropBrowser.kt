package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropArtworkIndex
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropSourceRecord
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropSourceSearch
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionDropView
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.model.linkedDropSharedPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ExtractionDropBrowser(
    records: List<DropSourceRecord>, artwork: DropArtworkIndex,
    modifier: Modifier = Modifier, view: ExtractionDropView = ExtractionDropView.SOURCES,
    catalogEntries: List<ExtractionEntry> = emptyList(),
    partialSources: Boolean = false,
    loading: Boolean = false, loadFailed: Boolean = false, filtersAuthoritative: Boolean = true, isActive: Boolean = true,
    status: @Composable () -> Unit = {}, blockingError: (@Composable () -> Unit)? = null,
    onSelect: (DropSourceRecord, String) -> Unit
) {
    val texts = LocalResources.current
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var filters by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val subject = when (view) {
        ExtractionDropView.SOURCES -> texts.getString(R.string.csv_source)
        ExtractionDropView.POOLS -> texts.getString(R.string.combat_drop_pools)
        ExtractionDropView.STAGES -> texts.getString(R.string.combat_boss_stages_alt)
    }
    val categories = remember(records) { records.map { it.entry.filterCategory }.distinct() }
    val duplicateNames = remember(records) { duplicateDropSourceNames(records.filter { it.isContainer }.map { it.entry }) }
    val search = remember(records, catalogEntries) { DropSourceSearch(records, catalogEntries) }
    if (query.isNotBlank()) LaunchedEffect(search) { withContext(Dispatchers.Default) { search.prepare() } }
    val filtered = remember(search, query, category) { search.filter(query, category) }
    val countSummary = if (view == ExtractionDropView.SOURCES && filtered.isNotEmpty()) {
        val pools = filtered.count { it.isContainer }
        val notes = filtered.size - pools
        listOfNotNull(texts.getString(R.string.combat_containers, pools).takeIf { pools > 0 }, texts.getString(R.string.combat_source_notes_alt_alt, notes).takeIf { notes > 0 }).joinToString(texts.getString(R.string.extraction_separator))
    } else texts.getString(R.string.combat_drop_total, filtered.size, subject)
    val listState = rememberLazyListState()
    // A short skeleton or partial list can clamp a restored index before both sources are ready.
    val placeholderState = remember { LazyListState() }
    LaunchedEffect(categories, filtersAuthoritative) {
        if (filtersAuthoritative && categories.isNotEmpty() && category !in categories) category = null
    }
    if (blockingError != null) {
        blockingError()
        return
    }
    val searchHint = when (view) {
        ExtractionDropView.SOURCES -> texts.getString(R.string.combat_search_sources_or_items)
        ExtractionDropView.POOLS -> texts.getString(R.string.combat_search_pools_or_items)
        ExtractionDropView.STAGES -> texts.getString(R.string.combat_search_stages_or_drops)
    }
    val showSkeleton = loading && records.isEmpty()
    LazyColumn(
        modifier.fillMaxSize(),
        state = if (filtered.isNotEmpty() && !(loading && partialSources)) listState else placeholderState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = dropResultGap, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(dropResultGap),
        userScrollEnabled = !showSkeleton
    ) {
        item("controls") {
            Column(verticalArrangement = Arrangement.spacedBy(dropResultGap)) {
                SearchBar(
                    modifier = Modifier.semantics { contentDescription = searchHint },
                    keyword = query,
                    onKeywordChange = { query = it },
                    onClear = { query = "" },
                    isSearching = false,
                    placeholder = searchHint
                )
                DropFilterBar(
                    summary = if (records.isEmpty() && (loading || loadFailed)) subject
                    else if (partialSources) texts.getString(R.string.combat_loaded, countSummary) else countSummary,
                    label = texts.getString(R.string.combat_filter_categories),
                    onClick = { focus.clearFocus(); filters = true },
                    enabled = records.isNotEmpty(),
                    conditions = listOfNotNull(category?.let { ExtractionFilterCondition(texts.extractionLabel(it)) { category = null } })
                )
                status()
            }
        }
        if (filtered.isEmpty()) {
            if (showSkeleton) item("source-skeleton") {
                DropLoadingRows(texts.getString(R.string.combat_loading, subject)) {
                    DropSourceCardSkeleton(withCandidateArt = view != ExtractionDropView.STAGES)
                }
            }
            else if (!(loadFailed && records.isEmpty())) item("empty") {
                TacticalEmptyResults(
                    message = if (partialSources) texts.getString(R.string.combat_no_matches_in_loaded_sources)
                    else if (query.isNotBlank() || category != null) texts.getString(R.string.combat_no_matches_for, subject) else texts.getString(R.string.combat_no_data_for, subject),
                    actionLabel = if (query.isNotEmpty()) texts.getString(R.string.ui_clear_search) else texts.getString(R.string.combat_clear_filters),
                    onClear = when {
                        query.isNotEmpty() -> ({ query = "" })
                        category != null -> ({ category = null })
                        else -> null
                    }
                )
            }
        }
        items(filtered, key = { "${it.isContainer}:${it.entry.id}" }, contentType = { it.entry.type }) { record ->
            val sharedPool = remember(record.entry, catalogEntries) { linkedDropSharedPool(record.entry, catalogEntries) }
            ExtractionDropCard(
                modifier = Modifier.dropItemMotion(this),
                entry = record.entry,
                query = query,
                isContainer = record.isContainer,
                sharedPool = sharedPool,
                artwork = artwork,
                supportingLabel = texts.getString(R.string.combat_source_notes).takeIf { view == ExtractionDropView.SOURCES && !record.isContainer },
                identityLabel = texts.dropSourceIdentity(record.entry, duplicateNames),
                onClick = { onSelect(record, query) }
            )
        }
    }
    if (filters && isActive) {
        val active = rememberActiveExtractionCallbacks { isActive }
        val dismiss = { if (active() && filters) filters = false }
        WikiSheetFrame(onDismiss = dismiss) {
            DropFilterSheetBody(title = texts.getString(R.string.combat_categories, subject), allLabel = texts.getString(R.string.combat_all_categories), options = categories,
                selected = category, onSelect = { if (active() && filters) category = it }, onDismiss = dismiss)
        }
    }
}
