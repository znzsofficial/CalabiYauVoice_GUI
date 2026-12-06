package com.nekolaska.calabiyau.feature.wiki.balance.parser

import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BalanceDataParsersTest {

    @Test
    fun buildsPayloadAndParsesSettings() {
        val payload = BalanceDataParsers.buildBalancePayload(
            chartId = "1",
            ideToken = "token",
            modeCode = "boom",
            mapCode = "404",
            rankCodes = listOf("gold", "diamond"),
            season1Code = "s1",
            season2Code = "s2"
        )
        assertTrue(payload.contains("\"mode\":\"boom\""))
        assertTrue(payload.contains("\"rank\":[\"gold\",\"diamond\"]"))

        val settings = BalanceDataParsers.parseSettings(
            """
            {
              "code": 0,
              "data": {
                "value": {
                  "setting": {
                    "mode": [{"content": "{\"code\":\"boom\",\"name\":\"爆破\"}"}],
                    "map": [{"content": "{\"code\":\"404\",\"name\":\"404基地\"}"}],
                    "rank": [{"content": "{\"code\":\"gold\",\"name\":\"黄金\"}"}],
                    "season": [{"content": "{\"code\":\"s1\",\"name\":\"S1\"}"}]
                  },
                  "role_list": {
                    "position": [{"content": "{\"position_code\":\"duel\",\"position_name\":\"对枪\",\"position_image\":\"https://x/p.png\"}"}],
                    "role_list": [{"content": "{\"character_code\":\"xin\",\"character_name\":\"信\",\"position_code\":\"duel\",\"camp_code\":1,\"character_image\":\"https://x/c.png\"}"}]
                  }
                }
              }
            }
            """.trimIndent()
        )

        assertEquals("爆破", settings.modes.single().name)
        assertEquals("对枪", settings.positions.single().name)
        assertEquals("信", settings.characters.single().name)
        assertEquals("敕魂命途", settings.seasons.first().name)
        assertEquals("赤刃行动", settings.seasons.single { it.code == "1" }.name)
        assertEquals("S1", settings.seasons.single { it.code == "s1" }.name)
    }

    @Test
    fun parseBalanceResultReadsSidesAndCompareMap() {
        val result = BalanceDataParsers.parseBalanceResult(
            """
            {
              "jData": {
                "iRet": "0",
                "data1": {
                  "side1": [{"id":1,"heroName":"信","winRate":0.5,"selectRate":0.2,"kd":1.1,"damageAve":100,"score":80}],
                  "side2": [{"id":2,"heroName":"明","winRate":0.4}]
                },
                "data2": {
                  "side1": {"1": {"id":1,"heroName":"信","winRate":0,"kd":"Infinity","score":70}},
                  "side2": [{"id":2,"heroName":"明","winRate":0.3}]
                }
              }
            }
            """.trimIndent()
        )

        val current = result.attackers.single()
        val compare = assertNotNull(result.compareData)
        val baseline = compare.attackers.getValue(1)
        assertEquals("信", current.heroName)
        assertEquals("明", result.defenders.single().heroName)
        assertEquals("明", compare.defenders.getValue(2).heroName)

        val winRate = BalanceMetric.WIN_RATE
        assertEquals("0.00%", winRate.format(baseline.valueFor(winRate, "8")))
        assertEquals("+0.50 pp", winRate.difference(current.valueFor(winRate, "9"), baseline.valueFor(winRate, "8")))
        for (metric in listOf(BalanceMetric.SELECT_RATE, BalanceMetric.KD, BalanceMetric.DAMAGE)) {
            assertEquals("—", metric.format(baseline.valueFor(metric, "8")))
            assertNull(metric.difference(current.valueFor(metric, "9"), baseline.valueFor(metric, "8")))
        }
        val score = BalanceMetric.SCORE
        assertEquals("+10.0", score.difference(current.valueFor(score, "9"), baseline.valueFor(score, "8")))
        assertNull(score.difference(current.valueFor(score, "9"), baseline.valueFor(score, "7")))
    }

    @Test
    fun parseSettingsThrowsOnServerError() {
        assertFailsWith<IllegalStateException> {
            BalanceDataParsers.parseSettings("""{"code":1,"msg":"失败"}""")
        }
    }

    @Test
    fun parseSettingsRejectsEmptyRequiredModes() {
        assertFailsWith<IllegalStateException> {
            BalanceDataParsers.parseSettings(
                """{"code":0,"data":{"value":{"setting":{"mode":[],"map":[],"rank":[],"season":[]},"role_list":{"position":[],"role_list":[]}}}}"""
            )
        }
    }

    @Test
    fun separatesMissingSidesAndServerErrorsFromExplicitlyEmptyResults() {
        val empty = BalanceDataParsers.parseBalanceResult("""{"jData":{"iRet":"0","data1":{"side1":[]}}}""")
        assertTrue(empty.attackers.isEmpty() && empty.defenders.isEmpty())
        assertFailsWith<IllegalStateException> {
            BalanceDataParsers.parseBalanceResult("""{"jData":{"iRet":0,"data1":{}}}""")
        }
        assertFailsWith<IllegalStateException> {
            BalanceDataParsers.parseBalanceResult("""{"jData":{"iRet":0,"data1":{"side1":{}}}}""")
        }
        assertFailsWith<IllegalStateException> {
            BalanceDataParsers.parseBalanceResult("""{"jData":{"data1":{"side1":[]}}}""")
        }
        assertEquals("查询失败", assertFailsWith<NoSuchElementException> {
            BalanceDataParsers.parseBalanceResult("""{"jData":{"iRet":1,"sMsg":"查询失败"}}""")
        }.message)
    }

    @Test
    fun separatesMissingAndMalformedComparisonWithoutLosingPrimaryRows() {
        fun parse(comparison: String) = BalanceDataParsers.parseBalanceResult(
            """{"jData":{"iRet":0,"data1":{"side1":[{"id":1,"heroName":"信","winRate":48}]}$comparison}}""",
            compareRequested = true
        )
        for (suffix in listOf("", ""","data2":null""")) {
            val result = parse(suffix)
            assertEquals(48.0, result.attackers.single().winRate)
            assertNull(result.compareData)
            assertFalse(result.comparisonMalformed)
        }
        val malformed = parse(""","data2":{"side1":false}""")
        assertEquals(48.0, malformed.attackers.single().winRate)
        assertNull(malformed.compareData)
        assertTrue(malformed.comparisonMalformed)

        val comparison = assertNotNull(parse(""","data2":{"side1":{},"side2":null}""").compareData)
        assertTrue(comparison.attackers.isEmpty() && comparison.defenders.isEmpty())
    }

    @Test
    fun comparisonUsesMapKeysOrRowIdsAndSkipsNullHeroes() {
        val result = BalanceDataParsers.parseBalanceResult(
            """{"jData":{"iRet":0,"data1":{"side1":[]},"data2":{
                "side1":{"101":{"winRate":0},"104":null},"side2":[null,{"id":104,"kd":1.3}]}}}""",
            compareRequested = true
        )
        val compare = assertNotNull(result.compareData)
        val baseline = compare.attackers.values.single()
        assertEquals(101, baseline.id)
        assertEquals(0.0, baseline.winRate)
        assertNull(baseline.kd)
        assertEquals(1.3, compare.defenders.getValue(104).kd)
    }

    @Test
    fun rejectsDuplicateAndContradictoryHeroIdentities() {
        val hero = """{"id":101,"heroName":"米雪儿","winRate":50}"""
        assertFailsWith<IllegalStateException> {
            BalanceDataParsers.parseBalanceResult("""{"jData":{"iRet":0,"data1":{"side2":[$hero,$hero]}}}""")
        }
        for (comparisonSide in listOf(
            """{"101":{"id":104,"winRate":40}}""",
            """{"101":{"winRate":40},"0101":{"winRate":60}}""",
            """[$hero,$hero]"""
        )) {
            val result = BalanceDataParsers.parseBalanceResult(
                """{"jData":{"iRet":0,"data1":{"side2":[$hero]},"data2":{"side2":$comparisonSide}}}""",
                compareRequested = true
            )
            assertEquals(101, result.defenders.single().id)
            assertNull(result.compareData)
            assertTrue(result.comparisonMalformed)
        }
    }
}
