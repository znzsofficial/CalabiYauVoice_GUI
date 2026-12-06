package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.fetchValidatedCachePayload
import com.nekolaska.calabiyau.feature.wiki.extraction.api.ExtractionDropRateApi
import com.nekolaska.calabiyau.feature.wiki.extraction.api.extractionDropRateApi
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty.BASE
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty.LEGACY
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty.PEAK
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty.RISE
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionContainerParser
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionDropRateParser as Parser
import com.nekolaska.calabiyau.feature.wiki.extraction.source.DropRateDirectory
import com.nekolaska.calabiyau.feature.wiki.extraction.source.dropRateBindingKey
import com.nekolaska.calabiyau.feature.wiki.extraction.source.dropRateIndexPage
import com.nekolaska.calabiyau.feature.wiki.extraction.source.dropRateShardTitle
import com.nekolaska.calabiyau.feature.wiki.extraction.source.page
import data.ApiResult
import data.ErrorKind
import data.SharedJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import java.io.File
import java.math.BigDecimal
import kotlin.test.*

class ExtractionDropRatesNovember24Test {
    private val manifest = """{"n":8,"index":{"切割器":7,"巧克力":7,"警探":6},"q":{"切割器":3,"巧克力":1,"警探":[1,8]}}"""
    private val index = assertNotNull(Parser.index(manifest))
    private val baseIndex = dropRateIndexPage(BASE)
    private fun fixture(part: Int, difficulty: DropDifficulty = LEGACY): String {
        val raw = checkNotNull(javaClass.getResource("/fixtures/extraction/drop_rates_20261124_$part.json")).readText(Charsets.UTF_8)
        return if (difficulty.isLegacy) raw else raw.replace("\"pool\":\"掉落池\"", "\"pool\":\"${difficulty.label}\"")
    }

    private fun rows(name: String, difficulty: DropDifficulty = LEGACY): List<DropRate> {
        val key = index.getValue(name)
        return assertNotNull(Parser.shard(fixture(key.number, difficulty), key, difficulty)).getValue(name)
    }

    @Test fun preservesSourceDifficultyPoolAndQualityWithoutAttachingContainerIds() {
        val cutter = rows("切割器")
        // Disordered input and a tie: sort actual decimals stably; don't use source name as a key.
        val ranked = selectDropRates(cutter.drop(2) + cutter.take(2), 3, false)
        assertEquals(listOf("晶骸核心（阶段 6·升变）", "晶骸核心（阶段 5·升变）", "商务手提箱", "潮流旅行箱", "晶骸核心（阶段 6·基点）"),
            ranked.rows.map { it.rate.source })
        assertEquals(listOf("0.936%", "0.739%", "0.191%", "0.191%", "0.048%"), ranked.rows.map { it.rate.displayPercent })
        val both = selectDropRates(cutter, 3, true).rows.filter { it.rate.source == "战车" }
        assertEquals(listOf("容器", "晶源体"), both.map { it.rate.type })
        val anonymous = cutter.take(2).map { it.copy(source = "晶骸核心") }
        val repeated = selectDropRates(anonymous + anonymous.first(), 3, true).rows
        assertEquals(3, repeated.map { it.key }.distinct().size)
        assertTrue(repeated.all { it.rate.source == "晶骸核心" && it.rate.pool == "掉落池" })

        val police = rows("警探")
        assertEquals(listOf("0.008%"), selectDropRates(police, 8, false).rows.map { it.rate.displayPercent })
        assertEquals("0.005%", selectDropRates(police, 2, false).rows.single().rate.displayPercent)
        assertFalse(selectDropRates(police, 2, false).allBelowThreshold)
        assertTrue(selectDropRates(police, 7, false).rows.isEmpty(), "[1,8] in the index does not assert a Q7 rate")
        assertEquals("0%", selectDropRates(police, 8, true).rows.last().rate.displayPercent)
    }

