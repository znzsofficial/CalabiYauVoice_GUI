package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.extraction.api.ExtractionCatalogApi
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import com.nekolaska.calabiyau.feature.wiki.hub.WikiRoute
import com.nekolaska.calabiyau.feature.wiki.hub.initialHubSearchSelection

@Composable
fun ExtractionCatalogScreen(
    kind: ExtractionCatalogKind, onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit,
    isActive: () -> Boolean = { true },
    difficulty: DropDifficulty = DropDifficulty.BASE
) {
    val texts = LocalResources.current
    if (kind == ExtractionCatalogKind.DROPS) {
        ExtractionDropsScreen(onBack, onOpenWikiUrl, isActive = isActive, initialDifficulty = difficulty)
        return
    }
    val state = rememberLoadState(
        initial = emptyList<ExtractionEntry>(), key = kind,
        cachedFetch = { ExtractionCatalogApi.fetch(kind, cacheOnly = true) },
        cachedPrefetchDelayMs = 300L,
        fetch = { force -> ExtractionCatalogApi.fetch(kind, forceRefresh = force, allowMemoryCache = false) }
    )
    val entries = state.data
    var query by rememberSaveable(kind) { mutableStateOf("") }
    var category by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    var quality by rememberSaveable(kind) { mutableStateOf<Int?>(null) }
    var sort by rememberSaveable(kind) { mutableStateOf(ExtractionSort.DEFAULT) }
    var descending by rememberSaveable(kind) { mutableStateOf(true) }
    var materialTag by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    var showFilters by rememberSaveable(kind) { mutableStateOf(false) }
    val initial = initialHubSearchSelection(WikiRoute.ExtractionCatalog(kind, difficulty))
    var selectedId by rememberSaveable(kind) { mutableStateOf(initial?.key) }
    LaunchedEffect(entries, state.isLoading, state.isShowingCachedPrefetch, selectedId) {
        if (selectedId != null && entries.isNotEmpty() && !state.isLoading && !state.isShowingCachedPrefetch &&
            entries.none { it.id == selectedId }) selectedId = null
    }
    val modalState = key(kind) { rememberSaveableStateHolder() }
    val listState = key(kind) { rememberLazyGridState() }
    val active = rememberActiveExtractionCallbacks(isActive)
    val categories = remember(entries) { entries.map { it.filterCategory }.distinct() }
    val materialTags = remember(entries, kind) {
        if (kind == ExtractionCatalogKind.LOOT) availableMaterialTags(entries) else emptyList()
    }
    val qualities = remember(entries) {
        entries.mapNotNull { entry -> entry.quality?.let { it to entry.qualityLabel.ifBlank { "Q$it" } } }
            .distinctBy { it.first }.sortedBy { it.first }
    }
    val sorts = remember(entries) { ExtractionSort.entries.filter { s -> s == ExtractionSort.DEFAULT || entries.any { s in it.numericValues } } }
    fun resetSort() {
        sort = ExtractionSort.DEFAULT
        descending = true
    }
    fun clearFilters() {
        category = null
        quality = null
        materialTag = null
    }
    LaunchedEffect(entries, state.isShowingCachedPrefetch) {
        if (entries.isNotEmpty() && !state.isShowingCachedPrefetch) {
            if (category !in categories) category = null
            if (qualities.none { it.first == quality }) quality = null
            if (materialTag !in materialTags) materialTag = null
            if (sort !in sorts) resetSort()
        }
    }
    val filtered = remember(entries, query, category, quality, materialTag, sort, descending) {
        filterExtractionEntries(entries, query, category, quality, materialTag, sort, descending)
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun leaveSearch() { focus.clearFocus(); keyboard?.hide() }
    val conditions = buildList {
        category?.let { add(ExtractionFilterCondition(texts.extractionLabel(it)) { if (active()) category = null }) }
        quality?.let { code ->
            val label = qualities.find { it.first == code }?.second ?: "Q$code"
            add(ExtractionFilterCondition(texts.extractionLabel(label)) { if (active()) quality = null })
        }
        materialTag?.let { add(ExtractionFilterCondition(texts.extractionLabel(it)) { if (active()) materialTag = null }) }
        if (sort != ExtractionSort.DEFAULT) {
            add(ExtractionFilterCondition(texts.getString(R.string.combat_sort_order, texts.extractionLabel(sort.label), if (descending) texts.getString(R.string.combat_descending) else texts.getString(R.string.combat_ascending))) { if (active()) resetSort() })
        }
    }
    val wikiUrl = extractionArticleUrl(kind.pageName)
    val subject = if (kind == ExtractionCatalogKind.LOOT) texts.getString(R.string.combat_supplies) else texts.getString(R.string.combat_attachments)
    val background = MaterialTheme.colorScheme.background
    Scaffold(containerColor = background, topBar = {
        WikiPageTopBar(
            title = texts.extractionLabel(kind.title), onBack = { if (active()) onBack() },
            onRefresh = { if (active()) state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
            wikiUrl = wikiUrl, onOpenWikiUrl = { if (active()) { leaveSearch(); onOpenWikiUrl(it) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = background)
        )
    }) { padding ->
        ApiResourceContent(
            state,
            retainedErrorMessage = { texts.extractionRefreshError(it.kind) },
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
            enablePullToRefresh = active(),
            loading = { ExtractionCatalogSkeleton(kind = kind, modifier = it) }
        ) {
            LazyVerticalGrid(
                columns = extractionItemGridCells(),
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "controls", span = { GridItemSpan(maxLineSpan) }) {
                    ExtractionBrowseControls(
                        query = query,
                        onQueryChange = { if (active()) query = it },
                        placeholder = texts.getString(R.string.combat_search, subject),
                        summary = if (filtered.size == entries.size) texts.getString(R.string.combat_catalog_total, entries.size, subject)
                            else texts.getString(R.string.combat_catalog_matches, filtered.size, entries.size, subject),
                        conditions = conditions,
                        onOpenFilters = { if (active()) { leaveSearch(); showFilters = true } },
                        filtersEnabled = entries.isNotEmpty()
                    )
                }
                if (filtered.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    val hasFilters = category != null || quality != null || materialTag != null
                    val onClear: (() -> Unit)? = when {
                        hasFilters -> ({ if (active()) clearFilters() })
                        query.isNotEmpty() -> ({ if (active()) query = "" })
                        else -> null
                    }
                    TacticalEmptyResults(
                        message = if (entries.isEmpty()) texts.getString(R.string.combat_no_data_for, subject) else texts.getString(R.string.combat_no_matches_for, subject),
                        actionLabel = if (hasFilters) texts.getString(R.string.combat_clear_filters) else texts.getString(R.string.ui_clear_search),
                        onClear = onClear
                    )
                }
                items(filtered, key = { it.id }, contentType = { "catalog-item" }) { entry ->
                    ExtractionItemCard(kind, entry) {
                        if (active()) { leaveSearch(); selectedId = entry.id }
                    }
                }
            }
        }
    }
    if (active()) modalState.SaveableStateProvider("catalog-dialogs") {
        if (showFilters && entries.isNotEmpty()) {
            val filterActive = rememberActiveExtractionCallbacks { active() && showFilters }
            ExtractionFilterSheet(
                kind, categories, qualities, materialTags, sorts, category, quality, materialTag, sort, descending,
                onCategory = { if (filterActive()) category = it },
                onQuality = { if (filterActive()) quality = it },
                onMaterialTag = { if (filterActive()) materialTag = it },
                onSort = { if (filterActive()) { if (it == ExtractionSort.DEFAULT) resetSort() else sort = it } },
                onDescending = { if (filterActive()) descending = it },
                onClear = if (conditions.isNotEmpty()) ({ if (filterActive()) { clearFilters(); resetSort() } }) else null,
                onDismiss = { if (filterActive()) showFilters = false }
            )
        }
        entries.firstOrNull { it.id == selectedId }?.let { entry ->
            key(entry.id) {
                val detailActive = rememberActiveExtractionCallbacks { active() && selectedId == entry.id }
                ExtractionItemDetailSheet(entry, kind,
                    onOpenOriginal = { if (detailActive()) onOpenWikiUrl(wikiUrl) },
                    onDismiss = { if (detailActive()) selectedId = null }
                )
            }
        }
    }
}

@Composable
internal fun extractionItemGridCells() = GridCells.Adaptive(120.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))

/** Square in a compact cell; cap only the height if large text leaves the grid with one wide column. */
private fun Modifier.extractionItemImageSlot() = fillMaxWidth().layout { measurable, constraints ->
    val height = minOf(constraints.maxWidth, 164.dp.roundToPx()).coerceIn(constraints.minHeight, constraints.maxHeight)
    val image = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(image.width, image.height) { image.placeRelative(0, 0) }
}

@Composable
internal fun ExtractionItemCardFrame(
    accent: Color,
    artwork: @Composable () -> Unit,
    badge: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    details: @Composable ColumnScope.() -> Unit
) {
    TacticalCard(compact = true, accentColor = accent, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.extractionItemImageSlot().clip(TacticalStyle.badgeShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                artwork()
                Box(Modifier.align(Alignment.TopStart).padding(6.dp)) { badge() }
            }
            details()
        }
    }
}

