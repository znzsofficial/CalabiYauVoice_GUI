package com.nekolaska.calabiyau.feature.wiki.balance

import com.nekolaska.calabiyau.core.export.csvText
import com.nekolaska.calabiyau.feature.weapon.stats.exportCsv
import com.nekolaska.calabiyau.feature.wiki.balance.model.*
import data.WeaponStats
import data.WeaponMetric
import java.io.File
import kotlin.test.*

class BalanceCsvTest {
    @Test fun escapesSpreadsheetCells() {
        assertEquals("\uFEFF\"'=A\",\"1,2\",\"a\"\"b\",\"0\",\"\"\r\n",
            csvText(listOf(listOf("=A","1,2","a\"b",0,null))))
    }

    @Test fun rankingAndTrendRespectContextAndMissingValues() {
        val scope = BalanceCsvScope("排位爆破", "全地图", "黄金、白银", false)
        val hero = HeroBalanceData(7,"米雪儿",47.0,0.0,null,100.0,80.0)
        val s = FilterOption("18","新")
        val old = FilterOption("7","旧")
        val csv = balanceRankingCsv(scope,s,"胜率降序",listOf(hero),old,CompareSideData(emptyMap(),mapOf(7 to hero)))
        assertTrue(csv.contains("\"防守方\",\"S18 · 新\",\"胜率降序\",\"1\""))
        assertTrue(csv.endsWith("\"S7 · 旧\",\"47.0\",\"0.0\",\"\",\"100.0\",\"\"\r\n"))
        val trend = balanceTrendCsv(scope,listOf(old,s), mapOf("18" to BalanceTrendSeason(
            BalanceResult(emptyList(), listOf(hero)))), listOf(BalanceTrendHero(7,"米雪儿")))
        assertTrue(trend.contains("\"S18 · 新\""))
        assertTrue(trend.contains("\"无数据\""))
        assertTrue(trend.contains("\"正常\",\"47.0\""))
    }

    @Test fun previewAndCsvShareTheSameScopeAndColumns() {
        val scope = BalanceCsvScope("排位爆破", "全地图", "全段位", true)
        val hero = HeroBalanceData(7, "米雪儿", 47.0, 0.0, null, 100.0, 80.0)
        val season = FilterOption("18", "新")
        val earlier = FilterOption("17", "旧")
        val ranking = scope.rankingExport(season, BalanceMetric.WIN_RATE, BalanceSortOrder.DESC, listOf(hero), null, null)
        val compared = scope.rankingExport(season, BalanceMetric.WIN_RATE, BalanceSortOrder.DESC, listOf(hero), earlier,
            CompareSideData(mapOf(hero.id to hero), emptyMap()))
        val trend = scope.trendExport(listOf(earlier, season), emptyMap(),
            listOf(BalanceTrendHero(hero.id, hero.heroName), BalanceTrendHero(8, "信")))
        assertEquals("17", (compared.selection as ExportSelection.Ranking).comparisonCode)
        assertEquals("S17–S18", trend.seasons)
        assertEquals(2, (trend.selection as ExportSelection.Trend).agentCount)
        assertEquals(4, trend.rows)
        for ((preview, columns) in listOf(ranking to 14, compared to 20, trend to 13)) {
            val allFields = preview.groups.flatMap { it.second }
            assertEquals(columns, allFields.size)
            assertEquals("阵营", allFields[3])
            val lines = preview.snapshot().trimEnd().lines()
            assertEquals(allFields, lines.first().removePrefix("\uFEFF").split(',').map { it.trim('"') })
            assertEquals(preview.rows, lines.size - 1)
        }
    }

    @Test fun publishedWeaponTable() {
        val data = WeaponStats.parse(File("../downloadPage/public/data/weapons/weapons-v1.json").readText())
        val dps = data.ranking(WeaponMetric.DPS, 10, true)
        assertEquals(23, dps.size)
        val tied = data.ranking(WeaponMetric.DPS, 25, false)
        assertEquals(listOf(1, 1, 3), tied.take(3).map { requireNotNull(it.rank) })
        assertEquals(listOf("1", "1", "3"), data.exportCsv(tied, WeaponMetric.DPS)
            .lines().drop(1).take(3).map { it.split(',')[3].trim('"') })
        assertEquals(287,dps.first { it.row.name == "米雪儿" }.row.dps[0])
        assertEquals(3,data.ranking(WeaponMetric.BODY210,15,true).size)
        val lines = data.exportCsv().trimEnd().lines()
        assertEquals(476, lines.size)
        assertTrue(lines[1].contains("\"0.0863\",\"2.504\""))
        assertFails { WeaponStats.parse("{}") }
    }
}
