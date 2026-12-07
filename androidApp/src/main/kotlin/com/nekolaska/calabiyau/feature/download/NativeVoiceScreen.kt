package com.nekolaska.calabiyau.feature.download

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.ErrorState
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.AndroidVoiceCache
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import data.ApiResult
import data.NativeVoiceHit
import data.NativeVoiceHitKey
import data.NativeVoiceSearchResult
import data.nativeVoiceHitKey
import kotlinx.coroutines.ensureActive

private val VoiceRoleArtSize = 48.dp

private val voiceHitSaver = listSaver<NativeVoiceHitKey?, Any>(
    save = { key ->
        if (key == null || key.sectionTitle.length > MAX_SAVED_VOICE_TEXT_LENGTH) emptyList() else listOf(
            key.sectionTitle, key.fullLineHash, key.subtitleHash.orEmpty(), key.chapterIndex, key.lineIndex
        )
    },
    restore = { saved ->
        if (saved.size != 5) null else NativeVoiceHitKey(
            saved[0] as String, saved[1] as String, (saved[2] as String).ifEmpty { null }, saved[3] as Int, saved[4] as Int
        )
    }
)

@Composable
internal fun NativeVoiceScreen(isActive: () -> Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { AndroidVoiceCache.repository(context) }
    val scope = rememberCoroutineScope()
    // Search hits stay in memory; a restored catalog can rebuild them from the original query.
    val searchSaver = listSaver<NativeVoiceSearchState, Any>(
        save = { state -> state.snapshotForRestore().let { listOf(it.query, it.wasSubmitted) } },
        restore = { (query, wasSubmitted) ->
            NativeVoiceSearchState(scope, NativeVoiceSearchSnapshot(query as String, wasSubmitted as Boolean), repository::search)
        }
    )
    val search = rememberSaveable(repository, saver = searchSaver) {
        NativeVoiceSearchState(scope, search = repository::search)
    }
    val listState = rememberLazyListState()
    var character by rememberSaveable { mutableStateOf<String?>(null) }
    var hitKey by rememberSaveable(stateSaver = voiceHitSaver) { mutableStateOf<NativeVoiceHitKey?>(null) }

    val routeIsActive by rememberUpdatedState(isActive)
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(search) {
        resumed = true
        onPauseOrDispose {
            resumed = false
            search.cancel()
        }
    }
    val pageIsActive = { resumed && routeIsActive() }
    val catalogIsActive = { pageIsActive() && character == null }
    val catalog = rememberNativeVoiceLoadState(initial = emptyList<String>(), isVisible = catalogIsActive, fetch = repository::catalog)
    var avatars by remember { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(catalogIsActive(), catalog.data) {
        if (!catalogIsActive() || catalog.data.isEmpty() || avatars.isNotEmpty()) return@LaunchedEffect
        // Art is optional. Reuse the character catalog cache without competing with subtitle requests.
        val cached = CharacterListApi.fetchAllFactions(cacheOnly = true)
        ensureActive()
        if (catalogIsActive() && cached is ApiResult.Success) {
            avatars = cached.value.flatMap { it.characters }.mapNotNull { role ->
                role.imageUrl.takeIf(String::isNotBlank)?.let { role.name to it }
            }.toMap()
        }
    }
    LaunchedEffect(catalogIsActive(), search) {
        if (catalogIsActive()) search.restoreSearchIfNeeded(catalogIsActive) else search.cancel()
    }

    val selectedCharacter = character
    if (selectedCharacter == null) {
        val close = {
            if (catalogIsActive()) {
                search.cancel()
                onClose()
            }
        }
        BackHandler(enabled = catalogIsActive(), onBack = close)
        NativeVoiceCatalog(catalog, search, listState, avatars, catalogIsActive, close) { name, hit ->
            if (!catalogIsActive()) return@NativeVoiceCatalog
            search.cancel()
            hitKey = hit?.let(::nativeVoiceHitKey)
            character = name
        }
    } else {
        key(selectedCharacter) {
            val detailSearch by search.state.collectAsState()
            NativeVoiceDetail(
                character = selectedCharacter,
                hitKey = hitKey,
                matchQuery = detailSearch.query.trim().takeIf { hitKey != null },
                repository = repository,
                isActive = { pageIsActive() && character == selectedCharacter },
                onBack = {
                    character = null
                    hitKey = null
                }
            )
        }
    }
}

@Composable
private fun NativeVoiceCatalog(
    catalog: NativeVoiceLoadState<List<String>>,
    search: NativeVoiceSearchState,
    listState: LazyListState,
    avatars: Map<String, String>,
    isActive: () -> Boolean,
    onClose: () -> Unit,
    onOpenCharacter: (String, NativeVoiceHit?) -> Unit
) {
    val state = search.state.collectAsState().value
    val focus = LocalFocusManager.current
    val active = isActive()
    var resultBeforeSearch by remember { mutableStateOf<NativeVoiceSearchResult?>(null, referentialEqualityPolicy()) }
    val find = {
        if (isActive() && search.state.value === state && !state.isSearching && state.query.isNotBlank()) {
            if (!state.hasSearched) listState.requestScrollToItem(0)
            resultBeforeSearch = state.result
            focus.clearFocus()
            search.find(state, isActive)
        }
    }
    val changeQuery: (String) -> Unit = { query ->
        if (isActive()) {
            val current = search.state.value
            if (current.hasSearched && current.query != query) listState.requestScrollToItem(0)
            search.setQuery(query)
        }
    }
    val cancel = {
        if (isActive() && state.attempt != null && search.state.value.attempt === state.attempt) search.cancel()
    }
    val reloadCatalog = { if (isActive() && !search.state.value.isSearching) catalog.refresh() }
    val canRefreshCatalog = active && !catalog.isLoading && !state.isSearching
    val searchError = (state.error ?: state.result?.message).takeUnless {
        state.isSearching || state.needsRestore || state.wasCancelled
    }
    val catalogError = catalog.error.takeUnless { state.isSearching || searchError != null }
    val initialLoading = !state.hasSearched && catalog.isLoading && catalog.data.isEmpty()
    val colors = MaterialTheme.colorScheme
    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = colors.background,
        contentColor = colors.onBackground,
        topBar = {
            NativeVoiceTopBar(
                title = "角色台词",
                backLabel = "返回资源下载",
                onBack = onClose,
                refreshEnabled = canRefreshCatalog,
                onRefresh = reloadCatalog
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        ) {
            VoiceSearchField(
                state = state,
                enabled = active,
                showSubmit = searchError == null,
                onChange = changeQuery,
                onFind = find,
                onCancel = cancel
            )
            if (!state.hasSearched && catalog.data.isEmpty() && catalogError != null) {
                ErrorState(
                    modifier = Modifier.weight(1f),
                    message = wikiReadFailureDetails(catalogError),
                    onRetry = reloadCatalog
                )
                return@Column
            }

            val catalogList: @Composable () -> Unit = {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().then(
                        if (initialLoading) Modifier.semantics {
                            contentDescription = "正在读取角色目录"
                            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                        } else Modifier
                    ),
                    state = listState,
                    userScrollEnabled = !initialLoading,
                    contentPadding = PaddingValues(AppSpacing.screen),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                ) {
                    if (!state.hasSearched || catalogError != null || catalog.pendingRequest?.forceRefresh == true) {
                        item(key = "catalog-status") {
                            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                                if (!state.hasSearched) {
                                    TacticalSectionHeader(
                                        title = "角色目录",
                                        countText = catalog.data.takeUnless { initialLoading }?.let { "${it.size} 个角色" }
                                    )
                                }
                                when {
                                    catalog.isLoading && !initialLoading -> {
                                        Text("正在刷新角色目录…", style = MaterialTheme.typography.bodyMedium)
                                        LinearProgressIndicator(Modifier.fillMaxWidth())
                                    }
                                    catalogError != null -> WikiListGroupError(
                                        message = wikiReadFailureDetails(catalogError),
                                        loading = false,
                                        title = if (catalog.data.isEmpty()) "角色目录加载失败" else "角色目录刷新失败，已保留上次目录",
                                        retryLabel = "重试目录",
                                        tactical = true,
                                        onRetry = reloadCatalog
                                    )
                                    !catalog.isLoading && catalog.data.isEmpty() -> TacticalEmptyResults("暂无角色台词目录")
                                }
                            }
                        }
                    }

                    if (state.hasSearched) {
                        item(key = "search-status") {
                            VoiceSearchStatus(
                                state = state,
                                progress = state.result.takeUnless { state.isSearching && it === resultBeforeSearch },
                                error = searchError,
                                onRetry = find,
                                onClear = { if (search.state.value === state) changeQuery("") }
                            )
                        }
                        items(
                            state.result?.hits.orEmpty(),
                            key = { "hit:${it.character}/${it.chapterIndex}/${it.lineIndex}" },
                            contentType = { "voice-hit" }
                        ) { hit ->
                            val query = state.query.trim()
                            VoiceCatalogRow(
                                title = hit.character,
                                avatarUrl = avatars[hit.character],
                                sectionTitle = hit.sectionTitle,
                                excerpt = voiceHitExcerpt(hit, query),
                                query = query,
                                onClick = {
                                    val current = search.state.value
                                    if (isActive() && current.query == state.query && current.result?.hits?.contains(hit) == true) {
                                        focus.clearFocus()
                                        onOpenCharacter(hit.character, hit)
                                    }
                                }
                            )
                        }
                    } else if (initialLoading) {
                        items(6, key = { "role-skeleton:$it" }) { VoiceCatalogRowSkeleton() }
                    } else {
                        items(catalog.data, key = { "role:$it" }, contentType = { "voice-role" }) { name ->
                            VoiceCatalogRow(title = name, avatarUrl = avatars[name], onClick = {
                                if (isActive() && !search.state.value.hasSearched) {
                                    focus.clearFocus()
                                    onOpenCharacter(name, null)
                                }
                            })
                        }
                    }
                }
            }
            if (initialLoading) ShimmerGroup(catalogList) else catalogList()
        }
    }
}

