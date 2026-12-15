package com.nekolaska.calabiyau.core.wiki

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.OfflineCache.CacheResult
import com.nekolaska.calabiyau.core.network.NetworkMonitor.Route
import data.ErrorKind
import data.WikiMetadataCooldown
import data.WikiQueryFailure
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.net.SocketTimeoutException
import kotlin.test.*

class WikiListReaderTest {
    @Test fun stalePreviewAndFallbackParseAndReadOnlyOnce() = runBlocking {
        var reads = 0
        var decodes = 0
        val order = mutableListOf<String>()
        val reader = WikiListReader { raw -> decodes++; listOf(raw) }
        val source = reader.select(Route.VALIDATED, false,
            disk = { reads++; CacheResult("old", true, OfflineCache.LIST_FRESH_MS) },
            network = { order += "network"; throw WikiMetadataCooldown(45) },
            preview = { items, _ -> order += items.single() },
            publish = { fail("must not republish a fallback") })
        assertEquals(listOf("old", "network"), order)
        assertEquals(1, reads)
        assertEquals(1, decodes)
        assertEquals(ErrorKind.CDN_BLOCKED, source?.fallbackKind)
        assertEquals(45L, source?.retryAfterSeconds)
        assertEquals(OfflineCache.LIST_FRESH_MS, source?.ageMs)
    }

    @Test fun missingDiskRetainsNetworkFailureAndMalformedDataNeverPublishes() = runBlocking {
        suspend fun read(network: suspend () -> String) = WikiListReader<String> { null }.select(
            Route.VALIDATED, true, { null }, network, { _, _ -> fail("manual preview") }, { fail("invalid write") })
        val blocked = assertFailsWith<WikiMetadataCooldown> { read { throw WikiMetadataCooldown(97) } }
        assertEquals(97L, blocked.retryAfterSeconds)
        assertEquals(ErrorKind.TIMEOUT, assertFailsWith<SocketTimeoutException> {
            read { throw SocketTimeoutException() }
        }.toErrorKind())
        assertFailsWith<WikiQueryFailure> { read { "malformed" } }
        assertFailsWith<CancellationException> { read { throw CancellationException() } }
        Unit
    }

    @Test fun recentListAndForcedReadKeepTheirDistinctProvenance() = runBlocking {
        val writes = mutableListOf<String>()
        val reader = WikiListReader { raw -> listOf(raw) }
        suspend fun open(force: Boolean) = reader.select(Route.VALIDATED, force,
            { CacheResult("old", true, 1500) }, { "new" }, { _, _ -> fail("unexpected preview") }, { writes += it })
        assertTrue(assertNotNull(open(false)).freshListHit)
        assertEquals(emptyList(), writes)
        assertFalse(assertNotNull(open(true)).isFromCache)
        assertEquals(listOf("new"), writes)
    }
}
