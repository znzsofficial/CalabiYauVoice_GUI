package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Publish
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.DetailField
import com.nekolaska.calabiyau.core.ui.ErrorStateActions
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SimpleDropdownSelector
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalDot
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.WikiListTabs
import com.nekolaska.calabiyau.core.ui.WikiScrollableSheet
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.usage.CardVisit
import com.nekolaska.calabiyau.feature.wiki.bio.api.BioCardApi
import com.nekolaska.calabiyau.feature.wiki.bio.api.BioDeckShareApi
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCatalogItem
import com.nekolaska.calabiyau.feature.wiki.bio.model.CardPageData
import com.nekolaska.calabiyau.feature.wiki.bio.model.CardRefreshProbability
import com.nekolaska.calabiyau.feature.wiki.bio.model.DeckCardOption
import com.nekolaska.calabiyau.feature.wiki.bio.model.MobileCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.PcCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.SharedDeck
import com.nekolaska.calabiyau.feature.wiki.bio.model.SubmitDeckPayload
import com.nekolaska.calabiyau.feature.wiki.hub.hasWikiLoginCookie
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.launch
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCatalogTab as BioCardTab

@Composable
fun BioCardScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    initialTab: Int = 0
) {
    val texts = LocalResources.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    var selectedTab by rememberSaveable(initialTab) {
        mutableStateOf(when (initialTab) { 1 -> BioCardTab.MOBILE; 2 -> BioCardTab.DECK; else -> BioCardTab.PC })
    }
    val tab = selectedTab
    val state = key(tab) {
        val visit = remember { CardVisit() }
        rememberLoadState(
            initial = CardPageData(
                pcCards = emptyList(),
                mobileCards = emptyList(),
                decks = emptyList(),
                pcWikiUrl = "",
                mobileWikiUrl = "",
                deckWikiUrl = ""
            ),
            key = tab
        ) { force ->
            if (tab == BioCardTab.DECK) BioCardApi.fetchTab(tab, force)
            else visit.load(force) { BioCardApi.fetchTab(tab, force) }
        }
    }
    val showSnack = rememberSnackbarLauncher()
    val copyText = rememberPlainTextClipboardCopier { showSnack(texts.getString(R.string.combat_share_code_copied)) }
    var isWikiLoggedIn by remember { mutableStateOf(hasWikiLoginCookie()) }
    val submission = remember { BioDeckSubmissionState() }
    var publicationError by remember { mutableStateOf<ApiResult.Error?>(null) }
    // Own the draft outside lazy/conditional content: tabs, loading and errors may remove that subtree.
    val deckEditor = rememberSaveable(saver = BioDeckEditorState.Saver) { BioDeckEditorState() }
    val refreshCurrentTab = {
        if (selectedTab == tab && !state.isLoading) state.reload(forceRefresh = true)
    }
    val refreshPublishedDeck by rememberUpdatedState(newValue = {
        if (tab == BioCardTab.DECK && selectedTab == tab) state.reload(forceRefresh = true)
    })
    val isSubmittingDeck = submission.isSubmitting

    var selectedItem by remember { mutableStateOf<BioCatalogItem?>(null) }
    var previewImage by remember { mutableStateOf<PreviewImage?>(null) }
    var isComposerExpanded by rememberSaveable { mutableStateOf(false) }
    var showCardSelector by rememberSaveable { mutableStateOf(false) }
    val tabStates = rememberSaveableStateHolder()

    val data = state.data
    val catalog = remember(tab, data) { BioCatalog(tab, data) }

    var previousTab by remember { mutableStateOf(selectedTab) }
    val tabEntrance = remember { Animatable(1f) }
    LaunchedEffect(selectedTab) {
        if (previousTab != selectedTab) {
            previousTab = selectedTab
            tabEntrance.snapTo(0f)
            tabEntrance.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            // One shared backing layer: no opaque scaffold or stacked tints masking the Wiki wallpaper.
            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)) {
                Column {
                    WikiPageTopBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent
                        ),
                        title = texts.getString(R.string.home_cards), onBack = onBack,
                        onRefresh = refreshCurrentTab, refreshEnabled = !state.isLoading,
                        wikiUrl = when (selectedTab) {
                            BioCardTab.PC -> data.pcWikiUrl
                            BioCardTab.MOBILE -> data.mobileWikiUrl
                            BioCardTab.DECK -> data.deckWikiUrl
                        },
                        onOpenWikiUrl = onOpenWikiUrl
                    )
                    BioTabBar(selectedTab) { tab ->
                        keyboard?.hide()
                        selectedItem = null
                        selectedTab = tab
                    }
                }
            }
        }
    ) { innerPadding ->
        tabStates.SaveableStateProvider(selectedTab.name) {
            val listState = rememberLazyListState()
            var showFilterSheet by rememberSaveable { mutableStateOf(false) }

            var query by rememberSaveable(stateSaver = BioQuery.Saver) { mutableStateOf(BioQuery()) }
            val rows = remember(catalog, query) { catalog.results(query) }
            val summaryText = when {
                state.isLoading && data.isUnavailable(tab) -> texts.getString(R.string.ui_loading)
                state.error != null && data.isUnavailable(tab) -> texts.getString(R.string.combat_load_failed)
                else -> catalog.summary(query, rows.size)
            }

            fun applyQuery(next: BioQuery) {
                query = next
                scope.launch { listState.scrollToItem(0) }
            }

            fun resetFilters() = applyQuery(BioQuery())

            val entranceOffsetPx = with(LocalDensity.current) { 10.dp.toPx() }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.screen, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                ) {
                    SearchBar(
                        modifier = Modifier.weight(1f),
                        keyword = query.keyword,
                        onKeywordChange = { applyQuery(query.copy(keyword = it)) },
                        onClear = { applyQuery(query.copy(keyword = "")) },
                        isSearching = false,
                        placeholder = if (LocalDensity.current.fontScale >= 1.35f) {
                            if (selectedTab == BioCardTab.DECK) texts.getString(R.string.combat_search_decks) else texts.getString(R.string.combat_search_cards)
                        } else when (selectedTab) {
                            BioCardTab.PC -> texts.getString(R.string.combat_search_cards_effects_or_characters)
                            BioCardTab.MOBILE -> texts.getString(R.string.combat_search_cards_or_effects)
                            BioCardTab.DECK -> texts.getString(R.string.combat_search_decks_authors_or_cards)
                        }
                    )
                    FilledTonalIconButton(
                        onClick = {
                            keyboard?.hide()
                            showFilterSheet = true
                        },
                        enabled = catalog.canFilter,
                        modifier = Modifier.size(48.dp),
                        shape = TacticalStyle.iconFrameShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (query.filtered) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        )
                    ) {
                        BadgedBox(badge = { if (query.filtered) Badge() }) {
                            Icon(Icons.Outlined.Tune, contentDescription = texts.getString(R.string.combat_filter))
                        }
                    }
                }

                BioFilterStatusRow(
                    summary = summaryText,
                    hasActiveFilter = query.active,
                    onReset = ::resetFilters,
                    modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall)
                )

                ApiResourceContent(
                    state = state,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            alpha = tabEntrance.value
                            translationY = (1f - tabEntrance.value) * entranceOffsetPx
                        },
                    isDataEmpty = { it.isUnavailable(tab) },
                    enablePullToRefresh = false,
                    loading = { mod -> BioCardSkeleton(selectedTab, mod) }
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = AppSpacing.screen,
                            end = AppSpacing.screen,
                            top = AppSpacing.small,
                            bottom = AppSpacing.large
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (selectedTab == BioCardTab.DECK) {
                            item(key = "deck-composer", contentType = "deck-composer") {
                                DeckShareComposerCard(
                                    editor = deckEditor,
                                    isExpanded = isComposerExpanded,
                                    onExpandedChange = { isComposerExpanded = it },
                                    showCardSelector = showCardSelector,
                                    onShowCardSelectorChange = { showCardSelector = it },
                                    isLoggedIn = isWikiLoggedIn,
                                    isSubmitting = isSubmittingDeck,
                                    publicationError = publicationError,
                                    cardMap = data.deckCardMap,
                                    pcCards = data.pcCards,
                                    mobileCards = data.mobileCards,
                                    isLoadingCardMap = state.isLoading,
                                    cardMapError = data.deckEditorError,
                                    onReloadCardMap = refreshCurrentTab,
                                    onOpenLogin = {
                                        onOpenWikiUrl("https://wiki.biligame.com/wiki/Special:UserLogin?returnto=%E6%99%B6%E6%BA%90%E6%84%9F%E6%9F%93%E5%8D%A1%E7%BB%84%E5%88%86%E4%BA%AB")
                                    },
                                    onRefreshLoginState = { isWikiLoggedIn = hasWikiLoginCookie() },
                                    onShowMessage = showSnack,
                                    onSubmit = { payload ->
                                        scope.launch {
                                            if (selectedTab != tab || submission.isSubmitting) return@launch
                                            publicationError = null
                                            when (val result = submission.publish(payload, data.deckCardMap)) {
                                                is ApiResult.Success -> {
                                                    showSnack(
                                                        if (result.value.isPending) texts.getString(R.string.combat_deck_submitted_for_review)
                                                        else texts.getString(R.string.combat_published)
                                                    )
                                                    refreshPublishedDeck()
                                                }
                                                is ApiResult.Error -> {
                                                    publicationError = result
                                                    showSnack(deckPublicationTitle(texts, result))
                                                }
                                                null -> Unit
                                            }
                                            isWikiLoggedIn = hasWikiLoginCookie()
                                        }
                                    }
                                )
                            }
                        }

                        if (rows.isEmpty()) {
                            item(key = "empty-${tab.name.lowercase()}") {
                                EmptyBioCardState(
                                    text = when (tab) {
                                        BioCardTab.PC -> texts.getString(R.string.combat_no_matching_pc_cards)
                                        BioCardTab.MOBILE -> texts.getString(R.string.combat_no_matching_mobile_cards)
                                        BioCardTab.DECK -> texts.getString(R.string.combat_no_matching_decks)
                                    },
                                    onClear = if (query.active) ::resetFilters else null
                                )
                            }
                        } else {
                            items(rows, key = { it.key }, contentType = {
                                if (it.item is SharedDeck) "bio-deck" else "bio-card"
                            }) { row ->
                                val modifier = Modifier.animateItem(
                                    fadeInSpec = tween(180),
                                    placementSpec = tween(220, easing = FastOutSlowInEasing),
                                    fadeOutSpec = tween(120)
                                )
                                when (val entry = row.item) {
                                    is BioCard -> BioCatalogCard(entry, modifier) { selectedItem = entry }
                                    is SharedDeck -> BioDeckItem(
                                        modifier = modifier,
                                        deck = entry,
                                        onClick = { selectedItem = entry },
                                        onCopyShareId = { copyText(texts.getString(R.string.combat_share_code), entry.shareId) }
                                    )
                                }
                            }
                        }

                        item(key = "bottom-nav-spacer") {
                            Spacer(Modifier.navigationBarsPadding().height(AppSpacing.medium))
                        }
                    }
                }
            }

            if (showFilterSheet) {
                val selectedFaction = query.faction ?: tab.allFactions
                val setFaction: (String) -> Unit = { value ->
                    applyQuery(query.copy(faction = value.takeUnless { it == tab.allFactions }))
                }
                val reset = { applyQuery(query.resetFilters()) }
                val dismiss = { showFilterSheet = false }
                if (tab == BioCardTab.DECK) {
                    BioDeckFilterSheet(
                        factions = catalog.factions,
                        selectedFaction = selectedFaction,
                        onFactionChange = setFaction,
                        onReset = reset,
                        onDismiss = dismiss
                    )
                } else {
                    BioCardFilterSheet(
                        factions = catalog.factions,
                        categories = catalog.categories,
                        selectedFaction = selectedFaction,
                        selectedCategory = query.category ?: ALL_CATEGORIES,
                        selectedRarity = query.rarity,
                        onFactionChange = setFaction,
                        onCategoryChange = { value ->
                            applyQuery(query.copy(category = value.takeUnless { it == ALL_CATEGORIES }))
                        },
                        onRarityChange = { applyQuery(query.copy(rarity = it)) },
                        onReset = reset,
                        onDismiss = dismiss
                    )
                }
            }

            when (val entry = selectedItem) {
                is PcCard -> PcCardDetailSheet(entry, onPreviewImage = { previewImage = it }, onDismiss = { selectedItem = null })
                is MobileCard -> MobileCardDetailSheet(entry, onPreviewImage = { previewImage = it }, onDismiss = { selectedItem = null })
                is SharedDeck -> DeckDetailSheet(
                    deck = entry,
                    onDismiss = { selectedItem = null },
                    onCopyShareId = { copyText(texts.getString(R.string.combat_share_code), entry.shareId) }
                )
                null -> Unit
            }
            previewImage?.let { preview ->
                ImagePreviewDialog(
                    model = preview.url,
                    contentDescription = preview.title,
                    onDismiss = { previewImage = null }
                )
            }
        }
    }
}

