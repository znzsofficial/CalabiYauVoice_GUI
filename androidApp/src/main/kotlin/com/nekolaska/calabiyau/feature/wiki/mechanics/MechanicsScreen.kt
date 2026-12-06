package com.nekolaska.calabiyau.feature.wiki.mechanics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.hub.WikiReadingScaffold
import com.nekolaska.calabiyau.feature.wiki.hub.wikiReadingTopBarColors
import com.nekolaska.calabiyau.feature.wiki.mechanics.api.MechanicsApi
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.*
import java.net.URI

@Composable
fun MechanicsScreen(
    kind: MechanicsKind,
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onOpenCharacter: (String, String?) -> Unit
) {
    // Different route instances may share a composable position during transitions.
    key(kind) {
        val state = rememberLoadState(
            initial = MechanicsPage(),
            cachedFetch = { MechanicsApi.fetch(kind, cacheOnly = true) },
            fetch = { force -> MechanicsApi.fetch(kind, forceRefresh = force, allowMemoryCache = false) }
        )
        MechanicsPageLayout(kind, state, onBack, onOpenWikiUrl, onOpenCharacter)
    }
}

@Composable
private fun rememberMechanicsSelection(kind: MechanicsKind, state: LoadState<MechanicsPage>): SectionSelectionState {
    val availableIds = if (state.isLoading || state.isOffline || state.error != null) emptyList() else state.data.sections.map { it.id }
    return rememberSectionSelection(kind.name, availableIds)
}

@Composable
internal fun MechanicsPageLayout(
    kind: MechanicsKind,
    state: LoadState<MechanicsPage>,
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onOpenCharacter: (String, String?) -> Unit,
    selection: SectionSelectionState = rememberMechanicsSelection(kind, state)
) {
    val sections = state.data.sections
    val current = sections.firstOrNull { it.id == selection.selectedKey } ?: sections.firstOrNull()
    val scrollStates = rememberSaveableStateHolder()
    val uriHandler = LocalUriHandler.current
    val showSnack = rememberSnackbarLauncher()
    val open: (String) -> Unit = { url ->
        if (runCatching { URI(url).host == "wiki.biligame.com" }.getOrDefault(false)) onOpenWikiUrl(url)
        else runCatching { uriHandler.openUri(url) }.onFailure { showSnack("无法打开链接") }
    }
    val roleSections = remember(kind, sections) {
        if (kind == MechanicsKind.ROLES) sections.filter { section ->
            section.blocks.any { it is MechanicsBlock.Character }
        } else emptyList()
    }
    val roleOverview = current?.id == "概览" && roleSections.isNotEmpty()
    WikiReadingScaffold(
        reference = kind == MechanicsKind.AUGMENTATION,
        topBar = {
            TopAppBar(
                title = {
                    val typography = MaterialTheme.typography
                    Text(
                        kind.pageName,
                        style = if (LocalDensity.current.fontScale >= 1.35f) typography.titleMedium else typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = { BackNavButton(onClick = onBack) },
                colors = wikiReadingTopBarColors(),
                actions = {
                    RefreshActionButton(onClick = { state.reload(forceRefresh = true) }, enabled = !state.isLoading)
                    OpenWikiActionButton(wikiUrl = kind.url, onOpenWikiUrl = onOpenWikiUrl, contentDescription = "查看 Wiki 原文")
                }
            )
        }
    ) { padding ->
        val typography = MaterialTheme.typography
        // WikiRichText reads these styles directly, including for linked values and dates.
        val readingTypography = remember(typography) {
            typography.copy(
                bodyLarge = typography.bodyLarge.tacticalTabular(),
                titleMedium = typography.titleMedium.tacticalTabular()
            )
        }
        MaterialTheme(typography = readingTypography) {
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                if (current != null) key(roleOverview) {
                    val tabs = if (roleOverview) sections.filterNot { it in roleSections } else sections
                    MechanicsSectionChips(tabs, current.id, selection::select)
                }
                ApiResourceContent(
                    state = state,
                    modifier = Modifier.weight(1f),
                    isDataEmpty = MechanicsPage::isEmpty,
                    retainedErrorMessage = ::retainedWikiPageError,
                    loading = { MechanicsSkeleton(it, kind, selection.selectedKey) }
                ) {
                    if (current != null) scrollStates.SaveableStateProvider(current.id) {
                        MechanicsChapter(
                            chapter = current,
                            roleShortcuts = if (roleOverview) roleSections else emptyList(),
                            onSelectSection = selection::select,
                            open = open,
                            onOpenWikiUrl = onOpenWikiUrl,
                            onOpenCharacter = onOpenCharacter
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MechanicsSectionChips(
    sections: List<MechanicsSection>,
    selectedId: String,
    onSelect: (String) -> Unit
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = sections.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    )
    MechanicsSectionBar(listState, Modifier.selectableGroup()) { maxChipWidth ->
        items(sections, key = { it.id }) { section ->
            FilterChip(
                selected = section.id == selectedId,
                onClick = { onSelect(section.id) },
                modifier = Modifier.widthIn(max = maxChipWidth).semantics { role = Role.Tab },
                shape = AppShapes.chip,
                label = { Text(section.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            )
        }
    }
}

@Composable
internal fun MechanicsSectionBar(
    state: LazyListState,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
    content: LazyListScope.(Dp) -> Unit
) {
    // Keep half the gutter at the viewport edge, and let the other half scroll with the end items.
    val edgeInset = AppSpacing.screen / 2
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = edgeInset)) {
        val maxChipWidth = maxOf(0.dp, maxWidth - edgeInset * 2)
        LazyRow(
            modifier = modifier.fillMaxWidth(),
            state = state,
            userScrollEnabled = userScrollEnabled,
            contentPadding = PaddingValues(start = edgeInset, top = AppSpacing.xSmall, end = edgeInset),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            content = { content(maxChipWidth) }
        )
    }
}
