package data

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import okhttp3.Headers
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import okhttp3.OkHttpClient
import util.HttpStatusFailure
import util.HttpTextResponse
import util.awaitSuccessfulGetString
import util.withSafeReadRetries

class WikiEngineCoreQueryTest {
    @Test
    fun categoryPaginationOmitsTheInitialCursorAndEncodesTheNextOneExactlyOnce() = runBlocking {
        val requests = mutableListOf<String>()
        val rows = WikiEngineCore.fetchPagedCategoryMembers("Category:分页", 14, "subcat", { url ->
            requests += url
            when (requests.size) {
                1 -> """{"query":{"categorymembers":[{"ns":14,"title":"甲"}]},"continue":{"cmcontinue":"x+ y|&"}}"""
                2 -> """{"query":{"categorymembers":[{"ns":14,"title":"乙"}]}}"""
                else -> error("Unexpected extra request: $url")
            }
        }, SharedJson)
        assertEquals(listOf("甲", "乙"), rows)
        assertTrue("cmcontinue" !in requests.first())
        assertEquals(requests.first() + "&cmcontinue=x%2B+y%7C%26", requests.last())
    }

    @Test
    fun categoryErrorsAreDistinctFromALegitimateEmptyResponse() = runBlocking {
        for (body in listOf("""{"error":{"code":"maxlag","info":"busy"}}""", "{}", "not json")) {
            assertFailsWith<WikiQueryFailure> {
                WikiEngineCore.fetchFilesInCategory("Category:test", false, { body }, SharedJson)
            }
        }
        assertEquals(emptyList(), WikiEngineCore.fetchFilesInCategory("Category:empty", false,
            { """{"batchcomplete":""}""" }, SharedJson))
        assertEquals(listOf("Category:empty"), WikiEngineCore.scanCategoryTree("Category:empty",
            { """{"batchcomplete":""}""" }, SharedJson))
    }

    @Test
    fun categoryFilePaginationFollowsPropertyCursorsWithoutAGeneratorCursor() = runBlocking {
        val requests = mutableListOf<String>()
        val files = WikiEngineCore.fetchFilesInCategory("Category:多页", false, { url ->
            requests += url
            if (requests.size == 1) {
                """{"continue":{"continue":"||","iicontinue":"next+file"},"query":{"pages":{"1":{"title":"File:one.mp3","imageinfo":[{"url":"https://example.test/one"}]}}}}"""
            } else {
                assertTrue("&continue=%7C%7C&iicontinue=next%2Bfile" in url)
                """{"batchcomplete":"","query":{"pages":{"2":{"title":"File:two.mp3","imageinfo":[{"url":"https://example.test/two"}]}}}}"""
            }
        }, SharedJson)
        assertEquals(listOf("one.mp3", "two.mp3"), files.map { it.first })
        assertEquals(2, requests.size)
    }

    @Test
    fun categoryRetryDoesNotReplayAResponseWithOnlyTheGenericCursor() = runBlocking {
        val calls = AtomicInteger()
        val metadata = PublicWikiMetadata(transport = {
            val cursor = if (calls.incrementAndGet() == 1) """, "continue":{"continue":"||"}""" else ""
            val body = """{"query":{"pages":{"1":{"title":"File:one.mp3","imageinfo":[{"url":"https://example.test/one"}]}}}$cursor}"""
            HttpTextResponse(200, body, Headers.Builder().build())
        })
        suspend fun load() = WikiEngineCore.fetchFilesInCategory("Category:分页", false,
            { url -> metadata.read(url, allowStale = false) }, SharedJson)

        assertFailsWith<WikiQueryFailure> { load() }
        val expected = listOf("one.mp3" to "https://example.test/one")
        assertEquals(expected, load())
        assertEquals(expected, load())
        assertEquals(2, calls.get())
    }

