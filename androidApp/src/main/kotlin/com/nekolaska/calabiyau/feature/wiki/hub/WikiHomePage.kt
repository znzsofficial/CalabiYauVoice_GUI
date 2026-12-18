package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.HowToVote
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.layoutBounds
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.SelectionOptionRow
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.WikiGroupedListContent
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.WikiListGroupFeedback
import com.nekolaska.calabiyau.core.ui.WikiListIssue
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.wikiListIssue
import com.nekolaska.calabiyau.core.wiki.portraitPrefetchIndices
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.feature.character.list.CharacterListPortrait
import com.nekolaska.calabiyau.feature.character.rememberCharacterPortrait
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData
import com.nekolaska.calabiyau.feature.wiki.map.model.MapInfo
import data.ApiResult
import util.wikiPathEncode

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
                        HomeLinkGrid(dataLinks, onNavigateTo, backdrop, linkColumns)
                    }

                    // ── 资料预览画册 ──
                    item(key = HOME_PREVIEW_KEY, contentType = "preview_section") {
                        HomePreviewCard(
                            showMaps = showMaps,
                            onShowMapsChanged = { showMaps = it },
                            backdrop = backdrop,
                            onOpenAll = { onNavigateTo(if (showMaps) WikiRoute.Maps else WikiRoute.Characters) }
                        ) {
                            if (showMaps) {
                                val index = selectedHomeMapMode.coerceIn(mapState.modes.indices)
                                val selection = mapState.rememberSelection(index, isPageActive)
                                MapPreviewSection(
                                    mapState.modes, selection.isLoading, selection.error,
                                    { if (isPageActive && !selection.isLoading) selection.reload(forceRefresh = true) },
                                    index, onHomeMapModeChanged,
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
                        HomeLinkGrid(directLinks, onNavigateTo, backdrop, linkColumns)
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

// ────────────────────────────────────────────
//  柔光画册基础原子与视觉层级
// ────────────────────────────────────────────

private enum class HubBadgeTone { Primary, Secondary, Tertiary }

@Composable
private fun HubBadgeTone.resolveColors(alpha: Float = 0.74f): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (this) {
        HubBadgeTone.Primary -> scheme.primaryContainer.copy(alpha = alpha) to scheme.onPrimaryContainer
        HubBadgeTone.Secondary -> scheme.secondaryContainer.copy(alpha = alpha) to scheme.onSecondaryContainer
        HubBadgeTone.Tertiary -> scheme.tertiaryContainer.copy(alpha = alpha) to scheme.onTertiaryContainer
    }
}

@Composable
private fun HubIconBadge(
    icon: ImageVector,
    size: Dp = 38.dp,
    cornerRadius: Dp = 13.dp,
    iconSize: Dp = 20.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.70f),
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Surface(
        shape = smoothCornerShape(cornerRadius),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun HomeSectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun HomeFloatingSectionTitle(title: String, modifier: Modifier = Modifier) {
    val hasWallpaper = LocalHasWallpaper.current
    val tone = MaterialTheme.colorScheme.surface
    val ink = MaterialTheme.colorScheme.onSurface
    val pillModifier = if (hasWallpaper) {
        val backing = remember(tone, ink) { hubReadableTint(tone, ink, 0.72f) }
        modifier
            .background(backing, AppShapes.capsule)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    } else {
        modifier.padding(horizontal = 4.dp)
    }
    HomeSectionTitle(title, pillModifier)
}

@Composable
private fun QuickAccessEditPill(
    onClick: () -> Unit,
    onCard: Boolean,
    modifier: Modifier = Modifier
) {
    val editDescription = stringResource(R.string.edit_shortcuts)
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val containerColor = remember(colors.secondaryContainer, colors.onSecondaryContainer, onCard, hasWallpaper) {
        if (!onCard && hasWallpaper) {
            hubReadableTint(colors.secondaryContainer, colors.onSecondaryContainer, 0.84f)
        } else {
            colors.secondaryContainer.copy(alpha = 0.76f)
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = editDescription },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(AppShapes.capsule)
                .background(containerColor)
                .indication(interactionSource, LocalIndication.current)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                Icons.Outlined.Tune,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = colors.onSecondaryContainer
            )
            Text(
                stringResource(R.string.edit),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = colors.onSecondaryContainer
            )
        }
    }
}

// ────────────────────────────────────────────
//  旗舰「弦溯战线」Spotlight Hero 卡
// ────────────────────────────────────────────

@Composable
private fun ExtractionSpotlightCard(
    onClick: () -> Unit,
    backdrop: Backdrop,
) {
    val shape = AppShapes.card
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val material = rememberHubPanelMaterial(
        glassAlpha = 0.44f,
        tone = colors.primaryContainer,
        ink = colors.onPrimaryContainer,
        supportingInk = colors.onPrimaryContainer,
        tintPlainGlass = true
    )
    val subtitleColor = if (hasWallpaper) {
        colors.onPrimaryContainer
    } else {
        colors.onPrimaryContainer.copy(alpha = 0.82f)
    }
    Surface(
        onClick = onClick,
        shape = shape,
        color = material.containerColor,
        contentColor = colors.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, shape, material)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(AppSpacing.screen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            val badgeSurface = remember(colors.surface, colors.primary, hasWallpaper) {
                if (hasWallpaper) hubReadableTint(colors.surface, colors.primary, 0.88f)
                else colors.surface.copy(alpha = 0.88f)
            }
            HubIconBadge(
                icon = Icons.Outlined.Explore,
                size = 42.dp,
                cornerRadius = 14.dp,
                iconSize = 22.dp,
                containerColor = badgeSurface,
                contentColor = colors.primary
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.extraction), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.extraction_hint), style = MaterialTheme.typography.bodySmall, color = subtitleColor)
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = subtitleColor
            )
        }
    }
}

