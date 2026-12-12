package data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Headers
import util.HttpStatusFailure
import util.HttpTextResponse
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertIs
import kotlin.test.assertNull

class PublicWikiMetadataTest {
    @Test
    fun backgroundImagesLeaveSlotsForBothTheCurrentPageAndActiveSearch() = runBlocking {
        withTimeout(5_000) {
            val images = AtomicInteger()
            val twoImages = CompletableDeferred<Unit>()
            val releaseImages = CompletableDeferred<Unit>()
            val pageStarted = CompletableDeferred<Unit>()
            val releasePage = CompletableDeferred<Unit>()
            val metadata = PublicWikiMetadata(transport = { url ->
                when (url) {
                    wikiUrl("page") -> {
                        pageStarted.complete(Unit)
                        releasePage.await()
                    }
                    wikiUrl("search") -> Unit
                    else -> {
                        if (images.incrementAndGet() == 2) twoImages.complete(Unit)
                        releaseImages.await()
                    }
                }
                response()
            })
            val background = (1..8).map { id ->
                async(start = CoroutineStart.UNDISPATCHED) {
                    metadata.readSupplemental(wikiUrl("image$id"), forceRefresh = true)
                }
            }
            twoImages.await()
            val page = async { metadata.read(wikiUrl("page")) }
            pageStarted.await()
            assertEquals(query(1), metadata.read(wikiUrl("search")))
            assertEquals(2, images.get())
            releasePage.complete(Unit)
            releaseImages.complete(Unit)
            assertEquals(query(1), page.await())
            background.forEach { assertEquals(query(1), it.await()) }
            assertEquals(8, images.get())
        }
    }

