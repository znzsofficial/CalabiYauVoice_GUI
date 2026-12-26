package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.ui.WikiListIssue
import com.nekolaska.calabiyau.core.ui.wikiListIssue
import com.nekolaska.calabiyau.feature.character.list.BundledCharacters
import com.nekolaska.calabiyau.feature.character.list.CharacterIndex
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.FactionData
import data.ApiResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Only this screen owns previews. Neither a bundled row nor a retained failure is a verified read. */
internal class HubCharacterState(restored: List<FactionData>? = HubListDataSnapshot.factions) {
    var index by mutableStateOf(restored?.let { groups ->
        CharacterIndex(groups.map { BundledCharacters.withPortraits(it) })
    } ?: CharacterIndex.bundled)
        private set
    val factions get() = index.factions
    var pending by mutableStateOf(restored == null)
        private set
    var error by mutableStateOf<ApiResult.Error?>(null)
        private set
    var refreshId by mutableIntStateOf(0)
        private set

    fun issueFor(group: FactionData?): WikiListIssue? {
        val issue = wikiListIssue(
            group?.faction ?: "角色",
            !group?.characters.isNullOrEmpty(), pending, group?.loadError, error
        ) ?: return null
        return if (group?.isBundled == true) issue.copy(titleId = R.string.wiki_bundled_characters, label = null) else issue
    }

    fun retry() {
        if (pending) return
        pending = true
        refreshId++
    }

    internal fun preview(group: FactionData) {
        if (group.characters.isEmpty() || group.loadError != null) return
        index = CharacterIndex(factions.map { old ->
            if (old.faction == group.faction) BundledCharacters.withPortraits(group, old) else old
        })
    }

    internal fun finish(result: ApiResult<List<FactionData>>) {
        when (result) {
            is ApiResult.Error -> error = result
            is ApiResult.Success -> {
                val previous = factions.associateBy { it.faction }
                index = CharacterIndex(CharacterListApi.retainFailedFactions(factions, result.value).map {
                    BundledCharacters.withPortraits(it, previous[it.faction])
                })
                error = null
            }
        }
        pending = false
    }

    suspend fun load(preferred: () -> Int) {
        if (!pending) return
        val force = refreshId != 0
        val result = HubListDataSnapshot.capture("factions", fetch = {
            CharacterListApi.refreshFactions(force, preferred) { group ->
                withContext(Dispatchers.Main.immediate) { preview(group) }
            }
        }, complete = CharacterListApi::isComplete,
            publish = { HubListDataSnapshot.factions = it })
        currentCoroutineContext().ensureActive()
        finish(result)
    }
}

@Composable
internal fun rememberHubCharacters(generation: Long, enabled: Boolean, preferred: () -> Int): HubCharacterState {
    val state = remember(generation) { HubCharacterState() }
    val current by rememberUpdatedState(preferred)
    LaunchedEffect(state, enabled, state.refreshId) {
        if (enabled) state.load { current() }
    }
    return state
}
