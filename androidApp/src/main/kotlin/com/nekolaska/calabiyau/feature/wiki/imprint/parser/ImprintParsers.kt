package com.nekolaska.calabiyau.feature.wiki.imprint.parser

import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.feature.wiki.ParsedWikiPage
import com.nekolaska.calabiyau.feature.wiki.readCatalogGalleries
import com.nekolaska.calabiyau.feature.wiki.imprint.model.ImprintItem
import com.nekolaska.calabiyau.feature.wiki.imprint.model.ImprintPage
import com.nekolaska.calabiyau.feature.wiki.imprint.model.ImprintSection
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

object ImprintParsers {
    private val quotedName = Regex("【([^】]+)】")
    private val leadingColon = Regex("""^\s*[:：]\s*""")
    private val iconLevel = Regex("""335\d+([1-4])""")
    private val namedLevel = Regex("""等级\s*([1-4])""")

    private const val WIKI_URL = "https://wiki.biligame.com/klbq/%E5%8D%B0%E8%BF%B9"
    private val levels = setOf("等级1印迹", "等级2印迹", "等级3印迹", "等级4印迹")

    fun parseHtml(html: String): ImprintPage = parseChecked(html).value

    internal fun parseChecked(html: String): ParsedWikiPage<ImprintPage> {
        val document = Jsoup.parse(html)
        document.select("#toc, .mw-editsection, style, script").remove()
        val content = document.selectFirst(".mw-parser-output") ?: document.body()
        val galleries = readCatalogGalleries(content, levels) { card, _, _ -> parseImprint(card) }
        val page = ImprintPage(
            title = "印迹",
            notice = parseNotice(content),
            wikiUrl = WIKI_URL,
            sections = galleries.value.map { (name, items) -> ImprintSection(name, items) }
        )
        return ParsedWikiPage(page, galleries.readable, galleries.complete)
    }

    private fun parseNotice(content: Element): String {
        val text = content.selectFirst(".heimu-toggle, .ambox, .note, p")?.cleanText().orEmpty()
        return text.takeIf { it.contains("印迹") || it.contains("公测") }.orEmpty()
    }

    private fun parseImprint(item: Element): ImprintItem? {
        val text = item.cleanText()
        val name = item.selectFirst("b, strong")?.cleanText().orEmpty()
        if (name.isBlank() || name.startsWith("获得方式")) return null
        return ImprintItem(
            name = name,
            quote = quotedName.find(text)?.groupValues?.get(1).orEmpty(),
            obtainMethod = text.substringAfter("获得方式：", "").replace(leadingColon, "").trim(),
            level = parseLevelFromImage(item) ?: parseLevelFromName(name),
            imageUrl = item.firstImageUrl()
        )
    }

    private fun parseLevelFromImage(element: Element): Int? {
        val src = element.selectFirst("img")?.attr("alt").orEmpty()
            .ifBlank { element.selectFirst("img")?.attr("src").orEmpty() }
        return iconLevel.find(src)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun parseLevelFromName(name: String): Int? {
        return namedLevel.find(name)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun Element.cleanText(): String {
        val copy = clone()
        copy.select("style,script,.mw-editsection").remove()
        return copy.text().collapseWikiWhitespace().trim()
    }

    private fun Element.firstImageUrl(): String? {
        val src = selectFirst("img")?.attr("src")?.takeIf { it.isNotBlank() } ?: return null
        return WikiImageUrls.originalFromThumbnail(src)
    }
}