    @Test
    fun activeLookupPromotesQueuedImageAndCancellationReleasesBothKindsOfWaits() = runBlocking {
        withTimeout(5_000) {
            val calls = java.util.concurrent.ConcurrentLinkedQueue<String>()
            val busy = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            val metadata = PublicWikiMetadata(transport = { url ->
                calls += url.substringAfter("titles=")
                if (url == wikiUrl("busy")) {
                    busy.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled.complete(Unit)
                    }
                }
                response()
            }, maxConcurrentReads = 2)
            fun image(title: String) = async(start = CoroutineStart.UNDISPATCHED) {
                metadata.readSupplemental(wikiUrl(title))
            }
            val running = image("busy")
            busy.await()
            val queued = image("cancelled")
            val promoted = image("promoted")
            val next = image("next")
            queued.cancelAndJoin()
            assertEquals(query(1), metadata.get(wikiUrl("promoted")).body)
            assertEquals(query(1), promoted.await())
            assertEquals(listOf("busy", "promoted"), calls.toList())
            running.cancelAndJoin()
            cancelled.await()
            assertEquals(query(1), next.await())
            assertEquals(listOf("busy", "promoted", "next"), calls.toList())
        }
    }

    @Test
    fun supplementalReadsShareTheCacheButNeverReturnStaleBodies() = runBlocking {
        val calls = AtomicInteger()
        val metadata = PublicWikiMetadata(transport = {
            val revision = calls.incrementAndGet()
            if (revision == 3) response(429, retryAfter = "5") else response(body = query(revision))
        }, nowMillis = { 0L }, maxConcurrentReads = 1)
        val url = wikiUrl("image")
        assertEquals(query(1), metadata.read(url))
        assertEquals(query(1), metadata.readSupplemental(url))
        assertEquals(query(2), metadata.readSupplemental(url, forceRefresh = true))
        assertFailsWith<WikiMetadataCooldown> { metadata.readSupplemental(url, forceRefresh = true) }
        assertEquals(5L, assertFailsWith<WikiMetadataCooldown> { metadata.readSupplemental(url) }.retryAfterSeconds)
        assertEquals(PublicWikiRead(query(2), stale = true, retryAfterSeconds = 5), metadata.get(url))
        assertEquals(3, calls.get())
    }

    @Test
    fun errorKindsUseStatusAndStructuredCodesInsteadOfMessageFragments() {
        val cases = mapOf(
            ErrorKind.CDN_BLOCKED to listOf(WikiMetadataCooldown(3), WikiMetadataApiFailure("maxlag"),
                HttpStatusFailure(403), HttpStatusFailure(429), HttpStatusFailure(567)),
            ErrorKind.NOT_FOUND to listOf(HttpStatusFailure(404), HttpStatusFailure(410), WikiMetadataApiFailure("missingtitle")),
            ErrorKind.TIMEOUT to listOf(HttpStatusFailure(408), HttpStatusFailure(504), java.net.SocketTimeoutException("403")),
            ErrorKind.NETWORK to listOf(WikiProbePending(3), HttpStatusFailure(502), HttpStatusFailure(503),
                WikiMetadataApiFailure("internal_api_error"), IOException("CDN 429")),
            ErrorKind.PARSE to listOf(WikiQueryFailure("503")),
            ErrorKind.UNKNOWN to listOf(IllegalStateException("CDN 403"))
        )
        for ((kind, failures) in cases) {
            for (failure in failures) assertEquals(kind, failure.toErrorKind(), failure.toString())
        }
    }

    @Test
    fun successfulReadsUseAnExactKeyAndExpireAfterSixtySeconds() = runBlocking {
        var now = 0L
        val calls = AtomicInteger()
        val metadata = PublicWikiMetadata(
            transport = { response(body = query(calls.incrementAndGet())) },
            nowMillis = { now }
        )
        val url = wikiUrl("A")
        assertEquals(PublicWikiRead(query(1)), metadata.get(url))
        now = 59_999
        assertEquals(query(1), metadata.read(url))
        assertEquals(query(2), metadata.read("$url&continue=cursor"))
        now = 60_000
        assertEquals(query(3), metadata.read(url))
        assertEquals(query(4), metadata.read(url, forceRefresh = true))
        assertEquals(query(4), metadata.read(url))
    }

    @Test
    fun cacheEvictsTheLeastRecentlyUsedEntryAtEitherLimit() = runBlocking {
        val weight = 2L * (wikiUrl("A").length + query(1).length)
        for ((maxEntries, maxBytes) in listOf(2 to Long.MAX_VALUE, 100 to 2 * weight)) {
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(
                transport = { response(body = query(calls.incrementAndGet())) },
                maxCacheEntries = maxEntries,
                maxCacheBytes = maxBytes
            )
            assertEquals(query(1), metadata.read(wikiUrl("A")))
            assertEquals(query(2), metadata.read(wikiUrl("B")))
            assertEquals(query(1), metadata.read(wikiUrl("A")))
            assertEquals(query(3), metadata.read(wikiUrl("C")))
            assertEquals(query(1), metadata.read(wikiUrl("A")))
            assertEquals(query(4), metadata.read(wikiUrl("B")))
        }
    }

    @Test
    fun forcedReaderJoinsTransportAndCancellingTheFirstReaderKeepsItAlive() = runBlocking {
        withTimeout(5_000) {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(transport = {
                calls.incrementAndGet()
                started.complete(Unit)
                try {
                    release.await()
                    response()
                } catch (e: CancellationException) {
                    cancelled.complete(Unit)
                    throw e
                }
            })
            val first = async { metadata.get(wikiUrl("A")) }
            started.await()
            val second = async(start = CoroutineStart.UNDISPATCHED) { metadata.get(wikiUrl("A"), forceRefresh = true) }
            first.cancelAndJoin()
            assertFalse(cancelled.isCompleted)
            release.complete(Unit)
            assertEquals(PublicWikiRead(query(1)), second.await())
            assertEquals(1, calls.get())
        }
    }

    @Test
    fun lastReaderCancelsTransportAndItsLateResponseCannotSetCooldown() = runBlocking {
        withTimeout(5_000) {
            val started = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            val releaseLateResponse = CompletableDeferred<Unit>()
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(transport = {
                if (calls.incrementAndGet() == 1) {
                    started.complete(Unit)
                    try {
                        awaitCancellation()
                    } catch (_: CancellationException) {
                        cancelled.complete(Unit)
                        withContext(NonCancellable) { releaseLateResponse.await() }
                        response(429, retryAfter = "60")
                    }
                } else response()
            })
            try {
                val first = async { metadata.get(wikiUrl("A")) }
                started.await()
                first.cancelAndJoin()
                cancelled.await()
                val replacement = async(start = CoroutineStart.UNDISPATCHED) { metadata.get(wikiUrl("A")) }
                releaseLateResponse.complete(Unit)
                assertEquals(PublicWikiRead(query(1)), replacement.await())
                assertEquals(query(1), metadata.read(wikiUrl("A")))
                assertEquals(2, calls.get())
            } finally {
                releaseLateResponse.complete(Unit)
            }
        }
    }

    @Test
    fun clearSeparatesOldAndNewFlightsAndRevokesOldCacheWrites() = runBlocking {
        withTimeout(5_000) {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(transport = {
                when (calls.incrementAndGet()) {
                    1 -> {
                        started.complete(Unit)
                        release.await()
                        response(body = query(1))
                    }
                    2 -> throw IOException("disconnected")
                    else -> response(body = query(3))
                }
            })
            val url = wikiUrl("A")
            val old = async { metadata.read(url) }
            started.await()
            metadata.clear()
            val afterClear = async(start = CoroutineStart.UNDISPATCHED) {
                assertFailsWith<IOException> { metadata.read(url) }
            }
            release.complete(Unit)
            assertEquals(query(1), old.await())
            assertEquals("disconnected", afterClear.await().message)
            assertEquals(query(3), metadata.read(url))
            assertEquals(3, calls.get())
        }
    }

    @Test
    fun cooldownStopsQueuedWorkAndOnlyServesAnExactPreviouslyGoodKey() = runBlocking {
        withTimeout(5_000) {
            var now = 0L
            val calls = AtomicInteger()
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val metadata = PublicWikiMetadata(transport = {
                if (calls.incrementAndGet() == 2) {
                    started.complete(Unit)
                    release.await()
                    response(429, retryAfter = "3")
                } else response()
            }, nowMillis = { now }, maxConcurrentReads = 1)
            val warm = wikiUrl("A")
            val cold = "$warm&continue=cursor"
            assertEquals(query(1), metadata.read(warm))
            now = 60_000
            val limiter = async { assertFailsWith<WikiMetadataCooldown> { metadata.get(wikiUrl("B")) } }
            started.await()
            val queuedCold = async(start = CoroutineStart.UNDISPATCHED) {
                assertFailsWith<WikiMetadataCooldown> { metadata.get(cold) }
            }
            val queuedWarm = async(start = CoroutineStart.UNDISPATCHED) { metadata.get(warm) }
            release.complete(Unit)
            assertEquals(3L, limiter.await().retryAfterSeconds)
            assertEquals(3L, queuedCold.await().retryAfterSeconds)
            assertEquals(PublicWikiRead(query(1), stale = true, retryAfterSeconds = 3), queuedWarm.await())
            assertEquals(PublicWikiRead(query(1), stale = true, retryAfterSeconds = 3), metadata.get(warm, forceRefresh = true))
            assertEquals(3L, assertFailsWith<WikiMetadataCooldown> { metadata.read(warm, allowStale = false) }.retryAfterSeconds)
            metadata.clear()
            now += 2_999
            assertEquals(1L, assertFailsWith<WikiMetadataCooldown> { metadata.get(warm) }.retryAfterSeconds)
            assertEquals(2, calls.get())
            now++
            assertEquals(PublicWikiRead(query(1)), metadata.get(cold))
            assertEquals(3, calls.get())
        }
    }

    @Test
    fun forcedReadBlockedByCooldownRevalidatesEvenInsideItsOriginalTtl() = runBlocking {
        val now = AtomicLong()
        val calls = AtomicInteger()
        val metadata = PublicWikiMetadata(transport = { url ->
            val revision = calls.incrementAndGet()
            if (url == wikiUrl("limited")) response(429, retryAfter = "3") else response(body = query(revision))
        }, nowMillis = now::get)
        val refresh = wikiUrl("refresh")
        val untouched = wikiUrl("untouched")
        assertEquals(query(1), metadata.read(refresh))
        assertEquals(query(2), metadata.read(untouched))
        assertFailsWith<WikiMetadataCooldown> { metadata.get(wikiUrl("limited")) }
        assertEquals(PublicWikiRead(query(1), stale = true, retryAfterSeconds = 3), metadata.get(refresh, forceRefresh = true))
        assertEquals(3, calls.get())

        now.set(3_000)
        assertEquals(query(2), metadata.read(untouched))
        assertEquals(query(4), metadata.read(refresh))
        assertEquals(4, calls.get())
    }

    @Test
    fun forcedWaiterThatJoinsAQueuedFlightStillRequiresAProbeAfterCooldown() = runBlocking {
        withTimeout(5_000) {
            val now = AtomicLong()
            val calls = AtomicInteger()
            val limiterStarted = CompletableDeferred<Unit>()
            val releaseLimiter = CompletableDeferred<Unit>()
            val metadata = PublicWikiMetadata(transport = { url ->
                val revision = calls.incrementAndGet()
                if (url == wikiUrl("limited")) {
                    limiterStarted.complete(Unit)
                    releaseLimiter.await()
                    response(429, retryAfter = "3")
                } else response(body = query(revision))
            }, nowMillis = now::get, maxConcurrentReads = 1)
            val warm = wikiUrl("warm")
            assertEquals(query(1), metadata.read(warm))
            val limiter = async { assertFailsWith<WikiMetadataCooldown> { metadata.get(wikiUrl("limited")) } }
            limiterStarted.await()
            val first = async(start = CoroutineStart.UNDISPATCHED) { metadata.get(warm, forceRefresh = true) }
            val joined = async(start = CoroutineStart.UNDISPATCHED) { metadata.get(warm, forceRefresh = true) }
            first.cancelAndJoin()
            releaseLimiter.complete(Unit)
            limiter.await()
            assertEquals(PublicWikiRead(query(1), stale = true, retryAfterSeconds = 3), joined.await())
            assertEquals(2, calls.get())

            now.set(3_000)
            assertEquals(query(3), metadata.read(warm))
            assertEquals(3, calls.get())
        }
    }

    @Test
    fun healthyReadsDoNotWaitForAnotherBodyButRecoveryAdmitsOnlyOneProbe() = runBlocking {
        withTimeout(5_000) {
            var now = 0L
            val started = CompletableDeferred<Unit>()
            val releaseSlow = CompletableDeferred<Unit>()
            val firstProbe = CompletableDeferred<String>()
            val releaseProbe = CompletableDeferred<Unit>()
            val calls = java.util.concurrent.ConcurrentLinkedQueue<String>()
            val metadata = PublicWikiMetadata(transport = { url ->
                val title = url.substringAfter("titles=")
                calls += title
                when (title) {
                    "slow" -> {
                        started.complete(Unit)
                        releaseSlow.await()
                        response()
                    }
                    "limited" -> response(429, retryAfter = "3")
                    else -> {
                        if (firstProbe.complete(title)) releaseProbe.await()
                        else check(releaseProbe.isCompleted) { "A second probe reached transport" }
                        response()
                    }
                }
            }, nowMillis = { now })
            val slow = async { metadata.read(wikiUrl("slow")) }
            started.await()
            assertFailsWith<WikiMetadataCooldown> { metadata.get(wikiUrl("limited")) }
            assertFailsWith<WikiMetadataCooldown> { metadata.get(wikiUrl("blocked")) }
            releaseSlow.complete(Unit)
            slow.await()
            assertEquals(listOf("slow", "limited"), calls.toList())

            now += 3_000
            val first = async { metadata.read(wikiUrl("first")) }
            assertEquals("first", firstProbe.await())
            val second = async(start = CoroutineStart.UNDISPATCHED) { metadata.read(wikiUrl("second")) }
            assertEquals(listOf("slow", "limited", "first"), calls.toList())
            releaseProbe.complete(Unit)
            assertEquals(query(1), first.await())
            assertEquals(query(1), second.await())
        }
    }

    @Test
    fun failedRecoveryProbesPaceQueuedRequestsAndHonorTheServerRetryAfter() = runBlocking {
        withTimeout(5_000) {
            val now = AtomicLong()
            val calls = AtomicInteger()
            val failedProbeStarted = CompletableDeferred<Unit>()
            val releaseFailedProbe = CompletableDeferred<Unit>()
            val metadata = PublicWikiMetadata(transport = {
                when (calls.incrementAndGet()) {
                    1 -> response()
                    2 -> response(429, retryAfter = "1")
                    3 -> {
                        failedProbeStarted.complete(Unit)
                        releaseFailedProbe.await()
                        response(503, "<html>Unavailable</html>", retryAfter = "4")
                    }
                    4 -> throw IOException("disconnected")
                    else -> response()
                }
            }, nowMillis = now::get)
            val warm = wikiUrl("warm")
            assertEquals(query(1), metadata.read(warm))
            assertFailsWith<WikiMetadataCooldown> { metadata.get(wikiUrl("limited")) }

            now.set(1_000)
            val probe = async { assertFailsWith<HttpStatusFailure> { metadata.get(wikiUrl("probe")) } }
            failedProbeStarted.await()
            val queued = async(start = CoroutineStart.UNDISPATCHED) {
                assertFailsWith<WikiProbePending> { metadata.get(wikiUrl("queued")) }
            }
            releaseFailedProbe.complete(Unit)
            assertEquals(503, probe.await().status)
            assertEquals(4L, queued.await().retryAfterSeconds)
            now.set(4_999)
            assertEquals(1L, assertFailsWith<WikiProbePending> { metadata.get(wikiUrl("probe")) }.retryAfterSeconds)
            assertEquals(query(1), metadata.read(warm))
            assertEquals(3, calls.get())

            now.set(5_000)
            assertEquals("disconnected", assertFailsWith<IOException> { metadata.get(wikiUrl("probe")) }.message)
            now.set(6_999)
            assertFailsWith<IOException> { metadata.get(wikiUrl("probe")) }
            assertEquals(4, calls.get())

            now.set(7_000)
            assertEquals(query(1), metadata.read(wikiUrl("probe")))
            assertEquals(query(1), metadata.read(wikiUrl("queued")))
            assertEquals(6, calls.get())
        }
    }

    @Test
    fun invalidRecoveryResponseDoesNotImmediatelyRedriveTheQueuedRead() = runBlocking {
        for (invalid in listOf(response(body = "{"), response(502, "Bad Gateway", retryAfter = "0"))) {
            withTimeout(5_000) {
                val now = AtomicLong()
                val calls = AtomicInteger()
                val probeStarted = CompletableDeferred<Unit>()
                val releaseProbe = CompletableDeferred<Unit>()
                val metadata = PublicWikiMetadata(transport = {
                    when (calls.incrementAndGet()) {
                        1 -> response(429, retryAfter = "1")
                        2 -> {
                            probeStarted.complete(Unit)
                            releaseProbe.await()
                            invalid
                        }
                        else -> response()
                    }
                }, nowMillis = now::get, maxConcurrentReads = 1)
                assertFailsWith<WikiMetadataCooldown> { metadata.get(wikiUrl("limited")) }
                now.set(1_000)
                val probe = async { assertFailsWith<IOException> { metadata.get(wikiUrl("probe")) } }
                probeStarted.await()
                val queued = async(start = CoroutineStart.UNDISPATCHED) {
                    assertFailsWith<WikiProbePending> { metadata.get(wikiUrl("queued")) }
                }
                releaseProbe.complete(Unit)
                val failure = probe.await()
                if (invalid.isSuccessful) assertIs<WikiQueryFailure>(failure)
                else assertEquals(502, assertIs<HttpStatusFailure>(failure).status)
                assertEquals(2L, queued.await().retryAfterSeconds)
                assertEquals(2, calls.get())

                now.set(3_000)
                assertEquals(query(1), metadata.read(wikiUrl("queued")))
                assertEquals(3, calls.get())
            }
        }
    }

    @Test
    fun structuredAndWafRestrictionsHonorAnHttpDate() = runBlocking {
        val date = "Tue, 14 Nov 2023 22:13:25 GMT"
        val blocked = listOf(
            response(403, retryAfter = date),
            response(567, retryAfter = date),
            response(body = """{"error":{"code":"ratelimited"}}""", retryAfter = date),
            response(503, """{"errors":[{"code":"notice"},{"code":"maxlag"}]}""", date),
            response(body = "\uFEFF  <!DOCTYPE html><title>Access Denied</title>", retryAfter = date)
        )
        for (restriction in blocked) {
            var now = 0L
            var wall = 1_700_000_000_000L
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(
                transport = { if (calls.incrementAndGet() == 1) restriction else response() },
                nowMillis = { now }, wallClockMillis = { wall }
            )
            assertEquals(5L, assertFailsWith<WikiMetadataCooldown> { metadata.get(wikiUrl("A")) }.retryAfterSeconds)
            wall += 60_000
            now = 4_999
            assertEquals(1L, assertFailsWith<WikiMetadataCooldown> { metadata.get(wikiUrl("B")) }.retryAfterSeconds)
            assertEquals(1, calls.get())
            now++
            assertEquals(query(1), metadata.read(wikiUrl("A")))
            assertEquals(2, calls.get())
        }
    }

    @Test
    fun malformedEnvelopesAndOrdinaryHttpFailuresNeitherCacheNorPause() = runBlocking {
        val invalidBodies = listOf("{}", "{", "[]", """{"query":null}""", "<html>unexpected page</html>")
        for (body in invalidBodies) {
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(transport = {
                if (calls.incrementAndGet() == 1) response(body = body) else response()
            })
            assertFailsWith<WikiQueryFailure> { metadata.get(wikiUrl("A")) }
            assertEquals(query(1), metadata.read(wikiUrl("A")))
            assertEquals(2, calls.get())
        }

        val ordinary = listOf(403, 404, 410, 502, 503)
        for (status in ordinary) {
            val body = if (status == 404 || status == 410) "<html>Access Denied</html>" else "<html>Unavailable</html>"
            val metadata = PublicWikiMetadata(transport = {
                if ("titles=A" in it) response(status, body, "10") else response()
            })
            val failed = if (status == 403) "https://other.invalid/api.php?titles=A" else wikiUrl("A")
            assertEquals(status, assertFailsWith<HttpStatusFailure> { metadata.get(failed) }.status)
            assertEquals(query(1), metadata.read(wikiUrl("B")))
        }
    }

    @Test
    fun failedRefreshKeepsItsCodeButForcesTheNextOrdinaryReadToRevalidate() = runBlocking {
        val missing = listOf(
            """{"query":{},"error":{"code":"missingtitle"}}""",
            """{"query":{},"errors":[{"code":"missingtitle"}]}"""
        )
        for (body in missing) {
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(transport = {
                when (calls.incrementAndGet()) {
                    1 -> response()
                    2 -> response(body = body)
                    else -> response(body = query(3))
                }
            })
            assertEquals(query(1), metadata.read(wikiUrl("A")))
            val missingPage = assertFailsWith<WikiMetadataApiFailure> { metadata.get(wikiUrl("A"), forceRefresh = true) }
            assertEquals("missingtitle", missingPage.code)
            assertEquals(query(3), metadata.read(wikiUrl("A")))
            assertEquals(3, calls.get())
        }
    }

    @Test
    fun validEmptyQueryAndParseEnvelopesCanSeedTheCache() = runBlocking {
        for (body in listOf("""{"batchcomplete":""}""", """{"batchcomplete":true}""", """{"parse":{"text":{}}}""")) {
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(transport = { calls.incrementAndGet(); response(body = body) })
            assertEquals(body, metadata.read(wikiUrl("A")))
            assertEquals(body, metadata.read(wikiUrl("A")))
            assertEquals(1, calls.get())
        }
    }

    @Test
    fun fileSearchRejectsUnrelatedEnvelopesButCanReuseExplicitEmptyResults() = runBlocking {
        val queries = listOf(
            "list=allimages" to """{"batchcomplete":""}""",
            "list=search" to """{"batchcomplete":"","query":{"searchinfo":{"totalhits":0}}}""",
            "generator=categorymembers&prop=imageinfo" to """{"batchcomplete":""}""",
            "prop=imageinfo&formatversion=2" to """{"query":{"pages":[]}}"""
        )
        for ((parameters, expected) in queries) {
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(transport = {
                response(body = if (calls.incrementAndGet() == 1) """{"query":{"other":[]}}""" else expected)
            })
            val url = "${WikiEngineCore.API_BASE_URL}?action=query&format=json&$parameters"
            assertFailsWith<WikiQueryFailure> { metadata.read(url) }
            assertEquals(expected, metadata.read(url))
            assertEquals(expected, metadata.read(url))
            assertEquals(2, calls.get())
        }
    }

    @Test
    fun malformedResourceRowsAndNonadvancingOffsetsDoNotEnterTheCache() = runBlocking {
        val cases = listOf(
            Triple("list=categorymembers", """{"query":{"categorymembers":[{"ns":14,"title":2}]}}""",
                """{"query":{"categorymembers":[]}}"""),
            Triple("list=allimages", """{"query":{"allimages":[{"name":"voice.wav","url":{}}]}}""",
                """{"query":{"allimages":[]}}"""),
            Triple("list=search&sroffset=10", """{"query":{"search":[]},"continue":{"sroffset":10}}""",
                """{"query":{"search":[]}}"""),
            Triple("prop=imageinfo&pageids=12", """{"query":{"pages":{"12":{"imageinfo":[{}]}}}}""",
                """{"query":{"pages":{"12":{"title":"File:Gone.wav","missing":""}}}}""")
        )
        for ((parameters, malformed, repaired) in cases) {
            val calls = AtomicInteger()
            val metadata = PublicWikiMetadata(transport = {
                response(body = if (calls.incrementAndGet() == 1) malformed else repaired)
            })
            val url = "${WikiEngineCore.API_BASE_URL}?action=query&format=json&$parameters"
            assertFailsWith<WikiQueryFailure> { metadata.read(url) }
            assertEquals(repaired, metadata.read(url))
            assertEquals(repaired, metadata.read(url))
            assertEquals(2, calls.get())
        }
    }

    @Test
    fun malformedExactPageCanYieldConfirmedRowsButIsNotReplayedOnRetry() = runBlocking {
        val calls = AtomicInteger()
        val metadata = PublicWikiMetadata(transport = {
            val pending = if (calls.incrementAndGet() == 1) """{"ns":6,"title":"File:Pending.mp3","imageinfo":[{}]}"""
            else """{"ns":6,"title":"File:Pending.mp3","missing":true}"""
            response(body = """{"query":{"pages":[
                {"ns":6,"title":"File:Hit.mp3","imageinfo":[{"url":"https://example.test/hit"}]},$pending]}}""")
        })
        val incomplete = WikiEngineCore.lookupExactFiles("Hit.mp3, Pending.mp3", metadata)
        assertNotNull(incomplete.error)
        assertEquals(listOf(ExactFileStatus.FOUND, ExactFileStatus.UNRESOLVED), incomplete.entries.map { it.status })

        val repaired = WikiEngineCore.lookupExactFiles("Hit.mp3, Pending.mp3", metadata)
        assertNull(repaired.error)
        assertEquals(listOf(ExactFileStatus.FOUND, ExactFileStatus.MISSING), repaired.entries.map { it.status })
        assertEquals(repaired, WikiEngineCore.lookupExactFiles("Hit.mp3, Pending.mp3", metadata))
        assertEquals(2, calls.get())
    }

    private fun wikiUrl(title: String) = "${WikiEngineCore.API_BASE_URL}?action=query&format=json&titles=$title"

    private fun query(revision: Int) = """{"query":{"revision":$revision}}"""

    private fun response(code: Int = 200, body: String = query(1), retryAfter: String? = null): HttpTextResponse {
        val headers = Headers.Builder()
        if (retryAfter != null) headers.add("Retry-After", retryAfter)
        return HttpTextResponse(code, body, headers.build())
    }
}
