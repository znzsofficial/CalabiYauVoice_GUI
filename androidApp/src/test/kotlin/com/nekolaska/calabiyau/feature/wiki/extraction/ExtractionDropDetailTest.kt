package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import kotlin.test.*

class ExtractionDropDetailTest {
    private val source = ExtractionEntry("s", "来源", "首领", type = ExtractionEntryType.DROP_SOURCE,
        containerId = "42", sharedPoolId = "p")
    private val pool = ExtractionEntry("p", "名单", "池", type = ExtractionEntryType.DROP_POOL,
        dropCountState = DropCountState.ZERO)
    private val linked = DropNavigation(DropTask.SOURCES).openSource(source.id).openLinkedPool().current

    @Test fun ambiguousContainerDoesNotFallBackToSharedPool() {
        val table = listOf(pool.copy(id = "a", containerId = "42"), pool.copy(id = "b", containerId = "42"))
        val catalog = listOf(source, pool)
        assertIs<DropDetail.Missing>(linked.resolveDetail(table, catalog, dropSourceRecords(table, catalog)))
        val unique = table.take(1)
        val detail = assertIs<DropDetail.Container>(linked.resolveDetail(unique, catalog, dropSourceRecords(unique, catalog)))
        assertEquals(source, detail.notes)
        assertEquals(unique.single(), detail.entry)
    }

    @Test fun sharedMembershipDoesNotSupplyTheSourcesCount() {
        val unnumbered = source.copy(containerId = null)
        val catalog = listOf(unnumbered, pool)
        val detail = assertIs<DropDetail.Shared>(linked.resolveDetail(emptyList(), catalog, dropSourceRecords(emptyList(), catalog)))
        assertEquals(DropCountState.UNKNOWN, sourcePoolDetail(detail.source, detail.pool).dropCountState)
    }

    @Test fun itemQualityTracksOriginalNameUntilManualSelection() {
        val groups = listOf(ExtractionDropPoolGroup("传说", listOf("A")), ExtractionDropPoolGroup("臻藏", listOf("B")))
        val selection = DropPoolSelection.initial(groups, "A", "Q5 臻藏").copy(query = "B")
        assertEquals("传说", selection.effectiveQuality(groups))
        assertNull(selection.effectiveQuality(groups.takeLast(1)))
        assertEquals("臻藏", selection.selectQuality("臻藏").effectiveQuality(groups))
        assertEquals("", DropPoolSelection.initial(groups, "首领", null).query)
    }

    @Test fun countFormattingPreservesPrecisionAndNeverDropsAnUnparsedTail() {
        fun display(raw: String) = formatDropCounts(raw, ", ") { count, percent -> "$count: $percent%" }
        assertEquals("0: 10.00%, 2: 90%", display("0 件 10.00%、2件90%"))
        for (raw in listOf("—", "暂不可用", "0 件 30%（合计 30%，数据不完整）", "0件100%、未知")) {
            assertEquals(raw, display(raw))
        }
    }
}
