package com.nekolaska.calabiyau.feature.wiki.game.parser

import com.nekolaska.calabiyau.core.wiki.reading.GuideSpan
import com.nekolaska.calabiyau.core.wiki.reading.GuideText
import com.nekolaska.calabiyau.core.wiki.reading.WikiRichTextParser
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock.Kind
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideChapter
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import util.wikiPathEncode

/** Read article siblings, never the TOC, navigation templates, widgets or edit links. */
internal fun parseFieldGuide(
    document: Document,
    isChapter: (String) -> Boolean,
    pageUrl: String,
    originalTableSection: String? = null,
    sourceLinkHeadings: Set<String> = emptySet(),
    requireFilledCells: Boolean = false
): List<FieldGuideChapter> {
    val body = document.selectFirst(".mw-parser-output") ?: return emptyList()
    return body.children().filter { it.tagName() == "h2" }.mapNotNull { h2 ->
        val headline = h2.selectFirst(".mw-headline") ?: return@mapNotNull null
        val title = headline.text()
        if (!isChapter(title)) return@mapNotNull null
        val blocks = buildList {
            val chapterUrl = headingUrl(headline, pageUrl) ?: "$pageUrl#$title"
            var sectionUrl = chapterUrl
            var originalTables = false
            val originalLinks = mutableSetOf<String>()
            fun emit(node: Element, kind: Kind = Kind.TEXT, prefix: String = "", headingLevel: Int = 0, captionedBlockCount: Int = 0) {
                val text = WikiRichTextParser.parse(node, pageUrl)
                if (text.text.isNotBlank()) add(FieldGuideBlock(kind,
                    if (prefix.isEmpty()) text else GuideText(listOf(GuideSpan(prefix)) + text.spans), headingLevel, captionedBlockCount))
            }
            fun link(label: String, url: String, isModeButton: Boolean = false) {
                add(FieldGuideBlock(Kind.LINK, GuideText(listOf(GuideSpan(label, url = url))), isModeButton = isModeButton))
            }
            fun readList(list: Element) {
                list.children().filter { it.tagName() == "li" }.forEachIndexed { index, li ->
                    val copy = li.clone()
                    copy.select("ul, ol").remove()
                    emit(copy, prefix = if (list.tagName() == "ol") "${index + 1}. " else "• ")
                    li.children().filter { it.tagName() in setOf("ul", "ol") }.forEach(::readList)
                }
            }
            for (node in h2.fieldGuideChapterNodes()) {
                when (node.tagName()) {
                    "h3", "h4", "h5", "h6" -> node.selectFirst(".mw-headline")?.let {
                        val level = node.tagName().last().digitToInt()
                        val sectionTitle = it.text()
                        val url = headingUrl(it, pageUrl)
                        sectionUrl = url ?: chapterUrl
                        if (level == 3) originalTables = sectionTitle == originalTableSection
                        emit(it, Kind.HEADING, headingLevel = level)
                        if (url != null && sectionTitle in sourceLinkHeadings && originalLinks.add(url)) {
                            link("查看${sectionTitle}原文", url)
                        }
                    }
                    "p" -> {
                        // The mobile mode button template renders adjacent spans without separators.
                        val modes = node.select(".playmode-btn > a[href]:not(.new)")
                        if (modes.isEmpty()) emit(node)
                        else modes.forEach { mode ->
                            val url = WikiRichTextParser.safeUrl(mode.attr("href"), pageUrl)
                            if (url != null && mode.text().isNotBlank()) link(mode.text(), url, isModeButton = true)
                        }
                    }
                    "blockquote" -> emit(node)
                    "ul", "ol" -> readList(node)
                    "dl" -> node.children().forEach { emit(it, if (it.tagName() == "dt") Kind.HEADING else Kind.TEXT) }
                    "table" -> if (node.isFieldGuideTable()) {
                        if (originalTables) {
                            if (originalLinks.add(sectionUrl)) link("查看本季段位奖励原文", sectionUrl)
                            continue
                        }
                        val rows = fieldGuideRows(node, pageUrl, requireFilledCells)
                        node.children().firstOrNull { it.tagName() == "caption" }?.let {
                            val readable = rows != null && rows.any { row -> row.kind == Kind.RECORD }
                            emit(it, Kind.HEADING, captionedBlockCount = if (readable) rows.size else 0)
                        }
                        addAll(rows ?: listOf(FieldGuideBlock(Kind.TEXT,
                            GuideText(listOf(GuideSpan("在 Wiki 查看此表", url = sectionUrl))))))
                    }
                }
            }
        }
        blocks.takeIf { it.isNotEmpty() }?.let { FieldGuideChapter(title, it) }
    }
}

private fun headingUrl(headline: Element, pageUrl: String): String? =
    headline.id().takeIf(String::isNotBlank)?.let { "$pageUrl#${it.wikiPathEncode()}" }

internal fun Element.fieldGuideChapterNodes(): Sequence<Element> =
    generateSequence(nextElementSibling()) { it.nextElementSibling() }.takeWhile { it.tagName() != "h2" }

internal fun Element.isFieldGuideTable(): Boolean =
    normalName() == "table" && (hasClass("klbqtable") || hasClass("wikitable"))

internal fun Element.fieldGuideTableRows(): List<Element> = select("tr").filter { it.closest("table") == this }

/** These articles publish rectangular tables. Never shift a value under another field after a missing/merged cell. */
private fun fieldGuideRows(table: Element, pageUrl: String, requireFilledCells: Boolean): List<FieldGuideBlock>? {
    val rows = table.fieldGuideTableRows()
    val headers = rows.firstOrNull()?.children() ?: return null
    if (headers.isEmpty() || headers.any { it.tagName() != "th" } ||
        table.select("[colspan], [rowspan]").any { cell -> listOf("colspan", "rowspan").any { cell.hasAttr(it) && cell.attr(it) != "1" } }) return null
    val labels = headers.map { header -> header.clone().also { it.select(".smw-highlighter").remove() }.text() }
    if (labels.any(String::isBlank)) return null
    return buildList {
        headers.forEach { cell ->
            if (cell.selectFirst(".smw-highlighter") != null) add(FieldGuideBlock(Kind.TEXT, WikiRichTextParser.parse(cell, pageUrl)))
        }
        for (row in rows.drop(1)) {
            val cells = row.children()
            if (cells.size != labels.size || cells.any { it.tagName() !in setOf("td", "th") }) return null
            val record = buildList {
                cells.forEachIndexed { index, cell ->
                    val value = fieldGuideCell(cell, pageUrl)
                    if (requireFilledCells && value.all { it.text.isBlank() }) return null
                    if (index > 0) add(GuideSpan("\n"))
                    add(GuideSpan("${labels[index]}：", bold = true))
                    addAll(value)
                }
            }
            add(FieldGuideBlock(Kind.RECORD, GuideText(record)))
        }
    }
}

/** One reward or prerequisite per line when the cell consists of a Wiki list. */
private fun fieldGuideCell(cell: Element, pageUrl: String): List<GuideSpan> {
    val list = cell.children().singleOrNull()
    if (cell.ownText().isNotBlank() || list == null || list.tagName() !in setOf("ul", "ol")) {
        return WikiRichTextParser.parse(cell, pageUrl).spans
    }
    return buildList {
        list.children().filter { it.tagName() == "li" }.forEachIndexed { index, item ->
            add(GuideSpan(if (list.tagName() == "ol") "\n${index + 1}. " else "\n• "))
            addAll(WikiRichTextParser.parse(item, pageUrl).spans)
        }
    }
}