@Composable
internal fun ExtractionCatalogQualityBadge(label: String, code: Int?) {
    val colors = MaterialTheme.colorScheme
    TacticalBadge(LocalResources.current.extractionLabel(label), tabular = true, dotColor = catalogQualityMark(code, colors.surfaceContainerHighest),
        containerColor = colors.surfaceContainerHighest, contentColor = colors.onSurface)
}

@Composable
internal fun ExtractionItemCard(kind: ExtractionCatalogKind, entry: ExtractionEntry, onClick: () -> Unit) {
    val texts = LocalResources.current
    ExtractionItemCardFrame(
        accent = catalogQualityMark(entry.quality, MaterialTheme.colorScheme.surfaceContainerLow),
        artwork = { ExtractionCatalogArtwork(entry, Modifier.fillMaxSize().padding(8.dp)) },
        badge = { if (entry.qualityLabel.isNotBlank()) ExtractionCatalogQualityBadge(entry.qualityLabel, entry.quality) },
        onClick = onClick
    ) {
        Text(entry.name, style = MaterialTheme.typography.titleSmall.tacticalTabular(), fontWeight = FontWeight.SemiBold,
            maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (kind == ExtractionCatalogKind.ATTACHMENTS) {
            if (entry.category.isNotBlank()) TacticalBadge(texts.extractionLabel(entry.category), tabular = true)
        } else {
            val value = entry.fields.firstOrNull { it.label == "价值" && it.value.isNotBlank() }?.value
            Text(texts.getString(R.string.combat_value, value ?: texts.getString(R.string.combat_unpublished)), style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ExtractionCatalogArtwork(entry: ExtractionEntry, modifier: Modifier = Modifier, onReady: ((Boolean) -> Unit)? = null) {
    Box(modifier, contentAlignment = Alignment.Center) {
        var loaded by remember(entry.imageUrl) { mutableStateOf(false) }
        if (!loaded) Icon(Icons.Outlined.Inventory2, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!entry.imageUrl.isNullOrBlank()) AsyncImage(
            model = entry.imageUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            onLoading = { loaded = false; onReady?.invoke(false) },
            onSuccess = { loaded = true; onReady?.invoke(true) },
            onError = { loaded = false; onReady?.invoke(false) }
        )
    }
}