    @Test fun allTinyIncludesTheFiveHighestOfThisQualityEvenWhenAnotherQualityHasCommonDrops() {
        val common = rows("警探").first()
        val tiny = listOf("0", "0.001", "0.004", "0.003", "0", "0.002", "0.004").mapIndexed { i, rate ->
            common.copy(source = "来源$i", quality = 8, percent = BigDecimal(rate))
        }
        val result = selectDropRates(tiny + common, 8, false)
        assertTrue(result.allBelowThreshold)
        assertEquals(7, result.total)
        assertEquals(listOf("来源2", "来源6", "来源3", "来源5", "来源1"), result.rows.map { it.rate.source })
        assertEquals(7, selectDropRates(tiny + common, 8, true).rows.size)
    }

    @Test fun rejectsMalformedOrMisdirectedRevisionsAndTruncatedShards() {
        val title = dropRateShardTitle(7, LEGACY)
        val raw = fixture(7)
        assertEquals(raw, Parser.content(envelope(title, raw), title))
        assertNull(Parser.content(envelope(dropRateShardTitle(0, LEGACY), raw), title))
        assertNull(Parser.content("<html>blocked</html>", title))
        assertNull(Parser.content("""{"query":{"pages":[{"title":"$title","missing":true}]}}""", title))
        val key = index.getValue("切割器")
        for (broken in listOf(fixture(6), "{}", """{"切割器":[],"巧克力":[]}""", raw.replace("巧克力", "其他"),
            raw.replace("0.936", "null"), raw.replace("0.936", "\"0.936\""), raw.replace("0.936", "100.01"),
            raw.replace("0.936", "-1"), raw.replace("\"rate\"", "\"weight\""), raw.replace("\"掉落池\"", "\"\""))) {
            assertNull(Parser.shard(broken, key, LEGACY))
        }
        assertNull(Parser.index(manifest.replace(":7", ":8")))
        assertNull(Parser.index(manifest.replace("[1,8]", "[8,1]")))
        val unclassified = assertNotNull(Parser.shard(raw.replace("\"q\":3", "\"q\":null"), key, LEGACY)).getValue("切割器")
        assertTrue(selectDropRates(unclassified, 3, true).rows.isEmpty())
        assertEquals(7, selectDropRates(unclassified, null, true).total)
    }

    private fun envelope(title: String, text: String): String = buildJsonObject {
        putJsonObject("query") { putJsonArray("pages") { addJsonObject {
            put("title", title)
            putJsonArray("revisions") { addJsonObject { putJsonObject("slots") { putJsonObject("main") { put("content", text) } } } }
        } } }
    }.toString()

    private inner class Store : DropRateDirectory {
        val seven = dropRateShardTitle(7, BASE)
        val six = dropRateShardTitle(6, BASE)
        val live = mutableMapOf(baseIndex.title to manifest, seven to fixture(7, BASE), six to fixture(6, BASE))
        val disk = mutableMapOf<String, Pair<Long, String>>()
        val requests = mutableListOf<String>()
        val reads = mutableListOf<String>()
        var clock = 1000L
        val bindings = mutableMapOf<String, String>()
        override suspend fun readBindings(key: String) = bindings[key]
        override suspend fun reserveBindings(key: String): suspend (String) -> Unit = { bindings[key] = it }
        fun api(difficulty: DropDifficulty = BASE) = ExtractionDropRateApi(difficulty, this, { clock }) { file, cacheOnly, _, valid ->
            reads += file.cacheKey
            fun cached() = disk[file.cacheKey]?.let { (at, raw) -> OfflineCache.CacheResult(raw, true, clock - at) }
            if (cacheOnly) cached() else fetchValidatedCachePayload(online = true,
                network = { requests += file.title; live[file.title]?.let { envelope(file.title, it) } }, read = { cached() },
                publish = { disk[file.cacheKey] = clock to it }, validate = valid)
        }
    }

