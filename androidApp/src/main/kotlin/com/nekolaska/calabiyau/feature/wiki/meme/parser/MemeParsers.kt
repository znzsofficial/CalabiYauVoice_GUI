package com.nekolaska.calabiyau.feature.wiki.meme.parser

import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.feature.wiki.ParsedWikiPage
import com.nekolaska.calabiyau.feature.wiki.meme.model.MemeEntry
import com.nekolaska.calabiyau.feature.wiki.meme.model.MemeOfficialIssue
import com.nekolaska.calabiyau.feature.wiki.meme.model.MemePage
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

object MemeParsers {

    fun parsePage(html: String): MemePage = parseChecked(html).value

    internal fun parseChecked(html: String): ParsedWikiPage<MemePage> {
        val document = Jsoup.parse(html)
        document.select("#toc, .mw-editsection, style, script, sup.reference, .references, .mw-references-wrap").remove()
        val content = document.selectFirst(".mw-parser-output") ?: document.body()
        val headings = content.select("h2").groupBy { it.headingText() }
        val official = headings["官方编写"]?.singleOrNull()?.let(::elementsUntilNextH2).orEmpty()
        val editor = headings["编辑编写"]?.singleOrNull()?.let(::elementsUntilNextH2).orEmpty()
        val titles = official.flatMap { it.select(".tab-nav a").map { link -> link.cleanText() } }
        val images = official.flatMap { it.select("img") }
        val issues = images.mapIndexedNotNull { i, image ->
            val url = image.imageUrl() ?: return@mapIndexedNotNull null
            val title = if (titles.size == images.size) titles[i] else ""
            MemeOfficialIssue(title.ifBlank { "官方编写 ${i + 1}" }, url)
        }
        val entries = parseEditorEntries(editor)
        val complete = issues.isNotEmpty() && images.size == issues.size &&
            (titles.isEmpty() || (titles.size == issues.size && titles.none { it.isBlank() })) &&
            entries.isNotEmpty() && editor.sumOf { it.select("dt").size } == entries.size
        return ParsedWikiPage(MemePage(issues, entries), issues.isNotEmpty() || entries.isNotEmpty(), complete)
    }

    private fun parseEditorEntries(elements: List<Element>): List<MemeEntry> {
        val entries = mutableListOf<MemeEntry>()
        var currentTitle: String? = null
        val descriptionParts = mutableListOf<String>()

        fun flush() {
            val title = currentTitle?.trim(' ', '：', ':').orEmpty()
            val description = descriptionParts.joinToString("\n")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
            if (title.isNotBlank() && description.isNotBlank()) entries += MemeEntry(title, description)
            descriptionParts.clear()
        }

        elements.forEach { element ->
            when (element.tagName()) {
                "dl" -> {
                    flush()
                    currentTitle = element.selectFirst("dt")?.cleanText()?.takeIf { it.isNotBlank() }
                }
                "p" -> {
                    val text = element.cleanText()
                    if (currentTitle != null && text.isNotBlank()) descriptionParts += text
                }
                "ul", "ol" -> {
                    if (currentTitle != null) {
                        element.select("li").map { it.cleanText() }.filter { it.isNotBlank() }.forEach { descriptionParts += it }
                    }
                }
            }
        }
        flush()
        return entries
    }

    private fun elementsUntilNextH2(heading: Element): List<Element> {
        return generateSequence(heading.nextElementSibling()) { it.nextElementSibling() }
            .takeWhile { it.tagName() != "h2" }
            .toList()
    }

    private fun Element.headingText(): String = selectFirst(".mw-headline")?.cleanText().orEmpty().ifBlank { cleanText() }

    private fun Element.cleanText(): String {
        val copy = clone()
        copy.select("style,script,.mw-editsection").remove()
        return copy.text().collapseWikiWhitespace().trim()
    }

    private fun Element.imageUrl(): String? {
        val src = attr("src").takeIf { it.isNotBlank() } ?: return null
        return WikiImageUrls.originalFromThumbnail(src)
    }
}
