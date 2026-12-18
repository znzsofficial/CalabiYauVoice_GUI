package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.WikiListTabs
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCatalogTab as BioCardTab

@Composable
fun BioCardScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    initialTab: Int = 0
) {
    val texts = LocalResources.current
    val keyboard = LocalSoftwareKeyboardController.current
    var selectedTab by rememberSaveable(initialTab) {
        mutableStateOf(when (initialTab) { 1 -> BioCardTab.MOBILE; 2 -> BioCardTab.DECK; else -> BioCardTab.PC })
    }
    val tab = selectedTab
    val state = rememberBioTabLoad(tab)
    val data = state.data
    val tabStates = rememberSaveableStateHolder()
    val deck = rememberBioDeckSession(
        isDeckActive = { selectedTab == BioCardTab.DECK },
        refreshDeck = {
            if (tab == BioCardTab.DECK && selectedTab == tab) state.reload(forceRefresh = true)
        }
    )
    val refreshCurrentTab = {
        if (selectedTab == tab && !state.isLoading) state.reload(forceRefresh = true)
    }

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
                        selectedTab = tab
                    }
                }
            }
        }
    ) { innerPadding ->
        tabStates.SaveableStateProvider(selectedTab.name) {
            BioCatalogPage(tab, state, innerPadding, { tabEntrance.value }) {
                DeckShareComposerCard(deck, data, state.isLoading, refreshCurrentTab, onOpenWikiUrl)
            }
            if (tab == BioCardTab.DECK && !data.isUnavailable(tab)) {
                BioDeckSelector(deck, data)
            }
        }
    }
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
