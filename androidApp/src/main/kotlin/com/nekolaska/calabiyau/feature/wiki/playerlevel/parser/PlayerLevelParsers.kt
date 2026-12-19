package com.nekolaska.calabiyau.feature.wiki.playerlevel.parser

import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.feature.wiki.ParsedWikiPage
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PLAYER_LEVEL_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelEntry
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelPage
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelReward
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelRewardItem
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelWeapon
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import util.wikiPathEncode

object PlayerLevelParsers {
    private val levelHeader = Regex("""^!\s*(\d+)\s*$""")
    private val experience = Regex("""(?:\d+|\d{1,3}(?:,\d{3})+)""")
    private val fileTitle = Regex("""\[\[(?:文件|File):([^|\]]+)""")
    private val experienceHeading = Regex("""(?m)^==\s*等级经验值\s*==\s*$""")
    private val rewardsHeading = Regex("""(?m)^==\s*等级奖励\s*==\s*$""")
    private val rewardLevel = Regex("""(?m)^[!|]\s*(\d+)\s*级\s*$""")
    private val nextSection = Regex("""(?m)^(?:==|\[\[分类:)""")
    private const val ICON = "span.items-icon, span.item-icon"
    private const val ICON_TEXT = "span.items-icon-text, span.item-icon__text"
    private const val ICON_BOX = "span.items-icon-img, span.item-icon__img"

    fun parseHtml(html: String, wikitext: String? = null): PlayerLevelPage = parseChecked(html, wikitext).value

    internal fun parseChecked(html: String, wikitext: String?): ParsedWikiPage<PlayerLevelPage> {
        val document = Jsoup.parse(html)
        document.select("#toc, .mw-editsection, style, script, sup.reference, .references, .mw-references-wrap").remove()
        val content = document.selectFirst(".mw-parser-output") ?: document.body()
        val rendered = Levels()
        val source = parseWikitextLevels(wikitext.orEmpty())
        val rewards = Rewards()
        var heading = ""
        var intro = ""
        var complete = true
        val headings = mutableSetOf<String>()
        for (element in content.select("h2,table")) {
            if (element.tagName() == "h2") {
                heading = element.cleanText()
                if (!headings.add(heading)) complete = false
                if (heading == "等级奖励") {
                    intro = element.nextElementSibling()?.takeIf { it.tagName() == "p" }?.cleanText().orEmpty()
                }
                continue
            }
            val rows = element.select("tr")
            val headers = rows.firstOrNull()?.select("th,td")?.map { it.cleanText() }.orEmpty()
            when {
                headers.size in 2..3 && headers[0] == "等级" && headers[1] in setOf("升级所需经验", "经验") &&
                    (headers.size == 2 || headers[2] in setOf("等级框样式", "头像框")) -> {
                    if (heading != "等级经验值" || rows.size < 2) complete = false
                    rendered.parseTable(rows.drop(1), headers.size)
                }
                headers.size == 3 && headers[0] == "等级" && headers[1] in setOf("道具奖励", "道具") &&
                    headers[2] in setOf("解锁武器", "武器") -> {
                    if (heading != "等级奖励" || rows.size < 2) complete = false
                    rows.drop(1).forEach(rewards::parseRow)
                }
                else -> complete = false
            }
        }

        // Some responses expose experience only in wikitext. When both views declare it,
        // match by level, retaining HTML-only rows and the source's original frame links.
        val levels = rendered.entries.toMutableMap()
        if (rendered.entries.isNotEmpty() && source.entries.isNotEmpty() && rendered.entries.keys != source.entries.keys) {
            complete = false
        }
        for ((level, entry) in source.entries) {
            val htmlEntry = levels[level]
            if (htmlEntry != null && htmlEntry.requiredExp != entry.requiredExp) complete = false
            levels[level] = entry.copy(frameImageUrl = entry.frameImageUrl ?: htmlEntry?.frameImageUrl)
        }
        val declaredRewards = section(wikitext.orEmpty(), rewardsHeading)
        if (rewardLevel.findAll(declaredRewards).any { (it.groupValues[1].toIntOrNull() ?: 0) !in rewards.entries }) {
            complete = false
        }
        val page = PlayerLevelPage("玩家等级", PLAYER_LEVEL_PAGE_URL, intro, levels.values.sortedBy { it.level },
            rewards.entries.values.toList(), rewards.notes.joinToString("\n").ifBlank { null })
        return ParsedWikiPage(page, levels.isNotEmpty() || page.rewards.isNotEmpty(),
            complete && rendered.complete && source.complete && rewards.complete && levels.isNotEmpty() && page.rewards.isNotEmpty())
    }

    private class Levels {
        val entries = mutableMapOf<Int, PlayerLevelEntry>()
        var complete = true

        fun add(level: Int?, raw: String?, frame: String?) {
            val exp = raw?.takeIf { experience.matches(it) }?.replace(",", "")?.toIntOrNull()
            val maxLevel = level == 500 && raw in listOf("", "-", "—", "满级")
            if (level == null || level !in 1..500 || level in entries || (exp == null && !maxLevel)) {
                complete = false
                return
            }
            entries[level] = PlayerLevelEntry(level, exp, frame, null)
        }

