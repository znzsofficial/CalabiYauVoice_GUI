package com.nekolaska.calabiyau.feature.wiki.extraction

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
    backLabel: String = "返回物品列表",
    loading: Boolean = false,
    loadFailed: Boolean = false,
    rates: LoadState<List<DropRate>>?, onShowRates: (Boolean) -> Unit,
    onRefreshRates: (() -> Unit)? = null,
    blockingError: (@Composable () -> Unit)? = null,
    status: @Composable () -> Unit = {}
) {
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
        lookup.keys.groupBy { it.qualityLabel }.mapValues { (_, items) -> items.map { it.qualityCode }.distinct().singleOrNull() }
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
                        TacticalFilterChip("单件抽中率", selected = rates != null,
                            onClick = { if (rates == null) onShowRates(true) }, modifier = Modifier.semantics { role = Role.Tab })
                        TacticalFilterChip("候选容器", selected = rates == null,
                            onClick = { if (rates != null) onShowRates(false) }, modifier = Modifier.semantics { role = Role.Tab })
                    }
                }
            }
        }
        if (rates == null) item("lookup-header") {
            Column(verticalArrangement = Arrangement.spacedBy(dropResultGap)) {
                if (selectedName != null) {
                    DropFilterBar(
                        summary = if (selected == null) "候选来源" else "${shownHits.size} 个候选来源",
                        label = "筛选来源",
                        onClick = { showFilters = true },
                        enabled = selected != null,
                        conditions = listOfNotNull(
                            sourceCategory?.let { ExtractionFilterCondition(it) { sourceCategory = null } },
                            ExtractionFilterCondition("含零掉落来源") { includeZero = false }.takeIf { includeZero }
                        )
                    )
                    if (shownHits.isNotEmpty()) {
                        Text(
                            if (!includeZero && zeroCount > 0) "件数概率不代表物品掉率。已隐藏 $zeroCount 个零掉落来源。"
                            else "件数概率不代表物品掉率。",
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = colors.onSurfaceVariant
                        )
                    }
                    if (selected == null && !loading && !loadFailed) {
                        TacticalEmptyResults("暂未找到该品质物品的掉落来源", actionLabel = backLabel,
                            onClear = { onChooseItem(null) })
                    }
                } else {
                    SearchBar(
                        modifier = Modifier.semantics { contentDescription = "搜索物品名称" },
                        keyword = query,
                        onKeywordChange = { query = it },
                        onClear = { query = "" },
                        isSearching = false,
                        placeholder = "搜索物品名称"
                    )
                    DropFilterBar(
                        summary = when {
                            lookup.isEmpty() && (loading || loadFailed) -> "候选物品"
                            distinctNames == results.size -> "$distinctNames 种物品"
                            else -> "$distinctNames 种物品，${results.size} 条记录"
                        },
                        label = "筛选品质",
                        onClick = { focus.clearFocus(); showFilters = true },
                        enabled = lookup.isNotEmpty(),
                        conditions = listOfNotNull(currentQuality?.let {
                            ExtractionFilterCondition(it.ifBlank { "品质未标注" }) { quality = null }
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
                DropLoadingRows(if (selectedName == null) "正在加载物品" else "正在加载候选来源") {
                    DropLookupRowSkeleton(source = selectedName != null)
                }
            }
        } else if (selected != null) {
            if (shownHits.isEmpty()) item("no-source") {
                val onlyZero = !includeZero && zeroCount > 0
                TacticalEmptyResults(
                    message = if (onlyZero) "仅有 $zeroCount 个零掉落来源" else "没有符合条件的来源",
                    actionLabel = if (onlyZero) "显示零掉落来源" else "清除筛选",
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
                        onClick(label = "查看来源详情", action = null)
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
                                listOfNotNull(hit.source.filterCategory,
                                    dropSourceIdentity(hit.source, duplicateNames),
                                    dropCandidateSummary(hit.source, isContainer = true)).joinToString("，"),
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
                    message = if (lookup.isEmpty()) "暂无候选物品" else "没有符合条件的物品",
                    actionLabel = if (query.isNotEmpty()) "清除搜索" else "清除筛选",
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
                        onClick(label = "查看物品来源", action = null)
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
                                        count == 0 -> "$total 个来源均为零掉落"
                                        count < total -> "$count 个候选来源（另有 ${total - count} 个零掉落来源）"
                                        else -> "$count 个候选来源"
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
                    title = "物品品质", allLabel = "全部品质", options = qualityCodes.keys.toList(),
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
                    title = "筛选来源", allLabel = "全部来源类别", options = categories,
                    selected = sourceCategory, onSelect = { if (active() && showFilters) sourceCategory = it }, onDismiss = dismiss,
                    includeZero = includeZero, onIncludeZero = { if (active() && showFilters) includeZero = it }
                )
            }
        }
    }
}
