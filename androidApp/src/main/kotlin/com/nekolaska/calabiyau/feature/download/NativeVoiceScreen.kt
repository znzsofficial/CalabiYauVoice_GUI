package com.nekolaska.calabiyau.feature.download

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.wiki.AndroidVoiceCache
import data.NativeVoiceHit
import data.NativeVoiceHitKey
import data.nativeVoiceHitKey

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
        NativeVoiceCatalog(catalog, search, listState, catalogIsActive, close) { name, hit ->
            if (!catalogIsActive()) return@NativeVoiceCatalog
            search.cancel()
            hitKey = hit?.let(::nativeVoiceHitKey)
            character = name
        }
    } else {
        key(selectedCharacter) {
            NativeVoiceDetail(selectedCharacter, hitKey, repository, { pageIsActive() && character == selectedCharacter }) {
                character = null
                hitKey = null
            }
        }
    }
}

@Composable
private fun NativeVoiceCatalog(
    catalog: NativeVoiceLoadState<List<String>>,
    search: NativeVoiceSearchState,
    listState: LazyListState,
    isActive: () -> Boolean,
    onClose: () -> Unit,
    onOpenCharacter: (String, NativeVoiceHit?) -> Unit
) {
    val state = search.state.collectAsState().value
    val focus = LocalFocusManager.current
    val find = {
        if (isActive()) {
            focus.clearFocus()
            search.find(state, isActive)
        }
    }
    val reloadCatalog = { if (isActive() && !search.state.value.isSearching) catalog.refresh() }
    val canRefreshCatalog = isActive() && !catalog.isLoading && !state.isSearching
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            NativeVoiceTopBar(
                title = "角色台词",
                backLabel = "返回资源下载",
                onBack = onClose,
                refreshLabel = "刷新角色目录",
                refreshEnabled = canRefreshCatalog,
                onRefresh = reloadCatalog
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            state = listState,
            contentPadding = PaddingValues(AppSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            item(key = "voice-search") {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                    SearchBar(
                        keyword = state.query,
                        onKeywordChange = { if (isActive()) search.setQuery(it) },
                        onSearch = find,
                        onClear = { if (isActive()) search.setQuery("") },
                        isSearching = false,
                        placeholder = "搜索全部角色台词…"
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                        Button(onClick = find, enabled = isActive() && state.query.isNotBlank() && !state.isSearching) {
                            val label = when {
                                state.wasCancelled -> "继续搜索"
                                state.error != null || state.result?.message != null -> "重试搜索"
                                else -> "搜索台词"
                            }
                            Text(label)
                        }
                        if (state.isSearching) {
                            TextButton(onClick = { if (isActive()) search.cancel() }) { Text("停止搜索") }
                        }
                    }
                }
            }

            if (!state.hasSearched || catalog.error != null || catalog.pendingRequest?.forceRefresh == true) {
                item(key = "catalog-status") {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                        if (!state.hasSearched) Text("角色目录", style = MaterialTheme.typography.titleMedium)
                        val error = catalog.error
                        when {
                            catalog.isLoading -> {
                                if (state.hasSearched) Text("正在刷新角色目录…", style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            error != null -> {
                                val summary = if (catalog.data.isEmpty()) "无法读取角色目录" else "目录刷新失败，已保留上次目录"
                                Text("$summary：$error", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = reloadCatalog, enabled = canRefreshCatalog) { Text("重试目录") }
                            }
                            catalog.data.isEmpty() -> Text("暂无角色台词目录", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            if (state.hasSearched) {
                item(key = "search-status") { VoiceSearchStatus(state) }
                items(state.result?.hits.orEmpty()) { hit ->
                    VoiceCatalogRow(
                        title = hit.character,
                        sectionTitle = hit.sectionTitle,
                        excerpt = voiceHitExcerpt(hit, state.query.trim()),
                        onClick = {
                            if (isActive()) {
                                focus.clearFocus()
                                onOpenCharacter(hit.character, hit)
                            }
                        }
                    )
                }
            } else {
                items(catalog.data) { name ->
                    VoiceCatalogRow(title = name, onClick = {
                        if (isActive()) {
                            focus.clearFocus()
                            onOpenCharacter(name, null)
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun VoiceSearchStatus(state: NativeVoiceSearchUiState) {
    val result = state.result
    val message = when {
        state.needsRestore -> "正在恢复台词搜索…"
        state.isSearching -> "正在查找台词…"
        state.wasCancelled -> "搜索已停止，保留已找到的台词。"
        state.error != null -> state.error
        result?.message != null -> result.message
        result != null && result.scanned < result.total -> "部分角色尚未完成搜索。"
        result?.hits.isNullOrEmpty() -> "未找到匹配的台词。"
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
        if (state.isSearching || state.needsRestore) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (result != null) {
            Text(
                "已扫描 ${result.scanned} / ${result.total} 个角色，命中 ${result.hits.size} 条台词",
                style = MaterialTheme.typography.titleSmall
            )
        }
        if (message != null) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun voiceHitExcerpt(hit: NativeVoiceHit, query: String): String {
    val texts = with(hit.line) { listOf(cnText, jpText, enText, category) }
    return texts.firstOrNull { it.contains(query, ignoreCase = true) }
        ?: texts.firstOrNull { it.isNotBlank() }.orEmpty()
}

@Composable
private fun VoiceCatalogRow(
    title: String,
    sectionTitle: String = "",
    excerpt: String = "",
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.compactCard,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (sectionTitle.isNotBlank()) {
                    Text(sectionTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (excerpt.isNotBlank()) {
                    Text(excerpt, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeVoiceTopBar(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    refreshLabel: String,
    refreshEnabled: Boolean,
    onRefresh: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        navigationIcon = { BackNavButton(onClick = onBack, contentDescription = backLabel) },
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            actions()
            IconButton(onClick = onRefresh, enabled = refreshEnabled) {
                Icon(Icons.Outlined.Refresh, contentDescription = refreshLabel)
            }
        }
    )
}
