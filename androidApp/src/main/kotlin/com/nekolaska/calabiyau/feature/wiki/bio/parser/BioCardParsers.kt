package com.nekolaska.calabiyau.feature.wiki.bio.parser

import com.nekolaska.calabiyau.core.wiki.htmlHeadingLevel
import com.nekolaska.calabiyau.core.wiki.WikiParseLogger
import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.feature.wiki.bio.model.CardRefreshProbability
import com.nekolaska.calabiyau.feature.wiki.bio.model.MobileCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.PcCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.SharedDeck
import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.feature.wiki.bio.imageCardId
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

object BioCardParsers {
    private val cardIdsParam = Regex("""(?:var|let|const)\s+cardIdsParam\s*=\s*(["'])(.*?)\1""")
    private val factionParam = Regex("""(?:var|let|const)\s+factionParam\s*=\s*(["'])(.*?)\1""")

    // ZombieCardList.json reserves 超弦体 bit 72. The PC gallery renders its empty shell too.
    // A real name or effect must immediately opt the row back into normal validation.
    private fun pcItems(document: Element) = document.select(".gallerygrid-item.zombie-card").filterNot { item ->
        item.attr("data-param3") == "超弦体" && item.attr("data-param2") == "角色" &&
            item.selectFirst(".zombie-card__name")?.hasText() == false &&
            item.selectFirst(".zombie-card__desc .zombie-card__value")?.hasText() == false &&
            item.attr("data-param6").isBlank() &&
            item.selectFirst(".zombie-card__imagebox img")?.let { imageCardId(it.attr("alt")) } == "20251009"
    }

    internal fun hasNamedCards(html: String, mobile: Boolean): Boolean {
        val cardClass = if (mobile) "zombie-card-mobile" else "zombie-card"
        val document = Jsoup.parse(html)
        if (document.selectFirst(".error, .scribunto-error, .redirectMsg") != null) return false
        val cards = if (mobile) document.select(".gallerygrid-item.$cardClass") else pcItems(document)
        return cards.isNotEmpty() && cards.all { it.selectFirst(".${cardClass}__name")?.hasText() == true }
    }

    fun parsePcCards(
        html: String,
        refreshProbabilityMap: Map<String, CardRefreshProbability>
    ): List<PcCard> {
        val document = Jsoup.parse(html)
        val items = pcItems(document)

        val cards = items.mapNotNull { item ->
            val name = item.selectFirst(".zombie-card__name")?.text()?.trim()
                .orEmpty()
                .ifBlank { "未知卡牌" }

            val roles = HtmlText.clean(item.selectFirst(".zombie-card__roles")?.html().orEmpty())
                .split('、', ',', '/', '\n')
                .map { it.trim() }
                .filter { it.isNotBlank() && it != "无" }

            PcCard(
                name = name,
                faction = item.attr("data-param3"),
                rarity = item.attr("data-param1").toIntOrNull() ?: 0,
                category = item.attr("data-param2"),
                defaultTag = item.attr("data-param4"),
                acquireType = item.attr("data-param5"),
                releaseDate = item.attr("data-param6"),
                maxLevel = HtmlText.clean(item.selectFirst(".zombie-card__stat .zombie-card__value")?.html().orEmpty()),
                effect = HtmlText.detail(item.selectFirst(".zombie-card__desc .zombie-card__value")),
                roles = roles,
                imageUrl = item.selectFirst(".zombie-card__imagebox img")?.let { img ->
                    img.attr("data-src").ifBlank { img.attr("src") }
                }.let { WikiImageUrls.originalFromThumbnail(it) },
                refreshProbability = refreshProbabilityMap[name],
                cardId = item.selectFirst(".zombie-card__imagebox img")?.let { image ->
                    imageCardId(image.attr("alt")) ?: imageCardId(image.attr("data-src")) ?: imageCardId(image.attr("src"))
                }.orEmpty()
            )
        }

        return WikiParseLogger.finishList("BioCardApi.parsePcCards", cards, html, "items=${items.size}")
    }