@Composable
internal fun VoiceSearchField(
    state: NativeVoiceSearchUiState,
    enabled: Boolean,
    showSubmit: Boolean,
    onChange: (String) -> Unit,
    onFind: () -> Unit,
    onCancel: () -> Unit
) {
    OutlinedTextField(
        value = state.query,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen),
        enabled = enabled,
        shape = TacticalStyle.tileShape,
        label = { Text("搜索台词") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onFind() }),
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.query.isNotEmpty() && !state.hasNoMatches) {
                    IconButton(onClick = { onChange("") }, enabled = enabled) {
                        Icon(Icons.Default.Close, contentDescription = "清除搜索")
                    }
                }
                if (state.isSearching) {
                    IconButton(onClick = onCancel, enabled = enabled) {
                        Icon(Icons.Default.Stop, contentDescription = "停止搜索")
                    }
                } else if (showSubmit) {
                    IconButton(onClick = onFind, enabled = enabled && state.query.isNotBlank()) {
                        Icon(Icons.Default.Search, contentDescription = if (state.wasCancelled) "继续搜索" else "搜索全部角色台词")
                    }
                }
            }
        }
    )
}

private val NativeVoiceSearchUiState.hasNoMatches: Boolean
    get() = !isSearching && !needsRestore && !wasCancelled && error == null && result?.let {
        it.message == null && it.hits.isEmpty() && it.scanned >= it.total
    } == true