    @Test fun baseAndLegacyKeepSeparatePhysicalKeysAndSameTierFallbackAge() = runBlocking { with(Store()) {
        val name = "切割器"
        val shard = index.getValue(name)
        val legacyIndex = dropRateIndexPage(LEGACY)
        val legacyShard = shard.page(LEGACY)
        val legacyBindings = "extraction_drop_rate_verified_v1"
        assertEquals("extraction_drop_rate_v1:MediaWiki:弦溯战线掉落反向索引.json", legacyIndex.cacheKey)
        assertEquals("extraction_drop_rate_v1:shard:7:d3057d125b318f5ff931b62a454deb330458ea972cbf232eaf72027c452f49bb",
            legacyShard.cacheKey)
        assertEquals(legacyBindings, dropRateBindingKey(LEGACY))
        assertEquals(legacyIndex.title, baseIndex.title)
        assertEquals(legacyShard.title, shard.page(BASE).title)
        assertEquals(4, DropDifficulty.entries.map { dropRateIndexPage(it).cacheKey }.toSet().size)
        assertEquals(4, DropDifficulty.entries.map { shard.page(it).cacheKey }.toSet().size)
        assertEquals(4, DropDifficulty.entries.map(::dropRateBindingKey).toSet().size)
        assertSame(extractionDropRateApi(BASE), extractionDropRateApi(BASE))
        assertNotSame(extractionDropRateApi(LEGACY), extractionDropRateApi(BASE))

        disk[legacyIndex.cacheKey] = 800L to envelope(legacyIndex.title, manifest)
        disk[legacyShard.cacheKey] = 900L to envelope(legacyShard.title, fixture(7))
        val legacyBinding = """[{"number":7,"names":["巧克力","切割器"],"indexTime":120}]"""
        bindings[legacyBindings] = legacyBinding
        val legacy = assertIs<ApiResult.Success<List<DropRate>>>(api(LEGACY).fetch(name, forceRefresh = true))
        assertTrue(legacy.isOffline)
        assertEquals(880L, legacy.cacheAgeMs)
        assertEquals(rows(name), legacy.value)
        assertTrue(requests.isEmpty())

        val base = api(BASE)
        assertIs<ApiResult.Error>(base.fetch(name, cacheOnly = true))
        live[seven] = fixture(7) // Same title and names, but a pre-split payload is not 基点.
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(base.fetch(name)).kind)
        assertEquals(listOf(baseIndex.title, seven), requests)
        assertFalse(shard.page(BASE).cacheKey in disk)
        assertFalse(dropRateBindingKey(BASE) in bindings)

        clock += 25
        live[seven] = fixture(7, BASE)
        assertEquals(rows(name, BASE), assertIs<ApiResult.Success<List<DropRate>>>(base.fetch(name)).value)
        disk.remove(baseIndex.cacheKey)
        disk.remove(legacyIndex.cacheKey)
        clock += 15
        val cachedBase = assertIs<ApiResult.Success<List<DropRate>>>(api(BASE).fetch(name, cacheOnly = true))
        assertTrue(cachedBase.isOffline)
        assertEquals(40L, cachedBase.cacheAgeMs) // The index was verified before the raw shard.
        assertEquals(rows(name, BASE), cachedBase.value)
        val cachedLegacy = assertIs<ApiResult.Success<List<DropRate>>>(api(LEGACY).fetch(name, cacheOnly = true))
        assertEquals(920L, cachedLegacy.cacheAgeMs)
        assertEquals(rows(name), cachedLegacy.value)
        assertEquals(legacyBinding, bindings[legacyBindings])
        disk[legacyShard.cacheKey] = clock to envelope(legacyShard.title, fixture(7, BASE))
        assertIs<ApiResult.Error>(api(LEGACY).fetch(name, cacheOnly = true))

        val riseIndex = dropRateIndexPage(RISE)
        val riseShard = shard.page(RISE)
        live[riseIndex.title] = manifest
        live[riseShard.title] = fixture(7, PEAK)
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(api(RISE).fetch(name)).kind)
        assertFalse(riseShard.cacheKey in disk)
        assertFalse(dropRateBindingKey(RISE) in bindings)
        assertEquals(listOf(baseIndex.title, seven, seven, riseIndex.title, riseShard.title), requests)
    } }

    @Test fun splitRatesRankAndFilterExactDecimalsAndOnlyLabelExplicitExclusivity() {
        val key = DropRateShard(0, setOf("样本"))
        val raw = """{"样本":[
            {"src":"较低","type":"容器","q":1,"rate":0.0049999999999998,"pool":"升变","ex":1},
            {"src":"较高","type":"容器","q":1,"rate":0.0050000000000002,"pool":"升变"},
            {"src":"极低","type":"容器","q":1,"rate":6.9000000276e-6,"pool":"升变","ex":0},
            {"src":"零","type":"容器","q":1,"rate":0,"pool":"升变","ex":"1"},
            {"src":"普通","type":"容器","q":1,"rate":5.293974310587949,"pool":"升变","ex":0}
        ]}"""
        val rise = assertNotNull(Parser.shard(raw, key, RISE)).getValue("样本")
        assertEquals(BigDecimal("0.0049999999999998"), rise[0].percent)
        assertEquals(BigDecimal("0.0050000000000002"), rise[1].percent)
        assertEquals(listOf("升变新增", null, null, null, null), rise.map { it.exclusiveLabel })
        assertEquals(listOf("危峰新增", null, null, null, null),
            assertNotNull(Parser.shard(raw.replace("升变", "危峰"), key, PEAK)).getValue("样本").map { it.exclusiveLabel })
        val ranked = selectDropRates(rise, 1, true).rows.map { it.rate }
        assertEquals(listOf("普通", "较高", "较低", "极低", "零"), ranked.map { it.source })
        assertEquals(listOf("5.294%", "0.005%", "0.005%", "<0.001%", "0%"), ranked.map { it.displayPercent })
        assertEquals(ranked.take(2), selectDropRates(rise, 1, false).rows.map { it.rate })
        assertNull(Parser.shard(raw.replace(",\"pool\":\"升变\"", ""), key, RISE))
        assertNull(Parser.shard(raw.replace("\"pool\":\"升变\",\"ex\":0", "\"pool\":\"危峰\",\"ex\":0"), key, RISE))
    }

    @Test fun combinedPlainLabelsNeverMixLegendaryAndRareRates() {
        val item = ExtractionDropItem("雨晦", "臻藏", null)
        val legendary = item.copy(qualityLabel = "传说", qualityCode = 5)
        val records = listOf(5, 8).map { code -> DropRate("装备箱", "容器", code, "危峰", BigDecimal.ONE) }

        assertEquals(8, ratedQuality(item, listOf(item, legendary), records))
        assertEquals(5, ratedQuality(legendary, listOf(item, legendary), records))
        assertNull(ratedQuality(item, listOf(item), records))
        assertNull(ratedQuality(item, listOf(item, legendary), records.take(1)))
        val supply = item.copy(name = "香水")
        assertEquals(5, ratedQuality(supply, listOf(supply, legendary), records.take(1)))
        assertEquals(item, resolveDropItem(listOf(item, legendary), item.name, "Q8 臻藏"))
        assertEquals(legendary, resolveDropItem(listOf(item, legendary), item.name, "Q5 传说"))
        assertEquals(legendary, resolveDropItem(listOf(item, legendary), item.name, "Q5 臻藏"))
        assertEquals(supply, resolveDropItem(listOf(supply, legendary), supply.name, "Q5 臻藏"))
    }

    @Test fun loadsOnlySelectedShardReusesSiblingsAndPreservesGoodDiskOnFailedRefresh() = runBlocking { with(Store()) {
        val api = api()
        assertIs<ApiResult.Error>(api.fetch("切割器", cacheOnly = true))
        assertTrue(requests.isEmpty())
        assertEquals(rows("切割器", BASE), assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("切割器")).value)
        assertEquals(listOf(baseIndex.title, seven), requests)
        assertEquals(rows("巧克力", BASE), assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("巧克力")).value)
        assertTrue(assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("未收录")).value.isEmpty())
        assertEquals(2, requests.size)

        val shardKey = disk.keys.single { it != baseIndex.cacheKey }
        val good = disk.getValue(shardKey)
        live[seven] = "{}"
        clock += 42
        val offline = assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("切割器", forceRefresh = true))
        assertTrue(offline.isOffline); assertEquals(42L, offline.cacheAgeMs); assertEquals(rows("切割器", BASE), offline.value)
        assertEquals(good, disk[shardKey])
        clock += 3
        val reopened = assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("巧克力"))
        assertTrue(reopened.isOffline); assertEquals(45L, reopened.cacheAgeMs)
        live[six] = "{}"
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(api.fetch("警探")).kind)
        live[six] = fixture(6, BASE)
        assertFalse(assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("警探")).isOffline)
        assertEquals(listOf(baseIndex.title, seven, baseIndex.title, seven, seven, six, six), requests)
        assertTrue(assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("警探", cacheOnly = true)).isOffline)
        assertEquals(7, requests.size)
        live[seven] = fixture(7, BASE).replace("0.936", "0.937")
        assertFalse(assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("巧克力")).isOffline)
        val sibling = assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("切割器"))
        assertFalse(sibling.isOffline); assertEquals("0.937%", sibling.value.first().displayPercent)
        assertEquals(8, requests.size) // Recovered shard is shared again.
    } }

    @Test fun changedOrMissingIndexKeepsOnlyPreviouslyVerifiedMembersAcrossRestarts() = runBlocking { with(Store()) {
        val api = api()
        assertIs<ApiResult.Success<*>>(api.fetch("切割器"))
        clock += 400
        live[baseIndex.title] = manifest.replace("\"切割器\":7", "\"切割器\":6,\"新物品\":7")
        live.remove(six) // Cutover incomplete: the old item has moved, the new one has never been validated.
        fun checkOld(name: String, value: ApiResult<List<DropRate>>) {
            val old = assertIs<ApiResult.Success<List<DropRate>>>(value)
            assertEquals(rows(name, BASE), old.value); assertTrue(old.isOffline); assertEquals(clock - 1000L, old.cacheAgeMs)
        }
        checkOld("切割器", api.fetch("切割器", forceRefresh = true))
        val cold = api()
        checkOld("巧克力", cold.fetch("巧克力", cacheOnly = true)) // Same number, changed name set.
        checkOld("切割器", cold.fetch("切割器", cacheOnly = true)) // Different number.
        assertIs<ApiResult.Error>(cold.fetch("新物品"))
        live.clear(); disk.remove(baseIndex.cacheKey); clock += 200
        checkOld("切割器", cold.fetch("切割器", forceRefresh = true)) // No usable manifest at all.
        checkOld("巧克力", api().fetch("巧克力", cacheOnly = true))
        assertIs<ApiResult.Error>(cold.fetch("新物品", cacheOnly = true))
        Unit
    } }

    @Test fun overlappingHistorySkipsUnreadableBindingsAndDoesNotRetryTheActiveShard() = runBlocking { with(Store()) {
        val api = api()
        val name = "切割器"
        assertIs<ApiResult.Success<*>>(api.fetch(name))
        val shard = index.getValue(name)
        val olderKey = shard.page(BASE).cacheKey
        val middle = dropRateShardTitle(5, BASE)
        val newest = dropRateShardTitle(4, BASE)
        for ((part, title) in listOf(5 to middle, 4 to newest)) {
            clock += 100
            live[baseIndex.title] = manifest.replace(":7", ":$part")
            live[title] = fixture(7, BASE).replace("0.936", "0.93$part")
            assertFalse(assertIs<ApiResult.Success<*>>(api.fetch(name, forceRefresh = true)).isOffline)
        }
        val middleKey = shard.copy(number = 5).page(BASE).cacheKey
        val newestKey = shard.copy(number = 4).page(BASE).cacheKey
        val savedIndex = disk.remove(baseIndex.cacheKey)!!
        clock += 42
        val requestCount = requests.size
        val cachedNewest = assertIs<ApiResult.Success<List<DropRate>>>(api().fetch(name, cacheOnly = true))
        assertTrue(cachedNewest.isOffline)
        assertEquals("0.934%", cachedNewest.value.first().displayPercent)
        assertEquals(42L, cachedNewest.cacheAgeMs)

        disk[newestKey] = clock to envelope(newest, "{}")
        disk.remove(middleKey)
        reads.clear()
        val old = assertIs<ApiResult.Success<List<DropRate>>>(api().fetch(name, cacheOnly = true))
        assertTrue(old.isOffline)
        assertEquals(rows(name, BASE), old.value)
        assertEquals(242L, old.cacheAgeMs)
        assertEquals(listOf(baseIndex.cacheKey, newestKey, middleKey, olderKey), reads)
        assertEquals(requestCount, requests.size)

        disk[baseIndex.cacheKey] = savedIndex
        live.remove(newest)
        reads.clear()
        assertEquals(old, api().fetch(name, forceRefresh = true))
        assertEquals(listOf(baseIndex.cacheKey, newestKey, middleKey, olderKey), reads)
        assertEquals(listOf(baseIndex.title, newest), requests.drop(requestCount))
    } }

    @Test fun cancelledSelectedShardIsRetryableAndDoesNotRequestAnotherShard() = runBlocking {
        var attempts = 0
        val api = ExtractionDropRateApi(BASE, Store()) { (title), _, _, _ ->
            val content = when (title) {
                baseIndex.title -> manifest
                dropRateShardTitle(7, BASE) -> { if (++attempts == 1) throw CancellationException("left item"); fixture(7, BASE) }
                else -> error("Unexpected shard $title")
            }
            OfflineCache.CacheResult(envelope(title, content), false, 0)
        }
        assertFailsWith<CancellationException> { api.fetch("切割器") }
        assertEquals(rows("巧克力", BASE), assertIs<ApiResult.Success<List<DropRate>>>(api.fetch("巧克力")).value)
        assertEquals(2, attempts)
    }

    @Test fun newItemOpensRatesAndBackRestoresOriginalCandidateExploration() {
        val first = DropNavigation().openItem(ExtractionDropItem("切割器", "Q3 卓越", 3)).showItemRates(false)
        val detail = first.openContainer("container:1", "切割器", "Q3 卓越")
        val second = detail.openItem(ExtractionDropItem("警探", "Q8 特殊", 8))
        assertTrue(second.current.showItemRates)
        assertEquals(first, second.back().back())
        assertFalse(second.back().current.showItemRates)
        assertEquals(first.history.size, first.showItemRates(true).history.size)
    }

    @Test fun december4SplitSnapshotMatchesAllShardsToTheirOwnIndexes() {
        val directory = System.getenv("WIKI_DEC04_SPLIT_DIR")?.let(::File)
        val captures = listOf(Triple(BASE, 302, 8958), Triple(RISE, 355, 10816), Triple(PEAK, 356, 10767))
        assumeTrue("Set WIKI_DEC04_SPLIT_DIR to the three full December 4 rate captures", directory != null &&
            captures.all { (difficulty) -> File(directory, "${difficulty.key}-rates.json").isFile })

        for ((difficulty, nameCount, rowCount) in captures) {
            val file = File(directory!!, "${difficulty.key}-rates.json")
            val pages = SharedJson.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
                .getValue("query").jsonObject.getValue("pages").jsonArray
            val byTitle = pages.associate { item ->
                val page = item.jsonObject
                page.getValue("title").jsonPrimitive.content to page
            }
            fun content(title: String) = assertNotNull(Parser.content(buildJsonObject {
                putJsonObject("query") { put("pages", JsonArray(listOf(byTitle.getValue(title)))) }
            }.toString(), title))

            val assignments = assertNotNull(Parser.index(content(dropRateIndexPage(difficulty).title)))
            assertEquals(nameCount, assignments.size)
            val shards = assignments.values.distinctBy { it.number }.sortedBy { it.number }
            assertEquals((0..7).toList(), shards.map { it.number })
            var total = 0
            val rateIdentities = mutableSetOf<Pair<String, Int?>>()
            for (key in shards) {
                val content = content(key.page(difficulty).title)
                val rows = assertNotNull(Parser.shard(content, key, difficulty))
                val rawRows = SharedJson.parseToJsonElement(content).jsonObject
                for ((name, rates) in rows) {
                    total += rates.size
                    rates.mapTo(rateIdentities) { name to it.quality }
                    val expected = rawRows.getValue(name).jsonArray.map { it.jsonObject }
                    assertEquals(expected.map { it.getValue("rate").jsonPrimitive.content.toBigDecimal() }, rates.map { it.percent })
                    assertEquals(expected.map { raw -> difficulty.exclusiveLabel?.takeIf { raw["ex"]?.jsonPrimitive?.intOrNull == 1 } },
                        rates.map { it.exclusiveLabel })
                }
            }
            assertEquals(rowCount, total)
            val tableFile = when (difficulty) {
                BASE -> "base-table.json"
                RISE -> "elevated-table.json"
                PEAK -> "danger-table.json"
                LEGACY -> error("Expected current difficulty")
            }
            val html = SharedJson.parseToJsonElement(File(directory, tableFile).readText()).jsonObject
                .getValue("parse").jsonObject.getValue("text").jsonPrimitive.content
            val table = ExtractionContainerParser.parseResult(html, difficulty)
            assertTrue(table.canCache, table.issues.toString())
            assertEquals(rateIdentities, buildDropLookup(table.entries).keys.map { it.name to it.qualityCode }.toSet())
        }
    }

    @Test fun currentSnapshotMatchesEveryNativeItemQualityAndAllTwelveBossStageNames() {
        val directory = System.getenv("EXTRACTION_RATES_NOV24_DIR")
        assumeTrue("Set EXTRACTION_RATES_NOV24_DIR to the local November 24 snapshot", !directory.isNullOrBlank())
        fun read(file: String) = File(directory!!, file).readText(Charsets.UTF_8)
        val current = assertNotNull(Parser.index(read("index.json")))
        assertEquals(360, current.size)
        val shards = current.values.distinctBy { it.number }.sortedBy { it.number }
        assertEquals((0..7).toList(), shards.map { it.number })
        val all = shards.flatMap { part ->
            val raw = read("${part.number}.json")
            val parsed = assertNotNull(Parser.shard(raw, part, LEGACY))
            val json = SharedJson.parseToJsonElement(raw).jsonObject
            parsed.forEach { (name, rows) ->
                val expected = json.getValue(name).jsonArray.map { it.jsonObject }
                assertEquals(expected.map { it.getValue("rate").jsonPrimitive.content.toBigDecimal() }, rows.map { it.percent })
                assertTrue(rows.zipWithNext().all { (a, b) -> a.percent >= b.percent }, name)
                rows.groupBy { it.quality }.forEach { (q, group) ->
                    assertEquals(group, selectDropRates(rows, q, true).rows.map { it.rate })
                }
            }
            parsed.toList()
        }.toMap()
        val rows = all.values.flatten()
        assertEquals(13_779, rows.size)
        assertEquals(5_892, rows.count { it.percent < BigDecimal("0.005") })
        assertEquals(557, rows.count { it.percent.compareTo(BigDecimal("0.005")) == 0 })
        val cores = rows.filter { it.type == "Boss阶段" }.groupingBy { it.source }.eachCount()
        val names = (1..6).flatMap { n -> listOf("基点", "升变").map { "晶骸核心（阶段 $n·$it）" } }
        assertEquals(names.associateWith { 166 }, cores)
        assertEquals("0.936%", all.getValue("切割器").first().displayPercent)
        val containerTable = ExtractionContainerParser.parseResult(read("table.html"))
        assertTrue(containerTable.canCache, containerTable.issues.toString())
        val native = buildDropLookup(containerTable.entries).keys.map { it.name to it.qualityCode }.toSet()
        assertEquals(528, native.size)
        assertEquals(native, all.flatMap { (name, rates) -> rates.map { name to it.quality } }.toSet())
        val paper = selectDropRates(all.getValue("纸飞机"), 4, false)
        assertEquals(12, paper.total); assertEquals(5, paper.rows.size)
        assertTrue(paper.rows.all { it.rate.percent.signum() == 0 })
    }
}
