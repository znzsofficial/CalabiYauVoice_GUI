package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.OfflineBanner
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.SelectionOptionRow
import com.nekolaska.calabiyau.core.ui.WikiContentSheet
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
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

private fun dropLoadMessage(subject: String, kind: ErrorKind) = when (kind) {
    ErrorKind.PARSE -> "暂时无法显示完整的$subject"
    ErrorKind.TIMEOUT -> "${subject}加载超时"
    ErrorKind.CDN_BLOCKED -> "Wiki 暂时限制访问，无法加载$subject"
    else -> "${subject}加载失败"
}

@Composable
private fun DropLoadIssue(difficulty: DropDifficulty, subject: String, kind: ErrorKind, onRetry: () -> Unit) {
    if (difficulty.isLegacy) Text("本机没有可用的${subject}缓存", style = MaterialTheme.typography.bodySmall)
    else DropErrorBanner(dropLoadMessage(subject, kind), "重试", onRetry)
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
    val initial = remember(initialTask) { DropNavigation(initialTask) }
    var navigation by rememberSaveable(initialTask, stateSaver = remember(initial) { dropNavigationSaver(initial) }) {
        mutableStateOf(initial)
    }
    val displayedNavigation = navigation
    val location = displayedNavigation.current
    val focus = LocalFocusManager.current
    fun navigate(change: (DropNavigation) -> DropNavigation) {
        if (isActive() && navigation === displayedNavigation) {
            focus.clearFocus()
            navigation = change(navigation)
        }
    }
    fun goBack() {
        // A dismiss animation or a second tap must not pop the next location in the same frame.
        if (!isActive() || navigation !== displayedNavigation) return
        if (navigation.canGoBack) navigation = navigation.back() else onBack()
    }
    fun openWikiArticle(article: String) {
        if (isActive() && navigation === displayedNavigation) onOpenWikiUrl(extractionArticleUrl(article))
    }

    // Declared before the sheets: a modal's own back handler retains priority.
    BackHandler(enabled = isActive() && navigation.canGoBack) { goBack() }
    val pageActive = isActive()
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
    val containersPending = containers.isLoading || containers.isShowingCachedPrefetch
    var catalogRequested by remember { mutableStateOf(false) }
    // Prefetch source notes once the first core request settles (success or failure), before any
    // optional image network work. A cached prefetch alone does not mean the request has settled.
    val catalogRequired = location.task == DropTask.SOURCES || location.reference != null || location.hasDetail || !containersPending
    LaunchedEffect(pageActive, catalogRequired) { if (pageActive && catalogRequired) catalogRequested = true }
    val catalog = rememberDifficultyLoadState(emptyList<ExtractionEntry>(), difficulty, enabled = catalogRequested) { cacheOnly, force ->
        fetchExtractionDropPage(difficulty, ExtractionDropPage.CATALOG, cacheOnly, force)
    }
    val catalogPending = (catalogRequested || catalogRequired) && (catalog.isLoading || catalog.isShowingCachedPrefetch)
    // Disk artwork can appear early. LoadState starts loading=true even while disabled, so this
    // also closes the first enabled frame before its reload effect actually starts.
    val artwork = rememberDropArtwork(enabled = isActive() && containers.data.isNotEmpty(), catalogEntries = catalog.data,
        allowNetwork = !difficulty.isLegacy && !containersPending && catalogRequested && !catalog.isLoading && !catalog.isShowingCachedPrefetch)
    val active = if (location.reference != null) catalog else containers
    fun refreshCurrent() {
        if (difficulty.isLegacy) return
        if (rates != null) { rates.reload(forceRefresh = true); return }
        active.reload(forceRefresh = true)
        if (location.task == DropTask.SOURCES && location.reference == null) catalog.reload(forceRefresh = true)
    }
    val page = if (location.reference != null || rates != null) difficulty.catalogPage else difficulty.containersPage
    val containerEntries = containers.data
    val lookup by remember(containerEntries) { lazy(LazyThreadSafetyMode.NONE) { buildDropLookup(containerEntries) } }
    val sourceRecords = remember(containers.data, catalog.data) { dropSourceRecords(containers.data, catalog.data) }
    val contentKey = if (location.reference == null && location.task == DropTask.ITEMS && location.itemName != null)
        SharedJson.encodeToString(navigation.contentStatePath) else location.contentKey
    val hasStages = catalog.data.any { it.type == ExtractionEntryType.DROP_STAGE }
    LaunchedEffect(hasStages, catalogPending, catalog.error, location.reference) {
        if (!hasStages && catalog.data.isNotEmpty() && !catalogPending && catalog.error == null &&
            location.reference == ExtractionDropView.STAGES) navigate { it.selectReference(ExtractionDropView.POOLS) }
    }
    var moreActions by remember(location.task, location.reference) { mutableStateOf(false) }
    // Animate the single active subtree: outgoing pages never retain sheets or duplicate saved-state owners.
    val entrance = remember { Animatable(1f) }
    var lastContentKey by remember { mutableStateOf(contentKey) }
    LaunchedEffect(contentKey) {
        if (lastContentKey == contentKey) return@LaunchedEffect
        lastContentKey = contentKey
        entrance.snapTo(0f)
        entrance.animateTo(1f, tween(DropMotion.page, easing = FastOutSlowInEasing))
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (location.reference != null) dropReferenceTitle else "掉落查询", fontWeight = FontWeight.Bold) },
            navigationIcon = { BackNavButton(onClick = ::goBack) },
            actions = {
                if (!difficulty.isLegacy) RefreshActionButton(onClick = ::refreshCurrent, enabled = !(rates?.isLoading ?: active.isLoading))
                if (!difficulty.isLegacy || location.reference == null) Box {
                    IconButton(onClick = { moreActions = true }) { Icon(Icons.Outlined.MoreVert, "更多操作") }
                    DropdownMenu(expanded = moreActions && isActive(), onDismissRequest = { moreActions = false }) {
                        if (location.reference == null) DropdownMenuItem(
                            text = { Text(dropReferenceTitle) },
                            leadingIcon = { Icon(Icons.Outlined.Info, null) },
                            onClick = { moreActions = false; navigate { it.openReference() } }
                        )
                        if (!difficulty.isLegacy) DropdownMenuItem(
                            text = { Text("Wiki 原文") },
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
                onSelectTask = { task -> if (location.task != task) navigate { it.selectTask(task) } },
                onSelectDifficulty = { next ->
                    if (navigation === displayedNavigation && isActive()) {
                        focus.clearFocus()
                        onDifficultyChange(next, location.task)
                    }
                }
            )
            Box(Modifier.weight(1f).graphicsLayer {
                alpha = 0.55f + 0.45f * entrance.value
                translationY = (1f - entrance.value) * 8.dp.toPx()
            }) {
                uiState.SaveableStateProvider("${difficulty.key}:$contentKey") {
                    if (location.reference == null && location.task == DropTask.SOURCES) {
                        ExtractionDropBrowser(
                            sourceRecords, artwork, catalogEntries = catalog.data,
                            isActive = isActive(),
                            partialSources = containers.data.isEmpty() != catalog.data.isEmpty(),
                            loading = containersPending || catalogPending,
                            loadFailed = containers.error != null || catalog.error != null,
                            filtersAuthoritative = !containersPending && !catalogPending && containers.error == null && catalog.error == null,
                            status = {
                                if (containers.isOffline && !containers.isShowingCachedPrefetch) OfflineBanner(ageMs = containers.cacheAgeMs)
                                if (catalog.isOffline && !catalog.isShowingCachedPrefetch) {
                                    Text("来源说明", style = MaterialTheme.typography.labelMedium)
                                    OfflineBanner(ageMs = catalog.cacheAgeMs)
                                }
                                if ((containersPending || catalogPending) && sourceRecords.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                                containers.error?.let { error ->
                                    DropLoadIssue(difficulty, "容器掉落表", error.kind) {
                                        containers.reload(forceRefresh = true)
                                    }
                                }
                                catalog.error?.let { error ->
                                    DropLoadIssue(difficulty, "来源说明", error.kind) {
                                        catalog.reload(forceRefresh = true)
                                    }
                                }
                            }, onSelect = { record, query ->
                                navigate {
                                    if (record.isContainer) it.openContainer(record.entry.id, query)
                                    else it.openSource(record.entry.id, query)
                                }
                            }
                        )
                    } else PullToRefreshBox(
                        isRefreshing = !difficulty.isLegacy && if (rates != null) rates.isLoading && rates.data.isNotEmpty()
                            else active.isLoading && active.data.isNotEmpty(),
                        enabled = !difficulty.isLegacy,
                        onRefresh = ::refreshCurrent,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val status: @Composable () -> Unit = {
                            if (active.isOffline && !active.isShowingCachedPrefetch) OfflineBanner(ageMs = active.cacheAgeMs)
                            active.error?.let { error ->
                                DropLoadIssue(difficulty, if (location.reference != null) "掉落图鉴" else "容器掉落表", error.kind) {
                                    active.reload(forceRefresh = true)
                                }
                            }
                        }
                        when {
                            location.reference != null -> {
                                val reference = location.reference
                                val entries = extractionEntriesForView(catalog.data, reference)
                                ExtractionDropBrowser(
                                    entries.map { DropSourceRecord(it, false) }, artwork,
                                    isActive = isActive(),
                                    filtersAuthoritative = !catalogPending && catalog.error == null,
                                    view = reference, loading = catalogPending, loadFailed = catalog.error != null,
                                    status = {
                                        val colors = MaterialTheme.colorScheme
                                        if (hasStages) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(ExtractionDropView.POOLS, ExtractionDropView.STAGES).forEach { view ->
                                                val isChosen = reference == view
                                                FilterChip(
                                                    selected = isChosen,
                                                    onClick = { navigate { it.selectReference(view) } },
                                                    shape = smoothCornerShape(10.dp),
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isChosen) colors.primary.copy(alpha = 0.55f)
                                                        else colors.outlineVariant.copy(alpha = 0.55f)
                                                    ),
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = colors.primaryContainer.copy(alpha = 0.65f),
                                                        selectedLabelColor = colors.onPrimaryContainer,
                                                        containerColor = colors.surfaceContainerLow,
                                                        labelColor = colors.onSurface
                                                    ),
                                                    label = { Text(if (view == ExtractionDropView.POOLS) "掉落池" else "首领阶段对照") }
                                                )
                                            }
                                        }
                                        status()
                                    }, onSelect = { record, query -> navigate { it.openSource(record.entry.id, query) } }
                                )
                            }
                            else -> ExtractionDropLookupList(
                                lookup, location.itemName, location.itemQuality,
                                onChooseItem = { item -> if (item == null) goBack() else navigate { it.openItem(item) } },
                                onSource = { source -> navigate { it.openContainer(source.id, location.itemName.orEmpty(), location.itemQuality) } },
                                artwork = artwork, isActive = isActive(), rates = rates, onShowRates = { show -> navigate { it.showItemRates(show) } },
                                canRefreshRates = !difficulty.isLegacy,
                                loading = containersPending, loadFailed = containers.error != null, status = status,
                                filtersAuthoritative = !containersPending && containers.error == null,
                                backLabel = if (navigation.history.dropLast(1).lastOrNull()?.hasDetail == true) "返回来源详情" else "返回物品列表"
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
    val containerError = containers.error
    val catalogError = catalog.error
    val detailKey = "${difficulty.key}:${SharedJson.encodeToString(navigation.history)}"
    // Even the unresolved/loading sheet belongs to one visit. Never reuse its modal/callback
    // instance for the next hop while an earlier dismiss animation is completing.
    if (isActive()) key(detailKey) {
        when {
            location.linkedPool && container == null && sharedPool == null -> WikiContentSheet(onDismiss = ::goBack) {
                item("title") { Text(source?.name ?: "候选物品", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
                when {
                    (source?.containerId != null && containersPending) || catalogPending -> {
                        items(4) { DropLookupRowSkeleton() }
                        item("loading") { Text("正在加载候选物品…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    source?.containerId != null && containerError != null -> item("error") {
                        DropLoadIssue(difficulty, "容器掉落表", containerError.kind) { containers.reload(forceRefresh = true) }
                    }
                    catalogError != null -> item("error") {
                        DropLoadIssue(difficulty, "来源说明", catalogError.kind) { catalog.reload(forceRefresh = true) }
                    }
                    else -> item("unlinked") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = smoothCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f))
                        ) {
                            Text("暂无对应的掉落池", Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                item("back") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        FilledTonalButton(onClick = ::goBack, shape = smoothCornerShape(10.dp)) { Text("返回来源说明") }
                    }
                }
            }
            sharedPool != null -> detailState.SaveableStateProvider(detailKey) {
                ExtractionDetailSheet(
                    sourcePoolDetail(source!!, sharedPool), location.query, resource = catalog, sharedSourceList = true,
                    artwork = artwork, onFindItem = { item -> navigate { it.openItem(item) } }, difficulty = difficulty,
                    dismissLabel = "返回来源说明", onDismiss = ::goBack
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
                    dismissLabel = "返回上一页", onDismiss = ::goBack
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
                    dismissLabel = "返回上一页", onDismiss = ::goBack
                )
            }
            location.hasDetail -> WikiContentSheet(onDismiss = ::goBack) {
                item("missing") {
                    val pending = if (location.sourceId != null) catalogPending else containersPending
                    val resource = if (location.sourceId != null) catalog else containers
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (pending || resource.error == null) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = smoothCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f))
                            ) {
                                Text(
                                    if (pending) "正在加载来源详情…" else "暂未找到此来源",
                                    Modifier.padding(14.dp),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        resource.error?.let { error ->
                            DropLoadIssue(difficulty, "来源详情", error.kind) {
                                resource.reload(forceRefresh = true)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            FilledTonalButton(onClick = ::goBack, shape = smoothCornerShape(10.dp)) { Text("返回上一页") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DropScopeControls(
    difficulty: DropDifficulty, showLegacy: Boolean, selectedTask: DropTask?,
    onSelectTask: (DropTask) -> Unit, onSelectDifficulty: (DropDifficulty) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        val fontScale = LocalDensity.current.fontScale
        if (selectedTask != null && maxWidth >= (288 * fontScale).dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DropTaskSwitcher(selectedTask, onSelectTask, Modifier.weight(1f))
                DropDifficultyPicker(difficulty, showLegacy, onSelectDifficulty)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (selectedTask != null) DropTaskSwitcher(selectedTask, onSelectTask, Modifier.fillMaxWidth())
                DropDifficultyPicker(difficulty, showLegacy, onSelectDifficulty)
            }
        }
    }
}

@Composable
private fun DropDifficultyPicker(difficulty: DropDifficulty, showLegacy: Boolean, onSelect: (DropDifficulty) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Text(if (difficulty.isLegacy) difficulty.label else "难度：${difficulty.label}")
            Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            val options = if (showLegacy) DropDifficulty.current + DropDifficulty.LEGACY else DropDifficulty.current
            options.forEach { option ->
                SelectableDropdownMenuItem(
                    selected = difficulty == option,
                    text = { Text(option.label) },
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
private fun DropTaskSwitcher(selectedTask: DropTask, onSelect: (DropTask) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = smoothCornerShape(10.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            DropTask.entries.forEach { task ->
                val isSelected = selectedTask == task
                Surface(
                    onClick = { onSelect(task) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                        },
                    shape = smoothCornerShape(8.dp),
                    color = if (isSelected) colors.primaryContainer.copy(alpha = 0.65f) else Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f)) else null
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (task == DropTask.ITEMS) Icons.Outlined.Search else Icons.Outlined.LocationOn,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (isSelected) colors.primary else colors.onSurfaceVariant
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            task.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) colors.primary else colors.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** A shared pool proves membership only, even when two sources are in the same section. */
internal fun sourcePoolDetail(source: ExtractionEntry, pool: ExtractionEntry): ExtractionEntry =
    pool.copy(name = "${source.name}的物品清单", category = source.category, sourceCategory = source.category,
        description = source.description, sectionIntroduction = source.sectionIntroduction,
        containerId = null, dropCountState = source.dropCountState,
        fields = pool.fields.filter { it.label == "池规模" } +
            source.fields.filter { it.label in setOf("掉落件数", "本节掉落说明", "抽中率最高") })

@Composable
private fun ExtractionDropBrowser(
    records: List<DropSourceRecord>, artwork: DropArtworkIndex,
    modifier: Modifier = Modifier, view: ExtractionDropView = ExtractionDropView.SOURCES,
    catalogEntries: List<ExtractionEntry> = emptyList(),
    partialSources: Boolean = false,
    loading: Boolean = false, loadFailed: Boolean = false, filtersAuthoritative: Boolean = true, isActive: Boolean = true,
    status: @Composable () -> Unit = {}, onSelect: (DropSourceRecord, String) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var filters by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val subject = when (view) {
        ExtractionDropView.SOURCES -> "来源"
        ExtractionDropView.POOLS -> "掉落池"
        ExtractionDropView.STAGES -> "首领阶段"
    }
    val categories = remember(records) { records.map { it.entry.filterCategory }.distinct() }
    val search = remember(records, catalogEntries) { DropSourceSearch(records, catalogEntries) }
    if (query.isNotBlank()) LaunchedEffect(search) { withContext(Dispatchers.Default) { search.prepare() } }
    val filtered = remember(search, query, category) { search.filter(query, category) }
    val countSummary = if (view == ExtractionDropView.SOURCES && filtered.isNotEmpty()) {
        val pools = filtered.count { it.isContainer }
        val notes = filtered.size - pools
        listOfNotNull("$pools 个容器".takeIf { pools > 0 }, "$notes 条来源说明".takeIf { notes > 0 }).joinToString(" · ")
    } else "${filtered.size} 个$subject"
    val listState = rememberLazyListState()
    // A short skeleton or partial list can clamp a restored index before both sources are ready.
    val placeholderState = remember { LazyListState() }
    LaunchedEffect(categories, filtersAuthoritative) {
        if (filtersAuthoritative && categories.isNotEmpty() && category !in categories) category = null
    }
    LazyColumn(
        modifier.fillMaxSize(),
        state = if (filtered.isNotEmpty() && !(loading && partialSources)) listState else placeholderState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item("controls") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchBar(
                    keyword = query,
                    onKeywordChange = { query = it },
                    onClear = { query = "" },
                    isSearching = false,
                    placeholder = when (view) {
                        ExtractionDropView.SOURCES -> "搜索来源或物品"
                        ExtractionDropView.POOLS -> "搜索掉落池或物品"
                        ExtractionDropView.STAGES -> "搜索阶段或掉落内容"
                    }
                )
                DropFilterBar(
                    summary = if (loading && records.isEmpty()) "正在加载${subject}…"
                    else if (loadFailed && records.isEmpty()) subject
                    else if (partialSources) "$countSummary（已加载）" else countSummary,
                    label = category ?: "分类",
                    onClick = { focus.clearFocus(); filters = true },
                    enabled = records.isNotEmpty(),
                    activeFilter = category != null,
                    activeCount = if (category != null) 1 else 0
                )
                status()
            }
        }
        if (filtered.isEmpty()) {
            if (loading && records.isEmpty()) items(4, key = { "source-skeleton:$it" }, contentType = { "skeleton" }) {
                DropSourceCardSkeleton(Modifier.dropItemMotion(this))
            }
            else if (!(loadFailed && records.isEmpty())) item("empty") {
                ExtractionEmptyResults(
                    message = if (partialSources) "已加载的来源中没有匹配项"
                    else if (query.isNotBlank() || category != null) "没有符合条件的$subject" else "暂无$subject",
                    onClearQuery = if (query.isNotEmpty()) ({ query = "" }) else null,
                    onClearFilters = if (category != null) ({ category = null }) else null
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
                supportingLabel = "来源说明".takeIf { view == ExtractionDropView.SOURCES && !record.isContainer },
                onClick = { onSelect(record, query) }
            )
        }
    }
    if (filters && isActive) WikiSelectionSheet(title = "${subject}分类", onDismiss = { filters = false }) {
        item("all") {
            SelectionOptionRow(label = "全部分类", selected = category == null, onClick = { category = null; filters = false })
        }
        items(categories, key = { it }) { value ->
            SelectionOptionRow(label = value, selected = category == value, onClick = { category = value; filters = false })
        }
    }
}

@Composable
internal fun DropErrorBanner(message: String, retryLabel: String, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = smoothCornerShape(12.dp),
        color = colors.errorContainer,
        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.35f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.onErrorContainer
            )
            Spacer(Modifier.width(8.dp))
            Text(
                message,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onErrorContainer
            )
            TextButton(onClick = onRetry) { Text(retryLabel) }
        }
    }
}
