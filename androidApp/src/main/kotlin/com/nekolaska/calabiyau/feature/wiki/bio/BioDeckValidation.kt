package com.nekolaska.calabiyau.feature.wiki.bio

import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.bio.model.DeckCardOption
import com.nekolaska.calabiyau.feature.wiki.bio.parser.BioDeckShareCodecs
import com.nekolaska.calabiyau.feature.wiki.bio.parser.BioDeckShareParsers

internal class DeckValidation(val notice: DeckNotice) : IllegalArgumentException()

internal fun requireDeck(valid: Boolean, label: Int) {
    if (!valid) throw DeckValidation(DeckNotice(label))
}

internal fun validateDeckOptions(cards: List<DeckCardOption>) {
    requireDeck(cards.isNotEmpty(), R.string.combat_deck_refresh_cards)
    try {
        BioDeckShareParsers.validateCardOptions(cards)
    } catch (_: IllegalArgumentException) {
        throw DeckValidation(DeckNotice(R.string.combat_deck_refresh_cards))
    }
}

internal data class ImportedDeck(val name: String?, val selectableIds: List<String>)

internal fun validateDeckImport(input: String, faction: String, cards: List<DeckCardOption>): ImportedDeck {
    requireDeck(faction.isNotBlank(), R.string.deck_faction)
    requireDeck(input.isNotBlank(), R.string.combat_paste_share_code)
    validateDeckOptions(cards)
    val index = cards.filter { it.index >= 0 }.associate { it.index to it.cardId }
    val ids = try {
        BioDeckShareCodecs.decodeShareCode(input, faction, index).first
    } catch (error: BioDeckShareCodecs.FactionMismatch) {
        throw DeckValidation(DeckNotice(R.string.combat_deck_wrong_faction, factions = listOf(error.actual, error.expected)))
    } catch (error: BioDeckShareCodecs.UnknownIndex) {
        throw DeckValidation(DeckNotice(R.string.combat_deck_unknown_index, error.index))
    } catch (_: IllegalArgumentException) {
        throw DeckValidation(DeckNotice(R.string.combat_deck_invalid_code))
    }
    // A zero mask is legal in the protocol but must not erase a draft.
    requireDeck(ids.isNotEmpty(), R.string.combat_deck_empty_code)
    val defaults = cards.filter { it.isDefault }.mapTo(mutableSetOf()) { it.cardId }
    return ImportedDeck(BioDeckShareCodecs.extractDeckNameFromShareInput(input), ids.filterNot { it in defaults })
}
