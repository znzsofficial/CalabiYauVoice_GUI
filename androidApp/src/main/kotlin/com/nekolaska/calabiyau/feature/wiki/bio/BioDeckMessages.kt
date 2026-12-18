package com.nekolaska.calabiyau.feature.wiki.bio

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.bio.api.BioDeckShareApi
import data.ApiResult

internal fun Resources.bioFactionName(source: String): String = when (source) {
    "超弦体" -> getString(R.string.combat_bio_superstring)
    "晶源体" -> getString(R.string.combat_bio_crystal)
    else -> source
}

internal data class DeckNotice(val label: Int, val count: Int? = null, val factions: List<String> = emptyList()) {
    fun render(strings: Resources): String = when {
        factions.isNotEmpty() -> strings.getString(label, *factions.map { strings.bioFactionName(it) }.toTypedArray())
        count != null -> strings.getString(label, count)
        else -> strings.getString(label)
    }
}

internal fun deckPublicationLabel(error: ApiResult.Error): Int = when (error.apiCode) {
    BioDeckShareApi.LOGIN_REQUIRED -> R.string.deck_login
    BioDeckShareApi.LOGIN_UNVERIFIED -> R.string.combat_deck_verify_login
    BioDeckShareApi.CARDS_UNAVAILABLE -> R.string.combat_deck_refresh_cards
    BioDeckShareApi.EDIT_NOT_SENT -> R.string.combat_deck_not_sent_retry
    "articleexists" -> R.string.combat_deck_rename
    "assertuserfailed", "notloggedin", "badtoken" -> R.string.combat_deck_sign_in_again
    null, "" -> R.string.combat_submission_status_unknown_check_the_wiki_first
    else -> R.string.combat_the_wiki_declined_this_submission
}