    @Test
    fun siblingSearchFamiliesMergeByOfficialNameAndKeepEverySeed() = runBlocking {
        val cache = WikiEngineCore.CharacterNameCache(setOf("星绘"))
        val groups = WikiEngineCore.searchAndGroupCharacters("星绘", true,
            { """{"query":{"search":[{"title":"Category:星绘战斗语音"},{"title":"Category:星绘互动语音"},{"title":"Category:星绘战斗语音"}]}}""" }, SharedJson, cache)
        assertEquals(1, groups.size)
        assertEquals("星绘", groups.single().characterName)
        assertEquals(setOf("Category:星绘战斗语音", "Category:星绘互动语音"), groups.single().subCategories.toSet())
        val requested = mutableSetOf<String>()
        val scanned = WikiEngineCore.scanCategoryTrees(groups.single().subCategories,
            { url -> synchronized(requested) { requested.add(url) }; """{"query":{"categorymembers":[]}}""" }, SharedJson)
        assertEquals(groups.single().subCategories.toSet(), scanned.toSet())
        assertEquals(2, requested.size)
    }

    @Test
    fun categoryForestDeduplicatesCyclesAcrossIndependentRoots() = runBlocking {
        val calls = java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>()
        val scanned = WikiEngineCore.scanCategoryTrees(listOf("Category:A", "Category:B"), { url ->
            val category = java.net.URLDecoder.decode(url.substringAfter("cmtitle=").substringBefore('&'), "UTF-8")
            calls.computeIfAbsent(category) { AtomicInteger() }.incrementAndGet()
            val next = if (category == "Category:A") "Category:B" else "Category:A"
            """{"query":{"categorymembers":[{"ns":14,"title":"$next"}]}}"""
        }, SharedJson)
        assertEquals(listOf("Category:A", "Category:B"), scanned)
        assertTrue(calls.values.all { it.get() == 1 })
    }

    @Test
    fun fileSearchDoesNotReturnPrefixOnlyResultsWhenFullTextFails() = runBlocking {
        assertFailsWith<WikiQueryFailure> {
            WikiEngineCore.searchFiles("voice", false, { url ->
                if ("list=allimages" in url) """{"query":{"allimages":[{"name":"voice.wav","url":"https://example.test/voice.wav"}]}}"""
                else """{"error":{"code":"maxlag"}}"""
            }, SharedJson)
        }
        Unit
    }

    @Test
    fun fullTextStillPaginatesWithoutLookingUpPrefixMatchesOrRepeatedTitles() = runBlocking {
        val requests = mutableListOf<String>()
        val result = WikiEngineCore.searchFiles("voice", false, { url ->
            requests += url
            when {
                "list=allimages" in url ->
                    """{"query":{"allimages":[{"name":"voice.wav","url":"https://example.test/voice.wav"}]}}"""
                "sroffset=0" in url ->
                    """{"query":{"search":[{"title":"File:voice.wav"}]},"continue":{"sroffset":1}}"""
                "sroffset=1" in url ->
                    """{"query":{"search":[{"title":"文件:voice.wav"},{"title":"File:other.wav"},{"title":"File:other.wav"}]}}"""
                else -> {
                    assertTrue("titles=File%3Aother.wav&" in url)
                    """{"query":{"pages":{"1":{"title":"File:other.wav","imageinfo":[{"url":"https://example.test/other.wav"}]}}}}"""
                }
            }
        }, SharedJson)
        assertEquals(4, requests.size)
        assertEquals(listOf("voice.wav", "other.wav"), result.map { it.first })
    }

    @Test
    fun badFullTextOffsetsFailInsteadOfReturningPrefixOnlyResults() = runBlocking {
        for (cursor in listOf("null", """{"continue":"||"}""", """{"sroffset":"10"}""", """{"sroffset":0}""",
            """{"sroffset":-1}""", """{"sroffset":2147483648}""")) {
            val calls = AtomicInteger()
            assertFailsWith<WikiQueryFailure>(cursor) {
                WikiEngineCore.searchFiles("voice", false, { url ->
                    calls.incrementAndGet()
                    if ("list=allimages" in url) {
                        """{"query":{"allimages":[{"name":"prefix.wav","url":"https://example.test/prefix"}]}}"""
                    } else """{"query":{"search":[]},"continue":$cursor}"""
                }, SharedJson)
            }
            assertEquals(2, calls.get(), cursor)
        }
    }

