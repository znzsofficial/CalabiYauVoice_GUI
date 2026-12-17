package com.nekolaska.calabiyau.feature.wiki.bio.model

enum class BioCatalogTab { PC, MOBILE, DECK }

data class CardPageData(
    val pcCards: List<PcCard>,
    val mobileCards: List<MobileCard>,
    val decks: List<SharedDeck>,
    val pcWikiUrl: String,
    val mobileWikiUrl: String,
    val deckWikiUrl: String,
    val deckCardMap: Map<String, List<DeckCardOption>> = emptyMap(),
    val deckEditorError: String? = null,
    val loadedTab: BioCatalogTab? = null
)

data class CardRefreshProbability(
    val stage1: String,
    val stage2: String,
    val stage3: String,
    val stage4: String
)

sealed interface BioCatalogItem {
    val faction: String
}

sealed interface BioCard : BioCatalogItem {
    val name: String
    val category: String
    val rarity: Int
    val maxLevel: String
    val effect: String
    val imageUrl: String?
}

data class PcCard(
    override val name: String,
    override val faction: String,
    override val rarity: Int,
    override val category: String,
    val defaultTag: String,
    val acquireType: String,
    val releaseDate: String,
    override val maxLevel: String,
    override val effect: String,
    val roles: List<String>,
    override val imageUrl: String?,
    val refreshProbability: CardRefreshProbability?,
    val cardId: String = ""
) : BioCard

data class MobileCard(
    override val name: String,
    override val faction: String,
    override val category: String,
    override val rarity: Int,
    override val maxLevel: String,
    override val effect: String,
    override val imageUrl: String?
) : BioCard

data class SharedDeck(
    override val faction: String,
    val title: String,
    val author: String,
    val shareId: String,
    val intro: String,
    val cardNames: List<String>
) : BioCatalogItem