// ────────────────────────────────────────────
//  首页分区与目录
// ────────────────────────────────────────────

private data class HomeLink(
    val title: Int,
    val subtitle: Int,
    val icon: ImageVector,
    val route: WikiRoute,
    val tone: HubBadgeTone = HubBadgeTone.Primary
)

private val dataLinks = listOf(
    HomeLink(R.string.home_balance, R.string.home_balance_hint, Icons.Outlined.BarChart, WikiRoute.BalanceData, HubBadgeTone.Primary),
    HomeLink(R.string.home_weapons, R.string.home_weapons_hint, Icons.Outlined.GpsFixed, WikiRoute.Weapons, HubBadgeTone.Secondary)
)
private val categoryLinks = listOf(
    HomeLink(R.string.home_modes, R.string.home_modes_hint, Icons.Outlined.Extension, WikiRoute.GameplayHub, HubBadgeTone.Primary),
    HomeLink(R.string.home_cosmetics, R.string.home_cosmetics_hint, Icons.Outlined.Inventory2, WikiRoute.CatalogHub, HubBadgeTone.Secondary),
    HomeLink(R.string.home_profile, R.string.home_profile_hint, Icons.Outlined.Palette, WikiRoute.DecorationHub, HubBadgeTone.Tertiary),
    HomeLink(R.string.home_more, R.string.home_more_hint, Icons.Outlined.MoreHoriz, WikiRoute.ExtensionHub, HubBadgeTone.Primary)
)
private val directLinks = listOf(
    HomeLink(R.string.home_cards, R.string.home_cards_hint, Icons.Outlined.Style, WikiRoute.BioCards, HubBadgeTone.Primary),
    HomeLink(R.string.home_events, R.string.home_events_hint, Icons.Outlined.Event, WikiRoute.Activities, HubBadgeTone.Primary),
    HomeLink(R.string.home_news, R.string.home_news_hint, Icons.Outlined.Campaign, WikiRoute.Announcements, HubBadgeTone.Primary),
    HomeLink(R.string.home_directory, R.string.home_directory_hint, Icons.Outlined.AccountTree, WikiRoute.Navigation, HubBadgeTone.Primary)
)

@Composable
private fun HomeLinkGrid(
    links: List<HomeLink>,
    onNavigateTo: (WikiRoute) -> Unit,
    backdrop: Backdrop,
    columns: Int,
) {
    HomeLinkRows(links, columns) { link, tile ->
        val [badgeBg, badgeFg] = link.tone.resolveColors(alpha = 0.72f)
        DirectEntryTile(stringResource(link.title), stringResource(link.subtitle), link.icon, { onNavigateTo(link.route) }, tile, backdrop,
            compactHorizontal = columns == 1, badgeContainerColor = badgeBg, badgeContentColor = badgeFg)
    }
}

internal fun homeLinkColumns(contentWidth: Dp, fontScale: Float) = if (contentWidth >= 308.dp * fontScale.coerceAtLeast(1f)) 2 else 1

@Composable
internal fun HomeCategoryDirectory(onNavigateTo: (WikiRoute) -> Unit, backdrop: Backdrop, columns: Int) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HomeFloatingSectionTitle(stringResource(R.string.more_pages))
        HomeLinkRows(categoryLinks, columns) { link, tile ->
            HomeCategoryBentoCard(link, columns == 1, { onNavigateTo(link.route) }, backdrop, tile)
        }
    }
}

