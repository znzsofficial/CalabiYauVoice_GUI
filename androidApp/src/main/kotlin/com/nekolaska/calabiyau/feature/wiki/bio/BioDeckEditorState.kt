package com.nekolaska.calabiyau.feature.wiki.bio

import com.nekolaska.calabiyau.R
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import com.nekolaska.calabiyau.feature.wiki.bio.model.*

internal const val MAX_PER_RARITY = 20
internal val DECK_RARITY_THRESHOLDS = mapOf(
    "超弦体" to mapOf("完美" to 10, "卓越" to 15, "精致" to 15),
    "晶源体" to mapOf("完美" to 8, "卓越" to 11, "精致" to 11)
)

/** Small saved draft, independent of network and card artwork. No writes occur during restoration. */
internal class BioDeckEditorState {
    var deckName by mutableStateOf("")
    var author by mutableStateOf("")
    var intro by mutableStateOf("")
    var shareCodeInput by mutableStateOf("")
    var status by mutableStateOf<DeckNotice?>(null)
    var selectedFaction by mutableStateOf("")
        private set
    val selectableIds = mutableStateListOf<String>()

    fun selectFaction(faction: String) {
        if (selectedFaction == faction) return
        selectedFaction = faction
        selectableIds.clear()
        status = null
    }

    fun reconcileFactions(factions: List<String>) {
        if (factions.isNotEmpty() && selectedFaction !in factions) selectFaction(factions.first())
    }

    fun selection(cards: List<DeckCardOption>): List<String> =
        (selectableIds + cards.filter { it.isDefault }.map { it.cardId }).filter { it.isNotBlank() }.distinct()

    fun rarityCounts(cards: List<DeckCardOption>): Map<String, Int> {
        val byId = cards.associateBy { it.cardId }
        return selection(cards).mapNotNull { byId[it]?.let { card -> normalizeDeckQuality(card.quality) } }.groupingBy { it }.eachCount()
    }

    fun importCode(cards: List<DeckCardOption>) {
        val imported = validateDeckImport(shareCodeInput, selectedFaction, cards)
        selectableIds.clear()
        selectableIds.addAll(imported.selectableIds)
        if (deckName.isBlank() && !imported.name.isNullOrBlank()) deckName = imported.name
        status = DeckNotice(R.string.deck_imported, selectableIds.size)
    }

    fun toggle(card: DeckCardOption, cards: List<DeckCardOption>): DeckNotice? {
        if (card.isDefault || card.cardId.isBlank() || cards.none { it.cardId == card.cardId }) return DeckNotice(R.string.deck_unavailable)
        if (card.cardId in selectableIds) { selectableIds.remove(card.cardId); return null }
        val quality = normalizeDeckQuality(card.quality)
        if (quality in listOf("完美", "卓越", "精致") && (rarityCounts(cards)[quality] ?: 0) >= MAX_PER_RARITY)
            return DeckNotice(R.string.deck_limit, MAX_PER_RARITY)
        selectableIds.add(card.cardId)
        return null
    }

    fun payload(cards: List<DeckCardOption>, loggedIn: Boolean, allowMissingShareCode: Boolean): SubmitDeckPayload {
        requireDeck(loggedIn, R.string.deck_login)
        requireDeck(deckName.isNotBlank() && selectedFaction.isNotBlank(), R.string.deck_missing)
        val selected = selection(cards)
        requireDeck(selected.isNotEmpty(), R.string.deck_empty)
        validateDeckOptions(cards)
        val byId = cards.associateBy { it.cardId }
        requireDeck(selected.all { it in byId }, R.string.deck_invalid)
        val counts = rarityCounts(cards)
        val thresholds = DECK_RARITY_THRESHOLDS[selectedFaction].orEmpty()
        requireDeck(listOf("完美", "卓越", "精致").all { (counts[it] ?: 0) in (thresholds[it] ?: 0)..MAX_PER_RARITY }, R.string.deck_rarity)
        requireDeck(allowMissingShareCode || selected.none { byId.getValue(it).index < 0 }, R.string.deck_code)
        return SubmitDeckPayload(deckName.trim(), author.trim(), intro.trim(), selectedFaction, selected, allowMissingShareCode)
    }

    fun savedValues(): List<String> = listOf("1", deckName, author, intro, shareCodeInput, selectedFaction) + selectableIds

    companion object {
        fun restore(values: List<String>): BioDeckEditorState? {
            if (values.size < 6 || values.first() != "1") return null
            return BioDeckEditorState().apply {
                deckName = values[1]; author = values[2]; intro = values[3]; shareCodeInput = values[4]
                selectedFaction = values[5]; selectableIds.addAll(values.drop(6).distinct())
            }
        }
        val Saver = listSaver<BioDeckEditorState, String>(save = { it.savedValues() }, restore = ::restore)
    }
}
