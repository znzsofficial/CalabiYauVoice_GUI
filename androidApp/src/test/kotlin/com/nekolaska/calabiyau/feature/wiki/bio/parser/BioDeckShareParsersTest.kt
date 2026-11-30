package com.nekolaska.calabiyau.feature.wiki.bio.parser

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.fetchValidatedCachePayload
import com.nekolaska.calabiyau.feature.wiki.bio.api.BioDeckShareApi
import com.nekolaska.calabiyau.feature.wiki.bio.model.DeckCardOption
import com.nekolaska.calabiyau.feature.wiki.bio.source.BioDeckShareRemoteSource
import data.ApiResult
import data.ErrorKind
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BioDeckShareParsersTest {

    @Test
    fun officialIndexUsesTheMatchingPageAndAcceptsLegacyPreAndNumericStrings() = runBlocking {
        val body = indexResponse(pageEntry("MediaWiki:Unrelated.json", "{}"), pageEntry(officialTitle,
            "<PRE class='old'>\n$validTable\n</PRE>"))
        val result = assertIs<ApiResult.Success<Map<String, List<DeckCardOption>>>>(
            BioDeckShareApi.loadIndex(true) { url, key, force, accept ->
                assertContains(url, "ZombieCardList.json")
                assertEquals("bio_deck_card_map", key)
                assertTrue(force)
                assertTrue(accept(body))
                OfflineCache.CacheResult(body, false, 0)
            })
        val cards = result.value.getValue("超弦体")
        assertEquals(listOf("火力全开", "护盾"), cards.map { it.name }) // Named cards only; the reserved bit was validated.
        assertEquals(listOf("101", "102"), cards.map { it.cardId })
        assertTrue(cards[0].isDefault)
        assertEquals(4095, cards[0].index)
        assertFalse(cards[1].isDefault)
        assertEquals(2, cards[1].index)
        assertEquals(4095, result.value.getValue("晶源体").single().index) // Same bit is allowed in a different faction.
        val pc = BioCardParsers.parsePcCards(checkNotNull(javaClass.getResource("/fixtures/bio/steal_pc.html"))
            .readText(Charsets.UTF_8), emptyMap()).single()
        val completed = BioDeckShareParsers.completeFromPcCatalog(result.value, listOf(pc.copy(cardId = "103")))
        assertEquals(result.value, completed) // The reserved ID is also protected on the full API parse path.
    }

    @Test
    fun invalidOfficialIndexCannotReplaceGoodDiskOrSucceedWithoutIt() = runBlocking {
        val good = indexResponse(pageEntry(officialTitle, validTable))
        val badTables = listOf(
            validTable.replace("晶源体", "其他"),
            validTable.replace("[{\"name\":\"晶体\",\"cardid\":201,\"index\":4095}]", "[]"),
            validTable.replace("{\"name\":\"护盾\",\"cardid\":102,\"index\":2}", "null"),
            validTable.replace(",\"index\":2}", "}"),
            validTable.replace(",\"index\":3}", "}"),
            validTable.replace("\"name\":\"护盾\",", ""),
            validTable.replace("\"cardid\":102", "\"cardid\":\"  \""),
            validTable.replace("\"cardid\":102", "\"cardid\":\"102,103\""),
            validTable.replace("\"cardid\":102", "\"cardid\":101"),
            validTable.replace("\"cardid\":201", "\"cardid\":103"),
            validTable.replace("\"index\":3", "\"index\":4095")
        ) + listOf("null", "\"\"", "\"bad\"", "1.5", "-1", "4096", "999999999999", "{}", "true").map { bad ->
            validTable.replace("\"index\":2}", "\"index\":$bad}")
        }
        val badBodies = badTables.map { indexResponse(pageEntry(officialTitle, it)) } + listOf(
            indexResponse(pageEntry("MediaWiki:Unrelated.json", validTable)),
            indexResponse(pageEntry(officialTitle, validTable, "\"missing\":\"\",")),
            indexResponse(pageEntry(officialTitle, validTable), pageEntry(officialTitle, validTable))
        )

        for (body in badBodies) {
            var disk = good
            val result = assertIs<ApiResult.Success<Map<String, List<DeckCardOption>>>>(
                BioDeckShareApi.loadIndex(true) { _, _, _, accept ->
                    fetchValidatedCachePayload(true, { body }, { OfflineCache.CacheResult(disk, true, 42) }, { disk = it }, accept)
                })
            assertTrue(result.isOffline, body)
            assertEquals(42L, result.cacheAgeMs)
            assertEquals(good, disk)
            val error = assertIs<ApiResult.Error>(BioDeckShareApi.loadIndex(true) { _, _, _, accept ->
                body.takeIf(accept)?.let { OfflineCache.CacheResult(it, false, 0) }
            })
            assertEquals(ErrorKind.PARSE, error.kind, body)
        }
    }

    @Test
    fun rejectedIndexIsAParseErrorForBothReadersOfOneFlight() = runBlocking {
        withContext(Dispatchers.IO) {
            val networkCalls = AtomicInteger()
            val response = CompletableDeferred<String?>()
            val bad = indexResponse(pageEntry(officialTitle, validTable.replace(",\"index\":2}", "}")))
            suspend fun load() = BioDeckShareApi.loadIndex(true) { _, key, force, accept ->
                BioDeckShareRemoteSource.fetchIndexWithCache("${key}_shared_rejection_test", force, accept) {
                    networkCalls.incrementAndGet()
                    response.await()
                }
            }

            val owner = async(start = CoroutineStart.UNDISPATCHED) { load() }
            val follower = async(start = CoroutineStart.UNDISPATCHED) { load() }
            response.complete(bad)
            assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(owner.await()).kind)
            assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(follower.await()).kind)
            assertEquals(1, networkCalls.get())
        }
    }

    /** 真实页面（2026-09-21 抓取）的分享串格式：`提示语｜卡组名｜分享码**` */
    @Test
    fun parsesRealPageShareInput() {
        val raw = "谁还没玩过这套？复制代码后点击创建卡组即可生成｜人类核爆｜MDAwQnwwMDAyfDEwQUYxNEEyMDg0MEI4MEE2RkQ1NDNFMUU=**"
        assertEquals("人类核爆", BioDeckShareCodecs.extractDeckNameFromShareInput(raw))
        assertEquals("MDAwQnwwMDAyfDEwQUYxNEEyMDg0MEI4MEE2RkQ1NDNFMUU=", BioDeckShareCodecs.extractActualShareCode(raw))
        // 纯码粘贴（无分隔符）原样返回
        val bare = "MDAwQnwwMDAyfDEwQUYxNEEyMDg0MEI4MEE2RkQ1NDNFMUU="
        assertEquals(bare, BioDeckShareCodecs.extractActualShareCode(bare))
    }

    /** 真实页面分享ID单元格的实际形态：完整串/纯码/垃圾文本/空白/按钮脚本 */
    @Test
    fun parsesDeckTablesAcrossShareIdVariants() {
        val html = """
        <div class="mw-parser-output">
        <h2><span class="mw-headline">超弦体卡组</span></h2>
        <table class="klbqtable">
          <tr><th colspan="2"><center><b>(喵喵喵)人类核爆</b></center></th></tr>
          <tr><th>分享作者</th><td>繁华云梦</td></tr>
          <tr><th>分享ID</th><td><pre>谁还没玩过这套？复制代码后点击创建卡组即可生成｜人类核爆｜MDAwQnwwMDAyfDEwQUYxNEEyMDg0MEI4MEE2RkQ1NDNFMUU=**</pre></td></tr>
        </table>
        <table class="klbqtable">
          <tr><th colspan="2"><center><b>纯码卡组</b></center></th></tr>
          <tr><th>分享ID</th><td><pre>MDAwQnwwMDAzfDYwMzA5QzI4Njg3ODIxMkYwOERFMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=**</pre></td></tr>
        </table>
        <table class="klbqtable">
          <tr><th colspan="2"><center><b>垃圾文本卡组</b></center></th></tr>
          <tr><th>分享ID</th><td><pre>看不懂</pre></td></tr>
        </table>
        <table class="klbqtable">
          <tr><th colspan="2"><center><b>空白卡组</b></center></th></tr>
          <tr><th>分享ID</th><td></td></tr>
        </table>
        <table class="klbqtable">
          <tr><th colspan="2"><center><b>按钮卡组</b></center></th></tr>
          <tr><th>分享ID</th><td><script>(function() { var cardIdsParam = "10251008,10251009"; })();</script></td></tr>
        </table>
        </div>
        """.trimIndent()

        val decks = BioCardParsers.parseDecks(html, emptyMap())
        val byTitle = decks.associateBy { it.title }
        assertEquals(
            "MDAwQnwwMDAyfDEwQUYxNEEyMDg0MEI4MEE2RkQ1NDNFMUU=**",
            byTitle.getValue("(喵喵喵)人类核爆").shareId
        )
        // 纯码（缺提示语和卡组名）仍能取到码
        assertTrue(byTitle.getValue("纯码卡组").shareId.startsWith("MDAwQnww"), byTitle.getValue("纯码卡组").shareId)
        // 垃圾文本与空白不得产出假分享码
        assertEquals("", byTitle.getValue("垃圾文本卡组").shareId)
        assertEquals("", byTitle.getValue("空白卡组").shareId)
        // 按钮脚本形态：无静态码，回落到空（动态重建走 extractShareIdFromDynamicScript）
        assertEquals("", byTitle.getValue("按钮卡组").shareId)
    }

    @Test
    fun missingOrInvalidStaticShareCodeStaysEmptyEvenWhenDeckCardsAreKnown() {
        val payloadGarbage = Base64.getEncoder().encodeToString("not-deck-payload".toByteArray())
        for (cell in listOf("", "ThisIsNotADeckCode", payloadGarbage, "复制分享码")) {
            assertEquals("", parseShareCell(cell).shareId)
        }
        // A missing share-ID row is also valid content, not a request to manufacture a code.
        val html = """<div class="mw-parser-output"><table class="klbqtable">
            <tr><th colspan="2">无分享码卡组</th></tr>
            <tr><th>卡牌</th><td><span class="card-name">已知卡牌</span></td></tr>
            </table></div>"""
        val deck = BioCardParsers.parseDecks(html, fakeIndexes).single()
        assertEquals("", deck.shareId)
        assertEquals(listOf("已知卡牌"), deck.cardNames)
    }

    @Test
    fun staticShareUsesTheSameProtocolValidationAndPaddingAsImport() {
        val code = BioDeckShareCodecs.encodeShareCode(listOf(1, 4), "超弦体")
        assertEquals(code, parseShareCell("提示｜示例｜${code.removeSuffix("**").trimEnd('=')}**").shareId)
        for (payload in listOf("000A|0002|1", "000B|0009|1", "000B|0002|-1", "000B|0002|1|extra")) {
            val invalid = Base64.getEncoder().encodeToString(payload.toByteArray())
            assertEquals("", parseShareCell(invalid).shareId)
        }
    }

    @Test
    fun dynamicShareReconstructsOnlyExplicitFullyKnownIds() {
        val deck = parseShareCell("""<script>var cardIdsParam = "a,b";</script>""")
        assertEquals(BioDeckShareCodecs.encodeShareCode(listOf(1, 4), "超弦体"), deck.shareId)

        // Pick the explicitly supplied faction's map, not the surrounding heading's map.
        val crystal = parseShareCell("""<script>const cardIdsParam = 'c'; let factionParam = '晶源体';</script>""")
        assertEquals(BioDeckShareCodecs.encodeShareCode(listOf(8), "晶源体"), crystal.shareId)
        for (ids in listOf("", "unknown", "a,unknown", "a,", ",a", "a,,b")) {
            assertEquals("", parseShareCell("""<script>var cardIdsParam = "$ids";</script>""").shareId, ids)
        }
        assertEquals("", parseShareCell("""<script>var cardIdsParam = "a"; var factionParam = "晶源体";</script>""").shareId)
        assertEquals("", parseShareCell("""<script>var factionParam = "超弦体";</script>""").shareId)
        assertEquals("", parseShareCell("""<script>var cardIdsParam = "a";</script>""", emptyMap()).shareId)
        assertEquals("", parseShareCell("""<script>var cardIdsParam = "a";</script>""", mapOf("超弦体" to mapOf("a" to -1))).shareId)
        assertEquals("", parseShareCell("""<script>var cardIdsParam = "a,b";</script>""", mapOf("超弦体" to mapOf("a" to 1, "b" to 1))).shareId)
    }

    @Test
    fun dynamicParametersAreNotCombinedFromUnrelatedScriptElements() {
        val deck = parseShareCell("""<script>var cardIdsParam = "c";</script><script>var factionParam = "晶源体";</script>""")
        assertEquals("", deck.shareId)
    }

    @Test
    fun submissionSelectionDoesNotDropUnknownIdsOrCollidingIndexes() {
        val a = DeckCardOption("甲", "a", "精致", false, 1)
        val b = DeckCardOption("乙", "b", "精致", false, 2)
        assertEquals(listOf(a, b), BioDeckShareParsers.resolveSelectedCards(listOf("a", "b", "a"), listOf(a, b)))
        assertFailsWith<IllegalArgumentException> { BioDeckShareParsers.resolveSelectedCards(emptyList(), listOf(a)) }
        assertFailsWith<IllegalArgumentException> { BioDeckShareParsers.resolveSelectedCards(listOf("a", "missing"), listOf(a)) }
        assertFailsWith<IllegalArgumentException> { BioDeckShareParsers.resolveSelectedCards(listOf("a", "b"), listOf(a, b.copy(index = 1))) }
    }

    private val fakeIndexes = mapOf("超弦体" to mapOf("a" to 1, "b" to 4), "晶源体" to mapOf("c" to 8))
    private val officialTitle = "MediaWiki:ZombieCardList.json"
    private val validTable = """{
        "超弦体":[{"name":"火力全开","cardid":"101","quality":"4","default":"true","index":"4095"},
            {"name":"护盾","cardid":102,"index":2},{"name":"","cardid":103,"index":3}],
        "晶源体":[{"name":"晶体","cardid":201,"index":4095}]
    }""".trimIndent()

    private fun pageEntry(title: String, table: String, extra: String = "") =
        """{$extra"title":${JsonPrimitive(title)},"revisions":[{"slots":{"main":{"*":${JsonPrimitive(table)}}}}]}"""

    private fun indexResponse(vararg pages: String) =
        """{"query":{"pages":{${pages.mapIndexed { index, page -> "\"${index + 1}\":$page" }.joinToString()}}}}"""

    private fun parseShareCell(cell: String, indexes: Map<String, Map<String, Int>> = fakeIndexes) =
        BioCardParsers.parseDecks(
            """<div class="mw-parser-output"><h2><span class="mw-headline">超弦体卡组</span></h2>
            <table class="klbqtable"><tr><th colspan="2">测试卡组</th></tr>
            <tr><th>分享ID</th><td>$cell</td></tr>
            <tr><th>卡牌</th><td><span class="card-name">已知卡牌</span></td></tr>
            </table></div>""", indexes
        ).single()
}
