package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.core.ui.wikiDiagnostic
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.ErrorState
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.OfflineBanner
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.core.ui.rememberLoadState

import com.nekolaska.calabiyau.feature.wiki.extraction.api.extractionDropRateApi
import com.nekolaska.calabiyau.feature.wiki.extraction.api.fetchExtractionDropPage
import com.nekolaska.calabiyau.feature.wiki.extraction.api.rememberDropArtwork
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropArtworkIndex
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropNavigation
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropRate
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropSourceRecord
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropSourceSearch
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropTask
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionDropView
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntryType
import com.nekolaska.calabiyau.feature.wiki.extraction.model.buildDropLookup
import com.nekolaska.calabiyau.feature.wiki.extraction.model.dropSourceRecords
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionEntriesForView
import com.nekolaska.calabiyau.feature.wiki.extraction.model.linkedDropContainer
import com.nekolaska.calabiyau.feature.wiki.extraction.model.linkedDropSharedPool
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionCatalogRemoteSource
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionDropPage
import data.ApiResult
import data.ErrorKind
import data.SharedJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val dropReferenceTitle = "掉落池与首领阶段"

private fun dropLoadMessage(texts: android.content.res.Resources, subject: String, kind: ErrorKind) = when (kind) {
    ErrorKind.PARSE -> texts.getString(R.string.combat_incomplete_data_for, subject)
    ErrorKind.TIMEOUT -> texts.getString(R.string.combat_timed_out_loading, subject)
    ErrorKind.CDN_BLOCKED -> texts.getString(R.string.combat_wiki_access_restricted_could_not_load, subject)
    else -> texts.getString(R.string.combat_failed_to_load, subject)
}

private fun dropSourceDiagnostics(texts: android.content.res.Resources, container: ApiResult.Error?, catalog: ApiResult.Error?) = listOfNotNull(
    container?.let { texts.getString(R.string.combat_container_drops_alt, it.wikiDiagnostic(texts)) }, catalog?.let { texts.getString(R.string.combat_source_notes_alt, it.wikiDiagnostic(texts)) }
).joinToString("\n")

@Composable
private fun DropLoadIssue(
    difficulty: DropDifficulty,
    subject: String,
    error: ApiResult.Error,
    hasPreviousContent: Boolean = false,
    onRetry: () -> Unit
) {
    val texts = LocalResources.current
    if (difficulty.isLegacy) {
        Text(texts.getString(R.string.combat_no_cached_data_for, subject), style = MaterialTheme.typography.bodySmall)
    } else {
        WikiListGroupError(
            message = error.wikiDiagnostic(texts),
            loading = false,
            title = if (hasPreviousContent) texts.getString(R.string.extraction_field, subject, texts.extractionRefreshError(error.kind))
                else dropLoadMessage(texts, subject, error.kind),
            modifier = Modifier,
            retryLabel = texts.getString(R.string.combat_retry, subject),
            onRetry = onRetry
        )
    }
}

@Composable
private fun <T> rememberDifficultyLoadState(
    initial: T, difficulty: DropDifficulty, enabled: Boolean,
    fetch: suspend (cacheOnly: Boolean, force: Boolean) -> ApiResult<T>
) = if (difficulty.isLegacy) rememberLoadState(initial, enabled = enabled) { fetch(true, false) }
else rememberLoadState(initial, enabled = enabled, cachedFetch = { fetch(true, false) }, fetch = { fetch(false, it) })

private fun dropNavigationSaver(initial: DropNavigation) = Saver<DropNavigation, String>(
    save = { SharedJson.encodeToString(it) },
    restore = { encoded -> runCatching { SharedJson.decodeFromString<DropNavigation>(encoded) }
        .getOrNull()?.takeIf { it.history.isNotEmpty() } ?: initial }
)