@Composable
internal fun VoiceSearchStatus(
    state: NativeVoiceSearchUiState,
    progress: NativeVoiceSearchResult?,
    error: String?,
    onRetry: () -> Unit,
    onClear: () -> Unit
) {
    val result = state.result
    val running = state.isSearching || state.needsRestore
    val knownProgress = progress?.takeIf { it.total > 0 }
    val message = when {
        state.needsRestore -> "正在恢复台词搜索…"
        state.isSearching -> "正在查找台词…"
        state.wasCancelled && !result?.hits.isNullOrEmpty() -> "搜索已停止，已保留找到的台词。"
        state.wasCancelled -> "搜索已停止。"
        knownProgress != null && knownProgress.scanned < knownProgress.total && error == null -> "部分角色尚未完成搜索。"
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
        TacticalSectionHeader(
            title = "搜索结果",
            countText = result?.let { if (running && progress == null) "保留 ${it.hits.size} 条" else "${it.hits.size} 条台词" }
        )
        val scanLabel = knownProgress?.let { "已扫描 ${it.scanned} / ${it.total} 个角色" }
        if (running || message != null) {
            TacticalCard(compact = true) {
                Column(
                    Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
                ) {
                    if (message != null) {
                        Text(
                            message,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (scanLabel != null) {
                        Text(
                            scanLabel,
                            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (running) {
                        val bar = Modifier.fillMaxWidth()
                        if (knownProgress == null) LinearProgressIndicator(bar)
                        else LinearProgressIndicator(
                            progress = { knownProgress.scanned.toFloat() / knownProgress.total },
                            modifier = bar
                        )
                    }
                }
            }
        } else if (scanLabel != null) {
            Text(scanLabel, style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (error != null) {
            val details = wikiReadFailureDetails(error)
            val title = when {
                result?.hits.isNullOrEmpty() && state.error != null -> "台词搜索失败"
                result?.hits.isNullOrEmpty() -> "台词搜索未完成"
                else -> "台词搜索未完成，已保留命中结果"
            }
            WikiErrorCard(
                message = details,
                loading = false,
                title = title,
                retryLabel = "重试搜索",
                supportingText = details.takeIf { state.error == null && it.isNotEmpty() },
                tactical = true,
                onRetry = onRetry
            )
        } else if (state.hasNoMatches) {
            TacticalEmptyResults("未找到匹配的台词。", actionLabel = "清除搜索", onClear = onClear)
        }
    }
}

private fun voiceHitExcerpt(hit: NativeVoiceHit, query: String): String {
    val texts = with(hit.line) { listOf(cnText, jpText, enText, category) }
    val text = texts.firstOrNull { it.contains(query, ignoreCase = true) }
        ?: return texts.firstOrNull { it.isNotBlank() }.orEmpty()
    var start = (text.indexOf(query, ignoreCase = true) - 12).coerceAtLeast(0)
    if (start > 0 && text[start].isLowSurrogate()) start--
    return if (start > 0) "…${text.substring(start)}" else text
}

@Composable
internal fun VoiceCatalogRow(
    title: String,
    avatarUrl: String? = null,
    sectionTitle: String = "",
    excerpt: String = "",
    query: String? = null,
    onClick: () -> Unit
) {
    TacticalCard(
        onClick = onClick,
        compact = true,
        modifier = Modifier.semantics {
            role = Role.Button
            this.onClick(label = if (query == null) "打开${title}台词" else "定位${title}的匹配台词", action = null)
        }
    ) {
        VoiceRoleRowLayout(art = { VoiceRoleArt(avatarUrl) }) {
            Text(title, style = MaterialTheme.typography.titleSmall.tacticalTabular(), fontWeight = FontWeight.SemiBold)
            if (sectionTitle.isNotBlank()) {
                Text(
                    voiceMatchText(sectionTitle, query),
                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (excerpt.isNotBlank()) {
                Text(voiceMatchText(excerpt, query), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun VoiceCatalogRowSkeleton() {
    TacticalCard(compact = true) {
        VoiceRoleRowLayout(
            art = { ShimmerBox(Modifier.size(VoiceRoleArtSize), shape = TacticalStyle.iconFrameShape) },
            loading = true
        ) {
            SkeletonTextLine(widthFraction = 0.42f, height = with(LocalDensity.current) {
                MaterialTheme.typography.titleSmall.lineHeight.toDp()
            })
        }
    }
}

@Composable
private fun VoiceRoleRowLayout(
    art: @Composable () -> Unit,
    loading: Boolean = false,
    identity: @Composable ColumnScope.() -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.large, vertical = AppSpacing.itemGap),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
        verticalAlignment = Alignment.CenterVertically
    ) {
        art()
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
            content = identity
        )
        if (loading) Spacer(Modifier.size(20.dp))
        else Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun VoiceRoleArt(avatarUrl: String?) {
    val colors = MaterialTheme.colorScheme
    var hasArt by remember(avatarUrl) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.size(VoiceRoleArtSize),
        shape = TacticalStyle.iconFrameShape,
        border = TacticalStyle.tileBorder(),
        color = colors.surfaceContainerHigh
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (!hasArt) Icon(Icons.Outlined.Person, contentDescription = null, tint = colors.onSurfaceVariant)
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                    onSuccess = { hasArt = true },
                    onError = { hasArt = false }
                )
            }
        }
    }
}

@Composable
internal fun voiceMatchText(text: String, query: String?): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    val matchColor = colors.onPrimaryContainer
    val matchBackground = colors.primaryContainer
    return remember(text, query, matchColor, matchBackground) {
        buildAnnotatedString {
            append(text)
            if (!query.isNullOrBlank()) {
                val style = SpanStyle(color = matchColor, background = matchBackground, fontWeight = FontWeight.SemiBold)
                var start = text.indexOf(query, ignoreCase = true)
                while (start >= 0) {
                    val end = start + query.length
                    addStyle(style, start, end)
                    start = text.indexOf(query, startIndex = end, ignoreCase = true)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeVoiceTopBar(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    refreshEnabled: Boolean,
    onRefresh: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    TopAppBar(
        navigationIcon = { BackNavButton(onClick = onBack, contentDescription = backLabel) },
        title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background, scrolledContainerColor = colors.background),
        actions = {
            actions()
            RefreshActionButton(onClick = onRefresh, enabled = refreshEnabled)
        }
    )
}
