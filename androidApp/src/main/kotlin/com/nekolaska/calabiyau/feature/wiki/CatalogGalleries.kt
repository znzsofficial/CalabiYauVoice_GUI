package com.nekolaska.calabiyau.feature.wiki

import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import org.jsoup.nodes.Element

/** A section declares its own cards and optional level tabs. Never compare counts across revisions. */
internal fun <T : Any> readCatalogGalleries(
    content: Element,
    labels: Set<String> = emptySet(),
    parse: (card: Element, heading: String, level: String?) -> T?
): ParsedWikiPage<List<Pair<String, List<T>>>> {
    var complete = true
    val sections = content.select("h2").mapNotNull { heading ->
        val title = heading.selectFirst(".mw-headline")?.text()?.collapseWikiWhitespace()?.trim().orEmpty()
        if (title == "目录") return@mapNotNull null
        val blocks = generateSequence(heading.nextElementSibling()) { it.nextElementSibling() }
            .takeWhile { it.tagName() != "h2" }.toList()
        val items = mutableListOf<T>()
        for (block in blocks) {
            val levels = mutableMapOf<Element, String>()
            for (tabs in block.select("div.resp-tabs")) {
                val names = tabs.select("ul.resp-tabs-list > li").map { it.text().trim() }
                val panels = tabs.select("div.resp-tabs-container > div.resp-tab-content")
                if (names.isEmpty() || names.size != panels.size || names.any { it.isBlank() }) {
                    // A missing tab would shift every subsequent card to the wrong level.
                    complete = false
                } else panels.forEachIndexed { i, panel -> levels[panel] = names[i] }
            }
            val cards = block.select("ul.gallery > li, li.gallerybox, li:has(.gallerytext)")
            if (block.select(".gallerytext").size > cards.size) complete = false
            for (card in cards) {
                if (labels.isNotEmpty() && card.text().trim() in labels) continue
                if (title.isBlank() || !card.hasClass("gallerybox")) {
                    complete = false
                    continue
                }
                val level = generateSequence(card.parent()) { it.parent() }.firstNotNullOfOrNull(levels::get)
                val item = parse(card, title, level)
                if (item == null) complete = false else items += item
            }
        }
        if (items.isEmpty()) {
            if (blocks.any { it.selectFirst(".gallery, .resp-tabs, .gallerytext") != null }) complete = false
            null
        } else title to items
    }
    return ParsedWikiPage(sections, sections.isNotEmpty(), complete && sections.isNotEmpty())
}
