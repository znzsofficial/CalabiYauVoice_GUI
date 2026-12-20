package com.nekolaska.calabiyau.feature.community

import data.CommunityActivity
import data.ProfileComment

/** Navigation metadata only. Never keep private rows while a discussion is open. */
internal class CommunityHistory {
    data class Window(val before: String? = null, val pages: Int = 1)
    private data class Anchor(val id: Long, val index: Int, val offset: Int)
    private data class Visit(val window: Window, val anchor: Anchor?)
    private data class Page(val before: String?, val first: Int)

    private val visits = mutableMapOf<CommunityActivity?, Visit>()
    private val pages = mutableListOf<Page>()
    private var kind: CommunityActivity? = null
    private var anchor: Anchor? = null

    fun reset() {
        visits.clear()
        pages.clear()
        anchor = null
    }

    fun begin(selected: CommunityActivity?, newest: Boolean = false): Window {
        kind = selected
        pages.clear()
        if (newest) visits.remove(selected)
        val visit = visits[selected]
        anchor = visit?.anchor
        return visit?.window ?: Window()
    }

    fun recordPage(before: String?, first: Int) {
        pages.add(Page(before, first))
        if (anchor == null) visits[kind] = Visit(Window(pages.first().before, pages.size.coerceAtMost(3)), null)
    }

    fun rememberPosition(row: ProfileComment?, index: Int, offset: Int) {
        if (pages.isEmpty()) return
        val visible = pages.indexOfLast { it.first <= index }
        // Start one page above the anchor, leaving room for a removed or re-ordered row.
        val start = (visible - 1).coerceAtLeast(0)
        val page = pages[start]
        val window = Window(page.before, (pages.size - start).coerceAtMost(3))
        anchor = row?.let { Anchor(it.id, index - page.first, offset) }
        visits[kind] = Visit(window, anchor)
    }

    fun restore(rows: List<ProfileComment>, headers: Int): Pair<Int, Int> {
        val saved = anchor ?: return 0 to 0
        if (rows.isEmpty()) return 0 to 0
        val index = rows.indexOfFirst { it.id == saved.id }
        return if (index >= 0) headers + index to saved.offset
        else headers + saved.index.coerceIn(rows.indices) to 0
    }
}
