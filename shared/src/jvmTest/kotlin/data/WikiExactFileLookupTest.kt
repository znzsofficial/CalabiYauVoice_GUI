package data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikiExactFileLookupTest {
    @Test
    fun sixHandedOffFileNamesUseOneMetadataRequestInInputOrder() = runBlocking {
        val names = listOf(
            "香奈美语音-绝招BGM.mp3", "香奈美语音-角色选择BGM.mp3", "香奈美红皮选择角色音乐.mp3",
            "香奈美红皮终极技能音乐.mp3", "香奈美角色曲.mp3", "香奈美角色曲伴奏.mp3"
        )
        val pages = names.indices.reversed().joinToString(",") { index ->
            """{"ns":6,"title":"文件:${names[index]}","imageinfo":[{"url":"//example.test/$index.mp3"}]}"""
        }
        val requests = mutableListOf<String>()

        val result = WikiExactFileLookup.lookup(names.joinToString("，")) { url ->
            requests.add(url)
            """{"batchcomplete":true,"query":{"pages":[$pages]}}"""
        }

        assertNull(result.error)
        val request = requests.single()
        assertEquals(names.joinToString("|") { "File:$it" }, decodedTitles(request))
        assertTrue("prop=imageinfo" in request && "redirects=1" in request && "formatversion=2" in request)
        assertEquals(names.mapIndexed { index, name ->
            ExactFileEntry(name, ExactFileStatus.FOUND, "https://example.test/$index.mp3")
        }, result.entries)
    }

    @Test
    fun normalizedAliasesKeepNamespaceCaseAndFirstInputSpelling() = runBlocking {
        val original = "de\u0301mo_track.mp3"
        val input = """
            File:$original，檔案：démo track.mp3；"图像:歌，名""引用"".mp3"
            File:File:Nested.mp3, Cross.mp3、Fullwidth.mp3、Same.mp3; Case.mp3, CASE.mp3, Loop.mp3
        """.trimIndent()
        val body = """{"query":{
            "normalized":[{"from":"File:$original","to":"文件:Démo track.mp3"}],
            "redirects":[
                {"from":"檔案:Démo track.mp3","to":"Image:Alias.mp3"},
                {"from":"File:Alias.mp3","to":"文件:Master.mp3"},
                {"from":"File:Cross.mp3","to":"Same.mp3"},
                {"from":"File:Fullwidth.mp3","to":"文件：Same.mp3"},
                {"from":"File:Loop.mp3","to":"文件:Loop2.mp3"},
                {"from":"Image:Loop2.mp3","to":"文件:Loop.mp3"}
            ],
            "pages":[
                {"ns":6,"title":"图像:Master.mp3","imageinfo":[{"url":"https://example.test/master"}]},
                {"ns":6,"title":"文件:歌，名\"引用\".mp3","imageinfo":[{"url":"https://example.test/quote"}]},
                {"ns":6,"title":"文件:File:Nested.mp3","imageinfo":[{"url":"https://example.test/nested"}]},
                {"ns":0,"title":"Same.mp3","imageinfo":[{"url":"https://example.test/article"}]},
                {"ns":0,"title":"文件：Same.mp3"},
                {"ns":6,"title":"文件:Same.mp3","imageinfo":[{"url":"https://example.test/file"}]},
                {"ns":6,"title":"File:Case.mp3","imageinfo":[{"url":"https://example.test/case"}]},
                {"ns":6,"title":"File:CASE.mp3","imageinfo":[{"url":"https://example.test/upper"}]}
            ]
        }}"""
        val quoted = "歌，名\"引用\".mp3"
        val names = listOf(
            original, quoted, "File:Nested.mp3", "Cross.mp3", "Fullwidth.mp3", "Same.mp3", "Case.mp3", "CASE.mp3", "Loop.mp3"
        )

        val result = WikiExactFileLookup.lookup(input) { url ->
            assertEquals(names.joinToString("|") { "File:$it" }, decodedTitles(url))
            body
        }

        assertNull(result.error)
        assertEquals(names, result.entries.map { it.name })
        assertEquals(listOf("master", "quote", "nested", null, null, "file", "case", "upper", null)
            .map { it?.let { path -> "https://example.test/$path" } }, result.entries.map { it.url })
        assertEquals(listOf("Cross.mp3", "Fullwidth.mp3", "Loop.mp3"),
            result.entries.filter { it.status == ExactFileStatus.MISSING }.map { it.name })

        // The same cached metadata can describe a differently spelled input in a later lookup.
        val repeated = WikiExactFileLookup.lookup("démo  track.mp3") { body }
        assertEquals(ExactFileEntry("démo  track.mp3", ExactFileStatus.FOUND, "https://example.test/master"), repeated.entries.single())
    }

    @Test
    fun failedContinuationKeepsConfirmedRowsAndLeavesUncheckedNamesUnresolved() = runBlocking {
        val requests = mutableListOf<String>()
        val result = WikiExactFileLookup.lookup("Hit.mp3, Gone.mp3, Rejected.mp3, Pending.mp3") { url ->
            requests.add(url)
            when (requests.size) {
                1 -> """{"continue":{"continue":"||","iicontinue":"x+ y|&"},"query":{"pages":[
                    {"ns":6,"title":"文件:Hit.mp3","imageinfo":[{"url":"https://example.test/hit"}]},
                    {"ns":6,"title":"文件:Gone.mp3","missing":true},
                    {"title":"File:Rejected.mp3","invalid":true},
                    {"ns":6,"title":"File:Pending.mp3"}
                ]}}"""
                else -> """{"error":{"code":"maxlag"}}"""
            }
        }

        assertTrue(assertNotNull(result.error).contains("maxlag"))
        assertEquals(WikiLookupIssue.Reason.API, result.issue)
        assertEquals(2, requests.size)
        assertTrue("continue=" !in requests.first())
        assertEquals(requests.first() + "&continue=%7C%7C&iicontinue=x%2B+y%7C%26", requests.last())
        assertEquals(listOf(ExactFileStatus.FOUND, ExactFileStatus.MISSING, ExactFileStatus.INVALID, ExactFileStatus.UNRESOLVED),
            result.entries.map { it.status })
    }

    @Test
    fun partialRefreshRetainsOnlyTheUnresolvedPreviousMatches() {
        val earlier = ExactFileLookupResult(listOf(
            ExactFileEntry("updated.mp3", ExactFileStatus.FOUND, "https://example.test/old"),
            ExactFileEntry("gone.mp3", ExactFileStatus.FOUND, "https://example.test/gone"),
            ExactFileEntry("later.mp3", ExactFileStatus.FOUND, "https://example.test/later"),
            ExactFileEntry("unknown.mp3", ExactFileStatus.MISSING)
        ))
        val first = ExactFileEntry("updated.mp3", ExactFileStatus.FOUND, "https://example.test/new")
        val missing = ExactFileEntry("gone.mp3", ExactFileStatus.MISSING)
        val unchecked = ExactFileEntry("unknown.mp3", ExactFileStatus.UNRESOLVED)
        val partial = ExactFileLookupResult(listOf(first, missing, ExactFileEntry("later.mp3", ExactFileStatus.UNRESOLVED), unchecked), "查询中断")

        val result = partial.retainUnresolvedFrom(earlier)
        assertEquals(listOf(first, missing, earlier.entries[2].copy(stale = true), unchecked), result.entries)
        assertEquals("查询中断；1 个文件沿用上次结果", result.error)
    }

    @Test
    fun malformedRowDoesNotDiscardAnotherConfirmedFileOnItsPage() = runBlocking {
        val result = WikiExactFileLookup.lookup("hit.mp3,broken.mp3") {
            """{"query":{"pages":[
                {"ns":6,"title":"File:hit.mp3","imageinfo":[{"url":"https://example.test/hit"}]},
                {"ns":6,"title":"File:broken.mp3","imageinfo":[{}]}
            ]}}"""
        }
        assertNotNull(result.error)
        assertEquals(listOf(ExactFileStatus.FOUND, ExactFileStatus.UNRESOLVED), result.entries.map { it.status })
    }

    @Test
    fun badLongSpellingCannotHideTheValidNormalizedName() = runBlocking {
        val longSpelling = "Intro${"_".repeat(255)}A.mp3"
        val result = WikiExactFileLookup.lookup("$longSpelling, Intro A.mp3") { url ->
            assertEquals("File:Intro A.mp3", decodedTitles(url))
            """{"query":{"pages":[{"ns":6,"title":"File:Intro A.mp3","imageinfo":[{"url":"https://example.test/a"}]}]}}"""
        }
        assertEquals(listOf(
            ExactFileEntry(longSpelling, ExactFileStatus.INVALID),
            ExactFileEntry("Intro A.mp3", ExactFileStatus.FOUND, "https://example.test/a")
        ), result.entries)
    }

    @Test
    fun staleContinuationCannotUndoNewMissingOrClaimUnverifiedFiles(): Unit = runBlocking {
        var calls = 0
        val result = WikiExactFileLookup.lookupWithFreshness("gone.mp3, pending.mp3") {
            if (++calls == 1) PublicWikiRead("""{"continue":{"continue":"||","iicontinue":"next"},"query":{"pages":[
                {"ns":6,"title":"File:gone.mp3","missing":true}, {"ns":6,"title":"File:pending.mp3"}
            ]}}""") else PublicWikiRead("""{"query":{"pages":[
                {"ns":6,"title":"File:gone.mp3","imageinfo":[{"url":"https://example.test/old-gone"}]},
                {"ns":6,"title":"File:pending.mp3","imageinfo":[{"url":"https://example.test/old-pending"}]}
            ]}}""", stale = true)
        }
        assertEquals(2, calls)
        assertEquals(listOf(ExactFileStatus.MISSING, ExactFileStatus.UNRESOLVED), result.entries.map { it.status })
        assertNotNull(result.error)
    }

    @Test
    fun staleHitsAreLabeledEvenWhenALaterBatchFailsAndOldMissingIsUnresolved() = runBlocking {
        val input = listOf("a.mp3", "gone.mp3") + List(49) { "Track-$it.mp3" }
        var calls = 0
        val result = WikiExactFileLookup.lookupWithFreshness(input.joinToString(",")) {
            if (++calls == 1) PublicWikiRead("""{"query":{"pages":[
                {"ns":6,"title":"File:a.mp3","imageinfo":[{"url":"https://example.test/a"}]},
                {"ns":6,"title":"File:gone.mp3","missing":true}
            ]}}""", stale = true) else throw WikiMetadataCooldown(3)
        }
        assertEquals(2, calls)
        assertEquals(ExactFileEntry("a.mp3", ExactFileStatus.FOUND, "https://example.test/a", stale = true), result.entries.first())
        assertTrue(result.entries.drop(1).all { it.status == ExactFileStatus.UNRESOLVED })
        assertEquals(WikiLookupIssue.Cooldown(3), result.issue)
        assertTrue(assertNotNull(result.error).let { "限制访问" in it && "上次查询" in it })
    }

    @Test
    fun laterBatchFailureKeepsTheFirstFiftyAndDoesNotFetchTheRemainingBatches() = runBlocking {
        val names = List(101) { "Track-$it.mp3" }
        val requests = mutableListOf<String>()
        val result = WikiExactFileLookup.lookup(names.joinToString("\n")) { url ->
            requests.add(url)
            if (requests.size == 1) {
                """{"query":{"pages":[{"ns":6,"title":"File:Track-0.mp3","imageinfo":[{"url":"https://example.test/first"}]}]}}"""
            } else null
        }

        assertNotNull(result.error)
        assertEquals(listOf(names.take(50), names.drop(50).take(50)), requests.map { url ->
            decodedTitles(url).split('|').map { it.removePrefix("File:") }
        })
        assertEquals(listOf(ExactFileStatus.FOUND) + List(49) { ExactFileStatus.MISSING } + List(51) { ExactFileStatus.UNRESOLVED },
            result.entries.map { it.status })
    }

    @Test
    fun batchesCountEncodedBytesAndPipesAtTheLengthBoundary() = runBlocking {
        // The first eight encoded titles and seven %7C separators occupy 6,000 characters.
        val names = List(9) { index ->
            val stem = if (index < 3) "声".repeat(81) + "ab" else "声".repeat(82)
            "$index$stem.mp3"
        }
        val requests = mutableListOf<String>()
        val result = WikiExactFileLookup.lookup(names.joinToString(",")) { url ->
            requests.add(url)
            """{"query":{"pages":[]}}"""
        }

        assertNull(result.error)
        assertEquals(listOf(8, 1), requests.map { decodedTitles(it).split('|').size })
        assertEquals(6_000, encodedTitles(requests.first()).length)
        assertEquals(names, result.entries.map { it.name })
        assertTrue(result.entries.all { it.status == ExactFileStatus.MISSING })
    }

    @Test
    fun malformedContinuationCannotReplaceParametersOrDiscardConfirmedRows() = runBlocking {
        for (cursor in listOf("null", "{}", """{"continue":"||"}""", """{"iicontinue":1}""",
            """{"iicontinue":"next","titles":"File:Other.mp3"}""")) {
            var requests = 0
            val result = WikiExactFileLookup.lookup("Hit.mp3, Pending.mp3") {
                requests++
                """{"continue":$cursor,"query":{"pages":[
                    {"ns":6,"title":"File:Hit.mp3","imageinfo":[{"url":"https://example.test/hit"}]}
                ]}}"""
            }
            assertNotNull(result.error, cursor)
            assertEquals(1, requests, cursor)
            assertEquals(listOf(ExactFileStatus.FOUND, ExactFileStatus.UNRESOLVED), result.entries.map { it.status }, cursor)
        }
    }

    @Test
    fun continuationStopsWhenASeenCursorReturnsEvenWithReorderedKeys() = runBlocking {
        val responses = listOf(
            """{"continue":{"continue":"||","iicontinue":"first"},"query":{
                "redirects":[{"from":"File:Hit.mp3","to":"文件:Master.mp3"}],"pages":[]
            }}""",
            """{"continue":{"continue":"||","iicontinue":"second"},"query":{"pages":[
                {"ns":6,"title":"File:Master.mp3","imageinfo":[{"url":"https://example.test/hit"}]}
            ]}}""",
            """{"continue":{"iicontinue":"first","continue":"||"},"query":{"pages":[]}}"""
        )
        var requests = 0
        val result = WikiExactFileLookup.lookup("Hit.mp3, Pending.mp3") { responses[requests++] }

        assertNotNull(result.error)
        assertEquals(3, requests)
        assertEquals(listOf(ExactFileStatus.FOUND, ExactFileStatus.UNRESOLVED), result.entries.map { it.status })
    }

    @Test
    fun emptyAndInvalidInputMakesNoRequestAndBadResponsesAreNotEmptySuccess() = runBlocking {
        var requests = 0
        val fetch: suspend (String) -> String? = { requests++; null }
        assertEquals(ExactFileLookupResult(emptyList()), WikiExactFileLookup.lookup("，，; \n \"\", File:", fetch))
        val invalid = listOf("bad|name.mp3", "..", "声".repeat(86))
        assertEquals(invalid.map { ExactFileEntry(it, ExactFileStatus.INVALID) },
            WikiExactFileLookup.lookup(invalid.joinToString(","), fetch).entries)
        assertEquals(0, requests)

        val broken = listOf(
            null, "", "\uFEFF <html>blocked</html>", "{", """{"batchcomplete":true}""", """{"query":{"pages":[{}]}}""",
            """{"query":{"pages":[{"ns":6,"title":"File:Hit.mp3","imageinfo":[{}]}]}}"""
        )
        for (body in broken) {
            val result = WikiExactFileLookup.lookup("Hit.mp3") { body }
            assertNotNull(result.error)
            assertEquals(ExactFileEntry("Hit.mp3", ExactFileStatus.UNRESOLVED), result.entries.single())
        }
    }

    @Test
    fun cancellationFromFetchPropagates() = runBlocking {
        val failure = assertFailsWith<CancellationException> {
            WikiExactFileLookup.lookup("Hit.mp3") { throw CancellationException("query cancelled") }
        }
        assertEquals("query cancelled", failure.message)
    }

    private fun encodedTitles(url: String): String = url.substringAfter("&titles=").substringBefore('&')

    private fun decodedTitles(url: String): String = URLDecoder.decode(encodedTitles(url), "UTF-8")
}
