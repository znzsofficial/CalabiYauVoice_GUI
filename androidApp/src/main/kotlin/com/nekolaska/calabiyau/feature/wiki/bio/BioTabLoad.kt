package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.usage.CardVisit
import com.nekolaska.calabiyau.feature.wiki.bio.api.BioCardApi
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCatalogTab as BioCardTab
import com.nekolaska.calabiyau.feature.wiki.bio.model.CardPageData

@Composable
internal fun rememberBioTabLoad(tab: BioCardTab): LoadState<CardPageData> = key(tab) {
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
