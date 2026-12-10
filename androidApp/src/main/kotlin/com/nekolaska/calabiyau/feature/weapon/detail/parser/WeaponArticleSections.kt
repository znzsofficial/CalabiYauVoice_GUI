package com.nekolaska.calabiyau.feature.weapon.detail.parser

import com.nekolaska.calabiyau.core.wiki.htmlHeadingLevel
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

private const val REGULAR_MODE = "常规模式"
private const val EXTRACTION_MODE = "弦溯战线模式"
internal const val EXTRACTION_PREVIEW_HEADING = "武器改造预览"
internal const val EXTRACTION_PREVIEW_ROOT = "sec-wm-root"

/** The ordinary mode used to publish flat h2 sections and now groups its h3 sections under one h2. */
internal class WeaponArticleSections(val document: Document) {
    private val article = document.selectFirst(".mw-parser-output") ?: document.body()
    private val children = article.children()
    private val regularBody = children.firstOrNull { it.htmlHeadingLevel() == 2 && headingTitle(it) == REGULAR_MODE }
        ?.let { heading -> content(heading, includeSubsections = true).toList() }

    fun regularHeadings(titles: Set<String>): List<Element>? = regularBody?.filter {
        it.htmlHeadingLevel() == 3 && headingTitle(it) in titles
    }

    fun legacyHeadings(titles: Set<String>): List<Element> = children.filter {
        it.htmlHeadingLevel() == 2 && headingTitle(it) in titles
    }

    fun extractionPreviewAnchor(weaponName: String): String? {
        val mode = legacyHeadings(setOf(EXTRACTION_MODE)).singleOrNull() ?: return null
        val preview = content(mode, includeSubsections = true).singleOrNull {
            it.htmlHeadingLevel() == 3 && headingTitle(it) == EXTRACTION_PREVIEW_HEADING
        } ?: return null
        // The widget selects its weapon from this attribute and boots by document-wide ID.
        val widget = document.select("[id=$EXTRACTION_PREVIEW_ROOT]").singleOrNull()
            ?.takeIf { it.hasClass("sec-wm") && it.attr("data-page-name") == weaponName } ?: return null
        if (content(preview).none { it === widget || it.selectFirst("#$EXTRACTION_PREVIEW_ROOT") === widget }) return null
        val headline = preview.selectFirst(".mw-headline[id]") ?: preview
        return headline.id().takeIf { it.isNotBlank() && document.getElementById(it) === headline } ?: EXTRACTION_PREVIEW_ROOT
    }

    fun missingRegularSections(titles: Set<String>): Set<String> = titles - regularHeadings(titles).orEmpty()
        .filter { heading -> content(heading, includeSubsections = true).any { it.text().isNotBlank() || it.selectFirst("img") != null } }
        .map(::headingTitle).toSet()

    fun dataHeadings(titles: Set<String>): List<Element> = regularHeadings(titles)
        ?: legacyHeadings(titles)

    fun content(heading: Element, includeSubsections: Boolean = false): Sequence<Element> {
        val level = heading.htmlHeadingLevel() ?: 6
        return generateSequence(heading.nextElementSibling()) { it.nextElementSibling() }.takeWhile { sibling ->
            val nextLevel = sibling.htmlHeadingLevel()
            nextLevel == null || (includeSubsections && nextLevel > level)
        }
    }

    fun tables(): List<Element> = regularBody?.flatMap { it.select("table.klbqtable") }
        ?: document.select("table.klbqtable")

    companion object {
        fun headingTitle(heading: Element) =
            (heading.selectFirst(".mw-headline")?.text() ?: heading.text()).trim()
    }
}

/** Source ranges keep templates under the same mode boundary, even when section titles repeat. */
internal class WeaponSourceSections(private val visible: String) {
    private val headings = headingLine.findAll(visible).map {
        Heading(it.groupValues[1].length, it.groupValues[2], it.range)
    }.toList()
    private val regular = headings.firstOrNull { it.level == 2 && it.title == REGULAR_MODE }
    // Older pages sometimes transclude the detail template without a section; modern pages put
    // both templates under their owning headings. Do not scan prototype or history sections.
    val regularSource: String = buildString {
        val start = regular?.range?.last?.plus(1) ?: 0
        val stop = headings.firstOrNull { it.range.first >= start }?.range?.first ?: visible.length
        append(visible, start, stop)
        for (title in gameplayTitles) {
            append('\n')
            append(section(title))
        }
    }

    fun publishedRegularTitles(): Set<String> = if (regular == null) emptySet()
        else regularDetailTitles.filterTo(mutableSetOf()) { section(it).isNotBlank() }

    fun section(title: String): String = sectionIn(title, regular)

    fun extractionSection(title: String): String {
        val mode = headings.singleOrNull { it.level == 2 && it.title == EXTRACTION_MODE } ?: return ""
        return sectionIn(title, mode)
    }

    private fun sectionIn(title: String, mode: Heading?): String {
        val level = mode?.let { it.level + 1 } ?: 2
        val start = mode?.range?.last ?: -1
        val end = mode?.let(::endOf) ?: visible.length
        val section = headings.singleOrNull { it.level == level && it.title == title && it.range.first in (start + 1) until end }
            ?: return ""
        val stop = headings.firstOrNull { it.range.first > section.range.last }?.range?.first ?: visible.length
        return visible.substring(section.range.last + 1, stop)
    }

    private fun endOf(heading: Heading) = headings.firstOrNull {
        it.range.first > heading.range.last && it.level <= heading.level
    }?.range?.first ?: visible.length

    private data class Heading(val level: Int, val title: String, val range: IntRange)

    private companion object {
        val gameplayTitles = setOf("武器", "武器数据", "道具数据", "武器伤害", "武器详细数据")
        val regularDetailTitles = setOf("武器数据", "武器伤害", WeaponPublishedSections.augmentationTitle)
        val headingLine = Regex("(?m)^(={1,6})[ \\t]*([^=\\r\\n]+?)[ \\t]*\\1[ \\t]*\\r?$")
    }
}
