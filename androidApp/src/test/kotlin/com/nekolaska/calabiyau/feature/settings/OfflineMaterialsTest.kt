package com.nekolaska.calabiyau.feature.settings

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.cache.MemoryCacheRegistry
import com.nekolaska.calabiyau.core.cache.OfflineCache
import data.ApiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OfflineMaterialsTest {
    @Test fun sharedDirectoriesNeverShareAnArticleKey() {
        val keys = OfflineMaterial.entries.map { it.type to it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(5, keys.count { it.first == OfflineCache.Type.GAME_TIPS })
    }

    @Test fun inspectionReadsOnlyExistingDiskEntriesAndKeepsUnreadableFilesDeletable() = runBlocking {
        val old = OfflineCache.EntryInfo(1234, 42)
        val calls = mutableListOf<OfflineMaterial>()
        val materials = OfflineMaterials(info = { if (it.type == OfflineCache.Type.GAME_HISTORY) old else null }) { item, disk ->
            assertTrue(disk)
            calls += item
            if (item == OfflineMaterial.STORY) ApiResult.Success("saved", isOffline = true, cacheAgeMs = 100)
            else ApiResult.Error("invalid")
        }
        val states = materials.inspect()
        assertEquals(listOf(OfflineMaterial.STORY, OfflineMaterial.HISTORY), calls)
        assertEquals(OfflineMaterialState(old, true), states[OfflineMaterial.STORY])
        assertEquals(OfflineMaterialState(old, false), states[OfflineMaterial.HISTORY])
        assertEquals(OfflineMaterialState(null, false), states[OfflineMaterial.TIPS])
    }

    @Test fun batchRejectsFallbackWriteFailureAndMismatchedDiskButContinues() = runBlocking {
        val old = OfflineCache.EntryInfo(100, 42)
        val files = OfflineMaterial.entries.associateWith { old }.toMutableMap()
        val starts = mutableListOf<OfflineMaterial>()
        val materials = OfflineMaterials(info = { files[it] }) { item, disk ->
            when (item) {
                OfflineMaterial.TIPS -> ApiResult.Success("saved", isOffline = true, cacheAgeMs = 300)
                OfflineMaterial.STORY -> ApiResult.Success("same", isOffline = disk) // write failed
                else -> {
                    if (!disk) files[item] = OfflineCache.EntryInfo(100, 43, publishedRefresh = 1)
                    val value = if (disk && item == OfflineMaterial.HISTORY) "other" else "new"
                    ApiResult.Success(value, isOffline = disk)
                }
            }
        }
        val failed = materials.update(OfflineMaterial.entries) { starts += it }
        assertEquals(OfflineMaterial.entries.toList(), starts)
        assertEquals(listOf(OfflineMaterial.TIPS, OfflineMaterial.STORY, OfflineMaterial.HISTORY), failed)
        assertEquals(old, files[OfflineMaterial.TIPS])
    }

    @Test fun refreshCountsItsOwnPublicationEvenWhenFileMetadataAndContentMatch() = runBlocking {
        val old = OfflineCache.EntryInfo(100, 42, publishedRefresh = 1)
        val files = mutableMapOf(OfflineMaterial.STORY to old, OfflineMaterial.HISTORY to old)
        val materials = OfflineMaterials(info = { files[it] }) { item, disk ->
            if (!disk) {
                files[item] = if (item == OfflineMaterial.STORY) {
                    // A pending ordinary load wrote before the forced replacement failed.
                    OfflineCache.EntryInfo(100, 43)
                } else old.copy(publishedRefresh = 2)
            }
            ApiResult.Success("same", isOffline = disk)
        }
        val failed = materials.update(listOf(OfflineMaterial.STORY, OfflineMaterial.HISTORY)) {}
        assertEquals(listOf(OfflineMaterial.STORY), failed)
    }

    @Test fun exceptionIsLocalButCancellationStopsBeforeNextPage() = runBlocking {
        val calls = mutableListOf<OfflineMaterial>()
        val materials = OfflineMaterials(info = { null }) { item, _ ->
            if (item == OfflineMaterial.TIPS) error("network")
            throw CancellationException("left settings")
        }
        assertFailsWith<CancellationException> {
            materials.update(OfflineMaterial.entries) { calls += it }
        }
        assertEquals(listOf(OfflineMaterial.TIPS, OfflineMaterial.STORY), calls)
    }

    @Test fun deletionRevokesLateDiskAndMemoryWritersButKeepsSiblingDiskTicket() = runBlocking {
        val story = OfflineMaterial.STORY
        val history = OfflineMaterial.HISTORY
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var requests = 0
        val api = object : CachedWikiApi<String>("OfflineMaterialsTest") {
            override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<String> {
                requests++
                started.complete(Unit)
                release.await()
                return ApiResult.Success("value")
            }
        }
        try {
            val old = OfflineCache.captureWrite(story.type, story.key)
            val sibling = OfflineCache.captureWrite(history.type, history.key)
            val pending = async { api.fetch() }
            started.await()
            assertTrue(OfflineCache.removeEntry(story.type, story.key))
            release.complete(Unit)
            pending.await()
            api.fetch()
            assertEquals(2, requests)
            var published = false
            OfflineCache.publishIfCurrent(old) { published = true }
            assertFalse(published)
            OfflineCache.publishIfCurrent(sibling) { published = true }
            assertTrue(published)
        } finally {
            release.complete(Unit)
            MemoryCacheRegistry.unregister("OfflineMaterialsTest")
        }
    }
}