    @Test
    fun fullTextPageIdsFollowImageInfoCursorAndSkipLegitimatelyAbsentFiles() = runBlocking {
        val requests = mutableListOf<String>()
        val files = WikiEngineCore.searchFiles("voice", false, { url ->
            requests += url
            when {
                "list=allimages" in url -> """{"query":{"allimages":[{"name":"missing.wav"}]}}"""
                "sroffset=0" in url -> """{"query":{"search":[]},"continue":{"sroffset":1}}"""
                "sroffset=1" in url -> """{"query":{"search":[
                    {"pageid":11,"title":"File:early.wav"},{"pageid":12,"title":"File:late.wav"},
                    {"pageid":13,"title":"File:deleted.wav"},{"pageid":14,"title":"File:missing.wav"}
                ]},"continue":{"sroffset":5}}"""
                "sroffset=5" in url -> """{"query":{"search":[{"pageid":15,"title":"File:another-missing.wav"}]}}"""
                "pageids=15&" in url -> """{"batchcomplete":"","query":{"badpageids":{"15":{"pageid":15,"missing":""}}}}"""
                "&continue=%7C%7C&iicontinue=x%2B+y%7C%26" in url -> {
                    assertTrue("pageids=11%7C12%7C13%7C14&" in url)
                    """{"query":{"pages":{"12":{"title":"File:late.wav","imageinfo":[{"url":"https://example.test/late"}]}}}}"""
                }
                else -> {
                    assertTrue("pageids=11%7C12%7C13%7C14&" in url && "iicontinue=" !in url)
                    """{"query":{"pages":{
                        "11":{"title":"File:early.wav","imageinfo":[{"url":"https://example.test/early"}]},
                        "12":{"title":"File:late.wav"},"13":{"title":"File:deleted.wav","missing":""}
                    },"badpageids":{"14":{"pageid":14,"missing":""}}},"continue":{"continue":"||","iicontinue":"x+ y|&"}}"""
                }
            }
        }, SharedJson)
        assertEquals(7, requests.size)
        assertEquals(listOf("early.wav" to "https://example.test/early", "late.wav" to "https://example.test/late"), files)
    }

    @Test
    fun fullTextFileDetailsRejectRepeatingOrUnboundedImageInfoCursors() = runBlocking {
        for ((repeatCursor, expectedCalls) in listOf(true to 2, false to 64)) {
            val detailCalls = AtomicInteger()
            val error = assertFailsWith<WikiQueryFailure> {
                WikiEngineCore.searchFiles("voice", false, { url ->
                    when {
                        "list=allimages" in url -> """{"query":{"allimages":[]}}"""
                        "list=search" in url -> """{"query":{"search":[{"pageid":11,"title":"File:more.wav"}]}}"""
                        else -> {
                            val page = detailCalls.incrementAndGet()
                            val cursor = if (repeatCursor) "same" else "cursor-$page"
                            """{"query":{"pages":{}},"continue":{"continue":"part-$page","iicontinue":"$cursor"}}"""
                        }
                    }
                }, SharedJson)
            }
            assertTrue(error.message.orEmpty().contains(if (repeatCursor) "分页标记" else "分页过多"))
            assertEquals(expectedCalls, detailCalls.get())
        }
    }

