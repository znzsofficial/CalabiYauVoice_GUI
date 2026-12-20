package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionCatalogParsers
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionContainerParser
import kotlin.test.*

class ExtractionContainerTest {
    @Test fun combinedTablesCannotPopulateAnyDifficulty() {
        for (date in listOf("20261106", "20261121")) {
            val html = checkNotNull(javaClass.getResource("/fixtures/extraction/drop_containers_$date.html"))
                .readText(Charsets.UTF_8)
            for (difficulty in DropDifficulty.entries) {
                assertFalse(ExtractionContainerParser.parseResult(html, difficulty).canCache)
                val relabeled = html.replace("容器掉落全表", "${difficulty.label}难度掉落全表")
                assertFalse(ExtractionContainerParser.parseResult(relabeled, difficulty).canCache)
            }
        }
    }

    @Test fun distributionsDoNotTreatMissingOrMalformedAsZero() {
        assertEquals(DropCountState.ZERO, dropCountState("0 件 100%"))
        assertEquals(DropCountState.ZERO, dropCountState("0 件 100%、1 件 0%"))
        assertEquals(DropCountState.POSITIVE, dropCountState("0 件 20%、1 件 60%、2 件 20%"))
        listOf("", "—", "0 件 90%", "0 件 100% 未确认", "1 件 -5%", "0 件 50%、0 件 50%", "9999999999999 件 100%")
            .forEach { assertEquals(DropCountState.UNKNOWN, dropCountState(it), it) }
    }

    @Test fun cardIdentityNeverConvertsDropGroupOrMatchesByName() {
        fun card(foot: String) = ExtractionCatalogParsers.parse("""
            <h2>Boss</h2><div class="sec-drop-card"><div class="sec-drop-card__title">同名</div>
            <div class="sec-drop-card__foot">$foot</div></div>
        """, ExtractionCatalogKind.DROPS).single()
        assertEquals("base:20306", card("晶骸核心 20306 · 掉落组 120306101").containerId)
        assertEquals("base:20101", card("晶骸容器 20101 · 完整掉落池见下方").containerId)
        assertNull(card("掉落组 110001101 · 完整掉落池见下方").containerId)
        assertNull(card("晶骸容器 20101 / 晶骸容器 20102").containerId)
        val source = card("晶骸核心 20306")
        val container = source.copy(type = ExtractionEntryType.DROP_POOL, id = "container:base:20306")
        val other = container.copy(containerId = "peak:20306", id = "container:peak:20306")
        assertEquals(container, linkedDropContainer(source, listOf(other, container)))
        assertNull(linkedDropContainer(source, listOf(other)))
        assertNull(linkedDropContainer(card("掉落组 120306101"), listOf(container)))
        assertNull(linkedDropContainer(source, listOf(container, container)))
    }
}
