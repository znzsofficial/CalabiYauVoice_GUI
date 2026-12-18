package com.nekolaska.calabiyau.feature.wiki.extraction.equipment

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionRefreshError
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionLabel
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionBrowseControls
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionFilterCondition
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionFilterGroup
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionFilterPanel
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.api.EquipmentApi
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.model.*
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionChoiceBackground
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl
import com.nekolaska.calabiyau.feature.wiki.extraction.rememberActiveExtractionCallbacks

@Composable
internal fun ExtractionEquipmentScreen(
    kind: EquipmentKind, onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit,
    isActive: () -> Boolean = { true }
) {
    key(kind) { EquipmentBrowser(kind, onBack, onOpenWikiUrl, isActive) }
}

@Composable
private fun EquipmentBrowser(kind: EquipmentKind, onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit, isActive: () -> Boolean) {
    val texts = LocalResources.current
    val state = rememberLoadState(
        initial = EquipmentPage.EMPTY,
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { EquipmentApi.fetch(kind, cacheOnly = true) },
        fetch = { EquipmentApi.fetch(kind, forceRefresh = it, allowMemoryCache = false) }
    )
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var quality by rememberSaveable { mutableStateOf<Int?>(null) }
    var sort by rememberSaveable { mutableStateOf(EquipmentSort.DEFAULT) }
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    var selectedSeries by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedId by rememberSaveable { mutableIntStateOf(0) }
    val url = extractionArticleUrl(kind.pageName)
    val page = state.data
    val active = rememberActiveExtractionCallbacks(isActive)
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun leaveSearch() { focus.clearFocus(); keyboard?.hide() }
    fun clearFilters() { category = null; quality = null }
    val listState = rememberLazyListState()
    val modalState = rememberSaveableStateHolder()
    LaunchedEffect(page, state.isShowingCachedPrefetch) {
        if (page.series.isNotEmpty() && !state.isShowingCachedPrefetch) {
            if (category !in page.categories) category = null
            if (page.qualities.none { it.code == quality }) quality = null
        }
    }
    val conditions = buildList {
        category?.let { add(ExtractionFilterCondition(texts.extractionLabel(it)) { if (active()) category = null }) }
        quality?.let { code ->
            val label = page.qualities.find { it.code == code }?.label ?: "Q$code"
            add(ExtractionFilterCondition(texts.extractionLabel(label)) { if (active()) quality = null })
        }
        if (sort != EquipmentSort.DEFAULT) {
            add(ExtractionFilterCondition(texts.getString(R.string.combat_sort_descending, texts.extractionLabel(sort.label))) { if (active()) sort = EquipmentSort.DEFAULT })
        }
    }
    val background = MaterialTheme.colorScheme.background
    val subject = if (kind == EquipmentKind.GUNS) texts.getString(R.string.combat_guns) else texts.getString(R.string.combat_armor)
    val unit = if (kind == EquipmentKind.GUNS) texts.getString(R.string.combat_guns_alt) else texts.getString(R.string.combat_armor_sets)
    Scaffold(containerColor = background, topBar = {
        WikiPageTopBar(
            title = texts.extractionLabel(kind.title), onBack = { if (active()) onBack() },
            onRefresh = { if (active()) state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
            wikiUrl = url, onOpenWikiUrl = { if (active()) { leaveSearch(); onOpenWikiUrl(it) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = background)
        )
    }) { padding ->
        ApiResourceContent(
            state,
            retainedErrorMessage = { texts.extractionRefreshError(it.kind) },
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
            enablePullToRefresh = active(),
            isDataEmpty = { it.series.isEmpty() },
            loading = { EquipmentSkeleton(kind, it) }
        ) {
            val rows = remember(page, query, category, quality, sort) { page.rows(query, category, quality, sort) }
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = equipmentListPadding,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "controls", contentType = "controls") {
                    ExtractionBrowseControls(
                        query = query,
                        onQueryChange = { if (active()) query = it },
                        placeholder = if (kind == EquipmentKind.GUNS) texts.getString(R.string.combat_search_guns_ammo_or_sources) else texts.getString(R.string.combat_search_armor_or_sources),
                        summary = if (rows.size == page.series.size) "${rows.size} $unit" else "${rows.size} / ${page.series.size} $unit",
                        conditions = conditions,
                        onOpenFilters = { if (active()) { leaveSearch(); filtersOpen = true } },
                        filtersEnabled = page.series.isNotEmpty()
                    )
                }
                if (rows.isEmpty()) item(key = "empty") {
                    val hasFilters = category != null || quality != null
                    val onClear: (() -> Unit)? = when {
                        hasFilters -> ({ if (active()) clearFilters() })
                        query.isNotEmpty() -> ({ if (active()) query = "" })
                        else -> null
                    }
                    TacticalEmptyResults(
                        message = if (page.series.isEmpty()) texts.getString(R.string.combat_no_data_for, subject) else texts.getString(R.string.combat_no_matches_for, subject),
                        actionLabel = if (hasFilters) texts.getString(R.string.combat_clear_filters) else texts.getString(R.string.ui_clear_search),
                        onClear = onClear
                    )
                }
                items(rows, key = { it.series.key }, contentType = { "series" }) { row ->
                    EquipmentSeriesCard(kind, row, sort) {
                        if (active()) {
                            leaveSearch()
                            selectedSeries = row.series.key
                            selectedId = row.variant.id
                        }
                    }
                }
            }
        }
    }
    if (active()) modalState.SaveableStateProvider("equipment-dialogs") {
        if (filtersOpen && page.series.isNotEmpty()) {
            val filterActive = rememberActiveExtractionCallbacks { active() && filtersOpen }
            WikiSheetFrame(onDismiss = { if (filterActive()) filtersOpen = false }) {
                EquipmentFilterPanel(
                    kind, page, category, quality, sort,
                    onCategory = { if (filterActive()) category = it },
                    onQuality = { if (filterActive()) quality = it },
                    onSort = { if (filterActive()) sort = it },
                    onReset = if (conditions.isNotEmpty()) ({ if (filterActive()) { clearFilters(); sort = EquipmentSort.DEFAULT } }) else null,
                    onDismiss = { if (filterActive()) filtersOpen = false }
                )
            }
        }
        page.series.find { it.key == selectedSeries }?.let { series ->
            key(series.key) {
                val item = series.variants.find { it.id == selectedId } ?: series.variants.first()
                val detailActive = rememberActiveExtractionCallbacks { active() && selectedSeries == series.key }
                EquipmentDetail(
                    kind, series, item,
                    isActive = detailActive,
                    onSelect = { if (detailActive()) selectedId = it.id },
                    onOriginal = { if (detailActive()) onOpenWikiUrl(url) },
                    onDismiss = { if (detailActive()) selectedSeries = null }
                )
            }
        }
    }
}

