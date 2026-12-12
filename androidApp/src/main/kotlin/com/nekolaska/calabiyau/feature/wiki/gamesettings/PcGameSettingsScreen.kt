package com.nekolaska.calabiyau.feature.wiki.gamesettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.OpenWikiActionButton
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalSelectionRow
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.retainedWikiPageError
import com.nekolaska.calabiyau.feature.wiki.gamesettings.api.PcGameSettingsApi
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PC_GAME_SETTINGS_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcGameSettingsPage
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsBlock
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsView
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.filteredSections
import com.nekolaska.calabiyau.feature.wiki.hub.WikiReadingScaffold
import com.nekolaska.calabiyau.feature.wiki.hub.wikiReadingTopBarColors
import kotlinx.coroutines.launch

@Composable
fun PcGameSettingsScreen(onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit) {
    val state = rememberLoadState(
        initial = PcGameSettingsPage(),
        cachedFetch = { PcGameSettingsApi.fetch(cacheOnly = true) },
        fetch = { force -> PcGameSettingsApi.fetch(forceRefresh = force, allowMemoryCache = false) }
    )
    PcGameSettingsPageLayout(state, onBack, onOpenWikiUrl)
}

@Composable
internal fun PcGameSettingsPageLayout(
    state: LoadState<PcGameSettingsPage>,
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    initialView: PcSettingsView = PcSettingsView.SETTINGS
) {
    var view by rememberSaveable { mutableStateOf(initialView) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    val viewStates = rememberSaveableStateHolder()
    val keyboard = LocalSoftwareKeyboardController.current
    val compactLabels = LocalDensity.current.fontScale >= 1.35f
    WikiReadingScaffold(
        reference = true,
        topBar = {
            Column {
                TopAppBar(
                    colors = wikiReadingTopBarColors(),
                    title = {
                        val fullTitle = "游戏设置（PC）"
                        Text(
                            if (compactLabels) "PC 设置" else fullTitle,
                            modifier = if (compactLabels) Modifier.clearAndSetSemantics { contentDescription = fullTitle } else Modifier,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = { BackNavButton(onClick = onBack) },
                    actions = {
                        RefreshActionButton(onClick = { state.reload(forceRefresh = true) }, enabled = !state.isLoading)
                        OpenWikiActionButton(wikiUrl = PC_GAME_SETTINGS_PAGE_URL, onOpenWikiUrl = onOpenWikiUrl)
                    }
                )
                PrimaryTabRow(selectedTabIndex = view.ordinal, containerColor = Color.Transparent) {
                    PcSettingsView.entries.forEach { option ->
                        val selected = view == option
                        Tab(
                            selected = selected,
                            onClick = { keyboard?.hide(); view = option },
                            selectedContentColor = MaterialTheme.colorScheme.primary,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            text = {
                                val fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                if (compactLabels) {
                                    val shortLabel = when (option) {
                                        PcSettingsView.SETTINGS -> "详解"
                                        PcSettingsView.RECOMMENDATIONS -> "推荐"
                                        PcSettingsView.KNOWLEDGE -> "科普"
                                    }
                                    Text(shortLabel, Modifier.clearAndSetSemantics { contentDescription = option.label }, fontWeight = fontWeight)
                                } else Text(option.label, fontWeight = fontWeight)
                            }
                        )
                    }
                }
            }
        }
    ) { padding ->
        viewStates.SaveableStateProvider(view.name) {
            var query by rememberSaveable { mutableStateOf("") }
            var sectionId by rememberSaveable { mutableStateOf("") }
            var showSections by rememberSaveable { mutableStateOf(false) }
            val listState = rememberLazyListState()
            val scope = rememberCoroutineScope()
            val sections = remember(state.data, view) { state.data.sections.filter { it.view == view } }
            // Empty prefetch never erases a restored category. Only the effective filter falls back.
            val effectiveSectionId = sectionId.takeIf { id -> sections.any { it.id == id } }.orEmpty()
            val visible = remember(state.data, view, effectiveSectionId, query) {
                state.data.filteredSections(view, effectiveSectionId, query)
            }
            val categoryTitle = sections.firstOrNull { it.id == effectiveSectionId }?.title ?: "全部分类"
            val entryCount = remember(visible, view) {
                if (view == PcSettingsView.KNOWLEDGE) visible.sumOf { it.blocks.size }
                else visible.sumOf { section -> section.blocks.count { it is PcSettingsBlock.Setting } }
            }
            val loading = state.isLoading && state.data.isEmpty()
            fun resetScroll() { scope.launch { listState.scrollToItem(0) } }
            val listHeader: @Composable () -> Unit = {
                PcSettingsListHeader(view, categoryTitle,
                    countLabel = if (loading) "正在读取…" else "$entryCount ${if (view == PcSettingsView.KNOWLEDGE) "条资料" else "个设置"}",
                    onReset = if (query.isNotBlank() || effectiveSectionId.isNotEmpty()) ({
                        query = ""; sectionId = ""; resetScroll()
                    }) else null)
            }
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SearchBar(
                        modifier = Modifier.weight(1f), keyword = query,
                        onKeywordChange = { query = it; resetScroll() },
                        onClear = { query = ""; resetScroll() },
                        isSearching = false,
                        placeholder = if (compactLabels) "搜索" else when (view) {
                            PcSettingsView.SETTINGS -> "搜索设置、按键…"
                            PcSettingsView.RECOMMENDATIONS -> "搜索画质推荐…"
                            PcSettingsView.KNOWLEDGE -> "搜索原理…"
                        }
                    )
                    Surface(
                        onClick = { keyboard?.hide(); showSections = true },
                        enabled = sections.isNotEmpty(),
                        modifier = Modifier.size(48.dp),
                        shape = TacticalStyle.iconFrameShape,
                        color = if (effectiveSectionId.isNotEmpty())
                            MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = if (effectiveSectionId.isNotEmpty())
                            MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface,
                        border = TacticalStyle.cardBorder(highlighted = effectiveSectionId.isNotEmpty())
                    ) {
                        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                            BadgedBox(badge = { if (effectiveSectionId.isNotEmpty()) Badge() }) {
                                Icon(Icons.Outlined.Tune, contentDescription = "筛选分类，当前$categoryTitle")
                            }
                        }
                    }
                }
                ApiResourceContent(
                    state = state, modifier = Modifier.weight(1f),
                    isDataEmpty = PcGameSettingsPage::isEmpty,
                    retainedErrorMessage = ::retainedWikiPageError,
                    loading = { mod -> ShimmerGroup { PcSettingsSkeleton(modifier = mod, knowledge = view == PcSettingsView.KNOWLEDGE, header = listHeader) } }
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(), state = listState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "source-note") { listHeader() }
                        if (visible.isEmpty()) item(key = "empty") {
                            TacticalEmptyResults(message = "当前${view.label}中没有匹配内容", actionLabel = "清除搜索与筛选", onClear = {
                                query = ""; sectionId = ""; resetScroll()
                            })
                        }
                        pcSettingsItems(visible, query, onSelect = { detailId = it.id })
                    }
                }
            }
            if (showSections) WikiSelectionSheet(title = "选择${view.label}分类", onDismiss = { showSections = false }) {
                item(key = "all") {
                    TacticalSelectionRow(title = "全部分类", selected = effectiveSectionId.isEmpty(), onClick = {
                        sectionId = ""; showSections = false; resetScroll()
                    })
                }
                items(sections, key = { it.id }) { section ->
                    TacticalSelectionRow(title = section.title, selected = effectiveSectionId == section.id, onClick = {
                        sectionId = section.id; showSections = false; resetScroll()
                    })
                }
            }
        }
    }
    val detail = remember(state.data, detailId) {
        detailId?.let { id -> state.data.sections.firstNotNullOfOrNull { section ->
            (section.blocks.firstOrNull { it.id == id } as? PcSettingsBlock.Setting)?.let { section to it }
        } }
    }
    detail?.let { (section, setting) -> PcSettingsDetailSheet(setting, section) { detailId = null } }
}
