package com.nekolaska.calabiyau.core.wiki

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.fetchValidatedCachePayload
import data.PublicWikiMetadata
import data.WikiEngineCore
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import util.HttpTextResponse

class WikiImageMetadataTest {
    private val url = "${WikiEngineCore.API_BASE_URL}?action=query&prop=imageinfo&titles=File:art.png&format=json"

    @Test fun durableRefreshBypassesShortHitAndKeepsDiskAgeOnCooldown() = runBlocking {
        val calls = AtomicInteger()
        val body = """{"query":{"pages":{"1":{"title":"File:art.png","ns":6,"imageinfo":[{"url":"https://example.org/art.png"}]}}}}"""
        val metadata = PublicWikiMetadata(transport = {
            if (calls.incrementAndGet() == 1) HttpTextResponse(200, body, Headers.headersOf())
            else HttpTextResponse(429, "", Headers.headersOf("Retry-After", "60"))
        })
        assertEquals(body, metadata.read(url))
        assertEquals(body, WikiEngine.readImageMetadata(url, forceRefresh = false, source = metadata))
        assertEquals(1, calls.get())
        val disk = OfflineCache.CacheResult("older", true, 123L)
        val result = fetchValidatedCachePayload(online = true,
            network = { WikiEngine.readImageMetadata(url, source = metadata) }, read = { disk },
            publish = { error("A short-lived hit or stale response must not refresh the disk copy") }, validate = { true })
        assertEquals(disk, result)
        assertEquals(2, calls.get())
    }

    @Test fun cancelledQueryIsNotADiskFallback() = runBlocking {
        val metadata = PublicWikiMetadata(transport = { throw CancellationException("cancelled") })
        assertFailsWith<CancellationException> { WikiEngine.readImageMetadata(url, source = metadata) }
        Unit
    }
}
