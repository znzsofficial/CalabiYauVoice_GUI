package com.nekolaska.calabiyau.feature.community

import data.CommunityActivity
import data.ProfileComment

/** Anchors survive revalidation; cached windows belong only to the current verified session. */
internal class CommunityHistory {
    data class Window(val before: String? = null, val pages: Int = 1)
    private data class Anchor(val id: Long, val index: Int, val offset: Int)
    private data class Visit(val window: Window, val anchor: Anchor?)
    private data class Page(val before: String?, val first: Int)
    data class Rows(val items: List<ProfileComment>, val next: String?, val expires: Long)
    private data class Cached(val rows: Rows, val pages: List<Page>)
    private val cache = mutableMapOf<CommunityActivity?, Cached>()

    private val visits = mutableMapOf<CommunityActivity?, Visit>()
    private val pages = mutableListOf<Page>()
    private var kind: CommunityActivity? = null
    private var anchor: Anchor? = null

    fun reset() {
        invalidate()
        visits.clear()
        pages.clear()
        anchor = null
    }

    fun begin(selected: CommunityActivity?, newest: Boolean = false): Window {
        kind = selected
        pages.clear()
        if (newest) { visits.remove(selected); cache.remove(selected) }
        val visit = visits[selected]
        anchor = visit?.anchor
        return visit?.window ?: Window()
    }

    fun invalidate() = cache.clear()

    fun save(rows: List<ProfileComment>, next: String?, expires: Long) {
        val window = visits[kind]?.window ?: return
        val start = pages.indexOfFirst { it.before == window.before }
        if (start < 0) return
        val end = minOf(start + window.pages, pages.size)
        val first = pages[start].first
        val following = pages.getOrNull(end)
        val items = rows.subList(first, following?.first ?: rows.size).toList()
        if (items.size > 150) return
        val relative = pages.subList(start, end).map { it.copy(first = it.first - first) }
        cache[kind] = Cached(Rows(items, following?.before ?: next, expires), relative)
    }

    fun take(now: Long): Rows? {
        val cached = cache.remove(kind) ?: return null
        if (now >= cached.rows.expires) return null
        pages.addAll(cached.pages)
        return cached.rows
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