@Composable
private fun BioCatalogCard(card: BioCard, modifier: Modifier, onClick: () -> Unit) {
    val texts = LocalResources.current
    val isTalent = card.category.contains("天赋")
    val meta = listOfNotNull(
        card.faction.takeIf { it.isNotBlank() },
        card.category.takeIf { it.isNotBlank() && !isTalent },
        card.maxLevel.takeIf { it.isNotBlank() }?.let { texts.getString(R.string.combat_max_level, it) },
        (card as? PcCard)?.defaultTag?.takeIf { it.isNotBlank() }
    ).joinToString("、")
    BioCardItem(
        modifier = modifier,
        imageUrl = card.imageUrl,
        title = card.name,
        meta = meta,
        effect = card.effect,
        badge = if (isTalent) card.category else rarityLabel(card.rarity),
        accentColor = if (isTalent) talentColor(card.faction) else rarityColor(card.rarity),
        fallbackIcon = if (card is PcCard) Icons.Outlined.SportsEsports else Icons.Outlined.PhoneAndroid,
        onClick = onClick
    )
}

@Composable
private fun BioTabBar(selected: BioCardTab, onSelect: (BioCardTab) -> Unit) {
    val texts = LocalResources.current
    WikiListTabs(
        labels = listOf(texts.getString(R.string.combat_pc_cards), texts.getString(R.string.combat_mobile_cards), texts.getString(R.string.combat_shared_decks)),
        selected = selected.ordinal,
        containerColor = Color.Transparent,
        onSelect = { onSelect(BioCardTab.entries[it]) }
    )
}

