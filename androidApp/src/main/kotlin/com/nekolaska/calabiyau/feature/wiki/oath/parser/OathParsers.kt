package com.nekolaska.calabiyau.feature.wiki.oath.parser

import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.feature.wiki.ParsedWikiPage
import com.nekolaska.calabiyau.feature.wiki.oath.model.OathBirthdayGift
import com.nekolaska.calabiyau.feature.wiki.oath.model.OathBondItem
import com.nekolaska.calabiyau.feature.wiki.oath.model.OathBondSection
import com.nekolaska.calabiyau.feature.wiki.oath.model.OathFavorGift
import com.nekolaska.calabiyau.feature.wiki.oath.model.OathLevel
import com.nekolaska.calabiyau.feature.wiki.oath.model.OathPage
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

object OathParsers {

    private const val WIKI_URL = "https://wiki.biligame.com/klbq/%E8%AA%93%E7%BA%A6"
    private val giftSources = setOf("常驻礼物", "活动礼物")

    fun parseHtml(html: String): OathPage = parseChecked(html).value

    internal fun parseChecked(html: String): ParsedWikiPage<OathPage> {
        val document = Jsoup.parse(html)
        val content = document.selectFirst(".mw-parser-output") ?: document.body()
        content.select("style,script,.mw-editsection").remove()
        val levels = mutableListOf<OathLevel>()
        val birthdays = mutableListOf<OathBirthdayGift>()
        val gifts = mutableListOf<OathFavorGift>()
        val bonds = mutableListOf<OathBondSection>()
        var complete = true

        // The navigation identifies panels by fragment, independently of their DOM order.
        val tabs = mutableMapOf<String, String>()
        for (link in content.select(".tab-nav a")) {
            val target = link.attr("href").substringAfter('#', "")
            val character = link.cleanText()
            if (target.isBlank() || character.isBlank() || target in tabs || character in tabs.values) {
                complete = false
            } else tabs[target] = character
        }
        val panels = mutableMapOf<Element, String>()
        val labels = tabs.values.toSet()
        for (panel in content.select(".tab-pane")) {
            val id = panel.attr("id")
            val character = tabs.remove(id)
            val table = panel.select("table").singleOrNull()
            if (character == null || table == null || (id in labels && id != character)) complete = false
            else panels[table] = character
        }

        var heading = ""
        val sections = mutableSetOf<String>()
        for (element in content.select("h2,h3,table")) {
            if (element.tagName() != "table") {
                heading = element.cleanText()
                continue
            }
            val rows = element.select("tr")
            val headers = rows.firstOrNull()?.select("th,td")?.map { it.cleanText() }.orEmpty()
            val character = panels[element]
            val section = when {
                character != null && headers.size == 2 && headers[0] == "名称" && headers[1] in setOf("简介", "描述") -> "羁绊:$character"
                character != null -> null
                headers == listOf("誓约等级", "等级名称", "升级所需好感度", "累计所需好感度") ||
                    headers == listOf("等级", "名称", "所需", "累计") -> "誓约等级"
                headers == listOf("礼物名称", "适用角色", "简介", "效果") ||
                    headers == listOf("礼物", "角色", "描述", "效果") -> "生日礼物"
                heading in giftSources && headers.size > 3 && (headers.take(3) == listOf("礼物名称", "简介", "礼物稀有度") ||
                    headers.take(3) == listOf("名称", "描述", "稀有度")) -> heading
                else -> null
            }
            if (section == null || !sections.add(section) || rows.size < 2) {
                complete = false
                continue
            }
            val items = mutableListOf<OathBondItem>()
            val names = mutableSetOf<String>()
            val characters = if (section in giftSources) headers.drop(3) else emptyList()
            val ambiguous = characters.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            for (row in rows.drop(1)) {
                val cells = row.select("th,td")
                val name = cells.firstOrNull()?.cleanText().orEmpty()
                if (cells.size != headers.size || name.isBlank() || !names.add(name) || row.selectFirst("[colspan],[rowspan]") != null) {
                    complete = false
                    continue
                }
                val image = cells[0].firstImageUrl()
                when (section) {
                    "誓约等级" -> {
                        val level = OathLevel(name, cells[1].cleanText(), cells[2].cleanText(), cells[3].cleanText())
                        val terminal = level.requiredFavor.isBlank() && row === rows.lastOrNull()
                        if ((name.toIntOrNull() ?: 0) <= 0 || level.name.isBlank() || level.totalFavor.none { it.isDigit() } ||
                            (!terminal && level.requiredFavor.none { it.isDigit() })) complete = false
                        else levels += level
                    }
                    "生日礼物" -> {
                        val gift = OathBirthdayGift(name, cells[1].cleanText(), cells[2].prose(), cells[3].prose(), image)
                        if (gift.character.isBlank() || gift.description.isBlank() || gift.effect.isBlank()) complete = false
                        else birthdays += gift
                    }
                    in giftSources -> {
                        // Never compact blank headers: the original column is the only safe key for a value.
                        val favor = characters.mapIndexedNotNull { index, key ->
                            val value = cells[index + 3].cleanText()
                            if (key.isBlank() || key in ambiguous || value.toIntOrNull() == null) null else key to value
                        }.toMap()
                        if (favor.size != characters.size) complete = false
                        val gift = OathFavorGift(name, cells[1].prose(), cleanRarity(cells[2].cleanText()), section, favor, image)
                        if (favor.isEmpty() || gift.description.isBlank() || gift.rarity.isBlank()) complete = false else gifts += gift
                    }
                    else -> {
                        val description = cells[1].prose()
                        if (description.isBlank()) complete = false else items += OathBondItem(name, description, image)
                    }
                }
            }
            if (character != null && items.isNotEmpty()) bonds += OathBondSection(character, items)
        }
        val page = OathPage("誓约", parseSummary(content), WIKI_URL, levels, birthdays, gifts, bonds)
        val readable = levels.isNotEmpty() || birthdays.isNotEmpty() || gifts.isNotEmpty() || bonds.isNotEmpty()
        val roster = birthdays.map { it.character }.toSet()
        return ParsedWikiPage(page, readable, complete && levels.isNotEmpty() && roster.isNotEmpty() &&
            roster.size == birthdays.size && tabs.isEmpty() && bonds.map { it.character }.toSet() == roster &&
            gifts.map { it.source }.toSet() == giftSources && gifts.all { it.favorByCharacter.keys == roster })
    }

    private fun parseSummary(content: Element): String {
        val introHeading = content.select("span.mw-headline#简介").firstOrNull()?.parent()
        val paragraphs = generateSequence(introHeading?.nextElementSibling()) { it.nextElementSibling() }
            .takeWhile { it.tagName() !in setOf("h2", "h3") }
            .filter { it.tagName() == "p" }
            .map { it.text().trim() }
            .filter { it.isNotBlank() }
            .toList()
        return paragraphs.joinToString("\n")
    }

    private fun Element.prose(): String = HtmlText.detail(this)

    private fun Element.cleanText(): String = text().collapseWikiWhitespace().trim()

    private fun Element.firstImageUrl(): String? {
        val src = selectFirst("img")?.attr("src")?.takeIf { it.isNotBlank() } ?: return null
        return WikiImageUrls.originalFromThumbnail(src)
    }

    private fun cleanRarity(raw: String): String {
        return raw.replace(Regex("^\\d+\\s*"), "").trim()
    }
}
