package com.nekolaska.calabiyau.feature.wiki.extraction.parser

import com.nekolaska.calabiyau.core.wiki.HtmlText
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

internal fun content(element: Element?, remove: String? = null): String {
    if (element == null) return ""
    val copy = element.clone()
    copy.select("style, script, .smwttcontent, .smwtticon, .mw-editsection").remove()
    if (remove != null) copy.select(remove).remove()
    copy.select("li").forEach { it.prependText("• ") }
    val doc = Jsoup.parseBodyFragment(copy.html())
    doc.outputSettings().prettyPrint(false)
    return HtmlText.clean(doc.body().html())
}

/** Drop-table keys use compact text; item descriptions and effect fields keep their original paragraphs. */
internal fun itemProse(element: Element?, remove: String? = null): String {
    val copy = element?.clone() ?: return ""
    copy.select(".smwttcontent, .smwtticon, .mw-editsection").remove()
    if (remove != null) copy.select(remove).remove()
    copy.select("li").forEach { it.prependText("• ") }
    return HtmlText.detail(copy)
}

internal fun headerKey(value: String): String = value.replace('（', '(').replace('）', ')')
    .filterNot { it.isWhitespace() || it == '\u00a0' }

private val poolItemCount = Regex("""(\d+)\s*项""")
private val qualityLabel = Regex("""^Q(\d+)(?:\s+.*)?$""")
private val namedQualityCodes = mapOf("优秀" to 1, "精致" to 2, "卓越" to 3, "完美" to 4, "传说" to 5)

// Some full-table rows expand the exclusive modifier without a separating space.
private const val joinedExclusiveDropChip = "sec-drop-chipsec-drop-chip--ex"
internal const val dropChipSelector = ".sec-drop-chip, .$joinedExclusiveDropChip"
internal fun Element.isExclusiveDropChip() = hasClass("sec-drop-chip--ex") || hasClass(joinedExclusiveDropChip)

internal fun declaredPoolItemCount(text: String): Int? = poolItemCount.matchEntire(text)?.groupValues?.get(1)?.toIntOrNull()

/** 臻藏 is a combined heading: its chips can come from raw Q5 or Q8. CSS color is not an ID. */
internal fun qualityCode(label: String): Int? =
    namedQualityCodes[label] ?: qualityLabel.matchEntire(label)?.groupValues?.get(1)?.toIntOrNull()
