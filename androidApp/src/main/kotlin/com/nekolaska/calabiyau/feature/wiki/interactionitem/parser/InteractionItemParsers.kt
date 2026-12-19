package com.nekolaska.calabiyau.feature.wiki.interactionitem.parser

import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.core.wiki.WikiParseLogger
import com.nekolaska.calabiyau.feature.wiki.interactionitem.model.InteractionItemInfo
import com.nekolaska.calabiyau.feature.wiki.item.model.Quality
import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.feature.wiki.ParsedWikiPage
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

object InteractionItemParsers {
    fun parseItems(html: String): List<InteractionItemInfo> = parseChecked(html).value

    internal fun parseChecked(html: String): ParsedWikiPage<List<InteractionItemInfo>> {
        val document = Jsoup.parse(html)
        val content = document.selectFirst(".mw-parser-output") ?: document.body()
        val table = content.selectFirst("span.mw-headline#互动道具列表")
            ?.parent()
            ?.let(::findNextKlbqTable)
            ?: content.select("table.klbqtable").firstOrNull { table ->
                table.selectFirst("th")?.text()?.trim() == "名称" &&
                    table.select("th").any { it.text().trim() == "获得方式" }
            }
        val rows = table?.select("tr").orEmpty()
        val headers = rows.firstOrNull()?.select("> th, > td")?.map { it.text().trim() }.orEmpty()
        val hasHeader = headers.firstOrNull() == "名称"
        val compatible = headers.size >= 4 && hasHeader && headers[1] in setOf("品质", "稀有度") &&
            headers[2] in setOf("介绍", "简介", "描述") && headers[3] == "获得方式"
        val records = if (hasHeader) rows.drop(1) else rows
        val items = records.mapNotNull { row ->
            val cells = row.select("> th, > td")
            if (cells.size < 4) return@mapNotNull null

            val name = HtmlText.clean(cells[0].html()).lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            if (name.isBlank() || name == "名称") return@mapNotNull null

            val quality = qualityFromCell(cells[1])
            InteractionItemInfo(
                name = name,
                quality = quality,
                qualityName = quality?.displayName ?: HtmlText.clean(cells[1].html()),
                description = HtmlText.detail(cells[2]),
                obtainMethod = HtmlText.detail(cells[3]),
                iconUrl = WikiImageUrls.originalFromThumbnail(
                    cells[0].selectFirst("img")?.attr("src")?.takeIf { it.isNotBlank() }
                )
            )
        }

        WikiParseLogger.finishList("InteractionItemParsers.parseItems", items, html, "rows=${rows.size}")
        return ParsedWikiPage(items, items.isNotEmpty(), compatible && items.isNotEmpty() && records.size == items.size)
    }

    private fun findNextKlbqTable(heading: Element): Element? {
        return generateSequence(heading.nextElementSibling()) { it.nextElementSibling() }
            .takeWhile { it.tagName() !in setOf("h2", "h3") }
            .flatMap { element ->
                if (element.tagName() == "table" && element.hasClass("klbqtable")) {
                    sequenceOf(element)
                } else {
                    element.select("table.klbqtable").asSequence()
                }
            }
            .firstOrNull()
    }

    private fun qualityFromCell(cell: Element): Quality? {
        val badge = cell.selectFirst(".quality-badge")
        val qualityValue = badge?.attr("data-quality").orEmpty()
        val qualityText = badge?.ownText().orEmpty().ifBlank { HtmlText.clean(cell.html()) }
        return Quality.entries.firstOrNull { quality ->
            qualityValue == quality.level.toString() ||
                qualityValue == quality.displayName ||
                qualityText.contains(quality.displayName)
        }
    }

}
