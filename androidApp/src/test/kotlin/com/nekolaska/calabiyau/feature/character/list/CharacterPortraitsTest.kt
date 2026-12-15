package com.nekolaska.calabiyau.feature.character.list

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ImageUrlBatch
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.CharacterInfo
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.FactionData
import data.SharedJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CharacterPortraitsTest {
    private val now = 2 * OfflineCache.LIST_FRESH_MS
    private val recent = PortraitEntry("https://img/old", now - 15)
    private fun group(faction: String, vararg names: String) =
        FactionData(faction, names.map { CharacterInfo(it, "", "thumb") })

    @Test fun readsLegacyFlatMapsAndPerPortraitTimes() {
        val old = OfflineCache.CacheEntry("""{"白墨":"https://img/old"}""", 15L, false)
        assertEquals(mapOf("白墨" to recent), decodePortraits(old, now))
        val records = mapOf("白墨" to recent, "明" to recent.copy(checkedAt = now))
        assertEquals(records, decodePortraits(old.copy(content = SharedJson.encodeToString(records)), now))
        assertTrue(decodePortraits(old.copy(content = "broken"), now).isEmpty())
    }

    @Test fun batchesAcrossFactionsWithoutRenewingOtherPortraits() = runBlocking {
        val old = recent.copy(checkedAt = now - OfflineCache.LIST_FRESH_MS)
        val groups = listOf(group("欧泊", "白墨", "明"), group("剪刀手", "拉薇"), group("乌尔比诺", "信").copy(offlineAgeMs = 100L))
        val saved = mutableMapOf("欧泊" to mapOf("白墨" to recent), "剪刀手" to mapOf("拉薇" to old))
        val requests = mutableListOf<List<String>>()
        suspend fun load() = enrichPortraits(groups, false, read = { saved[it].orEmpty() },
            publish = { key, value -> saved[key] = value },
            batch = { files ->
                requests.add(files)
                ImageUrlBatch(files.associateWith { "https://img/$it" }, true)
            }, page = { error("all resolved") }, now = { now })
        val result = load()
        assertEquals(recent, saved.getValue("欧泊")["白墨"])
        assertEquals("https://img/明-初始立绘.png", result.first().characters[1].portraitUrl)
        assertEquals(now, saved.getValue("剪刀手").getValue("拉薇").checkedAt)
        assertEquals(result, load())
        assertEquals(listOf(listOf("明-初始立绘.png", "拉薇-初始立绘.png")), requests)
    }

    @Test fun forcedBatchFailureDoesNotFanOutOrRewriteOldEntries() = runBlocking {
        var calls = 0
        var pageCalls = 0
        val result = enrichPortraits(listOf(group("欧泊", "白墨")), true, read = { mapOf("白墨" to recent) },
            publish = { _, _ -> error("old cache must remain untouched") },
            batch = { calls++; ImageUrlBatch(emptyMap(), false) },
            page = { pageCalls++; null }, now = { now })
        assertEquals(1, calls)
        assertEquals(0, pageCalls)
        assertEquals(recent.url, result.single().characters.single().portraitUrl)
    }

    @Test fun partialBatchPreservesOlderDatesAndStillDisplaysConfirmedImages() = runBlocking {
        val stale = recent.copy(checkedAt = now - OfflineCache.LIST_FRESH_MS)
        var saved = mapOf("白墨" to stale)
        val result = enrichPortraits(listOf(group("欧泊", "白墨", "明")), false, read = { saved },
            publish = { _, updated -> saved = updated },
            batch = { ImageUrlBatch(mapOf("明-初始立绘.png" to "https://img/new"), false) },
            page = { throw AssertionError("incomplete batch") }, now = { now })
        assertEquals(listOf(stale.url, "https://img/new"), result.single().characters.map { it.portraitUrl })
        assertTrue(result.single().portraitsPending)
        assertEquals(stale, saved["白墨"])
        assertEquals(now, saved["明"]?.checkedAt)
    }

    @Test fun nonstandardPortraitIsRecoveredFromAConfirmedMissingFile() = runBlocking {
        val result = enrichPortraits(listOf(group("欧泊", "明")), false, read = { emptyMap() },
            publish = { _, saved -> assertEquals(now, saved["明"]?.checkedAt) },
            batch = { ImageUrlBatch(emptyMap(), true) },
            page = { """{"parse":{"text":{"*":"<img alt='明-特殊立绘.png' src='//img/thumb/a/name.png/50px-name.png'>"}}}""" },
            now = { now })
        assertEquals("https://img/a/name.png", result.single().characters.single().portraitUrl)
    }

    @Test fun missingFilesStopAtFirstUnavailablePageAndDoNotHideCancellation() = runBlocking {
        val pages = mutableListOf<String>()
        suspend fun load(readPage: suspend (String) -> String?) = enrichPortraits(
            listOf(group("欧泊", "白墨", "明")), false, read = { emptyMap() },
            publish = { _, _ -> error("no successful images") }, batch = { ImageUrlBatch(emptyMap(), true) },
            page = readPage, now = { now }
        )
        load { pages.add(it); null }
        assertEquals(listOf("白墨"), pages)
        assertFailsWith<CancellationException> { load { throw CancellationException() } }
        Unit
    }
}