        fun parseTable(rows: List<Element>, width: Int) {
            var remaining = 0
            var frame: String? = null
            for (row in rows) {
                val cells = row.select("th,td")
                val frameCell = cells.getOrNull(2)
                if (cells.size !in 2..width || row.selectFirst("[colspan]") != null || cells.take(2).any { it.hasAttr("rowspan") }) {
                    complete = false
                    continue
                }
                if (remaining == 0) frame = null
                if (frameCell != null) {
                    if (remaining > 0) complete = false
                    remaining = frameCell.attr("rowspan").toIntOrNull()?.coerceAtLeast(1) ?: 1
                    frame = WikiImageUrls.originalFromThumbnail(frameCell.selectFirst("img")?.attr("src"))
                }
                add(cells[0].cleanText().toIntOrNull(), cells[1].cleanText(), frame)
                if (remaining > 0) remaining--
            }
            if (remaining > 0) complete = false
        }
    }

    private fun section(text: String, heading: Regex): String {
        val start = heading.find(text)?.range?.last?.plus(1) ?: return ""
        val end = nextSection.find(text, start)?.range?.first ?: text.length
        return text.substring(start, end)
    }

    private fun parseWikitextLevels(text: String): Levels {
        val result = Levels()
        val lines = section(text, experienceHeading).lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        var frame: String? = null
        for ((index, line) in lines.withIndex()) {
            if (line.startsWith("{|")) frame = null
            if (line == "|-" && lines.getOrNull(index + 1)?.let { it != "|}" && !it.startsWith('!') } == true) {
                result.complete = false
            }
            if (!line.startsWith('!')) continue
            val level = levelHeader.matchEntire(line)?.groupValues?.get(1)?.toIntOrNull()
            if (level == null && line.removePrefix("!").trim().substringBefore("!!").trim() in
                setOf("等级", "升级所需经验", "经验", "等级框样式", "头像框")) continue
            val raw = lines.getOrNull(index + 1)?.takeIf { it.startsWith('|') && it != "|-" && it != "|}" }
                ?.removePrefix("|")?.trim()
            val file = fileTitle.find(lines.getOrNull(index + 2).orEmpty())?.groupValues?.get(1)?.trim()
            if (!file.isNullOrEmpty()) frame = "https://wiki.biligame.com/klbq/Special:Redirect/file/${file.wikiPathEncode()}"
            result.add(level, raw, frame)
        }
        return result
    }

    private class Rewards {
        val entries = mutableMapOf<Int, PlayerLevelReward>()
        val notes = mutableListOf<String>()
        var complete = true

        fun parseRow(row: Element) {
            val cells = row.select("th,td")
            if (cells.size == 1 && cells[0].attr("colspan") == "3") {
                val note = cells[0].cleanText()
                if (note.isBlank() || note.removeSuffix("级").toIntOrNull() != null) complete = false else notes += note
                return
            }
            val level = cells.firstOrNull()?.cleanText()?.removeSuffix("级")?.trim()?.toIntOrNull()
            if (level == null || level !in 1..500 || level in entries || cells.size != 3 || row.selectFirst("[colspan],[rowspan]") != null) {
                complete = false
                return
            }
            val icons = cells[1].select(ICON)
            val items = icons.mapNotNull { icon ->
                val name = icon.select(ICON_TEXT).singleOrNull()?.cleanText().orEmpty()
                if (name.isBlank()) return@mapNotNull null
                val boxes = icon.select(ICON_BOX)
                val box = boxes.singleOrNull()
                val count = box?.attr("data-count")?.toIntOrNull()
                if (boxes.size > 1 || (icon.selectFirst("[data-count]") != null && count == null)) complete = false
                val quality = icon.classNames().firstOrNull { it.startsWith("items-quality-") || it.startsWith("item-icon--quality-") }
                    ?.substringAfterLast('-')?.toIntOrNull()
                PlayerLevelRewardItem(name, count, quality, WikiImageUrls.originalFromThumbnail(box?.selectFirst("img")?.attr("src")))
            }
            val links = cells[2].select("a")
            val weapons = links.mapNotNull { link ->
                val name = link.cleanText().takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val url = link.attr("href").takeIf { it.isNotBlank() }?.let { if (it.startsWith("http")) it else "https://wiki.biligame.com$it" }
                PlayerLevelWeapon(name, url)
            }
            if (items.size != icons.size || weapons.size != links.size) complete = false
            // Account for unrecognized siblings even when another icon in the same cell survived.
            icons.remove()
            links.remove()
            if (cells.drop(1).any { it.selectFirst("img,[data-count]") != null || it.cleanText().any { c -> c.isLetterOrDigit() } }) complete = false
            if (items.isEmpty() && weapons.isEmpty()) complete = false else entries[level] = PlayerLevelReward(level, items, weapons)
        }
    }

    private fun Element.cleanText(): String = text().collapseWikiWhitespace().trim()
}
