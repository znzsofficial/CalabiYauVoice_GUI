package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCatalogItem
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCatalogTab as BioCardTab
import com.nekolaska.calabiyau.feature.wiki.bio.model.CardPageData
import com.nekolaska.calabiyau.feature.wiki.bio.model.SharedDeck
import kotlinx.coroutines.launch

@Composable
internal fun BioCatalogPage(
    tab: BioCardTab,
    state: LoadState<CardPageData>,
    innerPadding: PaddingValues,
    entrance: () -> Float,
    composer: @Composable () -> Unit
) {
    val texts = LocalResources.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val showSnack = rememberSnackbarLauncher()
    val copyText = rememberPlainTextClipboardCopier { showSnack(texts.getString(R.string.combat_share_code_copied)) }
    var selectedItem by remember { mutableStateOf<BioCatalogItem?>(null) }
    val data = state.data
    val catalog = remember(tab, data) { BioCatalog(tab, data) }
    val listState = rememberLazyListState()
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }

    var query by rememberSaveable(stateSaver = BioQuery.Saver) { mutableStateOf(BioQuery()) }
    val rows = remember(catalog, query) { catalog.results(query) }
    val summaryText = when {
        state.isLoading && data.isUnavailable(tab) -> texts.getString(R.string.ui_loading)
        state.error != null && data.isUnavailable(tab) -> texts.getString(R.string.combat_load_failed)
        else -> bioFilterSummary(tab, query, rows.size)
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
                    if (tab == BioCardTab.DECK) texts.getString(R.string.combat_search_decks) else texts.getString(R.string.combat_search_cards)
                } else when (tab) {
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
                    alpha = entrance()
                    translationY = (1f - entrance()) * entranceOffsetPx
                },
            isDataEmpty = { it.isUnavailable(tab) },
            enablePullToRefresh = false,
            loading = { mod -> BioCardSkeleton(tab, mod) }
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
                if (tab == BioCardTab.DECK) {
                    item(key = "deck-composer", contentType = "deck-composer") { composer() }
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

    selectedItem?.let { item ->
        BioDetails(item, onDismiss = { selectedItem = null }, onCopy = { copyText(texts.getString(R.string.combat_share_code), it) })
    }
}

@Composable
private fun EmptyBioCardState(text: String, onClear: (() -> Unit)? = null) {
    val texts = LocalResources.current
    TacticalEmptyResults(message = text, actionLabel = texts.getString(R.string.combat_clear_search_and_filters), onClear = onClear)
}