internal val equipmentListPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)

@Composable
internal fun EquipmentSeriesCard(kind: EquipmentKind, row: EquipmentRow, sort: EquipmentSort, onClick: () -> Unit) {
    val texts = LocalResources.current
    val (series, variant) = row
    EquipmentSeriesCardFrame(
        accent = equipmentQualityColor(variant.quality, MaterialTheme.colorScheme.surfaceContainerLow),
        thumbnail = { EquipmentThumbnail(kind, variant, it) },
        onClick = onClick
    ) {
        Text(series.name, style = MaterialTheme.typography.titleMedium.tacticalTabular(), fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            EquipmentQualityLabel(variant.quality, asBadge = true)
            if (kind == EquipmentKind.GUNS && series.category.isNotBlank()) TacticalBadge(texts.extractionLabel(series.category))
            TacticalBadge(texts.getString(R.string.combat_tiers, series.variants.size), tabular = true)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (sort) {
                EquipmentSort.VALUE -> EquipmentCardStat(texts.getString(R.string.combat_value, variant.value ?: texts.getString(R.string.combat_unpublished)))
                EquipmentSort.RATE -> EquipmentCardStat(variant.lootText.substringBefore('·').trim().ifBlank { texts.getString(R.string.combat_spawn_rate_unknown) })
                else -> when (val stats = variant.stats) {
                    is EquipmentStats.Gun -> {
                        EquipmentCardStat(texts.getString(R.string.combat_damage, stats.damage))
                        EquipmentCardStat(texts.getString(R.string.combat_magazine, stats.magazine))
                    }
                    is EquipmentStats.Armor -> {
                        EquipmentCardStat(texts.getString(R.string.combat_armor_alt, stats.armor))
                        EquipmentCardStat(texts.getString(R.string.combat_hp, stats.health))
                    }
                }
            }
        }
    }
}

@Composable
internal fun EquipmentSeriesCardFrame(
    accent: Color,
    thumbnail: @Composable (Modifier) -> Unit,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    TacticalCard(compact = true, accentColor = accent, onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val imageWidth = if (LocalDensity.current.fontScale > 1.2f) 64.dp else 80.dp
            thumbnail(Modifier.size(imageWidth, 62.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp), content = content)
            if (onClick == null) Spacer(Modifier.width(18.dp))
            else Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EquipmentCardStat(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun EquipmentFilterPanel(
    kind: EquipmentKind, page: EquipmentPage, category: String?, quality: Int?, sort: EquipmentSort,
    onCategory: (String?) -> Unit, onQuality: (Int?) -> Unit, onSort: (EquipmentSort) -> Unit,
    onReset: (() -> Unit)?, onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    ExtractionFilterPanel(onReset, onDismiss) {
        if (page.categories.isNotEmpty()) item("category") {
            val label = if (kind == EquipmentKind.GUNS) texts.getString(R.string.combat_gun_type) else texts.getString(R.string.combat_set)
            ExtractionFilterGroup(label) {
                TacticalFilterChip(texts.getString(R.string.combat_all, label), category == null, onClick = { onCategory(null) })
                page.categories.forEach { value ->
                    TacticalFilterChip(texts.extractionLabel(value), category == value, onClick = { onCategory(value.takeUnless { it == category }) })
                }
            }
        }
        if (page.qualities.isNotEmpty()) item("quality") {
            ExtractionFilterGroup(texts.getString(R.string.combat_rarity)) {
                TacticalFilterChip(texts.getString(R.string.ui_rarity), quality == null, onClick = { onQuality(null) })
                page.qualities.forEach { option ->
                    val selected = quality == option.code
                    TacticalFilterChip(
                        texts.extractionLabel(option.label), selected, onClick = { onQuality(option.code.takeUnless { selected }) },
                        colorDot = equipmentQualityColor(option, extractionChoiceBackground(selected))
                    )
                }
            }
        }
        item("sort") {
            ExtractionFilterGroup(texts.getString(R.string.combat_sort_by)) {
                EquipmentSort.entries.filter {
                    when (it) {
                        EquipmentSort.DAMAGE -> kind == EquipmentKind.GUNS
                        EquipmentSort.ARMOR, EquipmentSort.HP -> kind == EquipmentKind.ARMOR
                        else -> true
                    }
                }.forEach { option ->
                    val label = if (option == EquipmentSort.DEFAULT) texts.extractionLabel(option.label) else texts.getString(R.string.combat_sort_descending, texts.extractionLabel(option.label))
                    TacticalFilterChip(label, sort == option, onClick = { onSort(option) })
                }
            }
        }
    }
}
