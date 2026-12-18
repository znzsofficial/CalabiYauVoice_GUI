package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.layoutBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppSpacing

// ────────────────────────────────────────────
//  Wiki 主页
// ────────────────────────────────────────────

@Composable
internal fun WikiHomePage(
    onOpenDrawer: () -> Unit,
    showDrawerButton: Boolean = true,
    listState: LazyListState,
    characterRowState: LazyListState,
    mapRowState: LazyListState,
    topAppBarState: TopAppBarState,
    resetKey: Int,
    onNavigateTo: (WikiRoute) -> Unit,
    onOpenLibraryEntry: (WikiLibraryEntry) -> Unit,
    onOpenCharacterDetail: (name: String, portraitUrl: String?) -> Unit,
    onOpenMapDetail: (name: String, imageUrl: String?) -> Unit,
    characterState: HubCharacterState,
    onRetryCharacters: () -> Unit,
    mapState: HubMapState,
    selectedHomeFaction: Int,
    onHomeFactionChanged: (Int) -> Unit,
    selectedHomeMapMode: Int,
    onHomeMapModeChanged: (Int) -> Unit,
    backdrop: Backdrop,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    isPageActive: Boolean = true
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(state = topAppBarState)
    val searchField = rememberTextFieldState()
    var showMaps by rememberSaveable(resetKey) { mutableStateOf(false) }
    var showLibrary by rememberSaveable(resetKey) { mutableStateOf(false) }
    if (isPageActive && showLibrary) {
        WikiLibrarySheet(onDismiss = { showLibrary = false }, onOpen = {
            showLibrary = false
            onOpenLibraryEntry(it)
        })
    }

    val viewport = remember { LayoutBoundsHolder() }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = { WikiHomeTopBar(scrollBehavior, showDrawerButton, onOpenDrawer) },
        containerColor = Color.Transparent
    ) { innerPadding ->
        // LocalHasWallpaper 已由 Hub 层 provide，这里只关 overscroll
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
            HomeListViewport(innerPadding) { width ->
                val fontScale = LocalDensity.current.fontScale
                val linkColumns = homeLinkColumns(width, fontScale)
                val shortcutColumns = quickEntryColumns(width, fontScale)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().layoutBounds(viewport),
                    contentPadding = PaddingValues(horizontal = HomeGutter, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "hub_search", contentType = "search") {
                        var searching by remember { mutableStateOf(false) }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BoxWithConstraints(Modifier.weight(1f).onFocusChanged {
                                // Leave room for the first result above the keyboard on short screens.
                                if (it.hasFocus && !searching) topAppBarState.heightOffset = topAppBarState.heightOffsetLimit
                                searching = it.hasFocus
                            }) {
                                val measurer = rememberTextMeasurer()
                                val style = MaterialTheme.typography.bodyMedium
                                // Reserve the leading icon slot and the field's horizontal insets.
                                val hintWidth = constraints.maxWidth - with(LocalDensity.current) { 72.dp.roundToPx() }
                                val hint = listOf(stringResource(R.string.search_hint_full), stringResource(R.string.search_hint)).firstOrNull {
                                    measurer.measure(it, style, softWrap = false).size.width <= hintWidth
                                } ?: stringResource(R.string.search_short)
                                HubSearchPanel(
                                    textFieldState = searchField,
                                    placeholder = hint,
                                    onNavigateTo = onNavigateTo,
                                    factions = characterState.factions,
                                    gameModes = mapState.modes,
                                    supplementalMapNames = mapState.supplementalNames,
                                    isIndexLoading = characterState.pending,
                                    isPageActive = isPageActive,
                                    backdrop = backdrop
                                )
                            }
                            if (!searching) WikiLibraryShortcut(backdrop) { if (isPageActive) showLibrary = true }
                        }
                    }

                    // ── 快捷入口 ──
                    item(key = "quick_access", contentType = "grid") {
                        QuickAccessGrid(onNavigateTo, backdrop, shortcutColumns)
                    }

                    // ── 弦溯战线 Spotlight Hero ──
                    item(key = "extraction_hub", contentType = "spotlight") {
                        ExtractionSpotlightCard(onClick = { onNavigateTo(WikiRoute.ExtractionHub) }, backdrop = backdrop)
                    }

                    // ── 核心数据双列 Bento ──
                    item(key = "data_links", contentType = "direct_grid") {
                        HomeDataLinks(onNavigateTo, backdrop, linkColumns)
                    }

                    // ── 资料预览画册 ──
                    item(key = "home_preview", contentType = "preview_section") {
                        HomePreviewCard(
                            showMaps = showMaps,
                            onShowMapsChanged = { showMaps = it },
                            backdrop = backdrop,
                            onOpenAll = { onNavigateTo(if (showMaps) WikiRoute.Maps else WikiRoute.Characters) }
                        ) {
                            if (showMaps) {
                                MapPreviewSection(
                                    mapState, selectedHomeMapMode, onHomeMapModeChanged,
                                    mapRowState, isPageActive, onOpenMapDetail, sharedTransitionScope, animatedVisibilityScope
                                )
                            } else {
                                CharacterPreviewSection(
                                    characterState, onRetryCharacters, selectedHomeFaction, onHomeFactionChanged,
                                    characterRowState, onOpenCharacterDetail, listState, viewport, isPageActive,
                                    sharedTransitionScope, animatedVisibilityScope
                                )
                            }
                        }
                    }

                    // ── 更多资料 2×2 柔光 Bento ──
                    item(key = "hub_grid", contentType = "hub_grid") {
                        HomeCategoryDirectory(onNavigateTo, backdrop, linkColumns)
                    }

                    // ── 底部直达网格 ──
                    item(key = "direct_entries_grid", contentType = "direct_grid") {
                        HomeDirectLinks(onNavigateTo, backdrop, linkColumns)
                    }

                    // 底部留白（适配手势导航安全区）
                    item { Spacer(Modifier.navigationBarsPadding().height(AppSpacing.xxLarge)) }
                }
            }
        }
    }
}

private val HomeGutter = 16.dp

/** Resolve breakpoints once for the list, outside the items which enter and leave during scroll. */
@Composable
private fun HomeListViewport(insets: PaddingValues, content: @Composable (Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val limit = 960.dp
        // Scaffold stores all four paddings together. A changing top-bar height must not recompose the list.
        val sideInsetsPx by remember(insets, density, direction) {
            derivedStateOf {
                with(density) { insets.calculateLeftPadding(direction).roundToPx() + insets.calculateRightPadding(direction).roundToPx() }
            }
        }
        val width = with(density) {
            (minOf(constraints.maxWidth - sideInsetsPx, limit.roundToPx()) - 2 * HomeGutter.roundToPx()).coerceAtLeast(0).toDp()
        }
        Box(Modifier.padding(insets).consumeWindowInsets(insets).imePadding().widthIn(max = limit).fillMaxSize()) { content(width) }
    }
}
