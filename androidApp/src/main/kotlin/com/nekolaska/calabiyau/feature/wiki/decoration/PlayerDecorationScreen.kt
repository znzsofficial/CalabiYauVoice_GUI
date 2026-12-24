package com.nekolaska.calabiyau.feature.wiki.decoration

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.decoration.api.LoadedDecorationPage
import com.nekolaska.calabiyau.feature.wiki.decoration.api.PlayerDecorationApi
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationItem
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationSection
import com.nekolaska.calabiyau.feature.wiki.hub.initialHubSearchSelection
import com.nekolaska.calabiyau.feature.wiki.hub.nativeWikiRoute
import kotlinx.coroutines.launch
import com.nekolaska.calabiyau.core.ui.AppShapes

internal data class DecorationEntryUi(val key: String, val item: DecorationItem)
internal data class DecorationGroupUi(val key: String, val title: String, val entries: List<DecorationEntryUi>)
private val keywordSeparator = Regex("""\s+""")

internal fun decorationGroups(sections: List<DecorationSection>): List<DecorationGroupUi> {
    val sectionKeys = catalogKeys(sections) { it.title }
    return sections.mapIndexed { index, section ->
        val itemKeys = catalogKeys(section.items) { it.stableKey }
        DecorationGroupUi(sectionKeys[index], section.title, section.items.mapIndexed { itemIndex, item ->
            DecorationEntryUi("${sectionKeys[index]}:${itemKeys[itemIndex]}", item)
        })
    }
}

/** A searchable catalog. Data source choices stay in the API; all entries retain their original groups. */
@Composable
fun PlayerDecorationScreen(title: String, pageName: String = title, onBack: () -> Unit, isActive: () -> Boolean = { true }) {
    // A page change must discard an earlier page's load state as well as its dialogs.
    key(pageName) { DecorationCatalogScreen(title, pageName, onBack, isActive) }
}

