package com.nekolaska.calabiyau.feature.wiki.game.parser

import com.nekolaska.calabiyau.core.wiki.htmlHeadingLevel
import com.nekolaska.calabiyau.core.wiki.wikiTemplates
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock.Kind
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideChapter
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModesPage
import com.nekolaska.calabiyau.feature.wiki.game.model.modeArticleTitle
import com.nekolaska.calabiyau.feature.wiki.game.model.sections
import org.jsoup.Jsoup
import java.net.URI

private const val SUPPORTED_MODES = "支持模式"
private const val MODE_BUTTONS = "游戏模式按钮"
private const val SEASON_DATES = "历史赛季时间"
private const val SEASON_REWARDS = "赛季奖励"
private val rankChapters = listOf("弦能排位", "晶源排位")

internal fun parseMobileGameModes(wikitext: String, html: String): MobileGameModesPage? {
    val document = Jsoup.parse(html)
    val article = document.selectFirst(".mw-parser-output") ?: return null
    val headingIds = article.children().filter { (it.htmlHeadingLevel() ?: 0) >= 2 }
        .map { it.selectFirst(".mw-headline")?.id().orEmpty() }
    if (headingIds.any(String::isBlank) || headingIds.distinct().size != headingIds.size) return null

    val source = ModeWikitext(wikitext).markup
    val chapters = parseFieldGuide(document, String::isNotBlank, MobileGameModes.overviewUrl,
        originalTableSection = SEASON_REWARDS, sourceLinkHeadings = setOf(SEASON_DATES, SEASON_REWARDS), requireFilledCells = true)
    if (chapters.distinctBy { it.title }.size != chapters.size ||
        !completeFieldGuide(source, document, String::isNotBlank, chapters, originalTableSection = SEASON_REWARDS)) return null

    val sourceChapters = fieldGuideSourceSections(source, level = 2)
    if (sourceChapters.map { it.first } != chapters.map { it.title }) return null
    if (sourceChapters.sumOf { (_, body) -> body.wikiTemplates(MODE_BUTTONS).size } != source.wikiTemplates(MODE_BUTTONS).size) return null
    if (chapters.zip(sourceChapters).any { (chapter, section) -> !chapter.hasDeclaredModeButtons(section.second) }) return null

    // A complete HTML outline alone can still contain no dates or no usable reward table links.
    for (title in rankChapters) {
        val chapter = chapters.singleOrNull { it.title == title } ?: return null
        if (!chapter.hasRankedSections()) return null
    }
    return MobileGameModesPage(chapters)
}

private fun FieldGuideChapter.hasDeclaredModeButtons(source: String): Boolean {
    val supported = sections().singleOrNull { it.depth == 0 && it.label == SUPPORTED_MODES } ?: return false
    val declaredSection = fieldGuideSourceSections(source, level = 3)
        .singleOrNull { it.first == SUPPORTED_MODES }?.second ?: return false
    val declarations = declaredSection.wikiTemplates(MODE_BUTTONS)
    if (declarations.size != source.wikiTemplates(MODE_BUTTONS).size) return false
    val declaredModes = declarations.flatMap { it.arguments.filter(String::isNotBlank) }
    if (declaredModes.isEmpty()) return false

    val links = blocks.withIndex().filter { it.value.isModeButton }
    return links.size == declaredModes.size && links.zip(declaredModes).all { (indexed, name) ->
        val (index, block) = indexed
        val link = block.content.spans.single()
        // 游戏模式按钮's positional names render as exact 战斗模式/<name> articles (121610).
        val target = link.url?.let { URI.create(it) } ?: return@all false
        val canonical = URI.create(extractionArticleUrl(modeArticleTitle(name)))
        index in supported.blocks && link.text == name &&
            target.scheme == canonical.scheme && target.rawAuthority == canonical.rawAuthority &&
            target.path == canonical.path && target.rawQuery == null && target.rawFragment == null
    }
}

private fun FieldGuideChapter.hasRankedSections(): Boolean {
    val sections = sections()
    val dates = sections.singleOrNull { it.depth == 0 && it.label == SEASON_DATES } ?: return false
    val rewards = sections.singleOrNull { it.depth == 0 && it.label == SEASON_REWARDS } ?: return false
    val dateBlocks = blocks.slice(dates.blocks)
    return dateBlocks.any { it.kind == Kind.RECORD } && dateBlocks.any { it.kind == Kind.LINK } &&
        blocks.slice(rewards.blocks).count { it.kind == Kind.LINK } >= 2
}
