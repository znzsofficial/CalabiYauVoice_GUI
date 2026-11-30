package com.nekolaska.calabiyau.feature.wiki.item.parser

import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.feature.wiki.item.model.ItemInfo
import com.nekolaska.calabiyau.feature.wiki.item.model.Quality
import org.jsoup.Jsoup

object ItemCatalogParsers {
    private const val CARD_SELECTOR = "div.klbq-item-card"

    fun parseItems(html: String): List<ItemInfo> = parse(html, requireComplete = false).orEmpty()

    internal fun parseCompleteItems(html: String): List<ItemInfo>? = parse(html, requireComplete = true)

    private fun parse(html: String, requireComplete: Boolean): List<ItemInfo>? {
        val document = Jsoup.parse(html)
        // Older cached fragments may lack the wrapper. When present, it owns the catalog.
        val root = if (requireComplete) document.selectFirst(".mw-parser-output") ?: document else document
        // PC / 移动端均使用此结构；旧表格页面已下线，不再解析 CardSelectTr。
        val cards = root.select(CARD_SELECTOR)
        if (requireComplete && (cards.isEmpty() || root.selectFirst(".error, .scribunto-error") != null)) return null
        val items = cards.mapNotNull { card ->
            // Parse each nested card separately; none of its fields can fill an outer card.
            val ownedFields = if (card.select(CARD_SELECTOR).any { it !== card }) {
                card.clone().also { copy ->
                    copy.select(CARD_SELECTOR).filter { it !== copy }.forEach { it.remove() }
                }
            } else card
            val name = ownedFields.selectFirst(".klbq-item-card__name")?.text()?.trim().orEmpty()
            if (name.isBlank()) return@mapNotNull null
            val quality = Quality.fromLevel(card.attr("data-param2"))
            ItemInfo(
                name = name,
                category = card.attr("data-param1").trim().ifBlank { "其他" },
                quality = quality,
                qualityName = quality?.displayName.orEmpty(),
                description = HtmlText.detail(ownedFields.selectFirst("[class*=desc]")),
                iconUrl = WikiImageUrls.originalFromThumbnail(
                    ownedFields.selectFirst("[class*=imagebox] img[src]")?.attr("src")?.takeIf { it.isNotBlank() }
                )
            )
        }
        if (requireComplete && items.size != cards.size) return null
        return items.distinct()
    }
}
