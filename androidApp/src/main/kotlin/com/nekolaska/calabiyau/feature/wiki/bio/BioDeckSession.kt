package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.feature.wiki.bio.model.DeckCardOption
import com.nekolaska.calabiyau.feature.wiki.hub.hasWikiLoginCookie
import data.ApiResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// Only the draft and presentation flags survive recreation. Writes start only from publish().
@Composable
internal fun rememberBioDeckSession(isDeckActive: () -> Boolean, refreshDeck: () -> Unit): BioDeckSession {
    val editor = rememberSaveable(saver = BioDeckEditorState.Saver) { BioDeckEditorState() }
    val expanded = rememberSaveable { mutableStateOf(false) }
    val selecting = rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val active by rememberUpdatedState(isDeckActive)
    val refresh by rememberUpdatedState(refreshDeck)
    val texts by rememberUpdatedState(LocalResources.current)
    val snack by rememberUpdatedState(rememberSnackbarLauncher())
    return remember(editor, scope) {
        BioDeckSession(editor, expanded, selecting, scope,
            isDeckActive = { active() },
            refreshDeck = { refresh() },
            notify = { snack(it.render(texts)) }
        )
    }
}

internal class BioDeckSession(
    val editor: BioDeckEditorState,
    expandedState: MutableState<Boolean>,
    selectingState: MutableState<Boolean>,
    private val scope: CoroutineScope,
    private val isDeckActive: () -> Boolean,
    private val refreshDeck: () -> Unit,
    private val notify: (DeckNotice) -> Unit,
    private val submission: BioDeckSubmissionState = BioDeckSubmissionState(),
    private val loggedIn: () -> Boolean = { hasWikiLoginCookie() }
) {
    var expanded by expandedState
    var selecting by selectingState
    var isLoggedIn by mutableStateOf(loggedIn())
        private set
    var publicationError by mutableStateOf<ApiResult.Error?>(null)
        private set
    val isSubmitting get() = submission.isSubmitting

    fun refreshLogin() { isLoggedIn = loggedIn() }

    fun importCode(cards: List<DeckCardOption>) {
        try {
            editor.importCode(cards)
        } catch (failure: DeckValidation) {
            editor.status = failure.notice
        }
    }

    fun toggle(card: DeckCardOption, cards: List<DeckCardOption>) {
        if (!isSubmitting) editor.toggle(card, cards)?.let(notify)
    }

    fun publish(cardMap: Map<String, List<DeckCardOption>>, allowCardListOnly: Boolean) {
        if (!isDeckActive() || isSubmitting) return
        val payload = try {
            editor.payload(cardMap[editor.selectedFaction].orEmpty(), isLoggedIn, allowCardListOnly)
        } catch (failure: DeckValidation) {
            editor.status = failure.notice
            return
        }
        editor.status = null
        scope.launch {
            if (!isDeckActive() || isSubmitting) return@launch
            publicationError = null
            when (val result = submission.publish(payload, cardMap)) {
                is ApiResult.Success -> {
                    notify(DeckNotice(if (result.value.isPending) R.string.combat_deck_submitted_for_review else R.string.combat_published))
                    if (isDeckActive()) refreshDeck()
                }
                is ApiResult.Error -> {
                    publicationError = result
                    notify(DeckNotice(deckPublicationLabel(result)))
                }
                null -> return@launch
            }
            refreshLogin()
        }
    }
}
