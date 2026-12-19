package com.nekolaska.calabiyau.feature.wiki.achievement.parser

import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.feature.wiki.ParsedWikiPage
import com.nekolaska.calabiyau.feature.wiki.readCatalogGalleries
import com.nekolaska.calabiyau.feature.wiki.achievement.model.ACHIEVEMENT_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementItem
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementPage
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementSection
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLDecoder

object AchievementParsers {

    fun parseHtml(html: String): AchievementPage = parseChecked(html).value

    internal fun parseChecked(html: String): ParsedWikiPage<AchievementPage> {
        val document = Jsoup.parse(html)
        document.select("#toc, .mw-editsection, style, script, sup.reference, .references, .mw-references-wrap").remove()
        val content = document.selectFirst(".mw-parser-output") ?: document.body()
        val galleries = readCatalogGalleries(content, parse = ::parseItem)
        val page = AchievementPage(
            title = "成就",
            wikiUrl = ACHIEVEMENT_PAGE_URL,
            sections = galleries.value.map { (name, items) -> AchievementSection(name, items) }
        )
        return ParsedWikiPage(page, galleries.readable, galleries.complete)
    }

    private fun parseItem(item: Element, category: String, level: String?): AchievementItem? {
        val name = item.selectFirst(".gallerytext big")?.cleanText().orEmpty()
        if (name.isBlank()) return null
        val text = HtmlText.detail(item.selectFirst(".gallerytext p"))
        val condition = text.substringAfter("获得方式：", "").trim()
        val image = item.selectFirst(".thumb a.image img")
        val imageUrl = image?.attr("src")?.takeIf { it.isNotBlank() }?.let(WikiImageUrls::originalFromThumbnail)
        val fileHref = item.selectFirst(".thumb a.image")?.attr("href").orEmpty()
        val fileName = fileHref.substringAfterLast(':', "").takeIf { it.isNotBlank() }
            ?.let { URLDecoder.decode(it, "UTF-8") }

        return AchievementItem(
            category = category,
            level = level,
            name = name,
            flavorText = HtmlText.detail(item.selectFirst(".gallerytext small")),
            condition = condition,
            imageUrl = imageUrl,
            fileName = fileName
        )
    }

    private fun Element.cleanText(): String {
        val copy = clone()
        copy.select("style,script,.mw-editsection").remove()
        return copy.text().collapseWikiWhitespace().trim()
    }
}