    @Test
    fun overlappingTitlesStillCountTowardsTheFullTextPaginationLimit() = runBlocking {
        val prefixMatches = (0 until 1_000).map { "voice-$it.wav" }
        val offsets = mutableListOf<Int>()
        val files = WikiEngineCore.searchFiles("voice", false, { url ->
            if ("list=allimages" in url) {
                val start = if ("aicontinue=" in url) 500 else 0
                val rows = prefixMatches.subList(start, start + 500).joinToString(",") { name ->
                    """{"name":"$name","url":"https://example.test/$name"}"""
                }
                val cursor = if (start == 0) """, "continue":{"aicontinue":"next"}""" else ""
                """{"query":{"allimages":[$rows]}$cursor}"""
            } else {
                assertTrue("list=search" in url, "no redundant imageinfo request expected")
                val offset = url.substringAfter("sroffset=").toInt()
                assertTrue(offset < 1_000)
                offsets += offset
                val rows = prefixMatches.subList(offset, offset + 100).joinToString(",") { """{"title":"File:$it"}""" }
                """{"query":{"search":[$rows]},"continue":{"sroffset":${offset + 100}}}"""
            }
        }, SharedJson)
        assertEquals((0 until 1_000 step 100).toList(), offsets)
        assertEquals(prefixMatches, files.map { it.first })
    }


    @Test
    fun searchAndGroupCharactersDoesNotRetryAFailedFetch() {
        var requests = 0
        val error = assertFailsWith<WikiQueryFailure> {
            runBlocking {
                WikiEngineCore.searchAndGroupCharacters(
                    keyword = "角色",
                    voiceOnly = true,
                    fetchStringFn = { requests++; null },
                    jsonParser = SharedJson,
                    nameCache = WikiEngineCore.CharacterNameCache()
                )
            }
        }
        assertTrue(error.message.orEmpty().contains("搜索"))
        assertEquals(1, requests)
    }

    @Test
    fun nestedImageInfoFailureKeepsItsHttpStatus() = runBlocking {
        val failure = assertFailsWith<HttpStatusFailure> {
            WikiEngineCore.searchFiles("voice", false, { url ->
                when {
                    "list=allimages" in url -> """{"query":{"allimages":[]}}"""
                    "list=search" in url -> """{"query":{"search":[{"title":"File:voice.wav"}]}}"""
                    else -> throw HttpStatusFailure(404)
                }
            }, SharedJson)
        }
        assertEquals(404, failure.status)
    }