    fun parseRefreshProbabilities(html: String): Map<String, CardRefreshProbability> {
        val document = Jsoup.parse(html)
        val heading = document.selectFirst("span#卡牌刷新概率表")
        val table = generateSequence(heading?.parent()) { it.nextElementSibling() }
            .flatMap { element -> sequenceOf(element).plus(element.select("table.klbqtable")) }
            .firstOrNull { it.tagName() == "table" && it.hasClass("klbqtable") }

        if (table == null) {
            WikiParseLogger.warnMalformed("BioCardApi.parseRefreshProbabilities", "missing refresh probability table", html)
            return emptyMap()
        }

        val items = mutableMapOf<String, CardRefreshProbability>()
        for (row in table.select("tr").drop(1)) {
            val cells = row.select("> th, > td").map { HtmlText.clean(it.html()) }
            if (cells.size < 5 || cells[0].isBlank()) return emptyMap()
            val name = cells[0]
            val probability = CardRefreshProbability(
                stage1 = cells[1],
                stage2 = cells[2],
                stage3 = cells[3],
                stage4 = cells[4]
            )
            if (items.put(name, probability)?.let { it != probability } == true) return emptyMap()
        }

        return WikiParseLogger.finishMap("BioCardApi.parseRefreshProbabilities", items, html)
    }

    fun parseMobileCards(html: String): List<MobileCard> {
        val document = Jsoup.parse(html)
        val items = document.select(".gallerygrid-item.zombie-card-mobile").map { item ->
            MobileCard(
                name = item.selectFirst(".zombie-card-mobile__name")?.text()?.trim().orEmpty().ifBlank { "未知卡牌" },
                faction = item.attr("data-param1"),
                category = item.attr("data-param2"),
                rarity = item.attr("data-param3").toIntOrNull() ?: 0,
                maxLevel = HtmlText.clean(item.selectFirst(".zombie-card-mobile__stat .zombie-card-mobile__value")?.html().orEmpty()),
                effect = HtmlText.detail(item.selectFirst(".zombie-card-mobile__desc .zombie-card-mobile__value")),
                imageUrl = item.selectFirst(".zombie-card-mobile__imagebox img")?.let { img ->
                    img.attr("data-src").ifBlank { img.attr("src") }
                }.let { WikiImageUrls.originalFromThumbnail(it) }
            )
        }.toList()

        return WikiParseLogger.finishList("BioCardApi.parseMobileCards", items, html)
    }

    private const val CARD_NAMES = ".zombie-card-name, .zombie-card-item-name, .card-name"

    /** The share code is optional. Every declared deck and card still needs a readable identity. */
    internal fun hasCompleteDecks(html: String): Boolean {
        val root = Jsoup.parse(html).selectFirst(".mw-parser-output") ?: return false
        if (root.selectFirst(".error, .scribunto-error, .redirectMsg") != null) return false
        val tables = root.select("table.klbqtable")
        return tables.isNotEmpty() && tables.all { table ->
            if (table.selectFirst("tr")?.selectFirst("th[colspan]")?.hasText() != true) return@all false
            val names = table.select(CARD_NAMES)
            val cards = table.select(".zombie-card-item")
            if (cards.isNotEmpty() || names.isNotEmpty() || table.selectFirst("th:contains(卡牌)") != null) {
                names.isNotEmpty() && names.all { it.hasText() } && cards.all { it.selectFirst(CARD_NAMES)?.hasText() == true }
            } else {
                // Older shares can contain just a code, with no card list or editor index.
                val cell = table.selectFirst("tr:has(th:contains(分享ID)) td") ?: return@all false
                BioDeckShareCodecs.normalizeShareCode(cell.text()).isNotBlank() || cell.select("script").any {
                    cardIdsParam.find(it.data())?.groupValues?.get(2)?.isNotBlank() == true
                }
            }
        }
    }

