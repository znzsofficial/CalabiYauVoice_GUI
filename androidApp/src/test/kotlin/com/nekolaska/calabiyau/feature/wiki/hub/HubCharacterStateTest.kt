package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.network.NetworkMonitor.NetworkProfile
import com.nekolaska.calabiyau.core.network.NetworkMonitor.Route
import com.nekolaska.calabiyau.feature.character.list.BundledCharacters
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.FactionData
import data.ApiResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class HubCharacterStateTest {
    @Test
    fun bundledRosterHasOnlyDisplayMetadata() {
        val state = HubCharacterState(restored = null)
        assertTrue(state.pending)
        assertEquals(CharacterListApi.FACTIONS, state.factions.map { it.faction })
        assertFalse(CharacterListApi.isComplete(state.factions))
        val cards = state.factions.flatMap { it.characters }
        assertEquals(29, cards.map { it.name }.distinct().size)
        assertTrue(cards.all { it.imageUrl.startsWith("https://patchwiki.biligame.com/") &&
            it.portraitUrl?.startsWith("https://patchwiki.biligame.com/") == true })
        val failure = ApiResult.Error("offline")
        state.finish(failure)
        assertEquals(failure, state.error)
        assertTrue(state.issueFor(state.factions.first())!!.titleId == R.string.wiki_bundled_characters)
        assertEquals(BundledCharacters.factions, state.factions)
        state.retry()
        assertEquals(1, state.refreshId)
        assertNull(state.issueFor(state.factions.first()))
        assertTrue(state.pending)
    }

    @Test
    fun nextReadFollowsSelectionAndPreviewsBeforeRemainingReads() = runBlocking {
        val state = HubCharacterState(restored = null)
        val initial = state.factions
        val order = mutableListOf<String>()
        var selected = 2
        val result = CharacterListApi.loadFactions("失败", { selected }, state::preview) { name ->
            if (order.isNotEmpty()) assertEquals(1, state.factions[2].characters.size)
            order += name
            selected = 3
            if (name == initial[1].faction) ApiResult.Error("failed")
            else ApiResult.Success(FactionData(name, initial.first { it.faction == name }.characters.take(1)))
        }
        assertEquals(listOf(2, 3, 0, 1).map { initial[it].faction }, order)
        state.finish(result)
        assertEquals(CharacterListApi.FACTIONS, state.factions.map { it.faction })
        assertEquals(initial[1].characters, state.factions[1].characters)
        assertEquals("failed", state.factions[1].loadError)
        assertFalse(state.pending)
    }

    @Test
    fun diskPortraitSurvivesRosterPreviewAndEnrichmentWinsWithoutResurrectingRemovedNames() {
        val state = HubCharacterState(restored = null)
        val group = state.factions.first()
        val card = group.characters.first()
        fun row(url: String?) = group.copy(characters = listOf(card.copy(portraitUrl = url)))
        state.preview(row("disk"))
        assertEquals("disk", state.index.byName[card.name]?.info?.portraitUrl)
        assertNull(state.index.byName[group.characters.last().name])
        state.preview(row(null))
        assertEquals("disk", state.factions.first().characters.single().portraitUrl)
        state.finish(ApiResult.Success(listOf(row("updated")) + state.factions.drop(1)))
        assertEquals("updated", state.factions.first().characters.single().portraitUrl)
        assertNull(state.error)
        val restored = HubCharacterState(state.factions)
        assertFalse(restored.pending)
        assertEquals(state.factions, restored.factions)
        assertEquals(state.index.byName, restored.index.byName)
    }

    @Test
    fun onlyValidatedUnmeteredNonCellularRoutesCanWarmNeighbours() {
        assertTrue(NetworkProfile(Route.VALIDATED, unmetered = true).allowPrefetch)
        assertFalse(NetworkProfile(Route.VALIDATED, unmetered = false).allowPrefetch)
        assertFalse(NetworkProfile(Route.VALIDATED, unmetered = true, cellular = true).allowPrefetch)
        assertFalse(NetworkProfile(Route.UNVALIDATED, unmetered = true).allowPrefetch)
        assertFalse(NetworkProfile(Route.NONE).allowPrefetch)
    }
}