@Composable
internal fun ExtractionDropsScreen(
    onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit, isActive: () -> Boolean = { true },
    initialTask: DropTask = DropTask.ITEMS,
    initialDifficulty: DropDifficulty = DropDifficulty.BASE
) {
    var difficulty by rememberSaveable(initialDifficulty) { mutableStateOf(initialDifficulty) }
    var taskOnSwitch by rememberSaveable(initialTask) { mutableStateOf(initialTask) }
    var hasLegacyCache by remember { mutableStateOf(false) }
    val pageActive = isActive()
    LaunchedEffect(pageActive) {
        if (pageActive) hasLegacyCache = withContext(Dispatchers.IO) { ExtractionCatalogRemoteSource.hasLegacyDropCache() }
    }
    val uiState = rememberSaveableStateHolder()
    val detailState = rememberSaveableStateHolder()
    val current = difficulty
    key(current) {
        DropDifficultyScreen(
            current, taskOnSwitch, hasLegacyCache, uiState, detailState, onBack, onOpenWikiUrl,
            isActive = { difficulty == current && isActive() },
            onDifficultyChange = { next, task ->
                if (difficulty == current && isActive()) {
                    taskOnSwitch = task
                    difficulty = next
                }
            }
        )
    }
}

@Composable
private fun DropDifficultyScreen(
    difficulty: DropDifficulty, initialTask: DropTask, hasLegacyCache: Boolean,
    uiState: SaveableStateHolder, detailState: SaveableStateHolder,
    onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit, isActive: () -> Boolean,
    onDifficultyChange: (DropDifficulty, DropTask) -> Unit
) {
    val texts = LocalResources.current
    val initial = remember(initialTask) { DropNavigation(initialTask) }
    var navigation by rememberSaveable(initialTask, stateSaver = remember(initial) { dropNavigationSaver(initial) }) {
        mutableStateOf(initial)
    }
    val displayedNavigation = navigation
    val location = displayedNavigation.current
    val focus = LocalFocusManager.current
    val activeVisit = rememberActiveExtractionCallbacks(isActive)
    fun refreshResource(resource: LoadState<*>) {
        if (!difficulty.isLegacy && activeVisit() && navigation === displayedNavigation &&
            !resource.isWikiListPending) {
            resource.reload(forceRefresh = true)
        }
    }

    fun navigate(change: (DropNavigation) -> DropNavigation) {
        if (activeVisit() && navigation === displayedNavigation) {
            focus.clearFocus()
            navigation = change(navigation)
        }
    }
    fun goBack() {
        // A dismiss animation or a second tap must not pop the next location in the same frame.
        if (!activeVisit() || navigation !== displayedNavigation) return
        if (navigation.canGoBack) navigation = navigation.back() else onBack()
    }
    fun openWikiArticle(article: String) {
        if (activeVisit() && navigation === displayedNavigation) onOpenWikiUrl(extractionArticleUrl(article))
    }

    // Declared before the sheets: a modal's own back handler retains priority.
    val pageActive = activeVisit()
    BackHandler(enabled = pageActive && navigation.canGoBack) { goBack() }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(pageActive) { if (pageActive) started = true }
    // Typing, changing quality and browsing sources do not request probability shards. A different
    // name owns a separate LoadState so a late response cannot appear under the new item's header.
    val rates = location.itemName?.takeIf { location.showItemRates && location.task == DropTask.ITEMS && location.reference == null }?.let { name ->
        key(name) {
            val api = extractionDropRateApi(difficulty)
            rememberDifficultyLoadState(emptyList<DropRate>(), difficulty, enabled = started) { cacheOnly, force ->
                api.fetch(name, cacheOnly = cacheOnly, forceRefresh = force)
            }
        }
    }
    val containers = rememberDifficultyLoadState(emptyList<ExtractionEntry>(), difficulty, enabled = started) { cacheOnly, force ->
        fetchExtractionDropPage(difficulty, ExtractionDropPage.TABLE, cacheOnly, force)
    }
    val containersPending = containers.isWikiListPending
    var catalogRequested by remember { mutableStateOf(false) }
    // Prefetch source notes once the first core request settles (success or failure), before any
    // optional image network work. A cached prefetch alone does not mean the request has settled.
    val catalogRequired = location.task == DropTask.SOURCES || location.reference != null || location.hasDetail || !containersPending
    LaunchedEffect(pageActive, catalogRequired) { if (pageActive && catalogRequired) catalogRequested = true }
    val catalog = rememberDifficultyLoadState(emptyList<ExtractionEntry>(), difficulty, enabled = catalogRequested) { cacheOnly, force ->
        fetchExtractionDropPage(difficulty, ExtractionDropPage.CATALOG, cacheOnly, force)
    }
    val catalogPending = (catalogRequested || catalogRequired) && catalog.isWikiListPending
    // Disk artwork can appear early. LoadState starts loading=true even while disabled, so this
    // also closes the first enabled frame before its reload effect actually starts.
    val artwork = rememberDropArtwork(enabled = pageActive && containers.data.isNotEmpty(), catalogEntries = catalog.data,
        allowNetwork = !difficulty.isLegacy && !containersPending && catalogRequested && !catalog.isWikiListPending)
    val active = if (location.reference != null) catalog else containers
    val browsingSources = location.task == DropTask.SOURCES && location.reference == null
    val containerError = containers.error.takeUnless { containersPending }
    val catalogError = catalog.error.takeUnless { catalogPending }
    val refreshTarget: LoadState<*> = rates ?: active
    val canRefresh = pageActive && !difficulty.isLegacy && !location.hasDetail &&
        !refreshTarget.isWikiListPending && (!browsingSources || !catalog.isWikiListPending)
    fun refreshCurrent() {
        if (location.hasDetail || refreshTarget.isWikiListPending || (browsingSources && catalog.isWikiListPending)) return
        refreshResource(refreshTarget)
        if (browsingSources) refreshResource(catalog)
    }
    fun retrySourceErrors() {
        if (containerError != null && containers.error === containerError) refreshResource(containers)
        if (catalogError != null && catalog.error === catalogError) refreshResource(catalog)
    }
    val page = if (location.reference != null || rates != null) difficulty.catalogPage else difficulty.containersPage
    val containerEntries = containers.data
    val lookup by remember(containerEntries) { lazy(LazyThreadSafetyMode.NONE) { buildDropLookup(containerEntries) } }
    val sourceRecords = remember(containers.data, catalog.data) { dropSourceRecords(containers.data, catalog.data) }
    val refreshing = pageActive && !difficulty.isLegacy && !location.hasDetail && when {
        browsingSources -> (containersPending || catalogPending) && sourceRecords.isNotEmpty()
        rates != null -> rates.isWikiListPending && rates.data.isNotEmpty()
        else -> active.isWikiListPending && active.data.isNotEmpty()
    }
    val contentKey = if (location.reference == null && location.task == DropTask.ITEMS && location.itemName != null)
        SharedJson.encodeToString(navigation.contentStatePath) else location.contentKey
    val hasStages = catalog.data.any { it.type == ExtractionEntryType.DROP_STAGE }
    LaunchedEffect(pageActive, hasStages, catalogPending, catalog.error, location.reference) {
        if (pageActive && !hasStages && catalog.data.isNotEmpty() && !catalogPending && catalog.error == null &&
            location.reference == ExtractionDropView.STAGES) navigate { it.selectReference(ExtractionDropView.POOLS) }
    }
    var moreActions by remember(displayedNavigation, pageActive) { mutableStateOf(false) }
    // Animate the single active subtree: outgoing pages never retain sheets or duplicate saved-state owners.
    val entrance = remember { Animatable(1f) }
    var lastContentKey by remember { mutableStateOf(contentKey) }
    LaunchedEffect(contentKey) {
        if (lastContentKey == contentKey) return@LaunchedEffect
        lastContentKey = contentKey
        entrance.snapTo(0f)
        entrance.animateTo(1f, tween(DropMotion.page, easing = FastOutSlowInEasing))
    }

    val background = MaterialTheme.colorScheme.background
    Scaffold(containerColor = background, topBar = {
        TopAppBar(
            title = { Text(if (location.reference != null) texts.getString(R.string.combat_drop_pools_and_boss_stages) else texts.getString(R.string.combat_drop_lookup),
                Modifier.semantics { heading() }, fontWeight = FontWeight.Bold) },
            navigationIcon = { BackNavButton(onClick = ::goBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = background, scrolledContainerColor = background),
            actions = {
                if (!difficulty.isLegacy) RefreshActionButton(
                    onClick = ::refreshCurrent,
                    enabled = canRefresh
                )
                if (!difficulty.isLegacy || location.reference == null) Box {
                    IconButton(onClick = { moreActions = true }, enabled = pageActive && !location.hasDetail) {
                        Icon(Icons.Outlined.MoreVert, texts.getString(R.string.ui_more_actions))
                    }
                    DropdownMenu(expanded = moreActions && pageActive, onDismissRequest = { moreActions = false }) {
                        if (location.reference == null) DropdownMenuItem(
                            text = { Text(texts.getString(R.string.combat_drop_pools_and_boss_stages)) },
                            leadingIcon = { Icon(Icons.Outlined.Info, null) },
                            onClick = { moreActions = false; navigate { it.openReference() } }
                        )
                        if (!difficulty.isLegacy) DropdownMenuItem(
                            text = { Text(texts.getString(R.string.combat_chinese_wiki)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) },
                            onClick = {
                                moreActions = false
                                openWikiArticle(page)
                            }
                        )
                    }
                }
            }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            DropScopeControls(
                difficulty = difficulty, showLegacy = hasLegacyCache || difficulty.isLegacy,
                selectedTask = location.task.takeIf { location.reference == null },
                enabled = pageActive && !location.hasDetail,
                onSelectTask = { task -> if (location.task != task) navigate { it.selectTask(task) } },
                onSelectDifficulty = { next ->
                    if (navigation === displayedNavigation && activeVisit()) {
                        focus.clearFocus()
                        onDifficultyChange(next, location.task)
                    }
                }
            )
            val reference = location.reference
            if (reference != null && hasStages) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(ExtractionDropView.POOLS to texts.getString(R.string.combat_drop_pools), ExtractionDropView.STAGES to texts.getString(R.string.combat_boss_stages)).forEach { [view, label] ->
                        TacticalFilterChip(label, selected = reference == view,
                            onClick = { if (reference != view) navigate { it.selectReference(view) } },
                            enabled = pageActive && !location.hasDetail,
                            modifier = Modifier.semantics { role = Role.Tab })
                    }
                }
            }
            Box(Modifier.weight(1f).graphicsLayer {
                alpha = 0.55f + 0.45f * entrance.value
                translationY = (1f - entrance.value) * 8.dp.toPx()
            }) {
                uiState.SaveableStateProvider("${difficulty.key}:$contentKey") {
                    PullToRefreshBox(
                        isRefreshing = refreshing,
                        enabled = canRefresh || refreshing,
                        onRefresh = ::refreshCurrent,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val activeError = if (reference != null) catalogError else containerError
                        val blockingError: (@Composable () -> Unit)? = if (activeError != null &&
                            !difficulty.isLegacy && location.itemName == null && active.data.isEmpty()) {
                            {
                                ErrorState(message = activeError.wikiDiagnostic(texts), kind = activeError.kind, onRetry = {
                                    if (active.error === activeError) refreshResource(active)
                                })
                            }
                        } else null
                        val status: @Composable () -> Unit = {
                            if (active.isOffline && !active.isShowingCachedPrefetch) OfflineBanner(ageMs = active.cacheAgeMs)
                            activeError?.let { error ->
                                val subject = if (reference != null) texts.getString(R.string.combat_drop_catalog) else texts.getString(R.string.combat_container_drops)
                                DropLoadIssue(difficulty, subject, error, active.data.isNotEmpty()) {
                                    if (active.error === error) refreshResource(active)
                                }
                            }
                        }
                        when {
                            browsingSources -> {
                                val error = containerError ?: catalogError
                                val pending = containersPending || catalogPending
                                ExtractionDropBrowser(
                                    sourceRecords, artwork, catalogEntries = catalog.data,
                                    isActive = pageActive,
                                    partialSources = containers.data.isEmpty() != catalog.data.isEmpty(),
                                    loading = pending,
                                    loadFailed = error != null,
                                    filtersAuthoritative = !pending && error == null,
                                    blockingError = if (!difficulty.isLegacy && !pending && sourceRecords.isEmpty() && error != null) {
                                        {
                                            val kind = if (containerError != null && catalogError != null &&
                                                containerError.kind != catalogError.kind) ErrorKind.UNKNOWN else error.kind
                                            ErrorState(message = dropSourceDiagnostics(texts, containerError, catalogError),
                                                kind = kind, onRetry = ::retrySourceErrors)
                                        }
                                    } else null,
                                    status = {
                                        if (containers.isOffline && !containers.isShowingCachedPrefetch) {
                                            Text(texts.getString(R.string.combat_container_drops), style = MaterialTheme.typography.labelMedium)
                                            OfflineBanner(ageMs = containers.cacheAgeMs)
                                        }
                                        if (catalog.isOffline && !catalog.isShowingCachedPrefetch) {
                                            Text(texts.getString(R.string.combat_source_notes), style = MaterialTheme.typography.labelMedium)
                                            OfflineBanner(ageMs = catalog.cacheAgeMs)
                                        }
                                        if (sourceRecords.isNotEmpty() || !pending) when {
                                            containerError != null && catalogError != null -> {
                                                if (difficulty.isLegacy) {
                                                    Text(texts.getString(R.string.combat_no_cached_drop_sources), style = MaterialTheme.typography.bodySmall)
                                                } else WikiListGroupError(
                                                    message = dropSourceDiagnostics(texts, containerError, catalogError),
                                                    loading = false,
                                                    title = texts.getString(R.string.combat_could_not_refresh_sources_showing_previous_data),
                                                    retryLabel = texts.getString(R.string.combat_retry_drop_sources),
                                                    onRetry = ::retrySourceErrors
                                                )
                                            }
                                            containerError != null -> DropLoadIssue(difficulty, texts.getString(R.string.combat_container_drops), containerError,
                                                containers.data.isNotEmpty(), onRetry = ::retrySourceErrors)
                                            catalogError != null -> DropLoadIssue(difficulty, texts.getString(R.string.combat_source_notes), catalogError,
                                                catalog.data.isNotEmpty(), onRetry = ::retrySourceErrors)
                                            else -> Unit
                                        }
                                    }, onSelect = { record, query ->
                                        navigate {
                                            if (record.isContainer) it.openContainer(record.entry.id, query)
                                            else it.openSource(record.entry.id, query)
                                        }
                                    }
                                )
                            }
                            reference != null -> {
                                val referenceRecords = remember(catalog.data, reference) {
                                    extractionEntriesForView(catalog.data, reference).map { DropSourceRecord(it, false) }
                                }
                                ExtractionDropBrowser(
                                    referenceRecords, artwork,
                                    isActive = pageActive,
                                    filtersAuthoritative = !catalogPending && catalogError == null,
                                    view = reference, loading = catalogPending, loadFailed = catalogError != null,
                                    blockingError = blockingError,
                                    status = status, onSelect = { record, query -> navigate { it.openSource(record.entry.id, query) } }
                                )
                            }
                            else -> ExtractionDropLookupList(
                                lookup, location.itemName, location.itemQuality,
                                onChooseItem = { item -> if (item == null) goBack() else navigate { it.openItem(item) } },
                                onSource = { source -> navigate { it.openContainer(source.id, location.itemName.orEmpty(), location.itemQuality) } },
                                artwork = artwork, isActive = pageActive, rates = rates, onShowRates = { show -> navigate { it.showItemRates(show) } },
                                onRefreshRates = if (rates != null && !difficulty.isLegacy) ({ refreshResource(rates) }) else null,
                                loading = containersPending, loadFailed = containerError != null, status = status,
                                blockingError = blockingError,
                                filtersAuthoritative = !containersPending && containerError == null,
                                backLabel = if (navigation.history.dropLast(1).lastOrNull()?.hasDetail == true) texts.getString(R.string.combat_back_to_source_details) else texts.getString(R.string.combat_back_to_items)
                            )
                        }
                    }
                }
            }
        }
    }

    val source = catalog.data.firstOrNull { it.id == location.sourceId }
    val container = if (location.linkedPool && source != null) linkedDropContainer(source, containers.data)
        else containers.data.firstOrNull { it.id == location.containerId }
    val sharedPool = if (location.linkedPool && source != null && source.containerId == null)
        linkedDropSharedPool(source, catalog.data) else null
    val detailKey = "${difficulty.key}:${SharedJson.encodeToString(navigation.history)}"
    // Even the unresolved/loading sheet belongs to one visit. Never reuse its modal/callback
    // instance for the next hop while an earlier dismiss animation is completing.
    if (pageActive) key(detailKey) {
        when {
            location.linkedPool && container == null && sharedPool == null -> ExtractionFixedSheet(
                onDismiss = ::goBack,
                footer = { ExtractionSheetFooter(texts.getString(R.string.combat_back_to_source_notes), ::goBack) }
            ) {
                item("title") {
                    Text(source?.name ?: texts.getString(R.string.combat_possible_items), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                when {
                    (source?.containerId != null && containersPending) || catalogPending -> item("loading") {
                        DropLoadingRows(texts.getString(R.string.combat_loading_possible_items), count = 2) { DropLookupRowSkeleton() }
                    }
                    source?.containerId != null && containerError != null -> item("error") {
                        DropLoadIssue(difficulty, texts.getString(R.string.combat_container_drops), containerError) {
                            if (containers.error === containerError) refreshResource(containers)
                        }
                    }
                    catalogError != null -> item("error") {
                        DropLoadIssue(difficulty, texts.getString(R.string.combat_source_notes), catalogError) {
                            if (catalog.error === catalogError) refreshResource(catalog)
                        }
                    }
                    else -> item("unlinked") {
                        TacticalEmptyResults(texts.getString(R.string.combat_no_matching_drop_pool))
                    }
                }
            }
            sharedPool != null -> detailState.SaveableStateProvider(detailKey) {
                ExtractionDetailSheet(
                    sourcePoolDetail(source!!, sharedPool, texts.getString(R.string.extraction_item_list, source.name)),
                    location.query, resource = catalog, sharedSourceList = true,
                    artwork = artwork, onFindItem = { item -> navigate { it.openItem(item) } }, difficulty = difficulty,
                    onRefresh = { refreshResource(catalog) },
                    dismissLabel = texts.getString(R.string.combat_back_to_source_notes), onDismiss = ::goBack
                )
            }
            container != null -> detailState.SaveableStateProvider(detailKey) {
                val notes = sourceRecords.singleOrNull { it.isContainer && it.entry.id == container.id }?.sourceNotes
                ExtractionDetailSheet(
                    container, location.query, resource = containers, containerDetails = true,
                    initialPoolQuality = location.poolQuality,
                    onFindItem = { item -> navigate { it.openItem(item) } },
                    artwork = artwork, difficulty = difficulty,
                    onViewSourceNotes = notes?.let { note -> { navigate { it.openSource(note.id) } } },
                    onRefresh = { refreshResource(containers) },
                    dismissLabel = texts.getString(R.string.combat_previous_page), onDismiss = ::goBack
                )
            }
            source != null -> detailState.SaveableStateProvider(detailKey) {
                val sourcePool = linkedDropSharedPool(source, catalog.data)
                ExtractionDetailSheet(
                    source, location.query, resource = catalog, artwork = artwork, difficulty = difficulty,
                    evidenceGroups = sourcePool?.dropPoolGroups ?: source.dropPoolGroups,
                    onFindItem = { item -> navigate { it.openItem(item) } },
                    onViewCompletePool = if (source.type == ExtractionEntryType.DROP_SOURCE &&
                        (source.containerId != null || sourcePool != null))
                        ({ navigate { it.openLinkedPool() } }) else null,
                    onViewTableOriginal = if (!difficulty.isLegacy && source.type == ExtractionEntryType.DROP_SOURCE &&
                        source.containerId == null && sourcePool == null) ({ openWikiArticle(difficulty.containersPage) }) else null,
                    onRefresh = { refreshResource(catalog) },
                    dismissLabel = texts.getString(R.string.combat_previous_page), onDismiss = ::goBack
                )
            }
            location.hasDetail -> ExtractionFixedSheet(
                onDismiss = ::goBack,
                footer = { ExtractionSheetFooter(texts.getString(R.string.combat_previous_page), ::goBack) }
            ) {
                item("missing") {
                    val pending = if (location.sourceId != null) catalogPending else containersPending
                    val resource = if (location.sourceId != null) catalog else containers
                    val error = resource.error
                    when {
                        pending -> DropLoadingRows(texts.getString(R.string.combat_loading_source_details), count = 1) { DropSourceCardSkeleton(withCandidateArt = false) }
                        error != null -> DropLoadIssue(difficulty, texts.getString(R.string.combat_source_details), error) {
                            if (resource.error === error) refreshResource(resource)
                        }
                        else -> TacticalEmptyResults(texts.getString(R.string.combat_source_not_found))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DropScopeControls(
    difficulty: DropDifficulty, showLegacy: Boolean, selectedTask: DropTask?,
    onSelectTask: (DropTask) -> Unit, onSelectDifficulty: (DropDifficulty) -> Unit,
    enabled: Boolean = true
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (selectedTask != null) {
            DropTaskSwitcher(selectedTask, enabled, onSelectTask)
        }
        DropDifficultyPicker(difficulty, showLegacy, enabled, onSelectDifficulty)
    }
}

@Composable
private fun DropDifficultyPicker(difficulty: DropDifficulty, showLegacy: Boolean, enabled: Boolean, onSelect: (DropDifficulty) -> Unit) {
    val texts = LocalResources.current
    var expanded by remember(enabled) { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.heightIn(min = 52.dp),
            shape = TacticalStyle.tileShape,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = TacticalStyle.cardBorder(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                texts.extractionLabel(difficulty.label),
                Modifier.clearAndSetSemantics {
                    contentDescription = if (difficulty.isLegacy) texts.extractionLabel(difficulty.label) else texts.getString(R.string.combat_difficulty, texts.extractionLabel(difficulty.label))
                },
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }) {
            val options = if (showLegacy) DropDifficulty.current + DropDifficulty.LEGACY else DropDifficulty.current
            options.forEach { option ->
                SelectableDropdownMenuItem(
                    selected = difficulty == option,
                    text = { Text(texts.extractionLabel(option.label)) },
                    shapes = MenuDefaults.itemShapes(),
                    onClick = {
                        expanded = false
                        if (difficulty != option) onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun DropTaskSwitcher(selectedTask: DropTask, enabled: Boolean, onSelect: (DropTask) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = TacticalStyle.tileShape,
        color = colors.surfaceContainerLow,
        border = TacticalStyle.cardBorder()
    ) {
        FlowRow(
            Modifier.selectableGroup().padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            DropTask.entries.forEach { task ->
                val isSelected = selectedTask == task
                val textColor = (if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant).let {
                    if (enabled) it else it.copy(alpha = 0.38f)
                }
                Box(
                    modifier = Modifier
                        .clip(TacticalStyle.badgeShape)
                        .background(if (isSelected) colors.primaryContainer else Color.Transparent)
                        .selectable(selected = isSelected, enabled = enabled, role = Role.Tab, onClick = { onSelect(task) })
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(androidx.compose.ui.res.stringResource(task.displayRes), style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = textColor)
                }
            }
        }
    }
}

/** A shared pool proves membership only, even when two sources are in the same section. */
internal fun sourcePoolDetail(source: ExtractionEntry, pool: ExtractionEntry, title: String = source.name): ExtractionEntry =
    pool.copy(name = title, category = source.category, sourceCategory = source.category,
        description = source.description, sectionIntroduction = source.sectionIntroduction,
        containerId = null, dropCountState = source.dropCountState,
        fields = pool.fields.filter { it.label == "池规模" } +
            source.fields.filter { it.label in setOf("掉落件数", "本节掉落说明", "抽中率最高") })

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
