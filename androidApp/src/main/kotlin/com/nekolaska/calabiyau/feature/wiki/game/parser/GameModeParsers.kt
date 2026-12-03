package com.nekolaska.calabiyau.feature.wiki.game.parser

import com.nekolaska.calabiyau.feature.wiki.game.model.GameModeDetail
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.game.model.ModeEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.model.EXTRACTION_MODE_PAGE
import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.core.wiki.replaceWikiTemplates
import com.nekolaska.calabiyau.core.wiki.wikiTemplates
import com.nekolaska.calabiyau.core.wiki.withoutWikiComments
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import util.wikiPathEncode

object GameModeParsers {

    private const val WIKI_BASE = "https://wiki.biligame.com/klbq/"
    private val GALLERY_REGEX = Regex("""<gallery[^>]*>[\s\S]*?</gallery>""", RegexOption.IGNORE_CASE)
    private val FILE_LINK_REGEX = Regex("""\[\[(?:文件|File):[^\]]*\]\]""", RegexOption.IGNORE_CASE)
    private val CATEGORY_LINK_REGEX = Regex("""\[\[(?:分类|Category):[^\]]*\]\]""", RegexOption.IGNORE_CASE)
    private val WIKI_LINK_ALIAS_REGEX = Regex("""\[\[([^\]|]*)\|([^\]]*)\]\]""")
    private val WIKI_LINK_REGEX = Regex("""\[\[([^\]]*)\]\]""")
    private val mapDeclaration = Regex("""(?m)^\*\s*模式地图[：:](.*)$""")
    private val mapLink = Regex("""\[\[([^\]|]+)(?:\|[^\]]+)?\]\]""")
    private val winHeading = Regex("""(?m)^==\s*获胜条件\s*==\s*$""")
    private val settingsHeading = Regex("""(?m)^==\s*模式设定\s*==\s*$""")
    private val tutorialHeading = Regex("""(?m)^==\s*玩法教学\s*==\s*$""")
    private val nextHeading = Regex("""(?m)^==[^=]""")
    private val STRIKE_REGEX = Regex("""<s>[\s\S]*?</s>""")
    private val BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val BULLET_REGEX = Regex("""^\*+\s*""")
    private val EMPTY_MAP_LINE_REGEX = Regex("""^[•\s]*模式地图：\s*$""")
    private val MARKUP_PREFIXES = charArrayOf('=', '_', '<', '*', ':', ';', '|')

    fun parseModeMapMapping(wikitext: String): Map<String, List<String>> = ModeMapMappingParser.parse(wikitext).mapping

    // The overview already renders settings, win conditions and the tutorial. Music stays on the Wiki.
    private val overviewSections = setOf("模式介绍", "模式设定", "获胜条件", "玩法教学", "模式音乐")
    private const val CATALYSTS = "催化能力"
    private fun isExtractionChapter(title: String) = title.isNotBlank() && title !in overviewSections

    fun parseModeWikitext(mode: ModeEntry, wikitext: String, maps: List<String>, html: String? = null): GameModeDetail =
        readMode(mode, ModeWikitext(wikitext), maps, html?.takeIf { mode.pageName == EXTRACTION_MODE_PAGE && it.isNotBlank() }?.let(Jsoup::parse))

    internal fun validatedOrdinaryMode(mode: ModeEntry, wikitext: String, maps: List<String>): GameModeDetail? =
        parseModeWikitext(mode, wikitext, maps).takeIf { detail ->
            sequenceOf(detail.summary, detail.settings, detail.winCondition).any { it.any(Char::isLetterOrDigit) }
        }

    internal fun validatedExtraction(mode: ModeEntry, wikitext: String, maps: List<String>, html: String?): GameModeDetail? {
        if (wikitext.isBlank() || (html != null && html.isBlank())) return null
        val document = html?.let(Jsoup::parse)
        val source = ModeWikitext(wikitext)
        val detail = readMode(mode, source, maps, document)
        if (document != null) {
            // The chapter picker and its saved reading positions are keyed by title.
            if (detail.chapters.distinctBy { it.title }.size != detail.chapters.size ||
                !completeFieldGuide(source.markup, document, ::isExtractionChapter, detail.chapters)) return null
        }
        return detail.takeIf { it.summary.isNotBlank() || it.settings.isNotBlank() || it.winCondition.isNotBlank() || it.chapters.isNotEmpty() }
    }

