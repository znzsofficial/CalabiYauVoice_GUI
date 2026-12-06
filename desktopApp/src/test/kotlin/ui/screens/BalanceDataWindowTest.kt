package ui.screens

import data.BalanceDataApi
import data.BalanceDataApi.BalanceSettings
import data.BalanceDataApi.FilterOption
import data.BalanceDataApi.HeroBalanceData
import java.io.File
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BalanceDataWindowTest {
    @Test
    fun keepsMeasuredZeroAndSortsMissingLastInBothDirections() {
        val missing = HeroBalanceData(1, "Missing win rate", null, 12.0, null, null, null)
        val zero = HeroBalanceData(2, "Zero wins", 0.0, 10.0, null, null, null)
        val measured = HeroBalanceData(3, "Measured", 46.0, 5.2, 1.2, 250.0, 212.0)
        val placeholder = HeroBalanceData(4, "No matches", 0.0, 0.0, 0.0, 0.0, 0.0)
        val rows = listOf(missing, placeholder, zero, measured)

        assertEquals(listOf(zero, measured, missing), sortBalanceHeroes(rows, SortField.WIN_RATE, SortOrder.ASC, true))
        assertEquals(listOf(measured, zero, missing), sortBalanceHeroes(rows, SortField.WIN_RATE, SortOrder.DESC, true))
        assertEquals("%.0f%%".format(0.0), zero.winRate.formatBalanceValue("%.0f%%"))
        assertEquals("—", missing.winRate.formatBalanceValue("%.0f%%"))
    }

    @Test
    fun keepsSettingsSelectionsAndQueuedClicksByCodeAfterReordering() {
        val before = BalanceSettings(
            modes = listOf(FilterOption("2", "一般爆破"), FilterOption("5", "排位爆破")),
            maps = listOf(FilterOption("206", "科斯迷特"), FilterOption("205", "柯西街区")),
            ranks = listOf(FilterOption("2", "至纯物质"), FilterOption("10", "奇点")),
            seasons = listOf(FilterOption("18", "错季花园"), FilterOption("17", "暗帷迷踪")),
            positions = emptyList(),
            characters = emptyList()
        )
        val after = before.copy(
            modes = before.modes.reversed(), maps = before.maps.reversed(), ranks = before.ranks.reversed(),
            seasons = listOf(FilterOption("19", "新赛季")) + before.seasons
        )
        val filters = BalanceWindowFilters(mode = "5", season = "17", map = "205", ranks = setOf("10"))
        assertEquals(filters, filters.reconcile(after))
        val fromOldMenu = filters.copy(mode = before.modes[0].code, map = before.maps[0].code)
        val updated = filters.acceptChange(fromOldMenu, after).queryOrNull()
        assertEquals("2", updated?.mode)
        assertEquals("206", updated?.map)
        assertEquals(listOf("10"), updated?.ranks)
        assertEquals(filters, filters.acceptChange(fromOldMenu, after.copy(modes = listOf(before.modes[1]))))
    }

    @Test
    fun rejectsSettingsWithoutARequiredMode() {
        assertFailsWith<IllegalStateException> {
            BalanceDataApi.parseSettings(
                """{"code":0,"data":{"value":{"setting":{"mode":[],"map":[],"rank":[],"season":[]},"role_list":{"position":[],"role_list":[]}}}}"""
            )
        }
    }

    @Test
    fun desktopParsesDecemberOfficialSettingsAndRetainsLegacySeasons() {
        val path = System.getenv("WIKI_DEC02_AUDIT_DIR")
        assumeTrue("Set WIKI_DEC02_AUDIT_DIR to the December 2 captures", !path.isNullOrBlank())
        val settings = BalanceDataApi.parseSettings(File(checkNotNull(path), "balance-settings.json").readText())

        assertEquals("5", settings.modes.single { it.name == "排位爆破" }.code)
        assertEquals("18", settings.seasons.first().code)
        assertEquals("1", settings.seasons.last().code)
        assertEquals(24, settings.characters.size)
        assertEquals("米雪儿", settings.characters.single { it.code == "101" }.name)
    }
}
