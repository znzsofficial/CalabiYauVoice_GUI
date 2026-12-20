package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.feature.wiki.map.api.MapListApi
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData
import com.nekolaska.calabiyau.feature.wiki.map.model.MapInfo
import data.ApiResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.*

class HubMapStateTest {
    private fun row(index: Int, name: String): GameModeData {
        val (display, template) = MapListApi.GAME_MODES[index]
        return GameModeData(display, template, listOf(MapInfo(name, "/wiki/$name", "")))
    }

    @Test fun resumingSelectionPreservesContentOrFailureAndRetriesOnlyInterruptedReads() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val maps = HubMapState(null, readMode = { index, force ->
            calls++
            if (calls == 1) withContext(NonCancellable) { gate.await() }
            if (force) ApiResult.Error("offline") else ApiResult.Success(row(index, "地图$calls"))
        })
        val selection = maps.Selection(1, this)
        val state = selection.state
        selection.resume()
        yield()
        state.cancelPending()
        selection.resume()
        yield()
        gate.complete(Unit)
        yield()
        assertEquals(row(1, "地图2"), state.data[1])
        state.cancelPending()
        selection.resume()
        yield()
        assertEquals(2, calls)
        assertFalse(state.isLoading)
        state.reload(forceRefresh = true)
        yield()
        state.cancelPending()
        selection.resume()
        yield()
        assertEquals(3, calls)
        assertEquals("offline", state.error?.message)
        assertEquals(row(1, "地图2"), state.data[1])
    }

    @Test fun revisitingAModeDoesNotRenewItsVerificationTime() = runBlocking {
        var time = 0L
        var calls = 0
        val state = HubMapState(null, readMode = { index, _ ->
            calls++
            ApiResult.Success(row(index, "地图"))
        }, now = { time })
        state.select(0, false)
        time = 6 * 3_600_000L - 1
        state.select(0, false)
        assertEquals(1, calls)
        time++
        state.select(0, false)
        assertEquals(2, calls)
    }

    @Test fun searchRestoresTheDiskIndexOnlyOnceAndKeepsAllModesAndKnownMaps() = runBlocking {
        val state = HubMapState(null, readMode = { _, _ -> error("unexpected mode request") },
            readNames = { disk -> assertTrue(disk); ApiResult.Success(listOf("导航地图", "已读地图")) })
        assertTrue(state.indexPending)
        state.restoreDisk { ApiResult.Success(listOf(row(2, "已读地图"))) }
        assertFalse(state.indexPending)
        state.restoreDisk { error("already restored") }
        val entries = buildDynamicSearchEntries(emptyList(), emptyList(), state.modes, state.supplementalNames)
        val modes = entries.filter { it.kind == SearchEntryKind.MapMode }
        assertEquals(MapListApi.GAME_MODES.map { WikiRoute.ModeMaps(it.second) }, modes.map { it.targetRoute })
        assertEquals(HubSubtitle.MapMode(0), modes.first().subtitle)
        assertEquals(HubSubtitle.MapMode(1), modes[2].subtitle)
        val names = entries.filter { it.kind == SearchEntryKind.Map }.map { it.title }
        assertContains(names, "空间实验室")
        assertContains(names, "导航地图")
        assertEquals(1, names.count { it == "已读地图" })
    }

    @Test fun selectionAndForcedRetryReadOnlyTheRequestedModeAndKeepLastGoodData() = runBlocking {
        val calls = mutableListOf<Pair<Int, Boolean>>()
        val state = HubMapState(null, readMode = { index, force ->
            calls.add(index to force)
            if (force) ApiResult.Error("刷新失败") else ApiResult.Success(row(index, "地图$index"))
        })
        state.select(2, false)
        state.select(8, false)
        state.select(2, false)
        assertIs<ApiResult.Error>(state.select(2, true))
        assertEquals(listOf(2 to false, 8 to false, 2 to true), calls)
        assertEquals(row(2, "地图2"), state.modes[2])
        assertEquals(row(8, "地图8"), state.modes[8])
        assertNull(HubListDataSnapshot.gameModes)
    }

    @Test fun failureOnFirstModeLeavesPickerAndRetryAvailable() = runBlocking {
        val state = HubMapState(null, readMode = { index, force ->
            if (index == 0 && !force) ApiResult.Error("首个模板不可用") else ApiResult.Success(row(index, "可读"))
        })
        assertIs<ApiResult.Error>(state.select(0, false))
        assertTrue(state.modes.all { it.maps.isEmpty() })
        val other = matchingMapModes(state.modes, "弦溯战线").single().index
        state.select(other, false)
        state.select(0, true)
        assertEquals(row(other, "可读"), state.modes[other])
        assertEquals(row(0, "可读"), state.modes[0])
    }

    @Test fun lateDiskOrCancelledReadCannotReplaceActiveSelection() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val state = HubMapState(null, readMode = { index, force ->
            if (!force) withContext(NonCancellable) { gate.await() }
            ApiResult.Success(row(index, if (force) "新" else "旧"))
        }, readNames = { ApiResult.Error("无缓存") })
        val disk = launch(start = CoroutineStart.UNDISPATCHED) {
            state.restoreDisk { gate.await(); ApiResult.Success(listOf(row(1, "缓存"), row(3, "其他"))) }
        }
        val old = launch(start = CoroutineStart.UNDISPATCHED) { state.select(1, false) }
        old.cancel()
        state.select(1, true)
        gate.complete(Unit)
        old.join()
        disk.join()
        assertEquals(row(1, "新"), state.modes[1])
        assertEquals(row(3, "其他"), state.modes[3])
    }

    @Test fun onlyEntirelyOnlineModesQualifyForRestoration() = runBlocking {
        val state = HubMapState(null, readMode = { index, force ->
            ApiResult.Success(row(index, "新地图"), cacheAgeMs = if (index == 0 && !force) 100L else 0L)
        })
        try {
            for (index in state.modes.indices) state.select(index, false)
            assertNull(HubListDataSnapshot.gameModes)
            state.select(0, true)
            assertEquals(state.modes, HubListDataSnapshot.gameModes)
            assertTrue(missingFallbackMaps(state.modes, listOf("旧名")).isEmpty())
        } finally {
            HubListDataSnapshot.gameModes = null
        }
    }
}
