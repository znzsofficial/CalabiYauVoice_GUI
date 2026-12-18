package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropTask
import kotlin.test.*

class ExtractionDisplayTest {
    @Test fun qualityDoesNotInventOrCorrectCodes() {
        for (prefix in listOf("", "Q5 ", "Q8 ")) {
            assertEquals("${prefix}Prized", extractionLabel("${prefix}臻藏") {
                assertEquals(R.string.extraction_prized, it)
                "Prized"
            })
        }
        for (raw in listOf("Q8", "Q8 未知档", "臻藏（未确认）", "0 件 100%", "精致的护甲", "")) {
            assertEquals(raw, extractionLabel(raw) { fail("Unexpected translation: $raw") })
        }
    }

    @Test fun lookupLabelsAreSharedAndDifficultyKeysRemainRaw() {
        assertEquals(R.string.combat_by_items, DropTask.ITEMS.displayRes)
        assertEquals(R.string.combat_by_sources, DropTask.SOURCES.displayRes)
        DropDifficulty.entries.forEach { difficulty ->
            assertNotNull(extractionLabelRes(difficulty.label))
            difficulty.exclusiveLabel?.let { assertNotNull(extractionLabelRes(it)) }
            if (!difficulty.isLegacy) assertTrue(difficulty.containersPage.endsWith("(${difficulty.label})"))
        }
    }
}