@Composable
private fun BioCardSkeleton(tab: BioCardTab, modifier: Modifier = Modifier) = ShimmerGroup {
    val texts = LocalResources.current
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics {
            contentDescription = if (tab == BioCardTab.DECK) texts.getString(R.string.combat_loading_shared_decks) else texts.getString(R.string.combat_loading_infection_cards)
        },
        userScrollEnabled = false,
        contentPadding = PaddingValues(start = AppSpacing.screen, end = AppSpacing.screen, top = AppSpacing.small, bottom = AppSpacing.large),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (tab == BioCardTab.DECK) {
            item(key = "deck-composer-skeleton") {
                TacticalCard(
                    accentColor = MaterialTheme.colorScheme.outlineVariant
                ) {
                    Row(
                        modifier = Modifier.padding(AppSpacing.cardContent).padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
                    ) {
                        ShimmerBox(Modifier.size(TacticalStyle.iconFrameSize), shape = TacticalStyle.iconFrameShape)
                        Column(Modifier.weight(1f)) {
                            ShimmerBox(Modifier.fillMaxWidth(0.7f).height(with(density) { typography.titleMedium.lineHeight.toDp() }))
                            ShimmerBox(Modifier.fillMaxWidth().height(with(density) { typography.bodySmall.lineHeight.toDp() }))
                        }
                        ShimmerBox(Modifier.size(24.dp), shape = TacticalStyle.badgeShape)
                    }
                }
            }
            repeat(6) { index ->
                item(key = "bio-deck-skeleton-$index") {
                    BioDeckItemSkeleton()
                }
            }
        } else {
            repeat(6) { index ->
                item(key = "bio-card-skeleton-$index") {
                    BioCardItemSkeleton()
                }
            }
        }
    }
}