    fun parseDecks(
        html: String,
        cardIndexMapByFaction: Map<String, Map<String, Int>>
    ): List<SharedDeck> {
        val document = Jsoup.parse(html)
        val rootChildren = document.select(".mw-parser-output").firstOrNull()?.children().orEmpty()
        var currentFaction = "卡组"
        val decks = mutableListOf<SharedDeck>()

        rootChildren.forEach { element ->
            if (element.htmlHeadingLevel() != null) {
                val title = element.selectFirst("span.mw-headline")?.text()?.trim().orEmpty()
                if (title == "超弦体卡组" || title == "晶源体卡组") {
                    currentFaction = title
                }
                return@forEach
            }

            val tables = when {
                element.tagName() == "table" && element.hasClass("klbqtable") -> listOf(element)
                else -> element.select("table.klbqtable")
            }

            tables.forEach { table ->
                parseDeckTable(table, currentFaction, cardIndexMapByFaction)?.let { decks += it }
            }
        }

        return WikiParseLogger.finishList("BioCardApi.parseDecks", decks, html)
    }

    private fun parseDeckTable(
        table: Element,
        faction: String,
        cardIndexMapByFaction: Map<String, Map<String, Int>>
    ): SharedDeck? {
        val rows = table.select("tr")
        if (rows.isEmpty()) return null

        val title = rows.firstOrNull()?.selectFirst("th[colspan]")?.text()?.trim().orEmpty()
        
        val author = table.selectFirst("tr:has(th:contains(分享作者)) td")?.text()?.trim().orEmpty()
        val shareIdCell = table.selectFirst("tr:has(th:contains(分享ID)) td")
        val shareIdText = shareIdCell?.text().orEmpty()
        val shareId = BioDeckShareCodecs.normalizeShareCode(shareIdText).ifBlank {
            val normalizedFaction = normalizeDeckFaction(faction)
            extractShareIdFromDynamicScript(shareIdCell?.html().orEmpty(), normalizedFaction, cardIndexMapByFaction)
        }
        val intro = HtmlText.detail(table.selectFirst("tr:has(th:contains(介绍)) td"))
        val cardNames = table.select(CARD_NAMES)
            .map { it.text().trim() }
            .filter { it.isNotBlank() }
            .distinct()

        if (title.isBlank() && shareId.isBlank() && cardNames.isEmpty()) return null
        return SharedDeck(
            faction = faction,
            title = title.ifBlank { "未命名卡组" },
            author = author,
            shareId = shareId,
            intro = intro,
            cardNames = cardNames
        )
    }

    private fun normalizeDeckFaction(raw: String): String {
        return raw.removeSuffix("卡组").trim()
    }

    private fun extractShareIdFromDynamicScript(
        html: String,
        fallbackFaction: String,
        cardIndexMapByFaction: Map<String, Map<String, Int>>
    ): String {
        if (html.isBlank()) return ""

        // The share component is inline <script> content; use Jsoup's data() instead of
        // regexing the full HTML so nested quotes/markup can't break the match.
        for (script in Jsoup.parse(html).select("script")) {
            val scriptData = script.data()
            val ids = cardIdsParam.find(scriptData)?.groupValues?.get(2) ?: continue
            if (ids.isBlank()) continue
            val faction = factionParam.find(scriptData)?.groupValues?.get(2)?.trim()
                ?.takeIf { it.isNotBlank() } ?: fallbackFaction
            val cardIndexMap = cardIndexMapByFaction[faction].orEmpty()
            val cardIndexes = mutableListOf<Int>()
            // Every explicitly supplied ID must be known; a partial deck is not this deck.
            for (id in ids.split(',')) {
                val index = cardIndexMap[id.trim()] ?: return ""
                cardIndexes += index
            }
            if (ids.split(',').map { it.trim() }.distinct().size != cardIndexes.distinct().size) return ""
            return runCatching {
                BioDeckShareCodecs.encodeShareCode(cardIndexes, faction)
            }.getOrDefault("")
        }
        return ""
    }

}
