package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.qualityCode

@Composable
internal fun ExtractionDropLookupList(
    lookup: Map<ExtractionDropItem, List<ExtractionDropHit>>, selectedName: String?, selectedQuality: String?,
    onChooseItem: (ExtractionDropItem?) -> Unit, onSource: (ExtractionEntry) -> Unit,
    artwork: DropArtworkIndex = DropArtworkIndex.Empty,
    filtersAuthoritative: Boolean = true, isActive: Boolean = true,
    backLabel: String = stringResource(R.string.combat_back_to_items),
    loading: Boolean = false,
    loadFailed: Boolean = false,
    rates: LoadState<List<DropRate>>?, onShowRates: (Boolean) -> Unit,
    onRefreshRates: (() -> Unit)? = null,
    blockingError: (@Composable () -> Unit)? = null,
    status: @Composable () -> Unit = {}
) {
    val texts = LocalResources.current
    var query by rememberSaveable { mutableStateOf("") }
    var quality by rememberSaveable { mutableStateOf<String?>(null) }
    var includeZero by rememberSaveable { mutableStateOf(false) }
    var sourceCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showLowRates by rememberSaveable(selectedName, selectedQuality) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val itemListState = rememberLazyListState()
    val sourceListState = key(selectedName, selectedQuality) { rememberLazyListState() }
    val selected = remember(lookup, selectedName, selectedQuality) {
        resolveDropItem(lookup.keys, selectedName, selectedQuality)
    }
    val displayQuality = selected ?: ExtractionDropItem(selectedName.orEmpty(), selectedQuality.orEmpty(), qualityCode(selectedQuality.orEmpty()))
    val selectedCode = remember(rates?.data, displayQuality, lookup) {
        ratedQuality(displayQuality, lookup.keys, rates?.data.orEmpty())
    }
    val unresolvedQuality = displayQuality.qualityLabel == "臻藏" && selectedCode == null
    val rateSelection = remember(rates?.data, selectedCode, showLowRates, unresolvedQuality) {
        rates?.let {
            if (unresolvedQuality) DropRateSelection(emptyList(), 0, false) else selectDropRates(it.data, selectedCode, showLowRates)
        }
    }
    val ratesListState = rememberLazyListState()
    val qualityCodes = remember(lookup) {
        lookup.keys.groupBy { it.qualityLabel }.mapValues { [_, items] -> items.map { it.qualityCode }.distinct().singleOrNull() }
    }
    val currentQuality = resolveDropQualityLabel(quality, qualityCodes.keys)
    val results = remember(lookup, query, currentQuality) {
        lookup.keys.filter { it.name.contains(query.trim(), true) && (currentQuality == null || it.qualityLabel == currentQuality) }
    }
    val distinctNames = remember(results) { results.distinctBy { it.name }.size }
    val hits = selected?.let { lookup[it] }.orEmpty()
    val categories = remember(hits) { hits.map { it.source.filterCategory }.distinct() }
    val duplicateNames = remember(hits) { duplicateDropSourceNames(hits.map { it.source }) }
    // Empty prefetches are not authoritative: retain the user's filters until data arrives.
    LaunchedEffect(lookup, selectedName, selectedQuality, filtersAuthoritative) {
        if (filtersAuthoritative && lookup.isNotEmpty()) {
            quality = currentQuality
            if (selectedName != null && sourceCategory != null && sourceCategory !in categories) sourceCategory = null
        }
    }
    val shownHits = hits.filter { (includeZero || it.source.dropCountState != DropCountState.ZERO) &&
        (sourceCategory == null || it.source.filterCategory == sourceCategory) }
    val zeroCount = hits.count { it.source.dropCountState == DropCountState.ZERO &&
        (sourceCategory == null || it.source.filterCategory == sourceCategory) }
    val loadingLookup = rates == null && loading && lookup.isEmpty()
    val loadingRates = rates?.isWikiListPending == true && rateSelection?.rows?.isEmpty() == true
    val placeholderState = remember { LazyListState() }
    val visibleListState = when {
        selectedName == null && results.isNotEmpty() -> itemListState
        rates != null && rateSelection?.rows?.isNotEmpty() == true -> ratesListState
        selectedName != null && rates == null && shownHits.isNotEmpty() -> sourceListState
        else -> placeholderState
    }
    if (blockingError != null) {
        blockingError()
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = visibleListState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = dropResultGap, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(dropResultGap),
        userScrollEnabled = !loadingLookup && !loadingRates
    ) {
        if (selectedName != null) {
            item("lookup-item-header") {
                val label = displayQuality.qualityLabel
                val qCode = selectedCode ?: 0
                TacticalCard(compact = true, accentColor = extractionDropQualityColor(qCode, label)) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ExtractionDropThumbnail(
                            qCode,
                            artwork.imageFor(selectedName, label),
                            Modifier.size(64.dp),
                            qualityLabel = label
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(selectedName, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.tacticalTabular(),
                                fontWeight = FontWeight.Bold)
                            ExtractionDropQualityBadge(label, qCode)
                        }
                    }
                }
            }
            stickyHeader(key = "lookup-modes") {
                Surface(color = colors.background) {
                    FlowRow(
                        Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TacticalFilterChip(texts.getString(R.string.combat_chance_per_draw), selected = rates != null,
                            onClick = { if (rates == null) onShowRates(true) }, modifier = Modifier.semantics { role = Role.Tab })
                        TacticalFilterChip(texts.getString(R.string.combat_possible_containers), selected = rates == null,
                            onClick = { if (rates != null) onShowRates(false) }, modifier = Modifier.semantics { role = Role.Tab })
                    }
                }
            }
        }
        if (rates == null) item("lookup-header") {
            Column(verticalArrangement = Arrangement.spacedBy(dropResultGap)) {
                if (selectedName != null) {
                    DropFilterBar(
                        summary = if (selected == null) texts.getString(R.string.combat_possible_sources_alt) else texts.getString(R.string.combat_possible_sources, shownHits.size),
                        label = texts.getString(R.string.combat_filter_sources),
                        onClick = { showFilters = true },
                        enabled = selected != null,
                        conditions = listOfNotNull(
                            sourceCategory?.let { ExtractionFilterCondition(texts.extractionLabel(it)) { sourceCategory = null } },
                            ExtractionFilterCondition(texts.getString(R.string.combat_including_zero_drop_sources)) { includeZero = false }.takeIf { includeZero }
                        )
                    )
                    if (shownHits.isNotEmpty()) {
                        Text(
                            if (!includeZero && zeroCount > 0) texts.getString(R.string.combat_count_probabilities_differ_from_item_drop_rates, zeroCount)
                            else texts.getString(R.string.combat_count_probabilities_differ_from_item_drop_rates_alt),
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = colors.onSurfaceVariant
                        )
                    }
                    if (selected == null && !loading && !loadFailed) {
                        TacticalEmptyResults(texts.getString(R.string.combat_no_sources_found_for_this_rarity), actionLabel = backLabel,
                            onClear = { onChooseItem(null) })
                    }
                } else {
                    SearchBar(
                        modifier = Modifier.semantics { contentDescription = texts.getString(R.string.combat_search_item_names) },
                        keyword = query,
                        onKeywordChange = { query = it },
                        onClear = { query = "" },
                        isSearching = false,
                        placeholder = texts.getString(R.string.combat_search_item_names)
                    )
                    DropFilterBar(
                        summary = when {
                            lookup.isEmpty() && (loading || loadFailed) -> texts.getString(R.string.combat_possible_items)
                            distinctNames == results.size -> texts.getString(R.string.combat_items_alt_alt, distinctNames)
                            else -> texts.getString(R.string.combat_items_records, distinctNames, results.size)
                        },
                        label = texts.getString(R.string.combat_filter_by_rarity),
                        onClick = { focus.clearFocus(); showFilters = true },
                        enabled = lookup.isNotEmpty(),
                        conditions = listOfNotNull(currentQuality?.let {
                            ExtractionFilterCondition(texts.extractionLabel(it).ifBlank { texts.getString(R.string.combat_unknown_rarity) }) { quality = null }
                        })
                    )
                }
                status()
            }
        }
        if (rates != null && rateSelection != null) {
            dropRateItems(rates, rateSelection, showLowRates, onRefresh = onRefreshRates,
                qualityLabel = displayQuality.qualityLabel, unresolvedQuality = unresolvedQuality,
                onShowAll = { showLowRates = it })
        } else if (loadingLookup) {
            item("lookup-skeleton") {
                DropLoadingRows(if (selectedName == null) texts.getString(R.string.combat_loading_items) else texts.getString(R.string.combat_loading_possible_sources)) {
                    DropLookupRowSkeleton(source = selectedName != null)
                }
            }
        } else if (selected != null) {
            if (shownHits.isEmpty()) item("no-source") {
                val onlyZero = !includeZero && zeroCount > 0
                TacticalEmptyResults(
                    message = if (onlyZero) texts.getString(R.string.combat_only_zero_drop_sources_found, zeroCount) else texts.getString(R.string.combat_no_matching_sources),
                    actionLabel = if (onlyZero) texts.getString(R.string.combat_show_zero_drop_sources) else texts.getString(R.string.combat_clear_filters),
                    onClear = when {
                        onlyZero -> ({ includeZero = true })
                        sourceCategory != null -> ({ sourceCategory = null })
                        else -> null
                    }
                )
            }
            items(shownHits, key = { it.source.id }, contentType = { "hit" }) { hit ->
                val isZero = hit.source.dropCountState == DropCountState.ZERO
                TacticalCard(
                    onClick = { onSource(hit.source) },
                    modifier = Modifier.dropItemMotion(this).semantics {
                        role = Role.Button
                        onClick(label = texts.getString(R.string.combat_view_source_details), action = null)
                    },
                    compact = true,
                    highlighted = isZero,
                    border = TacticalStyle.cardBorder(highlighted = isZero, accentColor = colors.error)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ExtractionDropSourceIconBox(hit.source)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                hit.source.name,
                                style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                listOfNotNull(texts.extractionLabel(hit.source.filterCategory),
                                    texts.dropSourceIdentity(hit.source, duplicateNames),
                                    texts.dropCandidateSummary(hit.source, isContainer = true)).joinToString(texts.getString(R.string.extraction_separator)),
                                style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                color = colors.onSurfaceVariant
                            )
                            DropCountStatus(hit.source)
                        }
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (selectedName == null) {
            if (results.isEmpty() && !(loadFailed && lookup.isEmpty())) item("empty") {
                TacticalEmptyResults(
                    message = if (lookup.isEmpty()) texts.getString(R.string.combat_no_possible_items_available) else texts.getString(R.string.combat_no_matching_items),
                    actionLabel = if (query.isNotEmpty()) texts.getString(R.string.ui_clear_search) else texts.getString(R.string.combat_clear_filters),
                    onClear = when {
                        query.isNotEmpty() -> ({ query = "" })
                        currentQuality != null -> ({ quality = null })
                        else -> null
                    }
                )
            }
            items(results, key = { it.key }, contentType = { "lookup-item" }) { item ->
                TacticalCard(
                    onClick = { onChooseItem(item) },
                    modifier = Modifier.dropItemMotion(this).semantics {
                        role = Role.Button
                        onClick(label = texts.getString(R.string.combat_view_item_sources), action = null)
                    },
                    compact = true
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ExtractionDropThumbnail(
                            item.qualityCode ?: 0,
                            artwork.imageFor(item.name, item.qualityLabel),
                            qualityLabel = item.qualityLabel
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ExtractionDropQualityBadge(item.qualityLabel, item.qualityCode ?: 0)
                                val total = lookup.getValue(item).size
                                val count = lookup.getValue(item).count { it.source.dropCountState != DropCountState.ZERO }
                                Text(
                                    when {
                                        count == 0 -> texts.getString(R.string.combat_all_sources_drop_nothing, total)
                                        count < total -> texts.getString(R.string.combat_possible_sources_plus_with_zero_drops, count, total - count)
                                        else -> texts.getString(R.string.combat_possible_sources, count)
                                    },
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
    if (showFilters && isActive && rates == null) {
        val active = rememberActiveExtractionCallbacks { isActive }
        val dismiss = { if (active() && showFilters) showFilters = false }
        WikiSheetFrame(onDismiss = dismiss) {
            if (selectedName == null) {
                DropFilterSheetBody(
                    title = texts.getString(R.string.combat_item_rarity), allLabel = texts.getString(R.string.ui_rarity), options = qualityCodes.keys.toList(),
                    selected = currentQuality, onSelect = { if (active() && showFilters) quality = it }, onDismiss = dismiss,
                    qualityDot = { label, isSelected ->
                        catalogQualityMark(
                            qualityCodes[label],
                            if (isSelected) colors.primaryContainer else colors.surfaceContainerLow,
                            label = label
                        )
                    }
                )
            } else {
                DropFilterSheetBody(
                    title = texts.getString(R.string.combat_filter_sources), allLabel = texts.getString(R.string.combat_all_source_types), options = categories,
                    selected = sourceCategory, onSelect = { if (active() && showFilters) sourceCategory = it }, onDismiss = dismiss,
                    includeZero = includeZero, onIncludeZero = { if (active() && showFilters) includeZero = it }
                )
            }
        }
    }
}
