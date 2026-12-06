package com.nekolaska.calabiyau.feature.wiki.extraction.parser

import com.nekolaska.calabiyau.core.wiki.WikiParseLogger
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import org.jsoup.Jsoup

object ExtractionCatalogParsers {
    fun parse(html: String, kind: ExtractionCatalogKind): List<ExtractionEntry> = parseResult(html, kind).entries

    fun parseResult(
        html: String, kind: ExtractionCatalogKind, difficulty: DropDifficulty = DropDifficulty.LEGACY
    ): ExtractionParseResult = parseResult(html, kind, difficulty, splitArticle = false)

    internal fun parseSplitArticle(html: String, difficulty: DropDifficulty): ExtractionParseResult =
        parseResult(html, ExtractionCatalogKind.DROPS, difficulty, splitArticle = true)

    private fun parseResult(
        html: String, kind: ExtractionCatalogKind, difficulty: DropDifficulty, splitArticle: Boolean
    ): ExtractionParseResult {
        val document = Jsoup.parse(html)
        val issues = mutableListOf<String>()
        val entries = when (kind) {
            ExtractionCatalogKind.DROPS -> {
                ExtractionDropParser.parse(document, difficulty, issues)
            }
            ExtractionCatalogKind.LOOT if document.selectFirst(".redirectMsg, .sec-weapon-gallery, .sec-armor-gallery") != null -> {
                // Equipment pages reuse .sec-card, but have different fields and rarity meanings.
                issues += "loot: expected supplies, found a redirect or equipment catalog"
                emptyList()
            }
            else -> {
                val prefix = if (kind == ExtractionCatalogKind.LOOT) "sec-card" else "sec-att-card"
                val qualityNames = document.select(".cardSelectOption[data-group=2]").mapNotNull {
                    val level =
                        it.attr("data-option").substringAfter('|').toIntOrNull() ?: return@mapNotNull null
                    level to it.text().trim()
                }.toMap()
                val legacyLoot =
                    kind == ExtractionCatalogKind.LOOT && document.selectFirst(".cardSelectOption[data-group=3]") == null
                val allowUnlistedPrice = document.selectFirst(".sec-price-note") != null
                document.select(".gallerygrid-item.$prefix").mapNotNull { card ->
                    ExtractionItemParser.parse(card, prefix, qualityNames, legacyLoot, allowUnlistedPrice).also {
                        if (it == null) issues += "$prefix: missing name"
                    }
                }
            }
        }
        if (splitArticle) validateSplitDropArticle(document, difficulty, entries, issues)
        // Never merge different records just because their names or pools match.
        val usedKeys = mutableMapOf<String, Int>()
        val unique = entries.map { entry ->
            val labels = mutableMapOf<String, Int>()
            entry.copy(dropPoolGroups = entry.dropPoolGroups.map { group ->
                val occurrence = labels.getOrDefault(group.label, 0)
                labels[group.label] = occurrence + 1
                group.copy(key = "${group.label}:$occurrence")
            })
        }.distinct().map { entry ->
            val occurrence = usedKeys.getOrDefault(entry.id, 0)
            usedKeys[entry.id] = occurrence + 1
            if (occurrence == 0) entry else entry.copy(id = "${entry.id}:variant-$occurrence")
        }
        if (issues.isNotEmpty()) WikiParseLogger.warnMalformed("ExtractionCatalog.${kind.name}", issues.take(8).joinToString("; "), html)
        WikiParseLogger.finishList("ExtractionCatalog.${kind.name}", unique, html)
        return ExtractionParseResult(unique, issues)
    }
}