@Composable
private fun BioCardItemSkeleton() {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    TacticalCard(
        compact = true,
        accentColor = MaterialTheme.colorScheme.outlineVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ShimmerBox(Modifier.size(84.dp), shape = TacticalStyle.iconFrameShape)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ShimmerBox(Modifier.fillMaxWidth(0.55f).height(with(density) { typography.titleMedium.lineHeight.toDp() }))
                ShimmerBox(Modifier.width(56.dp).height(with(density) { typography.labelSmall.lineHeight.toDp() } + 6.dp), shape = TacticalStyle.badgeShape)
                ShimmerBox(Modifier.fillMaxWidth(0.85f).height(with(density) { typography.labelMedium.lineHeight.toDp() }))
                ShimmerBox(Modifier.fillMaxWidth(0.92f).height(with(density) { typography.bodySmall.lineHeight.toDp() } * 2))
            }
        }
    }
}

@Composable
private fun BioDeckItemSkeleton() {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    TacticalCard(compact = true) {
        Column(
            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShimmerBox(Modifier.fillMaxWidth(0.58f).height(with(density) { typography.titleMedium.lineHeight.toDp() }))
                ShimmerBox(Modifier.width(56.dp).height(with(density) { typography.labelSmall.lineHeight.toDp() } + 6.dp), shape = TacticalStyle.badgeShape)
            }
            ShimmerBox(Modifier.fillMaxWidth(0.88f).height(with(density) { typography.bodySmall.lineHeight.toDp() }))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShimmerBox(Modifier.width(110.dp).height(with(density) { typography.labelMedium.lineHeight.toDp() }))
                ShimmerBox(Modifier.width(86.dp).height(with(density) { typography.labelSmall.lineHeight.toDp() } + 12.dp), shape = TacticalStyle.badgeShape)
            }
        }
    }
}

