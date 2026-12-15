package com.nekolaska.calabiyau.core.usage

import data.WikiReadEvent
import kotlin.test.*

class UsageWikiTest {
    @Test fun countersStayWithTheirVersionAcrossUpgradeAndRollback() {
        val counts = mutableMapOf("cards_ok" to 2)
        counts.recordWiki("2.5.1", WikiReadEvent.HTTP_567.metric())
        counts.recordWiki("2.5.2", WikiReadEvent.BLOCKED.metric())
        counts.recordWiki("2.5.1", WikiReadEvent.HTTP_567.metric())
        assertEquals(mapOf("cards_ok" to 2, "wiki_2.5.1_http567" to 2, "wiki_2.5.2_blocked" to 1), counts)
        counts.recordWiki("2.5.3", WikiMetric.FRESH_LIST)
        assertFalse(counts.recordWiki("2.5.4", WikiMetric.START))
        assertTrue(counts.recordWiki("2.5.3", WikiMetric.LIST_FAILED))
        counts["wiki_2.5.1_http567"] = 100_000
        assertFalse(counts.recordWiki("2.5.1", WikiMetric.HTTP_567))
        assertEquals(100_000, counts["wiki_2.5.1_http567"])
    }
}
