package data

import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NativeVoiceRepositoryTest {
    @Test
    fun bundledCatalogMatchesTheWebDataAndDoesNotRequestWiki() = runBlocking {
        withVoiceCache { directory ->
            val sourcePath = "downloadPage/src/search/voice/voiceCharacterCatalog.json"
            val source = generateSequence(File(".").canonicalFile) { it.parentFile }
                .map { File(it, sourcePath) }.first { it.isFile }
            val catalog = SharedJson.parseToJsonElement(source.readText(Charsets.UTF_8)).jsonObject
            val expected = catalog.getValue("characters").jsonArray.map { entry ->
                val (id, title) = entry.jsonArray
                NativeVoiceRole(id.jsonPrimitive.content.toLong(), title.jsonPrimitive.content)
            }
            val repository = NativeVoiceRepository(directory, ::unexpectedRead)

            assertEquals(NativeVoiceCatalog.SCHEMA_VERSION, catalog.getValue("schemaVersion").jsonPrimitive.content.toInt())
            assertEquals(NativeVoiceCatalog.UPDATED_AT, catalog.getValue("updatedAt").jsonPrimitive.content)
            assertEquals(29, expected.size)
            assertEquals(expected, NativeVoiceCatalog.bundled)
            assertEquals(expected.map { it.title }, repository.catalog())
        }
    }

    @Test
    fun explicitRefreshReadsBothCategoriesAndKeepsLastGoodOnAnIncompleteResponse() = runBlocking {
        withVoiceCache { directory ->
            val hyper = NativeVoiceCatalog.bundled.take(24)
            val crystal = NativeVoiceCatalog.bundled.drop(24) + NativeVoiceRole(40000, "新角色")
            val requests = mutableListOf<Pair<String, String?>>()
            var broken = false
            val repository = NativeVoiceRepository(directory) { url, force ->
                assertTrue(force)
                val category = url.param("cmtitle")
                val token = url.param("cmcontinue")
                requests += requireNotNull(category) to token
                when (category) {
                    "Category:超弦体" -> if (token == null) {
                        categoryResponse(hyper.take(10), "下一页 +|&")
                    } else {
                        assertEquals("下一页 +|&", token)
                        assertEquals("-||", url.param("continue"))
                        categoryResponse(hyper.drop(10))
                    }
                    "Category:晶源体" -> categoryResponse(if (broken) emptyList() else crystal)
                    else -> unexpectedRead(url, force)
                }
            }
            assertEquals(NativeVoiceCatalog.bundled.map { it.title }, repository.catalog())
            assertTrue(requests.isEmpty())
            val refreshed = (hyper + crystal).map { it.title }
            assertEquals(refreshed, repository.catalog(forceRefresh = true))
            assertEquals(listOf("Category:超弦体" to null, "Category:超弦体" to "下一页 +|&", "Category:晶源体" to null), requests)

            broken = true
            assertFailsWith<WikiQueryFailure> { repository.catalog(forceRefresh = true) }
            assertEquals(refreshed, repository.catalog())
            assertEquals(refreshed, NativeVoiceRepository(directory, ::unexpectedRead).catalog())
        }
    }

    @Test
    fun validatedDetailsSurviveRefreshFailuresAndAreReadFromDiskAfterRestart() = runBlocking {
        withVoiceCache { directory ->
            val requests = mutableListOf<Boolean>()
            var confirmations = 0
            var reply = voicePage("香奈美", "初次见面")
            val repository = NativeVoiceRepository(directory) { url, force ->
                if (url.param("action") == "query") {
                    assertTrue(force)
                    assertEquals("香奈美/语音台词|香奈美", url.param("titles"))
                    confirmations++
                    missingVoicePage("香奈美")
                } else {
                    assertEquals("parsetree", url.param("prop"))
                    assertEquals("香奈美/语音台词", url.param("page"))
                    requests += force
                    reply
                }
            }
            val first = repository.sections("香奈美")
            assertEquals("初次见面", first.single().lines.single().cnText)
            assertEquals(first, repository.sections("香奈美"))

            reply = voicePage("星绘", "别的角色")
            assertFailsWith<WikiQueryFailure> { repository.sections("香奈美", forceRefresh = true) }
            reply = treeResponse("香奈美", "<root><h level=\"2\">== 无台词 ==</h></root>")
            assertFailsWith<WikiQueryFailure> { repository.sections("香奈美", forceRefresh = true) }
            reply = """{"error":{"code":"missingtitle"}}"""
            assertFailsWith<WikiQueryFailure> { repository.sections("香奈美", forceRefresh = true) }
            assertEquals(first, repository.sections("香奈美"))
            assertEquals(listOf(false, true, true, true), requests)
            assertEquals(3, confirmations)
            assertEquals(first, NativeVoiceRepository(directory, ::unexpectedRead).sections("香奈美"))

            reply = voicePage("香奈美", "再次见面")
            val next = repository.sections("香奈美", forceRefresh = true)
            assertEquals("再次见面", next.single().lines.single().cnText)
            assertEquals(next, NativeVoiceRepository(directory, ::unexpectedRead).sections("香奈美"))
        }
    }

    @Test
    fun searchDeliversWarmHitsFirstAndStopsAfterTheFirstCooldown() = runBlocking {
        withVoiceCache { directory ->
            val local = NativeVoiceRepository(directory) { _, _ -> voicePage("星绘", "欢迎归来") }
                .sections("星绘").single()
            val requests = mutableListOf<String>()
            val pauses = mutableListOf<Long>()
            val repository = NativeVoiceRepository(
                directory,
                readWiki = { url, force ->
                    assertFalse(force)
                    val page = requireNotNull(url.param("page"))
                    requests += page
                    when (page) {
                        "艾卡/语音台词" -> voicePage("艾卡", "欢迎加入")
                        "奥黛丽·格罗夫/语音台词" -> throw WikiMetadataCooldown(60)
                        else -> unexpectedRead(url, force)
                    }
                },
                waitForIndexRead = { pauses += it },
                nanoTime = { 0L }
            )
            val updates = mutableListOf<NativeVoiceSearchResult>()
            val result = repository.search("欢迎") {
                if (updates.isEmpty()) assertTrue(requests.isEmpty())
                updates += it
            }
            assertEquals(NativeVoiceHit("星绘", local.title, local.lines.single(), 0, 0), updates.first().hits.single())
            assertEquals(listOf("艾卡/语音台词", "奥黛丽·格罗夫/语音台词"), requests)
            assertEquals(listOf(750L), pauses)
            assertEquals(listOf("星绘", "艾卡"), result.hits.map { it.character })
            assertEquals(2, result.scanned)
            assertEquals(29, result.total)
            assertTrue(result.message.orEmpty().contains("冷却"))
            assertEquals(WikiLookupIssue.Reason.LIMITED, result.issue)
            assertEquals(result, updates.last())
        }
    }

    @Test
    fun upstreamFailureStopsTheIndexWithoutResolvingPageIdsOrDiscardingWarmHits() = runBlocking {
        withVoiceCache { directory ->
            NativeVoiceRepository(directory) { _, _ -> voicePage("星绘", "欢迎归来") }.sections("星绘")
            val failures = listOf(util.HttpStatusFailure(503), WikiProbePending(2))
            for (failure in failures) {
                val requests = mutableListOf<String>()
                val repository = NativeVoiceRepository(directory, readWiki = { url, _ ->
                    requests.add(url)
                    throw failure
                }, waitForIndexRead = { error("no more roles should be requested") })

                val result = repository.search("欢迎")
                assertEquals("艾卡/语音台词", requests.single().param("page"))
                assertEquals("星绘", result.hits.single().character)
                assertEquals(1, result.scanned)
                assertTrue(result.message.orEmpty().contains("稍后重试"))
            }
        }
    }

    @Test
    fun cacheOnlyPrefillSkipsValidHitsAndFallsBackAfterUnavailableOrInvalidEntries() = runBlocking {
        withVoiceCache { directory ->
            val cached = SharedJson.parseToJsonElement(voicePage("艾卡", "欢迎回来")).jsonObject
                .getValue("parse").jsonObject.getValue("parsetree").jsonObject.getValue("*").jsonPrimitive.content
            val direct = mutableListOf<String>()
            val batches = mutableListOf<List<String>>()
            val progress = mutableListOf<NativeVoiceSearchResult>()
            val repository = NativeVoiceRepository(
                directory,
                readWiki = { url, _ ->
                    val role = requireNotNull(url.param("page")).substringBefore('/')
                    direct += role
                    when (role) {
                        "奥黛丽·格罗夫" -> voicePage(role, "欢迎加入")
                        "白墨" -> throw WikiMetadataCooldown(60)
                        else -> error("Unexpected direct read: $role")
                    }
                },
                waitForIndexRead = {},
                readCachedPages = { batch ->
                    batches += batch
                    if (batches.size == 1) {
                        mapOf("艾卡" to cached, "奥黛丽·格罗夫" to "not XML", "星绘" to cached)
                    } else {
                        assertEquals(listOf("艾卡"), progress.single().hits.map { it.character })
                        throw util.HttpStatusFailure(403)
                    }
                }
            )

            val result = repository.search("欢迎") { progress += it }
            assertEquals(listOf(10, 10), batches.map { it.size })
            assertEquals(listOf("奥黛丽·格罗夫", "白墨"), direct)
            assertEquals(listOf("艾卡"), progress.first().hits.map { it.character })
            assertEquals(listOf("艾卡", "奥黛丽·格罗夫"), result.hits.map { it.character })
            assertEquals(2, result.scanned)
            assertEquals("欢迎回来", repository.sections("艾卡").single().lines.single().cnText)
        }
    }

    @Test
    fun searchMatchesChapterTitlesAndOnlyRetriesUnverifiedRoles() = runBlocking {
        withVoiceCache { directory ->
            val requests = mutableListOf<String>()
            val repository = NativeVoiceRepository(
                directory,
                readWiki = { url, _ ->
                    val title = url.param("page") ?: requireNotNull(url.param("titles"))
                    val character = title.substringBefore('/')
                    val action = requireNotNull(url.param("action"))
                    requests += "$action $character"
                    when {
                        action == "query" -> missingVoicePage(character)
                        character == "艾卡" -> voicePage(character, "欢迎回家", chapter = "章")
                        character == "星绘" -> treeResponse(character, "<root/>")
                        else -> throw WikiMetadataApiFailure("missingtitle")
                    }
                },
                waitForIndexRead = {}
            )
            val result = repository.search("章")
            assertEquals(NativeVoiceHit("艾卡", "章", repository.sections("艾卡").single().lines.single(), 0, 0), result.hits.single())
            assertEquals(28, result.scanned)
            assertEquals(29, result.total)
            assertTrue(result.message.orEmpty().contains("1 个角色"))
            assertEquals(WikiLookupIssue.Incomplete(1), result.issue)
            assertEquals(57, requests.size)

            requests.clear()
            repository.search("not present")
            assertEquals(listOf("parse 星绘", "query 星绘"), requests)
        }
    }

    @Test
    fun aFailedTitleLookupIsNotAbsenceAndTheCategoryCanRecoverAConfirmedPageId() = runBlocking {
        withVoiceCache { directory ->
            val requests = mutableListOf<String>()
            val repository = NativeVoiceRepository(directory) { url, _ ->
                when {
                    url.param("page") == "香奈美/语音台词" -> {
                        requests += "named"
                        throw WikiMetadataApiFailure("missingtitle")
                    }
                    url.param("titles") == "香奈美/语音台词|香奈美" -> {
                        requests += "titles"
                        if (requests.size == 2) throw IOException("title lookup failed")
                        """{"query":{"pages":{}}}"""
                    }
                    url.param("cmtitle") == "Category:语音台词" -> {
                        requests += "category"
                        categoryResponse(listOf(NativeVoiceRole(123, "香奈美/语音台词")))
                    }
                    url.param("pageid") == "123" -> {
                        requests += "pageid"
                        voicePage("香奈美", "已恢复")
                    }
                    else -> unexpectedRead(url, false)
                }
            }

            assertFailsWith<IOException> { repository.sections("香奈美") }
            assertTrue(directory.walk().none { it.isFile })
            assertEquals("已恢复", repository.sections("香奈美").single().lines.single().cnText)
            assertEquals(listOf("named", "titles", "named", "titles", "category", "pageid"), requests)
        }
    }

    @Test
    fun incompleteTitleLookupCannotTurnAnOrdinaryBiographyIntoAVoicePageOrCacheAbsence() = runBlocking {
        withVoiceCache { directory ->
            var continued = true
            var member = false
            val pageIds = mutableListOf<String>()
            val repository = NativeVoiceRepository(directory) { url, _ ->
                when {
                    url.param("page") == "香奈美/语音台词" -> """{"error":{"code":"missingtitle"}}"""
                    url.param("titles") != null -> if (continued) {
                        """{"continue":{"continue":"more"},${missingVoicePage("香奈美").substring(1)}"""
                    } else """{"query":{"pages":{"123":{"ns":0,"title":"香奈美","pageid":123}}}}"""
                    url.param("cmtitle") == "Category:语音台词" -> {
                        categoryResponse(if (member) listOf(NativeVoiceRole(123, "香奈美")) else emptyList())
                    }
                    url.param("pageid") == "123" -> {
                        pageIds += "123"
                        val tree = "<root>${voiceTemplate(voicePart(3, "已验证旧页"))}</root>"
                        """{"parse":{"title":"香奈美","pageid":123,"parsetree":{"*":${JsonPrimitive(tree)}}}}"""
                    }
                    else -> unexpectedRead(url, false)
                }
            }

            assertFailsWith<WikiQueryFailure> { repository.sections("香奈美") }
            continued = false
            assertFailsWith<WikiQueryFailure> { repository.sections("香奈美") }
            assertTrue(pageIds.isEmpty())
            assertTrue(directory.walk().none { it.isFile })

            member = true
            assertEquals("已验证旧页", repository.sections("香奈美").single().lines.single().cnText)
            assertEquals(listOf("123"), pageIds)
        }
    }

    @Test
    fun searchKeepsExpiredHitsOnCooldownThenReplacesThemAfterFreshRead() = runBlocking {
        withVoiceCache { directory ->
            var now = 10L
            NativeVoiceRepository(directory, readWiki = { _, _ -> voicePage("艾卡", "欢迎，旧台词") },
                waitForIndexRead = {}, nowMillis = { now }).sections("艾卡")
            now += 24 * 60 * 60_000L
            var blocked = true
            val progress = mutableListOf<NativeVoiceSearchResult>()
            val repository = NativeVoiceRepository(directory, readWiki = { url, force ->
                if (url.param("page") == "艾卡/语音台词") {
                    assertTrue(force)
                    if (blocked) throw WikiMetadataCooldown(60)
                    voicePage("艾卡", "欢迎，新台词")
                } else throw WikiMetadataCooldown(60)
            }, waitForIndexRead = {}, nowMillis = { now })

            val restricted = repository.search("欢迎") { progress += it }
            assertEquals("欢迎，旧台词", restricted.hits.single().line.cnText)
            assertEquals(0, restricted.scanned)
            assertTrue(restricted.message.orEmpty().contains("冷却"))
            assertEquals(restricted.hits, progress.first().hits)
            assertEquals("欢迎，旧台词", NativeVoiceRepository(directory, ::unexpectedRead)
                .sections("艾卡").single().lines.single().cnText)

            blocked = false
            val refreshed = repository.search("欢迎")
            assertEquals("欢迎，新台词", refreshed.hits.single().line.cnText)
            assertEquals(1, refreshed.scanned)
        }
    }

    @Test
    fun verifiedSitePageReplacesAnExpiredPositiveWithoutASecondReadForThatRole() = runBlocking {
        withVoiceCache { directory ->
            var now = 10L
            NativeVoiceRepository(directory, readWiki = { _, _ -> voicePage("艾卡", "欢迎，旧台词") },
                waitForIndexRead = {}, nowMillis = { now }).sections("艾卡")
            now += 24 * 60 * 60_000L
            val direct = mutableListOf<String>()
            val repository = NativeVoiceRepository(directory, readWiki = { url, _ ->
                direct += requireNotNull(url.param("page"))
                throw WikiMetadataCooldown(60)
            }, waitForIndexRead = {}, nowMillis = { now }, readCachedPages = { batch ->
                if ("艾卡" in batch) mapOf("艾卡" to "<root>${voiceTemplate(voicePart(3, "欢迎，新台词"))}</root>")
                else emptyMap()
            })
            val updates = mutableListOf<NativeVoiceSearchResult>()
            val result = repository.search("欢迎") { updates += it }
            assertEquals("欢迎，旧台词", updates.first().hits.single().line.cnText)
            assertEquals("欢迎，新台词", result.hits.single().line.cnText)
            assertEquals(listOf("奥黛丽·格罗夫/语音台词"), direct)
            assertEquals(1, result.scanned)
            assertEquals("欢迎，新台词", repository.sections("艾卡").single().lines.single().cnText)
        }
    }

    @Test
    fun expiredNegativeIsNeitherScannedNorReplacedFromTheEdge() = runBlocking {
        withVoiceCache { directory ->
            var now = 10L
            val seed = NativeVoiceRepository(directory, readWiki = { url, _ ->
                if (url.param("action") == "parse") throw WikiMetadataApiFailure("missingtitle")
                missingVoicePage("艾卡")
            }, waitForIndexRead = {}, nowMillis = { now })
            assertTrue(seed.sections("艾卡").isEmpty())
            val requests = mutableListOf<String>()
            val repository = NativeVoiceRepository(directory, readWiki = { url, force ->
                requests += requireNotNull(url.param("page"))
                assertTrue(force)
                throw WikiMetadataCooldown(60)
            }, waitForIndexRead = {}, nowMillis = { now }, readCachedPages = { batch ->
                assertFalse("艾卡" in batch)
                emptyMap()
            })
            assertTrue(repository.sections("艾卡").isEmpty())
            assertTrue(requests.isEmpty())

            now += 5 * 60_000L
            val result = repository.search("欢迎")
            assertEquals(listOf("艾卡/语音台词"), requests)
            assertTrue(result.hits.isEmpty())
            assertEquals(0, result.scanned)
        }
    }

    @Test
    fun oneEdgeBudgetRetainsPublishedHitsAndReleasesTheDirectFallback() = runBlocking {
        withTimeout(5_000) {
            withVoiceCache { directory ->
                val calls = mutableListOf<String>()
                val progress = mutableListOf<NativeVoiceSearchResult>()
                val edgeCancelled = CompletableDeferred<Unit>()
                val repository = NativeVoiceRepository(directory, readWiki = { url, _ ->
                    calls += requireNotNull(url.param("page"))
                    assertTrue(edgeCancelled.isCompleted)
                    throw WikiMetadataCooldown(60)
                }, waitForIndexRead = {}, edgeBudgetMs = 1_000, readCachedPages = { batch ->
                    calls += "edge"
                    if ("艾卡" in batch) {
                        mapOf("艾卡" to "<root>${voiceTemplate(voicePart(3, "来自缓存"))}</root>")
                    } else {
                        try { CompletableDeferred<Map<String, String>>().await() }
                        finally { edgeCancelled.complete(Unit) }
                    }
                })

                val result = repository.search("缓存") { progress += it }
                assertEquals(listOf("edge", "edge", "奥黛丽·格罗夫/语音台词"), calls)
                assertEquals("艾卡", progress.first().hits.single().character)
                assertEquals(progress.first().hits, result.hits)
            }
        }
    }

    @Test
    fun cancelledEdgeReadDoesNotCacheItsLateReplyOrStartDirectFallback() = runBlocking {
        withTimeout(5_000) {
            withVoiceCache { directory ->
                val started = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                val repository = NativeVoiceRepository(directory, readWiki = ::unexpectedRead,
                    waitForIndexRead = {}, readCachedPages = {
                        started.complete(Unit)
                        withContext(NonCancellable) { release.await() }
                        mapOf("艾卡" to "<root>${voiceTemplate(voicePart(3, "延迟台词"))}</root>")
                    })
                val search = async { repository.search("台词") { error("Late edge progress: $it") } }
                started.await()
                search.cancel()
                release.complete(Unit)
                search.join()

                assertTrue(search.isCancelled)
                assertTrue(directory.walk().none { it.isFile })
            }
        }
    }

    @Test
    fun clearRevokesInFlightPageCatalogAndEdgeWrites() = runBlocking {
        withTimeout(8_000) {
            withVoiceCache { directory ->
                val pageStarted = CompletableDeferred<Unit>()
                val catalogStarted = CompletableDeferred<Unit>()
                val edgeStarted = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                val hyper = NativeVoiceCatalog.bundled.take(24)
                val crystal = NativeVoiceCatalog.bundled.drop(24)
                var hold = false
                val repository = NativeVoiceRepository(directory, readWiki = { url, _ ->
                    when {
                        url.param("cmtitle") == "Category:超弦体" -> {
                            if (hold) {
                                catalogStarted.complete(Unit)
                                release.await()
                            }
                            categoryResponse(hyper)
                        }
                        url.param("cmtitle") == "Category:晶源体" -> {
                            categoryResponse(crystal + NativeVoiceRole(40_000, if (hold) "迟到目录" else "已有目录"))
                        }
                        url.param("page") == "星绘/语音台词" -> voicePage("星绘", if (hold) "重新加载" else "已有台词")
                        url.param("page") == "香奈美/语音台词" -> {
                            pageStarted.complete(Unit)
                            release.await()
                            voicePage("香奈美", "迟到详情")
                        }
                        else -> throw WikiMetadataCooldown(60)
                    }
                }, waitForIndexRead = {}, edgeBudgetMs = 4_000, readCachedPages = { batch ->
                    if ("艾卡" !in batch) emptyMap() else {
                        edgeStarted.complete(Unit)
                        release.await()
                        mapOf("艾卡" to "<root>${voiceTemplate(voicePart(3, "迟到边缘"))}</root>")
                    }
                })
                assertTrue("已有目录" in repository.catalog(forceRefresh = true))
                repository.sections("星绘")
                hold = true
                val search = async { repository.search("迟到") }
                val page = async { repository.sections("香奈美") }
                val catalog = async { repository.catalog(forceRefresh = true) }
                pageStarted.await()
                catalogStarted.await()
                edgeStarted.await()

                repository.clearCache()
                assertTrue(directory.walk().none { it.isFile })
                release.complete(Unit)
                assertEquals("迟到详情", page.await().single().lines.single().cnText)
                assertTrue("迟到目录" in catalog.await())
                assertEquals("迟到边缘", search.await().hits.single().line.cnText)
                assertTrue(directory.walk().none { it.isFile })
                assertEquals(NativeVoiceCatalog.bundled.map { it.title }, repository.catalog())
                assertEquals("重新加载", repository.sections("星绘").single().lines.single().cnText)
            }
        }
    }

    @Test
    fun identicalSubtitleRowsKeepTheirDistinctSearchPositions() = runBlocking {
        withVoiceCache { directory ->
            val chapter = """<h level="2">== 对白 ==</h>${voiceTemplate(voicePart(3, "欢迎"))}"""
            val repository = NativeVoiceRepository(directory, readWiki = { url, _ ->
                if (url.param("page") == "艾卡/语音台词") treeResponse("艾卡", "<root>$chapter$chapter</root>")
                else throw WikiMetadataCooldown(60)
            }, waitForIndexRead = {})

            val hits = repository.search("欢迎").hits
            assertEquals(listOf(0 to 0, 1 to 0), hits.map { it.chapterIndex to it.lineIndex })
            assertEquals(hits.first().line, hits.last().line)
        }
    }

    @Test
    fun cancelledSearchDoesNotPublishProgressOrCacheALateBody() = runBlocking {
        withVoiceCache { directory ->
            val started = CompletableDeferred<Unit>()
            val released = CompletableDeferred<Unit>()
            val updates = mutableListOf<NativeVoiceSearchResult>()
            var requests = 0
            val repository = NativeVoiceRepository(directory) { url, _ ->
                assertEquals("艾卡/语音台词", url.param("page"))
                requests++
                started.complete(Unit)
                withContext(NonCancellable) { released.await() }
                voicePage("艾卡", "欢迎")
            }
            val search = async { repository.search("欢迎") { updates += it } }
            started.await()
            search.cancel()
            released.complete(Unit)
            search.join()

            assertTrue(search.isCancelled)
            assertTrue(updates.isEmpty())
            assertTrue(directory.walk().none { it.isFile })
            assertEquals("欢迎", repository.sections("艾卡").single().lines.single().cnText)
            assertEquals(2, requests)
        }
    }

    @Test
    fun subtitleExportDoesNotRequestAudioAndAPlaybackLookupUsesOneLiteralFilename() = runBlocking {
        withVoiceCache { directory ->
            val audioName = "File:问候, 其一.mp3"
            val requests = mutableListOf<String>()
            val repository = NativeVoiceRepository(directory) { url, force ->
                assertFalse(force)
                when (val action = url.param("action")) {
                    "parse" -> {
                        requests += action
                        voicePage("星绘", "你好", audio = "File:$audioName")
                    }
                    "query" -> {
                        requests += action
                        assertEquals("File:$audioName", url.param("titles"))
                        assertEquals("imageinfo", url.param("prop"))
                        """{"query":{"pages":[{"ns":6,"title":"File:$audioName","imageinfo":[{"url":"//patchwiki.biligame.com/voice.mp3"}]}]}}"""
                    }
                    else -> unexpectedRead(url, force)
                }
            }
            val chapters = repository.sections("星绘")
            assertTrue("你好" in nativeVoiceSubtitles("星绘", chapters))
            assertEquals(listOf("parse"), requests)
            assertEquals("https://patchwiki.biligame.com/voice.mp3", repository.audioUrl(chapters.single().lines.single().cnAudio))
            assertEquals(listOf("parse", "query"), requests)
            assertFailsWith<WikiQueryFailure> { repository.audioUrl("") }
        }
    }

    @Test
    fun replayRechecksTheSameLiteralFileAfterACachedMiss() = runBlocking {
        withVoiceCache { directory ->
            val file = "你好, 其一.mp3"
            val requests = mutableListOf<Boolean>()
            val repository = NativeVoiceRepository(directory) { url, force ->
                assertEquals("File:$file", url.param("titles"))
                requests += force
                if (force) {
                    """{"query":{"pages":[{"ns":6,"title":"File:$file","imageinfo":[{"url":"https://patchwiki.biligame.com/voice.mp3"}]}]}}"""
                } else {
                    """{"query":{"pages":[{"ns":6,"title":"File:$file","missing":true}]}}"""
                }
            }
            assertFailsWith<WikiQueryFailure> { repository.audioUrl(file) }
            assertEquals("https://patchwiki.biligame.com/voice.mp3", repository.audioUrl(file, forceRefresh = true))
            assertEquals(listOf(false, true), requests)
        }
    }

    private suspend fun withVoiceCache(test: suspend (File) -> Unit) {
        val directory = Files.createTempDirectory("native-voice-test").toFile()
        try {
            test(directory)
        } finally {
            directory.deleteRecursively()
        }
    }

    private suspend fun unexpectedRead(url: String, force: Boolean): Nothing =
        throw AssertionError("Unexpected Wiki read (force=$force): $url")

    private fun String.param(name: String): String? = substringAfter('?').split('&')
        .firstOrNull { it.substringBefore('=') == name }
        ?.substringAfter('=')?.let { URLDecoder.decode(it, "UTF-8") }

    private fun categoryResponse(roles: List<NativeVoiceRole>, cursor: String? = null): String {
        val rows = roles.joinToString(",") { """{"ns":0,"pageid":${it.pageId},"title":${JsonPrimitive(it.title)}}""" }
        val next = cursor?.let { """, "continue":{"continue":"-||","cmcontinue":${JsonPrimitive(it)}}""" }.orEmpty()
        return """{"query":{"categorymembers":[$rows]}$next}"""
    }

    private fun voicePage(character: String, text: String, chapter: String = "对白", audio: String = ""): String {
        val template = voiceTemplate(voicePart(1, "问候"), voicePart(2, audio), voicePart(3, text))
        return treeResponse(character, """<root><h level="2">== $chapter ==</h>$template</root>""")
    }

    private fun treeResponse(character: String, tree: String): String =
        """{"parse":{"title":${JsonPrimitive("$character/语音台词")},"parsetree":{"*":${JsonPrimitive(tree)}}}}"""

    private fun missingVoicePage(character: String): String =
        """{"query":{"pages":{"-1":{"title":${JsonPrimitive("$character/语音台词")},"missing":""}}}}"""
}
