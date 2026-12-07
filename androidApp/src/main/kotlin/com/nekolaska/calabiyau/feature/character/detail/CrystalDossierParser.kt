package com.nekolaska.calabiyau.feature.character.detail

import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.core.wiki.wikiArticleTitle
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CrystalDossier
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.InfoPair
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import util.wikiPathEncode

internal object CrystalDossierParser {
    private const val LEVEL_RULE = "每提升1级"
    private const val LEGACY_HEADING = "晶源体设定&数值"
    private val wikiRoot = URI("https://wiki.biligame.com/klbq/")
    private val combatFields = listOf(
        "初始血量", "初始护甲", "5级默认血量", "5级默认护甲",
        "10级默认血量", "10级默认护甲", "普攻基础伤害", "重击基础伤害"
    )

    fun parse(
        params: Map<String, String>,
        document: Document?,
        cnVoiceActor: String,
        jpVoiceActor: String,
        cleanWikitext: (String?) -> String
    ): CrystalDossier {
        fun sourceValue(label: String): String? =
            HtmlText.clean(cleanWikitext(params[label])).takeIf { it.isNotBlank() }

        val rows = document?.let(::renderedRows).orEmpty()
        fun renderedValue(label: String): Element? = rows.filter { it.label == label }.singleOrNull()?.value

        val voice = renderedValue("声优")
        val combatValues = buildList {
            combatFields.forEach { label -> sourceValue(label)?.let { add(InfoPair(label, it)) } }
            // This rule belongs to the rendered dossier; it is absent from the character's source parameters.
            HtmlText.detail(renderedValue(LEVEL_RULE)).takeIf { it.isNotBlank() }?.let { add(InfoPair(LEVEL_RULE, it)) }
        }
        return CrystalDossier(
            id = sourceValue("ID"),
            zodiac = sourceValue("星座"),
            combatValues = combatValues,
            cnVoiceActorUrl = findActorArticle(voice, cnVoiceActor),
            jpVoiceActorUrl = findActorArticle(voice, jpVoiceActor)
        )
    }

    private data class RenderedRow(val label: String, val value: Element)

    private fun renderedRows(document: Document): List<RenderedRow> {
        val grids = document.select(".klbq-zombie-dossier > .klbq-zombie-block > .klbq-zombie-info-grid")
        val legacyTables = document.select("table.role-profile-table").filter { table ->
            val heading = table.previousElementSibling()?.takeIf { it.tagName() == "h2" } ?: return@filter false
            (heading.selectFirst(".mw-headline") ?: heading).text() == LEGACY_HEADING
        }
        if (grids.size + legacyTables.size != 1) return emptyList()
        grids.singleOrNull()?.let { grid ->
            return grid.children().filter { it.hasClass("klbq-zombie-info") }
                .mapNotNull { readRow(it, "span", "strong") }
        }
        val table = legacyTables.single()
        return table.select("tr").filter { it.closest("table") === table }
            .mapNotNull { readRow(it, "th", "td") }
    }

    private fun readRow(row: Element, labelTag: String, valueTag: String): RenderedRow? {
        val cells = row.children()
        if (cells.size != 2) return null
        val (label, value) = cells
        if (label.tagName() != labelTag || value.tagName() != valueTag) return null
        return RenderedRow(label.text(), value)
    }

    private fun findActorArticle(voice: Element?, name: String): String? {
        if (voice == null || name.isBlank() || name.endsWith(".php", ignoreCase = true)) return null
        val validLinks = voice.select("a[href]:not(.new):not(.mw-redirect)").count {
            it.text() == name && isExactArticle(it.attr("href").trim(), name)
        }
        return if (validLinks == 1) "$wikiRoot${name.wikiPathEncode()}" else null
    }

    private fun isExactArticle(href: String, name: String): Boolean {
        if (wikiArticleTitle(href) != name) return false
        val uri = runCatching { wikiRoot.resolve(href) }.getOrNull() ?: return false
        val defaultPort = if (uri.scheme == "https") 443 else 80
        return uri.rawQuery == null && uri.rawFragment == null && (uri.port == -1 || uri.port == defaultPort)
    }
}