@Composable
private fun DecorationCatalogScreen(title: String, pageName: String, onBack: () -> Unit, isActive: () -> Boolean) {
    val state = rememberLoadState(
        initial = LoadedDecorationPage(emptyList(), false), key = pageName,
        cachedFetch = { PlayerDecorationApi.readPage(pageName, cacheOnly = true) },
        fetch = { force -> PlayerDecorationApi.readPage(pageName, force) }
    )
    val page = state.data
    var sections by remember(page) { mutableStateOf(page.sections) }
    var resolving by remember(page) { mutableStateOf(page.refreshImages != null) }
    LaunchedEffect(page) {
        try { page.refreshImages?.let { sections = it() } } finally { resolving = false }
    }
    val pendingImages = resolving || state.isShowingCachedPrefetch || state.isLoading
    val groups = remember(sections) { decorationGroups(sections) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    val initial = initialHubSearchSelection(remember(pageName) { nativeWikiRoute(pageName) })
    var detailKey by rememberSaveable { mutableStateOf(initial?.key) }
    val gridStates = rememberSaveableStateHolder()
    val effectiveCategory = category?.takeIf { id -> groups.any { it.key == id } }
    val selectedEntry = detailKey?.let { id -> groups.asSequence().flatMap { it.entries.asSequence() }.firstOrNull { it.key == id } }
    LaunchedEffect(groups, state.isLoading, state.isShowingCachedPrefetch, state.error, detailKey, category) {
        if (groups.isNotEmpty() && !state.isLoading && !state.isShowingCachedPrefetch && state.error == null) {
            category = effectiveCategory
            if (selectedEntry == null) detailKey = null
        }
    }
    val filtered = remember(groups, query, effectiveCategory) {
        val terms = query.trim().split(keywordSeparator).filter(String::isNotBlank)
        groups.filter { effectiveCategory == null || it.key == effectiveCategory }.mapNotNull { group ->
            val entries = group.entries.filter { entry ->
                val item = entry.item
                val text = "${group.title} ${item.name} ${item.description} ${item.specialDescription} ${item.source}"
                terms.all { text.contains(it, ignoreCase = true) }
            }
            group.copy(entries = entries).takeIf { entries.isNotEmpty() }
        }
    }
    val selectedGroup = groups.firstOrNull { it.key == effectiveCategory }
    val categoryLabel = selectedGroup?.title ?: stringResource(R.string.catalog_ui_categories)
    val hasCategories = groups.size > 1 || pageName in setOf("基板", "喷漆", "勋章")
    val notices = sections.mapNotNull { it.notice }.distinct()

    Scaffold(topBar = {
        TopAppBar(title = { Text(title, fontWeight = FontWeight.Bold) },
            navigationIcon = { BackNavButton(onClick = onBack) },
            actions = { RefreshActionButton(onClick = { state.reload(forceRefresh = true) }, enabled = !state.isLoading) })
    }) { padding ->
        gridStates.SaveableStateProvider(category ?: "all") {
            val gridState = rememberLazyGridState()
            val scope = rememberCoroutineScope()
            val keyboard = LocalSoftwareKeyboardController.current
            fun updateQuery(value: String) {
                query = value
                scope.launch { gridState.scrollToItem(0) }
            }
            Column(Modifier.fillMaxSize().padding(padding)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchBar(modifier = Modifier.weight(1f), keyword = query, onKeywordChange = ::updateQuery,
                        onClear = { updateQuery("") }, isSearching = false,
                        placeholder = stringResource(R.string.catalog_ui_decor_hint))
                    if (hasCategories) FilledTonalIconButton(
                        onClick = { keyboard?.hide(); showCategories = true },
                        enabled = groups.size > 1,
                        modifier = Modifier.size(48.dp),
                        shape = AppShapes.compactCard,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (effectiveCategory != null)
                                MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (effectiveCategory != null)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        BadgedBox(badge = { if (effectiveCategory != null) Badge() }) {
                            Icon(Icons.Outlined.Tune, stringResource(R.string.catalog_ui_category_selected, categoryLabel))
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = AppShapes.capsule,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            if (state.isLoading && groups.isEmpty()) stringResource(R.string.catalog_ui_loading_catalog)
                            else stringResource(R.string.catalog_ui_decor_total, categoryLabel, filtered.sumOf { it.entries.size }),
                            Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (query.isNotBlank() || effectiveCategory != null) TextButton(
                        onClick = { updateQuery(""); category = null },
                        shape = AppShapes.capsule
                    ) { Text(stringResource(R.string.catalog_ui_reset)) }
                }
                val fontScale = LocalDensity.current.fontScale
                ApiResourceContent(state, modifier = Modifier.weight(1f), isDataEmpty = { it.sections.isEmpty() },
                    loading = { DecorationCatalogSkeleton(it, hasCategories) }) {
                    LazyVerticalGrid(columns = GridCells.Adaptive(150.dp * fontScale.coerceAtLeast(1f)), state = gridState,
                        modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (notices.isNotEmpty()) item("notice", span = { GridItemSpan(maxLineSpan) }) {
                            Surface(
                                shape = AppShapes.compactCard,
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Info, contentDescription = null,
                                        modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        notices.joinToString("\n"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (filtered.isEmpty()) item("empty", span = { GridItemSpan(maxLineSpan) }) {
                            CatalogEmptyResults(message = stringResource(R.string.catalog_ui_no_decor), onClear = { updateQuery(""); category = null })
                        }
                        filtered.forEach { group ->
                            if (groups.size > 1) item("heading:${group.key}", span = { GridItemSpan(maxLineSpan) }, contentType = "heading") {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp).semantics { heading() },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        group.title,
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Surface(
                                        shape = AppShapes.capsule,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            "${group.entries.size}",
                                            Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            items(group.entries, key = { it.key }, contentType = { "decoration" }) { entry ->
                                DecorationCatalogCard(entry.item, retryKey = page, pendingImages = pendingImages, modifier = Modifier.animateItem(
                                    fadeInSpec = tween(160), placementSpec = tween(200), fadeOutSpec = tween(100)),
                                    onClick = { if (isActive()) { keyboard?.hide(); detailKey = entry.key } })
                            }
                        }
                    }
                }
            }
        }
    }
    if (showCategories && isActive()) WikiSelectionSheet(title = stringResource(R.string.catalog_ui_choose_category), onDismiss = { showCategories = false }) {
        item("all") { SelectionOptionRow(label = stringResource(R.string.catalog_ui_categories), selected = effectiveCategory == null,
            onClick = { category = null; showCategories = false }) }
        items(groups, key = { it.key }) { group ->
            SelectionOptionRow(label = "${group.title}（${group.entries.size}）", selected = effectiveCategory == group.key,
                onClick = { category = group.key; showCategories = false })
        }
    }
    if (selectedEntry != null && isActive()) key(selectedEntry.key) {
        var previewSlot by remember { mutableStateOf<String?>(null) }
        DecorationDetailSheet(selectedEntry.item, pendingImages = pendingImages, onDismiss = { if (detailKey == selectedEntry.key) detailKey = null },
            onPreview = { if (isActive() && detailKey == selectedEntry.key) previewSlot = it })
        previewSlot?.let { slot ->
            val image = selectedEntry.item.previewFor(slot)
            if (image == null) {
                LaunchedEffect(slot) { if (previewSlot == slot) previewSlot = null }
            } else {
                ImagePreviewDialog(model = image.url, contentDescription = image.title,
                    onDismiss = { if (previewSlot == slot) previewSlot = null }, saveConfirmationLabel = image.title)
            }
        }
    }
}
