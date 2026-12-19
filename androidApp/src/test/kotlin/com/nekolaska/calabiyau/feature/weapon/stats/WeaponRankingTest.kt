package com.nekolaska.calabiyau.feature.weapon.stats

import data.*
import java.io.File
import kotlin.test.*

class WeaponRankingTest {
    private val table = WeaponStats.parse(File("../downloadPage/public/data/weapons/weapons-v1.json").readText())

    @Test fun searchUsesOriginalAndDisplayedStates() {
        fun search(q: String, base: Boolean = false) = table.ranking(WeaponMetric.DPS, 10, base, q)
        assertEquals("多重射击", formatWeaponState("无/多重射击"))
        assertEquals("三觉", formatWeaponState("无-三觉"))
        assertEquals("珐格兰斯", search(" 珐格兰丝 ", true).single().row.name)
        assertTrue(search("伤害 + 三觉", true).isEmpty())
        assertEquals(search("伤害-三觉"),search("伤害 + 三觉"))
        assertEquals("米雪儿", search("伤害 + 三觉").single().row.name)
        assertEquals("米雪儿", search(" Inspector ", true).single().row.name)
        assertTrue(search("Quasar").isEmpty())
        assertEquals(95, table.rows.map { it.key }.distinct().size)
    }

    @Test fun emptySearchRecoversBothFiltersInOneStep() {
        assertEquals(WeaponFilter(10, false), table.alternative(15, true, "三觉"))
        assertEquals(WeaponFilter(10, false), table.alternative(10, true, "射速"))
        assertEquals(WeaponFilter(20, true), table.alternative(25, true, "明"))
        assertEquals(WeaponFilter(50, false), table.alternative(50, true, "艾卡"))
        assertNull(table.alternative(15, true, "心夏"))
        assertNull(table.alternative(10, true, "明"))
        val next = requireNotNull(table.alternative(15, true, "三觉"))
        assertTrue(table.ranking(WeaponMetric.BODY230, next.distance, next.baseOnly, "三觉").isNotEmpty())
    }

    @Test fun crossRangeComparisonPreservesMissingReadings() {
        val a = table.statesFor("艾卡").first { it.isBase }
        val b = table.statesFor("明").single { it.isBase }
        assertEquals(listOf(10,15,20,25,30,40,50), unionMeters(a,b))
        assertNull(a.sampleAt(40))
        assertNull(b.sampleAt(15))
        assertEquals(10,b.nearestDistance(15))
        assertEquals(30,a.nearestDistance(50))
        assertNull(table.distanceNotice(20,true))
        assertEquals(WeaponStats.RangeNotice.HIP_FIRE_ONLY, table.distanceNotice(25, true))
        assertEquals(WeaponStats.RangeNotice.ADS_AND_SLUGS, table.distanceNotice(50, false))
        assertEquals(WeaponStats.RangeNotice.NO_HIP_FIRE, table.distanceNotice(40, true))
        val left = requireNotNull(a.sampleAt(10))
        val right = requireNotNull(b.sampleAt(10))
        for (metric in WeaponMetric.entries) {
            assertEquals(left.deltaFrom(right.value(metric),metric), -right.deltaFrom(left.value(metric),metric))
        }
        assertEquals(0, left.deltaFrom(522, WeaponMetric.BODY210))
        assertEquals(60.0 / a.rpm, a.shotIntervalSec)
        assertEquals(a.shotIntervalSec * (a.ammo - 1), a.magEmptySec, 1e-10)
    }

    @Test fun bothExportScopesKeepTheSameSchema() {
        val csv = table.exportCsv().trimEnd().lines()
        assertEquals(476,csv.size)
        assertEquals(30, csv.first().split(',').size)
        for (metric in WeaponMetric.entries) {
            val ranked = table.ranking(metric,10,false,"米雪儿")
            val rows = table.exportCsv(ranked,metric).trimEnd().lines()
            assertEquals(csv.first(),rows.first())
            assertEquals(7,rows.size)
        }
    }
}
