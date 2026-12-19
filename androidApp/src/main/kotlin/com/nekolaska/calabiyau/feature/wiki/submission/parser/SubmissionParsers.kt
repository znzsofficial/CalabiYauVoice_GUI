package com.nekolaska.calabiyau.feature.wiki.submission.parser

import com.nekolaska.calabiyau.core.wiki.WikiParseLogger
import com.nekolaska.calabiyau.feature.wiki.submission.model.SubmissionEntry
import com.nekolaska.calabiyau.feature.wiki.submission.model.SubmissionPage
import com.nekolaska.calabiyau.feature.wiki.ParsedWikiPage
import com.nekolaska.calabiyau.core.wiki.HtmlText
import org.jsoup.Jsoup

object SubmissionParsers {
    private const val SITE_BASE = "https://wiki.biligame.com"
    private const val PAGE_BASE = "$SITE_BASE/klbq/"

    fun parseEntries(html: String): List<SubmissionEntry> = parseChecked(html).value.entries

    internal fun parseChecked(html: String): ParsedWikiPage<SubmissionPage> {
        val document = Jsoup.parse(html)
        val content = document.selectFirst(".mw-parser-output") ?: document.body()
        val rows = content.select("table").flatMap { table ->
            val all = table.select("tr")
            val headers = all.firstOrNull()?.select("> th, > td")?.map { it.text().trim() }.orEmpty()
            if (headers.take(4) == listOf("标题", "时间", "作者", "类型") && headers.size >= 5) all.drop(1)
            else emptyList()
        }
        val entries = rows.mapNotNull { row ->
            val cells = row.select("> th, > td")
            if (cells.size < 5) return@mapNotNull null

            val href = cells[0].selectFirst("a[href]")?.attr("href")?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val title = HtmlText.clean(cells[0].html()).lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            val date = HtmlText.clean(cells[1].html())
            val author = HtmlText.clean(cells[2].html())
            val type = HtmlText.clean(cells[3].html())
            val topic = HtmlText.clean(cells[4].html())

            if (title.isBlank() || title == "标题" || date == "时间") return@mapNotNull null

            SubmissionEntry(
                title = title,
                date = date,
                author = author,
                type = type,
                topic = topic,
                wikiUrl = toAbsoluteWikiUrl(href)
            )
        }

        WikiParseLogger.finishList("SubmissionParsers.parseEntries", entries, html, "rows=${rows.size}")
        return ParsedWikiPage(SubmissionPage(entries), entries.isNotEmpty(), entries.isNotEmpty() && entries.size == rows.size)
    }

    private fun toAbsoluteWikiUrl(href: String): String = when {
        href.startsWith("http://") || href.startsWith("https://") -> href
        href.startsWith("//") -> "https:$href"
        href.startsWith("/") -> "$SITE_BASE$href"
        else -> "$PAGE_BASE${href.trimStart('/')}"
    }

}
