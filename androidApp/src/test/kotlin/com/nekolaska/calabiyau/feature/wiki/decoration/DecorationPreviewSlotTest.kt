package com.nekolaska.calabiyau.feature.wiki.decoration

import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationItem
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationPreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DecorationPreviewSlotTest {
    private val item = DecorationItem(1, "样例", 0, "", "", "", "icon.png", "",
        listOf(DecorationPreview("展示", ""), DecorationPreview("展示", "old.png")))

    @Test fun mainPreviewSwitchesFromCachedIconToNewOriginal() {
        assertEquals(PreviewImage("icon.png", "样例"), item.previewFor(MAIN_ARTWORK))
        assertEquals(PreviewImage("full.png", "样例"), item.copy(imageUrl = "full.png").previewFor(MAIN_ARTWORK))
        assertNull(item.copy(iconUrl = "").previewFor(MAIN_ARTWORK))
    }

    @Test fun extraPreviewTracksLabelAndOccurrenceAndClosesIfRemoved() {
        val slot = item.previewKeys().last()
        val updated = item.copy(extraPreviews = listOf(DecorationPreview("其他", "other.png"),
            DecorationPreview("展示", "first.png"), DecorationPreview("展示", "new.png")))
        assertEquals("old.png", item.previewFor(slot)?.url)
        assertEquals(PreviewImage("new.png", "样例 · 展示"), updated.previewFor(slot))
        assertNull(updated.copy(extraPreviews = updated.extraPreviews.dropLast(1)).previewFor(slot))
        assertNull(item.previewFor(item.previewKeys().first()))
    }
}