    internal fun validatedQiuqiuMode(mode: ModeEntry, wikitext: String, html: String): GameModeDetail? {
        val source = ModeWikitext(wikitext)
        val document = Jsoup.parse(html)
        val chapters = parseFieldGuide(document, String::isNotBlank, mode.articleUrl, requireFilledCells = true)
        if (chapters.distinctBy { it.title }.size != chapters.size ||
            !completeFieldGuide(source.markup, document, String::isNotBlank, chapters)) return null

        val tutorial = chapters.singleOrNull { it.title == "玩法教学" }
            ?.blocks?.joinToString("\n") { it.content.text } ?: return null
        if (!completeCatalystTable(source.markup, document)) return null

        // The article names 晶源演算域 in prose; it does not link to a map article.
        val overview = readMode(mode, source, emptyList(), document = null)
        if (overview.winCondition.isBlank() || overview.settings.isBlank()) return null
        return overview.copy(tutorial = tutorial, chapters = chapters.filter { it.title !in overviewSections })
    }

    private fun completeCatalystTable(source: String, document: Document): Boolean {
        val article = document.selectFirst(".mw-parser-output") ?: return false
        val heading = article.children().singleOrNull {
            it.tagName() == "h2" && it.selectFirst(".mw-headline")?.text() == CATALYSTS
        } ?: return false
        val table = heading.fieldGuideChapterNodes().singleOrNull { it.isFieldGuideTable() } ?: return false

        val section = fieldGuideSourceSections(source, level = 2)
            .singleOrNull { it.first == CATALYSTS }?.second ?: return false
        val lines = section.lineSequence().map { it.trimStart() }
            .dropWhile { !it.startsWith("{|") }.drop(1).takeWhile { !it.startsWith("|}") }

        // Keep numeric annotations paired with the row that declares them.
        val declaredRows = buildList<List<String>> {
            val row = StringBuilder()
            var hasData = false
            fun finishRow() {
                if (hasData) add(row.toString().wikiTemplates("标注数值").map { it.arguments.firstOrNull().orEmpty() })
                row.clear()
                hasData = false
            }
            for (line in lines) {
                if (line.startsWith("|-")) finishRow()
                else {
                    if (line.startsWith('|') && !line.startsWith("|+")) hasData = true
                    row.appendLine(line)
                }
            }
            finishRow()
        }
        if (declaredRows.isEmpty() || declaredRows.any { it.isEmpty() || it.any(String::isBlank) }) return false

        val renderedRows = table.fieldGuideTableRows().drop(1).map { row ->
            row.select(".klbq-num").filter { it.closest("table") === table }.map { it.text() }
        }
        return declaredRows == renderedRows
    }

    private fun readMode(mode: ModeEntry, source: ModeWikitext, maps: List<String>, document: Document?): GameModeDetail {
        val visible = source.markup
        val body = GALLERY_REGEX.replace(visible, "").replaceWikiTemplates { template ->
            if (template.name == "按键") template.arguments.firstOrNull().orEmpty() else ""
        }
        val enc = mode.pageName.wikiPathEncode()
        val extraction = mode.pageName == EXTRACTION_MODE_PAGE
        val summary = firstProseLine(body.substringBefore("\n=="), source).ifBlank {
            if (extraction) galleryTutorial(visible, source) else ""
        }
        val modeMaps = if (extraction && maps.isEmpty()) {
            mapDeclaration.find(visible)?.groupValues?.get(1)
                ?.let { line -> mapLink.findAll(line).map { it.groupValues[1].trim() }.filterNot(source::containsLiteral).toList() }
                .orEmpty()
        } else maps

        return GameModeDetail(
            name = mode.displayName,
            summary = summary,
            winCondition = source.restoreProse(cleanSection(extractSection(body, winHeading))),
            settings = source.restoreProse(cleanSection(extractSection(body, settingsHeading))),
            maps = modeMaps,
            wikiUrl = "$WIKI_BASE$enc",
            chapters = if (extraction && document != null) {
                parseFieldGuide(document, ::isExtractionChapter, mode.articleUrl)
            } else emptyList(),
            tutorial = if (mode.pageName == MobileGameModes.SOLO.pageName) {
                galleryTutorial(extractSection(visible, tutorialHeading), source).ifBlank {
                    source.restoreProse(cleanSection(extractSection(body, tutorialHeading)))
                }
            } else "",
            mobileOnly = mode.mobileOnly
        )
    }

