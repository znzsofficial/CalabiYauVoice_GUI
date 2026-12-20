package com.nekolaska.calabiyau.feature.wiki.map

import com.nekolaska.calabiyau.R
import androidx.compose.runtime.mutableStateOf
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.core.ui.wikiListIssue
import com.nekolaska.calabiyau.feature.wiki.map.api.MapListApi
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData
import com.nekolaska.calabiyau.feature.wiki.map.model.MapInfo
import data.ApiResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapListLoadingTest {
    @Test
    fun coldPartialSuccessUsesDiskOnlyForTheMatchingFailedMode() {
        val unavailable = GameModeData("爆破/团队乱斗", "一般爆破", emptyList(), loadError = data.ErrorKind.NETWORK)
        val cached = unavailable.copy(maps = listOf(MapInfo("莱布伦城", "", "")), loadError = null, offlineAgeMs = 300L)
        val other = GameModeData("弦溯战线", "弦溯战线", listOf(MapInfo("维里昂裂隙", "", "")), offlineAgeMs = 400L)
        val confirmedEmpty = other.copy(maps = emptyList(), offlineAgeMs = null)
        for (diskFinishesFirst in listOf(false, true)) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val disk = CompletableDeferred<ApiResult<List<GameModeData>>>()
                val network = CompletableDeferred<ApiResult<List<GameModeData>>>()
                val state = LoadState(
                    initial = emptyList<GameModeData>(),
                    scope = scope,
                    fetchRef = mutableStateOf<suspend (Boolean) -> ApiResult<List<GameModeData>>>({ network.await() }),
                    cachedFetchRef = mutableStateOf<suspend () -> ApiResult<List<GameModeData>>>({ disk.await() }),
                    cachedPrefetchDelayMs = 60_000L,
                    mergeData = MapListApi::retainFailedModes,
                    needsCachedFallback = { modes -> modes.any { it.loadError != null } }
                )
                val diskResult = ApiResult.Success(listOf(cached, other), isOffline = true)
                state.reload()
                if (diskFinishesFirst) disk.complete(diskResult)
                network.complete(ApiResult.Success(listOf(confirmedEmpty, unavailable)))
                if (!diskFinishesFirst) {
                    assertTrue(state.isWikiListPending)
                    assertNull(state.issue(unavailable))
                    disk.complete(diskResult)
                }

                val retained = cached.copy(loadError = unavailable.loadError)
                assertEquals(listOf(confirmedEmpty, retained), state.data)
                assertFalse(state.isWikiListPending)
                assertNull(state.issue(confirmedEmpty))
                assertEquals(unavailable.loadError, assertNotNull(state.issue(retained)).kind)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun lateDiskFromSupersededPartialRequestDoesNotPublishOrFinishTheRetry() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val unavailable = GameModeData("弦溯战线", "弦溯战线", emptyList(), loadError = data.ErrorKind.NETWORK)
            val disk = CompletableDeferred<ApiResult<List<GameModeData>>>()
            val retry = CompletableDeferred<ApiResult<List<GameModeData>>>()
            val state = LoadState(
                initial = emptyList<GameModeData>(),
                scope = scope,
                fetchRef = mutableStateOf<suspend (Boolean) -> ApiResult<List<GameModeData>>>({ force ->
                    if (force) retry.await() else ApiResult.Success(listOf(unavailable))
                }),
                cachedFetchRef = mutableStateOf<suspend () -> ApiResult<List<GameModeData>>>({
                    withContext(NonCancellable) { disk.await() }
                }),
                mergeData = MapListApi::retainFailedModes,
                needsCachedFallback = { modes -> modes.any { it.loadError != null } }
            )
            state.reload()
            state.reload(forceRefresh = true)
            val cached = unavailable.copy(maps = listOf(MapInfo("维里昂裂隙", "", "")), loadError = null)
            disk.complete(ApiResult.Success(listOf(cached), isOffline = true))
            assertTrue(state.isWikiListPending)
            assertTrue(state.data.isEmpty())

            retry.complete(ApiResult.Success(emptyList()))
            assertFalse(state.isWikiListPending)
            assertTrue(state.data.isEmpty())
            assertNull(state.error)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun partialRefreshDoesNotReplaceTheVisibleModeWithAFailurePlaceholder() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val visible = GameModeData("爆破/团队乱斗", "一般爆破", listOf(MapInfo("莱布伦城", "", "")))
            val other = GameModeData("弦溯战线", "弦溯战线", listOf(MapInfo("维里昂裂隙", "", "")))
            val unavailable = visible.copy(maps = emptyList(), loadError = data.ErrorKind.PARSE)
            val network = CompletableDeferred<ApiResult<List<GameModeData>>>()
            var prefetchStarted = false
            val state = LoadState(
                initial = listOf(visible),
                scope = scope,
                fetchRef = mutableStateOf<suspend (Boolean) -> ApiResult<List<GameModeData>>>({ network.await() }),
                cachedFetchRef = mutableStateOf<suspend () -> ApiResult<List<GameModeData>>>({
                    prefetchStarted = true
                    ApiResult.Success(listOf(other), isOffline = true)
                }),
                mergeData = MapListApi::retainFailedModes,
                shouldPrefetch = { it.isEmpty() }
            )

            state.reload()
            assertTrue(state.isWikiListPending)
            assertFalse(prefetchStarted)
            assertEquals(listOf(visible), state.data)
            assertNull(state.issue(unavailable))

            network.complete(ApiResult.Success(listOf(other, unavailable)))
            val retained = visible.copy(loadError = unavailable.loadError)
            assertEquals(listOf(other, retained), state.data)
            assertFalse(state.isWikiListPending)
            assertNull(state.issue(other))
            val issue = assertNotNull(state.issue(retained))
            assertEquals(R.string.wiki_group_retained, issue.titleId)
            assertEquals("「爆破/团队乱斗」地图", issue.label)
            assertEquals(unavailable.loadError, issue.kind)
        } finally {
            scope.cancel()
        }
    }

    private fun LoadState<List<GameModeData>>.issue(mode: GameModeData) = wikiListIssue(
        label = "「${mode.displayName}」地图",
        hasContent = mode.maps.isNotEmpty(),
        isPending = isWikiListPending,
        groupKind = mode.loadError,
        pageError = error
    )
}