@Composable
private fun HomeLinkRows(links: List<HomeLink>, columns: Int, tile: @Composable (HomeLink, Modifier) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (columns == 1) {
            links.forEach { tile(it, Modifier.fillMaxWidth()) }
        } else {
            remember(links, columns) { links.chunked(columns) }.forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun HomeCategoryBentoCard(
    link: HomeLink,
    useHorizontalRow: Boolean,
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier
) {
    val shape = AppShapes.card
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(glassAlpha = 0.28f)
    val [badgeBg, badgeFg] = link.tone.resolveColors(alpha = 0.78f)
    Surface(
        onClick = onClick,
        shape = shape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, shape, material)
    ) {
        if (useHorizontalRow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HubIconBadge(
                    icon = link.icon,
                    size = 40.dp,
                    cornerRadius = 14.dp,
                    iconSize = 21.dp,
                    containerColor = badgeBg,
                    contentColor = badgeFg
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        stringResource(link.title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        stringResource(link.subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant.copy(alpha = 0.52f)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HubIconBadge(
                        icon = link.icon,
                        size = 40.dp,
                        cornerRadius = 14.dp,
                        iconSize = 21.dp,
                        containerColor = badgeBg,
                        contentColor = badgeFg
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant.copy(alpha = 0.50f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(link.title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        stringResource(link.subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeReadingSurface(backdrop: Backdrop, content: @Composable ColumnScope.() -> Unit) {
    val shape = AppShapes.card
    val material = rememberHubPanelMaterial(glassAlpha = 0.30f)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, shape, material),
        shape = shape,
        color = material.containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(content = content)
    }
}

// ────────────────────────────────────────────
//  快捷入口网格（2 行 3 列柔光图标入口）
// ────────────────────────────────────────────

/** 快捷入口数据（提取到顶层避免每次重组分配） */
internal data class QuickEntry(
    val id: String,
    val label: String,
    val labelRes: Int,
    val icon: ImageVector,
    val targetRoute: WikiRoute?
)

internal val allQuickEntries = listOf(
    QuickEntry("characters", "角色", R.string.quick_characters, Icons.Outlined.People, WikiRoute.Characters),
    QuickEntry("weapons", "武器", R.string.quick_weapons, Icons.Outlined.GpsFixed, WikiRoute.Weapons),
    QuickEntry("maps", "地图", R.string.quick_maps, Icons.Outlined.Map, WikiRoute.Maps),
    QuickEntry("items", "PC 图鉴", R.string.quick_items, Icons.Outlined.Inventory2, WikiRoute.Items),
    QuickEntry("mobile_items", "移动端图鉴", R.string.quick_mobile_items, Icons.Outlined.Inventory2, WikiRoute.MobileItems),
    QuickEntry("voting", "投票", R.string.quick_voting, Icons.Outlined.HowToVote, WikiRoute.Voting),
    QuickEntry("costumes", "时装", R.string.quick_costumes, Icons.Outlined.Checkroom, WikiRoute.Costumes()),
    QuickEntry("weapon_skins", "枪皮", R.string.quick_weapon_skins, Icons.Outlined.Palette, WikiRoute.WeaponSkins()),
    QuickEntry("bio_cards", "卡牌", R.string.quick_bio_cards, Icons.Outlined.Style, WikiRoute.BioCards),
    QuickEntry("activities", "活动", R.string.quick_activities, Icons.Outlined.Event, WikiRoute.Activities),
    QuickEntry("announcements", "公告", R.string.quick_announcements, Icons.Outlined.Campaign, WikiRoute.Announcements),
    QuickEntry("oath", "誓约", R.string.quick_oath, Icons.Outlined.FavoriteBorder, WikiRoute.Oath),
    QuickEntry("imprints", "印迹", R.string.quick_imprints, Icons.Outlined.MilitaryTech, WikiRoute.Imprints),
    QuickEntry("memes", "梗百科", R.string.quick_memes, Icons.Outlined.AutoAwesome, WikiRoute.Memes),
    QuickEntry("collaborations", "联动", R.string.quick_collaborations, Icons.Outlined.Handshake, WikiRoute.Collaborations),
    QuickEntry("bgm", "BGM", R.string.quick_bgm, Icons.Outlined.MusicNote, WikiRoute.Bgm),
    QuickEntry("weapon_ranking", "武器排行", R.string.quick_weapon_ranking, Icons.Outlined.Speed, WikiRoute.WeaponRanking),
    QuickEntry("balance_data", "平衡", R.string.quick_balance_data, Icons.Outlined.BarChart, WikiRoute.BalanceData),
    QuickEntry("game_modes", "玩法", R.string.quick_game_modes, Icons.Outlined.Extension, WikiRoute.GameplayHub),
    QuickEntry("extraction_hub", "弦溯战线", R.string.quick_extraction_hub, Icons.Outlined.Explore, WikiRoute.ExtractionHub),
    QuickEntry("decorations", "装饰", R.string.quick_decorations, Icons.Outlined.Palette, WikiRoute.DecorationHub),
    QuickEntry("extension_hub", "延伸", R.string.quick_extension_hub, Icons.Outlined.MoreHoriz, WikiRoute.ExtensionHub),
    QuickEntry("wallpapers", "壁纸", R.string.quick_wallpapers, Icons.Outlined.Wallpaper, WikiRoute.Wallpapers),
    QuickEntry("navigation", "导航", R.string.quick_navigation, Icons.Outlined.AccountTree, WikiRoute.Navigation),
)
internal val defaultQuickEntryIds = listOf(
    "characters", "weapons", "maps", "voting", "costumes", "bio_cards"
)
internal val quickEntryById = allQuickEntries.associateBy(QuickEntry::id)

private val mapGradient = Brush.verticalGradient(
    colorStops = arrayOf(
        0f to Color.Transparent,
        0.52f to Color.Black.copy(alpha = 0.34f),
        1f to Color.Black.copy(alpha = 0.74f)
    )
)
private val homeCaptionShadow = Shadow(color = Color.Black.copy(alpha = 0.85f), blurRadius = 3f)

@Composable
private fun DirectEntryTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop,
    compactHorizontal: Boolean = false,
    badgeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.70f),
    badgeContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    val tileShape = AppShapes.card
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(glassAlpha = 0.26f)
    Surface(
        onClick = onClick,
        shape = tileShape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, tileShape, material)
    ) {
        if (compactHorizontal) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HubIconBadge(
                    icon = icon,
                    size = 38.dp,
                    cornerRadius = 13.dp,
                    iconSize = 20.dp,
                    containerColor = badgeContainerColor,
                    contentColor = badgeContentColor
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant.copy(alpha = 0.48f)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HubIconBadge(
                        icon = icon,
                        size = 38.dp,
                        cornerRadius = 13.dp,
                        iconSize = 20.dp,
                        containerColor = badgeContainerColor,
                        contentColor = badgeContentColor
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant.copy(alpha = 0.48f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickAccessGrid(
    onNavigateTo: (WikiRoute) -> Unit,
    backdrop: Backdrop,
    columns: Int,
) {
    val configuredIds by AppPrefs.homeQuickEntryIdsState.collectAsState()
    val quickEntries = remember(configuredIds) {
        configuredIds.resolveQuickEntries()
    }
    val layout by AppPrefs.homeQuickEntryLayoutState.collectAsState()

    val edit = { onNavigateTo(WikiRoute.QuickEntryEditor) }
    if (layout == AppPrefs.HOME_QUICK_LAYOUT_BUTTONS) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                HomeFloatingSectionTitle(stringResource(R.string.quick_entries))
                QuickAccessEditPill(onClick = edit, onCard = false)
            }
            QuickAccessButtonGrid(quickEntries, columns, onNavigateTo, backdrop)
        }
    } else {
        QuickAccessGridCard(quickEntries, columns, edit, onNavigateTo, backdrop)
    }
}

internal fun quickEntryColumns(maxWidth: Dp, fontScale: Float): Int {
    val cellWidth = 66.dp * fontScale.coerceAtLeast(1f) + 12.dp
    return when {
        maxWidth >= maxOf(600.dp, cellWidth * 6) -> 6
        maxWidth >= cellWidth * 3 -> 3
        maxWidth >= cellWidth * 2 -> 2
        else -> 1
    }
}

@Composable
private fun QuickAccessGridCard(
    quickEntries: List<QuickEntry>,
    columns: Int,
    onEdit: () -> Unit,
    onNavigateTo: (WikiRoute) -> Unit,
    backdrop: Backdrop
) {
    val quickEntryRows = remember(quickEntries, columns) { quickEntries.chunked(columns) }

    val gridShape = AppShapes.card
    val cellShape = smoothCornerShape(16.dp)
    val contentColor = MaterialTheme.colorScheme.onSurface
    val material = rememberHubPanelMaterial(
        glassAlpha = 0.26f,
        tone = MaterialTheme.colorScheme.surfaceContainerLow,
        supportingInk = contentColor
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, gridShape, material),
        shape = gridShape,
        color = material.containerColor,
        contentColor = contentColor
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HomeSectionTitle(stringResource(R.string.quick_entries))
                QuickAccessEditPill(onClick = onEdit, onCard = true)
            }
            quickEntryRows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    repeat(columns) { columnIndex ->
                        val entry = row.getOrNull(columnIndex)
                        if (entry != null) {
                            QuickAccessCell(
                                entry = entry,
                                cellShape = cellShape,
                                onClick = { entry.targetRoute?.let(onNavigateTo) },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(68.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAccessButtonGrid(
    quickEntries: List<QuickEntry>,
    columns: Int,
    onNavigateTo: (WikiRoute) -> Unit,
    backdrop: Backdrop
) {
    val quickEntryRows = remember(quickEntries, columns) { quickEntries.chunked(columns) }
    val entryShape = smoothCornerShape(20.dp)
    val contentColor = MaterialTheme.colorScheme.onSurface
    val material = rememberHubPanelMaterial(
        glassAlpha = 0.26f,
        tone = MaterialTheme.colorScheme.surfaceContainerLow,
        supportingInk = contentColor
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        quickEntryRows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { entry ->
                    Surface(
                        onClick = { entry.targetRoute?.let(onNavigateTo) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 78.dp)
                            .semantics { role = Role.Button }
                            .hubPanelGlass(backdrop, entryShape, material),
                        shape = entryShape,
                        color = material.containerColor,
                        contentColor = contentColor
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            HubIconBadge(
                                icon = entry.icon,
                                size = 38.dp,
                                cornerRadius = 13.dp,
                                iconSize = 20.dp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(entry.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun QuickAccessCell(
    entry: QuickEntry,
    cellShape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .heightIn(min = 68.dp)
            .clip(cellShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        HubIconBadge(
            icon = entry.icon,
            size = 38.dp,
            cornerRadius = 13.dp,
            iconSize = 20.dp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(entry.labelRes),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun List<String>.resolveQuickEntries(): List<QuickEntry> {
    val selected = distinct().mapNotNull(quickEntryById::get)
        .ifEmpty { defaultQuickEntryIds.map(quickEntryById::getValue) }
    // Old partial configurations filled spare slots in catalog order. The new topic is opt-in.
    return (selected + allQuickEntries.filterNot { it.targetRoute == WikiRoute.ExtractionHub })
        .distinctBy(QuickEntry::id).take(6)
}

// ────────────────────────────────────────────
//  角色 / 地图预览画册
// ────────────────────────────────────────────

private const val HOME_PREVIEW_KEY = "home_preview"
private val PreviewCardRadius = 18.dp

@Composable
internal fun HomePreviewCard(
    showMaps: Boolean,
    onShowMapsChanged: (Boolean) -> Unit,
    backdrop: Backdrop,
    onOpenAll: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val actionColor = remember(
        hasWallpaper,
        colors.surfaceContainerLow,
        colors.primary,
        colors.onSurfaceVariant,
        colors.onSurface
    ) {
        if (!hasWallpaper) {
            colors.primary
        } else {
            val primaryNeed = wallpaperInkProtection(colors.surfaceContainerLow, colors.primary)
            val supportingNeed = wallpaperInkProtection(colors.surfaceContainerLow, colors.onSurfaceVariant)
            if (primaryNeed <= supportingNeed) colors.primary else colors.onSurface
        }
    }
    HomeReadingSurface(backdrop) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PreviewModeToggle(
                    showMaps = showMaps,
                    onShowMapsChanged = onShowMapsChanged,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .minimumInteractiveComponentSize()
                        .clip(AppShapes.capsule)
                        .clickable(role = Role.Button, onClick = onOpenAll),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            if (showMaps) stringResource(R.string.all_maps) else stringResource(R.string.all_agents),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = actionColor,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = actionColor
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun PreviewModeToggle(
    showMaps: Boolean,
    onShowMapsChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = AppShapes.capsule,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .selectableGroup()
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            PreviewTogglePill(
                label = stringResource(R.string.characters),
                selected = !showMaps,
                onClick = { onShowMapsChanged(false) }
            )
            PreviewTogglePill(
                label = stringResource(R.string.maps),
                selected = showMaps,
                onClick = { onShowMapsChanged(true) }
            )
        }
    }
}

@Composable
private fun PreviewTogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (selected) colors.primary else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "PreviewToggleBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        animationSpec = tween(durationMillis = 180),
        label = "PreviewToggleFg"
    )
    Box(
        modifier = Modifier
            .heightIn(min = 42.dp)
            .clip(AppShapes.capsule)
            .background(containerColor)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 15.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun factionAccentColor(faction: String): Color? = when (faction) {
    "欧泊" -> Color(0xFF4B77DC)
    "剪刀手" -> Color(0xFFBC3B47)
    "乌尔比诺" -> Color(0xFFDEB639)
    "晶源体" -> Color(0xFF8B5CF6)
    else -> null
}

@Composable
private fun CharacterPreviewSection(
    state: HubCharacterState,
    onRetry: () -> Unit,
    selectedFaction: Int,
    onSelectedFactionChanged: (Int) -> Unit,
    rowState: LazyListState,
    onOpenCharacterDetail: (name: String, portraitUrl: String?) -> Unit,
    listState: LazyListState,
    viewport: LayoutBoundsHolder,
    prefetchEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?
) {
    val factions = state.factions
    val isLoading = state.pending
    val currentIndex = selectedFaction.coerceIn(0, factions.lastIndex.coerceAtLeast(0))
    val faction = factions.getOrNull(currentIndex)
    val issue = state.issueFor(faction)
    if (faction == null) {
        if (isLoading) ShimmerGroup {
            PreviewFiltersSkeleton()
            PreviewArtworkSkeleton(count = 4, width = 94.dp, ratio = 5f / 12f)
        } else if (issue != null) {
            PreviewLoadIssue(issue, onRetry)
        } else {
            PreviewMessage(stringResource(R.string.hub_no_agent_data_available))
        }
        return
    }

    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        factions.forEachIndexed { index, faction ->
            val selected = currentIndex == index
            val accent = factionAccentColor(faction.faction)
            val dotColor = accent ?: colors.primary
            val pillBg = if (selected) {
                accent?.copy(alpha = 0.16f) ?: colors.primaryContainer
            } else {
                colors.surfaceContainerHigh.copy(alpha = 0.72f)
            }
            val pillFg = when {
                !selected -> colors.onSurfaceVariant
                accent != null -> colors.onSurface
                else -> colors.onPrimaryContainer
            }
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .selectable(
                        selected = selected,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelectedFactionChanged(index) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .clip(AppShapes.capsule)
                        .background(pillBg)
                        .indication(interactionSource, LocalIndication.current)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (selected) 7.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (selected) dotColor else dotColor.copy(alpha = 0.55f))
                    )
                    Text(
                        faction.faction,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = pillFg
                    )
                }
            }
        }
    }
    issue?.let { PreviewLoadIssue(it, onRetry) }
    if (faction.characters.isEmpty()) {
        if (isLoading) ShimmerGroup {
            PreviewArtworkSkeleton(count = 4, width = 94.dp, ratio = 5f / 12f)
        } else if (issue == null) {
            PreviewMessage(stringResource(R.string.hub_no_agents_in_this_faction))
        }
        return
    }
    val factionColor = factionAccentColor(faction.faction)
    var portraitsVisible by remember { mutableStateOf(false) }
    LazyRow(
        state = rowState,
        modifier = Modifier.onVisibilityChanged(viewportBounds = viewport, minFractionVisible = 0f) { portraitsVisible = it },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        items(faction.characters, key = { it.name }) { character ->
            CharacterPortraitCard(
                character,
                state.refreshId,
                factionColor,
                { onOpenCharacterDetail(character.name, it) },
                sharedTransitionScope,
                animatedVisibilityScope
            )
        }
    }
    HubPortraitPrefetch(prefetchEnabled, sharedTransitionScope, animatedVisibilityScope) {
        if (!canPrefetchHomePortraits(portraitsVisible, listState.isScrollInProgress, rowState.isScrollInProgress)) {
            return@HubPortraitPrefetch emptyList()
        }

        val characters = faction.characters
        val layout = rowState.layoutInfo
        val visible = layout.visibleItemsInfo.mapNotNull { item ->
            item.index.takeIf {
                characters.getOrNull(it)?.name == item.key &&
                    item.offset + item.size > layout.viewportStartOffset && item.offset < layout.viewportEndOffset
            }
        }
        portraitPrefetchIndices(characters.size, visible).map { index ->
            characters[index].let { it.portraitUrl ?: it.imageUrl }
        }
    }
}

internal fun canPrefetchHomePortraits(rowVisible: Boolean, pageScrolling: Boolean, rowScrolling: Boolean) =
    rowVisible && !pageScrolling && !rowScrolling

@Composable
private fun PreviewMessage(message: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PreviewLoadIssue(issue: WikiListIssue, onRetry: () -> Unit) {
    WikiListGroupError(message = issue.diagnostic, loading = false, title = issue.title, modifier = Modifier, onRetry = onRetry)
}

@Composable
private fun PreviewArtworkSkeleton(count: Int, width: Dp, ratio: Float) {
    LazyRow(
        userScrollEnabled = false,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        items(count) {
            ShimmerBox(Modifier.width(width).aspectRatio(ratio), shape = smoothCornerShape(PreviewCardRadius))
        }
    }
}

/** 角色立绘卡片，阵营渐变随名字换行增高。 */
@Composable
private fun CharacterPortraitCard(
    character: CharacterListApi.CharacterInfo,
    refreshId: Int,
    factionBaseColor: Color? = null,
    onClick: (String?) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val portrait = rememberCharacterPortrait(character.portraitUrl, character.imageUrl, refreshId)
    val cardShape = smoothCornerShape(PreviewCardRadius)
    val cardBgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val captionGradient = remember(factionBaseColor) {
        val base = factionBaseColor ?: Color.Black
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.45f to base.copy(alpha = 0.42f),
                1f to base.copy(alpha = 0.82f)
            )
        )
    }

    Surface(
        onClick = { onClick(portrait.current) },
        shape = cardShape,
        color = cardBgColor,
        modifier = Modifier.width(94.dp)
    ) {
        Box {
            // 立绘图片：使用原始比例 (280x680 ≈ 5:12)
            CharacterListPortrait(
                name = character.name,
                portrait = portrait,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(5f / 12f),
                imageModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                    with(sharedTransitionScope) {
                        Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState(key = "home-char-image-${character.name}"),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = { _, _ -> tween(350) }
                        )
                    }
                } else Modifier,
                crossfade = false
            )

            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .background(captionGradient)
                    .padding(start = 5.dp, end = 5.dp, top = 14.dp, bottom = 7.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Text(
                    gameName(character.name),
                    style = MaterialTheme.typography.labelSmall.copy(shadow = homeCaptionShadow),
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ────────────────────────────────────────────
//  地图预览区（按模式分类 + 横向滚动地图卡片）
// ────────────────────────────────────────────

@Composable
private fun MapPreviewSection(
    gameModes: List<GameModeData>,
    isLoading: Boolean,
    error: ApiResult.Error?,
    onRetry: () -> Unit,
    selectedMode: Int,
    onSelectedModeChanged: (Int) -> Unit,
    rowState: LazyListState,
    isPageActive: Boolean,
    onOpenMapDetail: (name: String, imageUrl: String?) -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?
) {
    val currentIndex = selectedMode.coerceIn(0, gameModes.lastIndex.coerceAtLeast(0))
    val mode = gameModes.getOrNull(currentIndex)
    val issue = wikiListIssue(
        label = mode?.let { stringResource(R.string.hub_mode_maps, hubModeName(it.displayName)) } ?: stringResource(R.string.page_map_info),
        hasContent = mode?.maps?.isNotEmpty() == true,
        isPending = isLoading,
        groupError = mode?.loadError,
        pageError = error
    )
    if (mode == null) {
        if (isLoading) ShimmerGroup {
            MapModePickerSkeleton()
            PreviewArtworkSkeleton(count = 2, width = 226.dp, ratio = 16f / 9f)
        } else if (issue != null) {
            PreviewLoadIssue(issue, onRetry)
        } else {
            PreviewMessage(stringResource(R.string.hub_no_map_data_available))
        }
        return
    }

    MapModePicker(gameModes, currentIndex, isPageActive, onSelectedModeChanged)
    issue?.let { PreviewLoadIssue(it, onRetry) }
    if (mode.maps.isEmpty()) {
        if (isLoading) ShimmerGroup {
            PreviewArtworkSkeleton(count = 2, width = 226.dp, ratio = 16f / 9f)
        } else if (issue == null) {
            PreviewMessage(stringResource(R.string.hub_no_maps_for_this_mode))
        }
        return
    }
    LazyRow(
        state = rowState,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        items(mode.maps, key = { it.name }) { map ->
            MapCard(map, { onOpenMapDetail(map.name, map.imageUrl) }, sharedTransitionScope, animatedVisibilityScope)
        }
    }
}

@Composable
private fun MapModePickerSkeleton() {
    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    ShimmerBox(
        Modifier.fillMaxWidth().height(maxOf(48.dp, labelHeight + 20.dp)),
        shape = AppShapes.card
    )
}

@Composable
internal fun MapModePicker(modes: List<GameModeData>, selected: Int, isActive: Boolean, onSelect: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val mode = hubModeName(modes[selected].displayName)
    val modeDescription = stringResource(R.string.hub_selected_mode, mode)
    val modeLabel = stringResource(R.string.hub_map_mode)
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val containerColor = remember(colors.surfaceContainerHigh, colors.onSurface, colors.onSurfaceVariant, hasWallpaper) {
        if (hasWallpaper) hubReadableTint(colors.surfaceContainerHigh, colors.onSurface, 0.84f, colors.onSurfaceVariant)
        else colors.surfaceContainerHigh
    }
    Surface(
        onClick = { if (isActive) open = true },
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.Button; contentDescription = modeDescription },
        shape = smoothCornerShape(24.dp),
        color = containerColor,
        contentColor = colors.onSurface
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.Tune,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.primary
            )
            BoxWithConstraints(Modifier.weight(1f)) {
                val style = MaterialTheme.typography.bodyMedium
                val full = buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.onSurfaceVariant, fontWeight = FontWeight.Normal)) {
                        append(modeLabel)
                        append(" ")
                    }
                    withStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.SemiBold)) { append(mode) }
                }
                if (rememberTextMeasurer().measure(full, style, softWrap = false).size.width <= constraints.maxWidth) {
                    Text(full, style = style)
                } else {
                    Text(mode, style = style, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.onSurfaceVariant
            )
        }
    }
    if (open && isActive) {
        var query by rememberSaveable { mutableStateOf("") }
        val matches = remember(modes, query) { matchingMapModes(modes, query) }
        WikiSelectionSheet(
            stringResource(R.string.hub_map_mode),
            onDismiss = { open = false },
            query = query,
            onQueryChange = { query = it },
            searchPlaceholder = stringResource(R.string.hub_search_modes)
        ) {
            if (matches.isEmpty()) item { CatalogEmptyResults(message = stringResource(R.string.hub_no_matching_modes), onClear = { query = "" }) }
            items(matches, key = { it.value.templateName }) { [index, mode] ->
                SelectionOptionRow(label = hubModeName(mode.displayName), selected = index == selected, onClick = {
                    onSelect(index)
                    open = false
                })
            }
        }
    }
}

/** Keep the source index: choosing row 0 of a filtered list need not select mode 0. */
internal fun matchingMapModes(modes: List<GameModeData>, query: String): List<IndexedValue<GameModeData>> {
    val term = normalizeSearchText(query)
    return modes.withIndex().filter { [_, mode] ->
        term.isEmpty() || listOfNotNull(mode.displayName, mode.templateName, hubEnglishName(mode.displayName))
            .any { term in normalizeSearchText(it) }
    }
}

@Composable
private fun PreviewFiltersSkeleton() {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        repeat(4) {
            ShimmerBox(
                Modifier
                    .width(72.dp)
                    .height(34.dp),
                shape = AppShapes.capsule
            )
        }
    }
}

/** 首页地图卡片，16:9 图片与可换行的名称。 */
@Composable
private fun MapCard(
    map: MapInfo,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val cardShape = smoothCornerShape(PreviewCardRadius)
    Surface(
        onClick = onClick,
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.width(226.dp)
    ) {
        Box {
            MapSharedArtwork(map, "home-map-image-${map.name}", sharedTransitionScope, animatedVisibilityScope, cardShape)
            MapCaption(gameName(map.name), Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun MapCaption(name: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .background(mapGradient)
            .padding(start = AppSpacing.large, end = AppSpacing.large, top = AppSpacing.large, bottom = 9.dp),
        contentAlignment = Alignment.BottomStart
    ) {
        Text(
            name,
            style = MaterialTheme.typography.labelLarge.copy(shadow = homeCaptionShadow),
            fontWeight = FontWeight.Medium,
            color = Color.White
        )
    }
}

/** Match the image-only detail header; the card background and placeholder stay in the list. */
@Composable
private fun MapSharedArtwork(
    map: MapInfo,
    key: String,
    sharedScope: SharedTransitionScope?,
    visibilityScope: AnimatedVisibilityScope?,
    clipShape: Shape
) {
    var failed by remember(map.imageUrl) { mutableStateOf(false) }
    val shared = if (sharedScope != null && visibilityScope != null) with(sharedScope) {
        Modifier.sharedElement(
            rememberSharedContentState(key),
            visibilityScope,
            boundsTransform = { _, _ -> tween(350) },
            clipInOverlayDuringTransition = remember(sharedScope, clipShape) { OverlayClip(clipShape) }
        )
    } else Modifier
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        if (map.imageUrl.isNotBlank() && !failed) {
            AsyncImage(
                model = map.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize().then(shared)
            )
        } else {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Map,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

// ────────────────────────────────────────────
//  通用内容块卡片（标题 + FlowRow 胶囊入口）
// ────────────────────────────────────────────

private const val WIKI_BASE = "https://wiki.biligame.com/klbq/"

@Composable
internal fun ContentBlockCard(
    title: String,
    icon: ImageVector,
    items: List<Pair<String, String>>,  // displayName to pageName
    onOpenWikiUrl: (String) -> Unit,
    nativePages: Map<String, () -> Unit> = emptyMap(),  // displayName → 原生导航
    backdrop: Backdrop
) {
    var expanded by rememberSaveable(title) { mutableStateOf(true) }
    val expandedDescription = stringResource(if (expanded) R.string.csv_expanded else R.string.csv_collapsed)
    val blockCardShape = AppShapes.card
    val clickableShape = smoothCornerShape(14.dp)
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(0.30f)
    Surface(
        shape = blockCardShape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, blockCardShape, material)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(clickableShape)
                    .clickable(role = Role.Button, onClickLabel = if (expanded) stringResource(R.string.page_collapse) else stringResource(R.string.hub_expand)) {
                        expanded = !expanded
                    }
                    .semantics {
                        heading()
                        stateDescription = expandedDescription
                    }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HubIconBadge(
                    icon = icon,
                    size = 40.dp,
                    cornerRadius = 14.dp,
                    iconSize = 21.dp,
                    containerColor = colors.primaryContainer.copy(alpha = 0.74f),
                    contentColor = colors.onPrimaryContainer
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(R.string.hub_entry_count, items.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.72f),
                    contentColor = colors.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 预计算 URL，避免每次重组都调用 URLEncoder
            val resolvedUrls = remember(items) {
                items.map { [display, page] ->
                    display to if (page.startsWith("http")) page
                    else "$WIKI_BASE${page.wikiPathEncode()}"
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(220)) + expandVertically(tween(250, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(220, easing = FastOutSlowInEasing))
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    resolvedUrls.forEach { [display, url] ->
                        val nativeAction = nativePages[display]
                        FilledTonalButton(
                            onClick = nativeAction ?: { onOpenWikiUrl(url) },
                            shape = AppShapes.capsule,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.secondaryContainer.copy(alpha = 0.84f),
                                contentColor = colors.onSecondaryContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(
                                display,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────
//  动作卡片（聚合二级页直达入口）
// ────────────────────────────────────────────

@Composable
internal fun ActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    backdrop: Backdrop
) {
    val actionCardShape = AppShapes.card
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(0.26f)
    Surface(
        onClick = onClick,
        shape = actionCardShape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, actionCardShape, material)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HubIconBadge(
                icon = icon,
                size = 42.dp,
                cornerRadius = 14.dp,
                iconSize = 22.dp,
                containerColor = colors.primaryContainer.copy(alpha = 0.74f),
                contentColor = colors.onPrimaryContainer
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.onSurfaceVariant.copy(alpha = 0.56f)
            )
        }
    }
}

// ────────────────────────────────────────────
//  地图一览全屏页（从主页stringResource(R.string.all_maps)或快捷入口进入）
// ────────────────────────────────────────────

@Composable
internal fun MapListFullScreen(
    onBack: () -> Unit,
    onOpenMapDetail: (name: String, imageUrl: String?) -> Unit,
    gameModes: List<GameModeData>,
    isLoading: Boolean,
    error: ApiResult.Error? = null,
    onRetry: () -> Unit = {},
    selectedTab: Int,
    onTabChanged: (Int) -> Unit,
    isPageActive: Boolean = true,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val selectedMode = selectedTab.coerceIn(0, gameModes.lastIndex.coerceAtLeast(0))
    val currentMode = gameModes.getOrNull(selectedMode)
    val maps = currentMode?.maps.orEmpty()
    val hasWallpaper = LocalHasWallpaper.current
    val colors = MaterialTheme.colorScheme
    val barSurface = remember(colors, hasWallpaper) {
        if (hasWallpaper) hubReadableTint(colors.surface, colors.onSurface, 0.86f, colors.onSurfaceVariant) else colors.surface
    }

    Scaffold(
        containerColor = if (hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hub_all_maps), fontWeight = FontWeight.Bold) },
                actions = { RefreshActionButton(onClick = onRetry, enabled = isPageActive && !isLoading) },
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = barSurface,
                    scrolledContainerColor = barSurface
                )
            )
        }
    ) { innerPadding ->
        WikiGroupedListContent(
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
            hasContent = gameModes.any { it.maps.isNotEmpty() },
            isPending = isLoading,
            // A failed template does not disable the other modes in the picker.
            pageError = error.takeIf { gameModes.isEmpty() },
            onRetry = onRetry,
            pullToRefresh = false
        ) {
            if (currentMode == null && isLoading) {
                ShimmerGroup {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        MapDirectoryPickerFrame { MapModePickerSkeleton() }
                        MapDirectorySkeleton()
                    }
                }
                return@WikiGroupedListContent
            }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (currentMode != null) {
                    MapDirectoryPickerFrame {
                        MapModePicker(gameModes, selectedMode, isPageActive, onTabChanged)
                    }
                }
                val issue = wikiListIssue(
                    label = currentMode?.let { stringResource(R.string.hub_mode_maps, hubModeName(it.displayName)) } ?: stringResource(R.string.page_map_info),
                    hasContent = maps.isNotEmpty(),
                    isPending = isLoading,
                    groupError = currentMode?.loadError,
                    pageError = error
                )
                WikiListGroupFeedback(
                    issue = issue,
                    offlineAgeMs = currentMode?.offlineAgeMs?.takeUnless { isLoading },
                    onRetry = onRetry,
                    modifier = Modifier.widthIn(max = MapDirectoryMaxWidth)
                        .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small)
                )
                when {
                    maps.isNotEmpty() -> MapDirectoryGrid { useRows ->
                        items(maps, key = { it.name }) { map ->
                            MapDirectoryCard(
                                map, useRows, { onOpenMapDetail(map.name, map.imageUrl) },
                                sharedTransitionScope, animatedVisibilityScope
                            )
                        }
                    }
                    isLoading -> MapDirectorySkeleton()
                    issue == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (currentMode == null) stringResource(R.string.hub_no_map_data_available) else stringResource(R.string.hub_no_maps_for_this_mode),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private val MapDirectoryMaxWidth = 880.dp

@Composable
private fun MapDirectoryPickerFrame(content: @Composable () -> Unit) {
    Box(
        Modifier.widthIn(max = MapDirectoryMaxWidth)
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.medium)
    ) { content() }
}

@Composable
private fun MapDirectorySkeleton() = ShimmerGroup {
    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.titleSmall.lineHeight.toDp() }
    MapDirectoryGrid(userScrollEnabled = false) { useRows ->
        items(6) {
            if (useRows) {
                Surface(shape = smoothCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ShimmerBox(Modifier.width(76.dp).aspectRatio(16f / 9f), shape = AppShapes.chip)
                        ShimmerBox(Modifier.fillMaxWidth(0.62f).height(labelHeight))
                    }
                }
            } else {
                ShimmerBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = smoothCornerShape(PreviewCardRadius))
            }
        }
    }
}

@Composable
private fun MapDirectoryGrid(
    userScrollEnabled: Boolean = true,
    content: LazyGridScope.(useRows: Boolean) -> Unit
) {
    BoxWithConstraints(
        Modifier
            .widthIn(max = MapDirectoryMaxWidth)
            .fillMaxSize()
            .padding(horizontal = AppSpacing.screen)
    ) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val minTileWidth = 144.dp * fontScale
        val gap = AppSpacing.medium
        val useRows = fontScale >= 1.5f || maxWidth < minTileWidth * 2 + gap
        LazyVerticalGrid(
            columns = if (useRows) GridCells.Fixed(1) else GridCells.Adaptive(minSize = minTileWidth),
            contentPadding = PaddingValues(top = AppSpacing.xSmall, bottom = AppSpacing.xLarge),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            userScrollEnabled = userScrollEnabled
        ) { content(this, useRows) }
    }
}

@Composable
private fun MapDirectoryCard(
    map: MapInfo,
    useRow: Boolean,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val cardShape = smoothCornerShape(if (useRow) 20.dp else PreviewCardRadius)
    val thumbShape = smoothCornerShape(12.dp)
    val containerColor = remember(colors.surfaceContainerLow, colors.onSurface, hasWallpaper) {
        if (hasWallpaper) hubReadableTint(colors.surfaceContainerLow, colors.onSurface, 0.86f)
        else colors.surfaceContainerLow
    }
    Surface(
        onClick = onClick,
        shape = cardShape,
        color = containerColor,
        contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (useRow) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier
                        .width(76.dp)
                        .clip(thumbShape)
                ) {
                    MapSharedArtwork(
                        map,
                        "list-map-image-${map.name}",
                        sharedTransitionScope,
                        animatedVisibilityScope,
                        clipShape = thumbShape
                    )
                }
                Text(
                    gameName(map.name),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant.copy(alpha = 0.55f)
                )
            }
        } else {
            Box {
                MapSharedArtwork(
                    map,
                    "list-map-image-${map.name}",
                    sharedTransitionScope,
                    animatedVisibilityScope,
                    clipShape = cardShape
                )
                MapCaption(gameName(map.name), Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}