@Composable
internal fun BioCardItem(
    modifier: Modifier = Modifier,
    imageUrl: String?,
    title: String,
    meta: String,
    effect: String,
    badge: String,
    accentColor: Color,
    fallbackIcon: ImageVector,
    onClick: () -> Unit
) {
    TacticalCard(
        onClick = onClick,
        compact = true,
        modifier = modifier,
        accentColor = accentColor,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = TacticalStyle.iconFrameShape,
                color = accentColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.34f)),
                modifier = Modifier.size(84.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (!imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            fallbackIcon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (badge.isNotBlank()) BioColorBadge(badge, accentColor)
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (effect.isNotBlank()) {
                    Text(
                        text = effect,
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun BioDeckItem(
    modifier: Modifier = Modifier,
    deck: SharedDeck,
    onClick: () -> Unit,
    onCopyShareId: () -> Unit
) {
    val texts = LocalResources.current
    val factionColor = bioFactionColor(deck.faction)
    val metaText = listOfNotNull(
        deck.author.takeIf { it.isNotBlank() },
        texts.getString(R.string.combat_cards, deck.cardNames.size).takeIf { deck.cardNames.isNotEmpty() }
    ).joinToString("、")

    TacticalCard(
        onClick = onClick,
        compact = true,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                Text(
                    text = deck.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (deck.faction.isNotBlank()) {
                    BioColorBadge(deck.faction, factionColor)
                }
            }

            if (deck.intro.isNotBlank()) {
                Text(
                    text = deck.intro,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                Text(
                    text = metaText.ifBlank { texts.getString(R.string.combat_deck_details) },
                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                if (deck.shareId.isNotBlank()) {
                    Surface(
                        onClick = onCopyShareId,
                        shape = TacticalStyle.badgeShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = texts.getString(R.string.combat_copy_share_code),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun deckPublicationTitle(texts: android.content.res.Resources, error: ApiResult.Error): String = when {
    error.apiCode == BioDeckShareApi.EDIT_NOT_SENT -> texts.getString(R.string.combat_deck_was_not_submitted)
    error.apiCode == "articleexists" || error.apiCode == "assertuserfailed" || error.kind == ErrorKind.NOT_FOUND -> error.message
    error.apiCode != null -> texts.getString(R.string.combat_the_wiki_declined_this_submission)
    else -> texts.getString(R.string.combat_submission_status_unknown_check_the_wiki_first)
}

@Composable
private fun DeckShareComposerCard(
    editor: BioDeckEditorState,
    isExpanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    showCardSelector: Boolean,
    onShowCardSelectorChange: (Boolean) -> Unit,
    isLoggedIn: Boolean,
    isSubmitting: Boolean,
    publicationError: ApiResult.Error?,
    cardMap: Map<String, List<DeckCardOption>>,
    pcCards: List<PcCard>,
    mobileCards: List<MobileCard>,
    isLoadingCardMap: Boolean,
    cardMapError: String?,
    onReloadCardMap: () -> Unit,
    onOpenLogin: () -> Unit,
    onRefreshLoginState: () -> Unit,
    onShowMessage: (String) -> Unit,
    onSubmit: (SubmitDeckPayload) -> Unit
) {
    val texts = LocalResources.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "composerChevron"
    )

    with(editor) {
        val factionOptions = remember(cardMap) {
            listOf("超弦体", "晶源体")
                .filter { cardMap[it]?.isNotEmpty() == true }
                .ifEmpty { cardMap.keys.sorted() }
        }
        LaunchedEffect(factionOptions) { reconcileFactions(factionOptions) }
        val cards = remember(cardMap, selectedFaction) { cardMap[selectedFaction].orEmpty() }
        val defaultCards = remember(cards) { cards.filter { it.isDefault } }
        val userSelectableCards = remember(cards) { cards.filter { !it.isDefault } }
        val cardById = remember(cards) { cards.filter { it.cardId.isNotBlank() }.associateBy { it.cardId } }

        val imageIndex = remember(pcCards, mobileCards) { BioDeckCardImageIndex(pcCards, mobileCards) }
        val cardImages = remember(cards, imageIndex, selectedFaction) {
            cards.associate { it.cardId to imageIndex.imageUrl(it, selectedFaction) }
        }

        val mergedSelectedIds = editor.selection(cards)
        val unindexedCards = mergedSelectedIds.mapNotNull { cardById[it] }.filter { it.index < 0 }
        var allowCardListOnly by rememberSaveable(selectedFaction, mergedSelectedIds) { mutableStateOf(false) }

        val rarityCounts = remember(mergedSelectedIds, cardById) {
            editor.rarityCounts(cards)
        }
        val threshold = remember(selectedFaction) { DECK_RARITY_THRESHOLDS[selectedFaction].orEmpty() }
        val customCount = (mergedSelectedIds.size - defaultCards.size).coerceAtLeast(0)

        TacticalCard(accentColor = MaterialTheme.colorScheme.primary) {
            Column(
                modifier = Modifier.padding(AppSpacing.cardContent),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TacticalStyle.tileShape)
                        .clickable { onExpandedChange(!isExpanded) }
                        .heightIn(min = 48.dp)
                        .padding(vertical = 2.dp)
                ) {
                    TacticalFramedIcon(Icons.Outlined.Publish, highlighted = true)
                    Spacer(Modifier.width(AppSpacing.large))
                    Column(Modifier.weight(1f)) {
                        Text(texts.getString(R.string.combat_publish_a_deck_beta), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = when {
                                !isLoggedIn -> texts.getString(R.string.combat_expand_to_sign_in_to_the_wiki)
                                customCount > 0 -> texts.getString(R.string.combat_custom_cards_selected, customCount)
                                else -> texts.getString(R.string.combat_expand_to_import_a_code_or_edit)
                            },
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = if (isExpanded) texts.getString(R.string.page_collapse) else texts.getString(R.string.combat_expand),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.rotate(chevronRotation)
                    )
                }

                AnimatedVisibility(visible = isExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                        if (!isLoggedIn) {
                            Surface(
                                shape = TacticalStyle.tileShape,
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        texts.getString(R.string.combat_sign_in_to_the_wiki_to_continue),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(onClick = onOpenLogin, shape = TacticalStyle.tileShape) { Text(texts.getString(R.string.combat_sign_in)) }
                                        OutlinedButton(onClick = onRefreshLoginState, shape = TacticalStyle.tileShape) { Text(texts.getString(R.string.ui_refresh)) }
                                    }
                                }
                            }
                        }

                        if (isLoadingCardMap) {
                            Text(texts.getString(R.string.combat_loading_cards), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else if (cardMapError != null) {
                            WikiListGroupError(
                                message = cardMapError,
                                loading = false,
                                title = texts.getString(R.string.combat_could_not_load_cards_for_the_deck),
                                modifier = Modifier,
                                tactical = true,
                                onRetry = onReloadCardMap
                            )
                        }

                        OutlinedTextField(
                            value = deckName,
                            onValueChange = { deckName = it },
                            label = { Text(texts.getString(R.string.combat_deck_name)) },
                            singleLine = true,
                            shape = TacticalStyle.tileShape,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = author,
                            onValueChange = { author = it },
                            label = { Text(texts.getString(R.string.combat_author)) },
                            singleLine = true,
                            shape = TacticalStyle.tileShape,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (factionOptions.isNotEmpty()) {
                            SimpleDropdownSelector(
                                label = texts.getString(R.string.combat_faction),
                                options = factionOptions,
                                selected = selectedFaction,
                                onSelected = { if (it in factionOptions) selectFaction(it) }
                            )
                        }

                        OutlinedTextField(
                            value = intro,
                            onValueChange = { intro = it },
                            label = { Text(texts.getString(R.string.combat_deck_description)) },
                            shape = TacticalStyle.tileShape,
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = shareCodeInput,
                                onValueChange = { shareCodeInput = it },
                                label = { Text(texts.getString(R.string.combat_import_share_code), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                placeholder = { Text(texts.getString(R.string.combat_paste_share_code), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                singleLine = true,
                                shape = TacticalStyle.tileShape,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = {
                                    runCatching {
                                        importCode(cards)
                                    }.onFailure {
                                        statusText = it.message ?: texts.getString(R.string.combat_import_failed)
                                    }
                                },
                                shape = TacticalStyle.tileShape
                            ) { Text(texts.getString(R.string.combat_import)) }
                        }

                        if (defaultCards.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = texts.getString(R.string.combat_default_cards),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    defaultCards.forEach { card ->
                                        Surface(
                                            shape = TacticalStyle.badgeShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ) {
                                            Text(
                                                text = card.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (cards.isNotEmpty()) BioDeckQualitySummary(rarityCounts, threshold)

                        OutlinedButton(
                            onClick = { onShowCardSelectorChange(true) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = TacticalStyle.tileShape
                        ) {
                            Text(texts.getString(R.string.combat_choose_custom_cards_selected, customCount), style = MaterialTheme.typography.labelLarge.tacticalTabular())
                        }

                        if (statusText.isNotBlank()) {
                            Text(
                                statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (unindexedCards.isNotEmpty()) {
                            Surface(
                                shape = TacticalStyle.tileShape,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        texts.getString(R.string.combat_the_wiki_has_no_share_ids_for, unindexedCards.joinToString("、") { it.name }),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(TacticalStyle.tileShape)
                                            .toggleable(value = allowCardListOnly, role = Role.Checkbox) { allowCardListOnly = it }
                                            .heightIn(min = 48.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                                    ) {
                                        Checkbox(
                                            checked = allowCardListOnly,
                                            onCheckedChange = null
                                        )
                                        Text(
                                            texts.getString(R.string.combat_publish_the_full_list_without_a_share),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        publicationError?.let { error ->
                            Column {
                                val title = deckPublicationTitle(texts, error)
                                Text(title, style = MaterialTheme.typography.titleSmall)
                                ErrorStateActions(
                                    title = title,
                                    message = error.message,
                                    onRetry = null,
                                    buttonShape = TacticalStyle.tileShape
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                runCatching { payload(cards, isLoggedIn, allowCardListOnly) }
                                    .onSuccess(onSubmit)
                                    .onFailure { statusText = it.message ?: texts.getString(R.string.combat_could_not_publish_deck) }
                            },
                            enabled = !isSubmitting && !isLoadingCardMap && cardMapError == null &&
                                (unindexedCards.isEmpty() || allowCardListOnly),
                            shape = TacticalStyle.tileShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(texts.getString(R.string.combat_publishing))
                            } else {
                                Text(if (unindexedCards.isEmpty()) texts.getString(R.string.combat_publish_deck) else texts.getString(R.string.combat_publish_list_without_code))
                            }
                        }
                    }
                }
            }
        }

        if (showCardSelector) {
            BioDeckCardSelectorSheet(
                cards = userSelectableCards,
                selectedIds = selectableIds.toList(),
                images = cardImages,
                rarityCounts = rarityCounts,
                minimums = threshold,
                onDismiss = { onShowCardSelectorChange(false) },
                onToggle = { card ->
                    if (!isSubmitting) toggle(card, cards)?.let(onShowMessage)
                }
            )
        }
    }
}

@Composable
private fun PcCardDetailSheet(
    card: PcCard,
    onPreviewImage: (PreviewImage) -> Unit,
    onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    val isTalent = card.category.contains("天赋")
    val badge = if (isTalent) card.category else rarityLabel(card.rarity)
    val badgeColor = if (isTalent) talentColor(card.faction) else rarityColor(card.rarity)

    CardDetailSheet(
        title = card.name,
        subtitle = listOf(card.faction, card.category, rarityLabel(card.rarity)).filter { it.isNotBlank() }.joinToString("、"),
        imageUrl = card.imageUrl,
        badge = badge,
        badgeColor = badgeColor,
        onPreviewImage = onPreviewImage,
        onDismiss = onDismiss
    ) {
        DetailLine(texts.getString(R.string.combat_max_level_alt), card.maxLevel)
        DetailLine(texts.getString(R.string.combat_effect), card.effect)
        card.refreshProbability?.let { probability ->
            ProbabilitySection(probability)
        }
        if (card.roles.isNotEmpty()) ChipSection(texts.getString(R.string.combat_characters), card.roles)
        val tags = listOfNotNull(
            card.defaultTag.takeIf { it.isNotBlank() },
            card.acquireType.takeIf { it.isNotBlank() },
            card.releaseDate.takeIf { it.isNotBlank() }
        )
        if (tags.isNotEmpty()) ChipSection(texts.getString(R.string.combat_tags), tags)
    }
}

@Composable
private fun ProbabilitySection(probability: CardRefreshProbability) {
    val texts = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        Text(
            texts.getString(R.string.combat_refresh_chance),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = if (maxWidth >= 240.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) 2 else 1,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                listOf(probability.stage1, probability.stage2, probability.stage3, probability.stage4).forEachIndexed { index, value ->
                    TacticalSpecTile(label = texts.getString(R.string.combat_stage, index + 1), value = value, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MobileCardDetailSheet(
    card: MobileCard,
    onPreviewImage: (PreviewImage) -> Unit,
    onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    val isTalent = card.category.contains("天赋")
    val badge = if (isTalent) card.category else rarityLabel(card.rarity)
    val badgeColor = if (isTalent) talentColor(card.faction) else rarityColor(card.rarity)

    CardDetailSheet(
        title = card.name,
        subtitle = listOf(card.faction, card.category, rarityLabel(card.rarity)).filter { it.isNotBlank() }.joinToString("、"),
        imageUrl = card.imageUrl,
        badge = badge,
        badgeColor = badgeColor,
        onPreviewImage = onPreviewImage,
        onDismiss = onDismiss
    ) {
        DetailLine(texts.getString(R.string.combat_max_level_alt), card.maxLevel)
        DetailLine(texts.getString(R.string.combat_effect), card.effect)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeckDetailSheet(
    deck: SharedDeck,
    onDismiss: () -> Unit,
    onCopyShareId: () -> Unit
) {
    val texts = LocalResources.current
    val tooltipState = rememberTooltipState(isPersistent = true)

    CardDetailSheet(
        title = deck.title,
        subtitle = listOfNotNull(deck.faction, deck.author.takeIf { it.isNotBlank() }).joinToString("、"),
        imageUrl = null,
        badge = texts.getString(R.string.combat_deck),
        badgeColor = bioFactionColor(deck.faction),
        onDismiss = onDismiss,
        heroIcon = null
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            if (deck.author.isNotBlank()) DetailLine(texts.getString(R.string.combat_author_alt), deck.author)
            if (deck.shareId.isNotBlank()) {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = {
                        RichTooltip {
                            Text(
                                deck.shareId,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    state = tooltipState
                ) {
                    Surface(
                        shape = TacticalStyle.compactCardShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(TacticalStyle.compactCardShape)
                            .clickable(onClick = onCopyShareId)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = TacticalStyle.iconFrameShape,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.12f),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    texts.getString(R.string.combat_share_code),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    texts.getString(R.string.combat_tap_to_copy_hold_to_expand),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }
            if (deck.intro.isNotBlank()) DetailLine(texts.getString(R.string.combat_description), deck.intro)
            if (deck.cardNames.isNotEmpty()) ChipSection(texts.getString(R.string.combat_cards_alt, deck.cardNames.size), deck.cardNames)
        }
    }
}

@Composable
private fun CardDetailSheet(
    title: String,
    subtitle: String,
    imageUrl: String?,
    badge: String,
    badgeColor: Color,
    onPreviewImage: ((PreviewImage) -> Unit)? = null,
    onDismiss: () -> Unit,
    heroIcon: ImageVector? = Icons.Outlined.AutoAwesome,
    content: @Composable ColumnScope.() -> Unit
) {
    val texts = LocalResources.current
    val hasHero = !imageUrl.isNullOrBlank() || heroIcon != null

    WikiScrollableSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            if (hasHero) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .let { mod ->
                            if (!imageUrl.isNullOrBlank() && onPreviewImage != null) {
                                mod.clickable { onPreviewImage(PreviewImage(imageUrl, title)) }
                            } else mod
                        }
                ) {
                    if (!imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(100.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainerLow)
                                    )
                                )
                        )
                        if (onPreviewImage != null) {
                            Surface(
                                shape = TacticalStyle.badgeShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.ZoomIn,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        texts.getString(R.string.page_view),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else if (heroIcon != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(heroIcon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(56.dp))
                        }
                    }

                    if (badge.isNotBlank()) {
                        DetailBadge(
                            text = badge,
                            color = badgeColor,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                        )
                    }
                }
            }

            Column(Modifier.padding(horizontal = AppSpacing.cardContent, vertical = if (hasHero) 0.dp else 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (!hasHero && badge.isNotBlank()) {
                        Spacer(Modifier.width(10.dp))
                        DetailBadge(text = badge, color = badgeColor)
                    }
                }
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Spacer(Modifier.height(AppSpacing.xLarge))

            TacticalCard(
                modifier = Modifier.padding(horizontal = AppSpacing.screen),
                compact = true
            ) {
                Column(
                    modifier = Modifier.padding(AppSpacing.cardContent),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.large),
                    content = content
                )
            }
        }
    }
}

@Composable
private fun DetailBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = TacticalStyle.badgeShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TacticalDot(color)
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    DetailField(label = label, value = value)
}

@Composable
private fun ChipSection(title: String, items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge.tacticalTabular(),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            items.forEach { item ->
                Surface(
                    shape = TacticalStyle.badgeShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                ) {
                    Text(
                        item,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyBioCardState(text: String, onClear: (() -> Unit)? = null) {
    val texts = LocalResources.current
    TacticalEmptyResults(message = text, actionLabel = texts.getString(R.string.combat_clear_search_and_filters), onClear = onClear)
}

private fun rarityLabel(rarity: Int): String = bioRarityLabel(rarity)

@Composable
private fun talentColor(faction: String): Color = bioFactionColor(faction)

@Composable
private fun rarityColor(rarity: Int): Color = bioRarityColor(rarity)