    private fun galleryTutorial(text: String, source: ModeWikitext): String =
        GALLERY_REGEX.find(text)?.value.orEmpty().lineSequence()
            .filter { it.trim().startsWith("文件:") || it.trim().startsWith("File:") }
            .filter { '|' in it }.map { HtmlText.clean(it.substringAfter('|').replace("'''", "")) }
            .map(source::restoreProse)
            .filter { it.isNotBlank() }.joinToString("\n")

    private fun firstProseLine(text: String, source: ModeWikitext): String =
        text.lineSequence()
            .map { line ->
                line.trim()
                    .replace(FILE_LINK_REGEX, "")
                    .replace(BR_REGEX, "")
                    .trim()
            }
            .filter { line ->
                line.isNotBlank() &&
                    line.first() !in MARKUP_PREFIXES &&
                    !line.startsWith("[[分类:") &&
                    !line.startsWith("[[Category:")
            }
            .map(source::restoreProse)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

    private fun extractSection(wikitext: String, pattern: Regex): String {
        val match = pattern.find(wikitext) ?: return ""
        val start = match.range.last + 1
        val nextSection = nextHeading.find(wikitext, start)
        val end = nextSection?.range?.first ?: wikitext.length
        return wikitext.substring(start, end)
    }

    private fun cleanSection(text: String): String {
        val stripped = text
            .replace(FILE_LINK_REGEX, "")
            .replace(CATEGORY_LINK_REGEX, "")
            .replace(WIKI_LINK_ALIAS_REGEX, "$2")
            .replace(WIKI_LINK_REGEX, "$1")
            .replace(STRIKE_REGEX, "")
            .replace(HTML_TAG_REGEX, "")

        val lines = stripped.lineSequence().mapNotNull { raw ->
            val trimmed = raw.trim()
            when {
                trimmed.isEmpty() -> ""
                trimmed.startsWith(":") -> null
                trimmed.startsWith(";") -> trimmed.trimStart(';').trim().removeSuffix("：")
                else -> trimmed.replace(BULLET_REGEX, "• ").takeUnless(EMPTY_MAP_LINE_REGEX::matches)
            }
        }

        return buildString {
            var pendingBlank = false
            for (line in lines) {
                if (line.isEmpty()) {
                    pendingBlank = isNotEmpty()
                    continue
                }
                if (pendingBlank) append('\n')
                if (isNotEmpty()) append('\n')
                append(line)
                pendingBlank = false
            }
        }.trim()
    }
}

/** Nowiki is visible prose but its contents must be opaque to the mode markup readers. */
internal class ModeWikitext(raw: String) {
    private val uncommented = raw.withoutWikiComments()
    private val prefix = generateSequence("\uE000") { it + '\uE000' }.first { it !in uncommented }
    private val token = Regex("${prefix}(\\d+)\uE001")
    private val literals = mutableListOf<String>()
    val markup = nowiki.replace(uncommented) { match ->
        val index = literals.size
        literals.add(match.groupValues[1])
        "$prefix$index\uE001"
    }

    fun containsLiteral(text: String): Boolean = token.containsMatchIn(text)

    fun restoreProse(text: String): String = token.replace(text) { literals[it.groupValues[1].toInt()] }.trim()

    private companion object {
        val nowiki = Regex("""<nowiki(?:\s+[^>]*?)?\s*(?:/>|>([\s\S]*?)(?:</nowiki\s*>|\z))""", RegexOption.IGNORE_CASE)
    }
}