    @Test
    fun retryAfterZeroDoesNotMultiplyTheRetryBudgetForCharacterSearch() = runBlocking {
        val requests = AtomicInteger()
        var retryAfter: String? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            requests.incrementAndGet()
            exchange.responseHeaders.set("Retry-After", "0")
            exchange.sendResponseHeaders(503, -1)
            exchange.close()
        }
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .addInterceptor { chain ->
                chain.proceed(chain.request()).also { retryAfter = it.header("Retry-After") }
            }
            .withSafeReadRetries(pause = {}, jitter = { 0 })
            .build()
        server.start()
        try {
            val origin = "http://127.0.0.1:${server.address.port}"
            val failure = assertFailsWith<HttpStatusFailure> {
                WikiEngineCore.searchAndGroupCharacters(
                    keyword = "星绘",
                    fetchStringFn = { url -> client.awaitSuccessfulGetString(origin + "/?" + url.substringAfter('?')) },
                    jsonParser = SharedJson,
                    nameCache = WikiEngineCore.CharacterNameCache()
                )
            }
            assertEquals(503, failure.status)
            assertTrue(failure.message.orEmpty().contains("HTTP 503"))
            assertEquals("0", retryAfter)
            assertEquals(4, requests.get())
        } finally {
            client.dispatcher.executorService.shutdownNow()
            client.connectionPool.evictAll()
            server.stop(0)
        }
    }

    @Test
    fun searchAndGroupCharactersReturnsEmptyWhenWikiHasNoMatches() = runBlocking {
        val result = WikiEngineCore.searchAndGroupCharacters(
            keyword = "角色",
            voiceOnly = true,
            fetchStringFn = { url ->
                assertTrue("list=search" in url, "no official-name lookup is needed for an empty search")
                """{"query":{"search":[]}}"""
            },
            jsonParser = SharedJson,
            nameCache = WikiEngineCore.CharacterNameCache()
        )
        assertEquals(emptyList(), result)
    }

    @Test
    fun searchFilesThrowsWhenPrefixSearchIsHtml() {
        val failure = assertFailsWith<WikiQueryFailure> {
            runBlocking {
                WikiEngineCore.searchFiles(
                    keyword = "voice",
                    audioOnly = false,
                    fetchStringFn = { "\uFEFF  <html>blocked</html>" },
                    jsonParser = SharedJson
                )
            }
        }
        assertTrue(failure.message.orEmpty().contains("HTML"))
    }

    @Test
    fun fetchFilesInCategoryThrowsWhenRequestFails() {
        assertFailsWith<WikiQueryFailure> {
            runBlocking {
                WikiEngineCore.fetchFilesInCategory(
                    category = "Category:测试",
                    audioOnly = true,
                    fetchStringFn = { null },
                    jsonParser = SharedJson
                )
            }
        }
    }

    @Test
    fun cancellingOneCharacterSearchDoesNotCancelTheOtherDirectoryReader() = runBlocking {
        val cache = WikiEngineCore.CharacterNameCache()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val metadata = PublicWikiMetadata(transport = {
            calls.incrementAndGet()
            started.complete(Unit)
            release.await()
            util.HttpTextResponse(200, """{"query":{"categorymembers":[]}}""", Headers.Builder().build())
        })
        suspend fun loadNames(): List<String> {
            metadata.read("${WikiEngineCore.API_BASE_URL}?action=query&list=categorymembers")
            return listOf("诺诺")
        }
        val first = async { cache.ensure(::loadNames) }
        started.await()
        val second = async(start = CoroutineStart.UNDISPATCHED) { cache.ensure(::loadNames) }
        first.cancelAndJoin()
        release.complete(Unit)
        second.await()

        assertEquals(1, calls.get())
        assertEquals(setOf("诺诺"), cache.cache)
    }

    @Test
    fun audioFilterAcceptsUppercaseAndAdditionalAudioExtensions() = runBlocking {
        val requests = AtomicInteger(0)
        val result = WikiEngineCore.fetchFilesInCategory(
            category = "Category:音频",
            audioOnly = true,
            fetchStringFn = {
                requests.incrementAndGet()
                """{"query":{"pages":{"1":{"title":"文件:VOICE.FLAC","imageinfo":[{"url":"https://example.test/VOICE.FLAC"}]}}}}"""
            },
            jsonParser = SharedJson
        )

        assertEquals(listOf("VOICE.FLAC" to "https://example.test/VOICE.FLAC"), result)
        assertEquals(1, requests.get())
    }

    @Test
    fun portraitRefreshBypassesTheIndexAndForcesAllSourceReads() = runBlocking {
        var character = "星绘"
        val categoryRefreshes = mutableListOf<Boolean>()
        val directoryRefreshes = mutableListOf<Boolean>()
        val fallbackRefreshes = mutableListOf<Boolean>()
        PortraitRepository.initWithRefresh(
            fetchFilesInCategory = { category, _, force ->
                categoryRefreshes.add(force)
                if (category == "分类:角色立绘") listOf("${character}角色立绘.png" to "https://example.test/portrait.png")
                else emptyList()
            },
            searchFilesFn = { _, _, force -> fallbackRefreshes.add(force); emptyList() },
            getAllCharacterNames = { force -> directoryRefreshes.add(force); listOf(character) }
        )

        assertEquals(listOf("星绘"), PortraitRepository.searchCharacters("", forceRefresh = true))
        categoryRefreshes.clear()
        directoryRefreshes.clear()
        character = "诺诺"
        assertEquals(listOf("星绘"), PortraitRepository.searchCharacters(""))
        assertTrue(categoryRefreshes.isEmpty())
        assertTrue(directoryRefreshes.isEmpty())

        PortraitRepository.loadCharacterPortraitCatalog("星绘", forceRefresh = true)
        assertTrue(categoryRefreshes.isNotEmpty() && categoryRefreshes.all { it })
        assertEquals(listOf(true), directoryRefreshes)
        assertEquals(listOf(true), fallbackRefreshes)
        assertEquals(listOf("诺诺"), PortraitRepository.searchCharacters(""))
    }
}
