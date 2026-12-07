package com.nekolaska.calabiyau.feature.weapon.detail.parser

import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataSection
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataValue
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** Reads bounded gameplay sections only; keeps reference-data provenance separate from base stats. */
internal object WeaponSupplementaryDataParser {
    private val detailHeadings = setOf("武器详细数据", "武器伤害")
    private val basicHeadings = setOf("武器", "武器数据", "道具数据")
    private val performanceTerms = listOf("间隔", "换弹", "拉栓", "散布", "后坐力", "切枪", "射速", "弹匣", "射程")
    private val directionalRecoilTitles = setOf("垂直后坐力", "水平后坐力")
    private val unitOnlyValues = setOf("秒", "秒/发")

    fun performance(html: String, detailParams: Map<String, String>): List<WeaponDataSection> =
        performance(WeaponArticleSections(Jsoup.parse(html)), detailParams, html.isBlank())

    fun performance(article: WeaponArticleSections, detailParams: Map<String, String>, hasOnlyWikitext: Boolean): List<WeaponDataSection> {
        val sections = mutableListOf<WeaponDataSection>()
        var sourceNotice = ""
        for (heading in article.dataHeadings(detailHeadings)) {
            val elements = article.content(heading, includeSubsections = true).toList()
            val notice = elements.asSequence().flatMap { it.select(".alert, .klbq-detail-empty").asSequence() }
                .map(::clean).firstOrNull { "仅供参考" in it && "分析" in it }.orEmpty()
            if (notice.isNotBlank()) sourceNotice = notice
            val cards = elements.flatMap { it.select(".klbq-detail-overview") }.flatMap(::readPerformanceCards)
            cards.firstOrNull()?.let { sections += it.copy(notice = notice) }
            sections += cards.drop(1)
            val cardFields = representedFields(cards)
            val tables = elements.flatMap { element ->
                if (element.tagName() == "table") listOf(element) else element.select("table.klbqtable")
            }.filter { it.hasClass("klbqtable") }
            for (table in tables) {
                if (table.text().contains("武器部位伤害系数")) continue
                val rows = table.select("tr").mapNotNull { row ->
                    val cells = row.select("> th, > td")
                    if (cells.size != 2) return@mapNotNull null
                    val label = clean(cells[0]).trimEnd('：', ':')
                    val value = clean(cells[1])
                    if (!hasRenderedValue(value) || performanceTerms.none { label.contains(it) }) return@mapNotNull null
                    WeaponDataValue(label, value)
                }.distinct()
                val title = table.selectFirst("caption")?.text()?.takeIf { it.isNotBlank() }
                    ?: if (rows.any { "后坐力" in it.label }) "后坐力" else "射击、换弹与散布"
                val missingRows = rows.filterNot { canonical(it.label, title) in cardFields }
                if (missingRows.isNotEmpty()) sections += WeaponDataSection(title, missingRows, notice)
            }
        }
        // A wikitext-only cache still has exact source numbers, but not the rendered units.
        // Do not infer units from a stat name (some values are coefficients, not seconds).
        val represented = representedFields(sections)
        val fallback = detailParams.mapNotNull { (key, value) ->
            if (performanceTerms.none { key.contains(it) } || canonical(key) in represented) return@mapNotNull null
            val text = TacticalItemEffectParser.parse("", value)
            if (text.isBlank() || text.contains("{{")) null else WeaponDataValue(key, text)
        }
        if (fallback.isNotEmpty()) sections += WeaponDataSection("详细参数（Wiki 原值）", fallback,
            sourceNotice.ifBlank { if (hasOnlyWikitext) "Wiki 模板原值，单位及来源说明请以原页面为准。" else "" })
        return sections.distinct()
    }

    private fun readPerformanceCards(overview: Element): List<WeaponDataSection> = buildList {
        for (heading in overview.select("> .klbq-detail-grid > .klbq-detail-panel > .klbq-detail-section-title")) {
            val title = clean(heading)
            val stats = heading.nextElementSibling()?.takeIf { it.hasClass("klbq-detail-stats") } ?: continue
            if (title.isBlank()) continue
            val values = stats.select("> .klbq-detail-stat").mapNotNull { row ->
                val label = row.selectFirst("> .klbq-detail-stat__label")?.let(::clean).orEmpty()
                val value = row.selectFirst("> .klbq-detail-stat__val")?.let(::clean).orEmpty()
                if (label.isBlank() || !hasRenderedValue(value)) null
                else WeaponDataValue(label, value)
            }.distinct()
            if (values.isNotEmpty()) add(WeaponDataSection(title, values))
        }

        val note = overview.selectFirst("> .klbq-detail-note") ?: return@buildList
        val formula = note.selectFirst("> code")?.let(::clean).orEmpty()
        val labelElement = note.clone().also { it.select(".klbq-detail-note__symbol, code").remove() }
        val label = clean(labelElement).trimEnd('：', ':')
        if (label.isNotBlank() && formula.isNotBlank()) {
            add(WeaponDataSection("参考公式", listOf(WeaponDataValue(label, formula))))
        }
    }

    fun mechanics(html: String): List<WeaponDataSection> = mechanics(WeaponArticleSections(Jsoup.parse(html)))

    fun mechanics(article: WeaponArticleSections): List<WeaponDataSection> {
        val groups = linkedMapOf<String, MutableList<WeaponDataValue>>()
        for (heading in article.dataHeadings(basicHeadings)) {
            var group = "武器机制"
            // Direct siblings only. Do not descend into the hero template, contents nav,
            // augmentation cards, or a transcluded site-wide list.
            for (element in article.content(heading, includeSubsections = true)) {
                if (element.tagName() == "dl") {
                    element.selectFirst("> dt")?.let { group = clean(it).trimEnd('：', ':') }
                } else if (element.tagName() == "ul") {
                    for (item in element.select("> li")) {
                        // A list heading can own a sequence of labelled stages. Keep the heading
                        // local to this item; it is not a mode change for the following siblings.
                        val steps = item.select("> ul > li")
                        if (steps.isNotEmpty()) {
                            val headingOnly = item.clone().also { it.select("> ul").remove() }
                            val title = clean(headingOnly)
                            val rows = steps.mapNotNull { labelledValue(clean(it)) }
                            if ((title.endsWith('：') || title.endsWith(':')) && rows.size == steps.size) {
                                val label = title.dropLast(1).trim()
                                if (label.isNotEmpty()) {
                                    val scoped = if (group == "武器机制") label else "$group：$label"
                                    groups.getOrPut(scoped) { mutableListOf() } += rows
                                    continue
                                }
                            }
                        }
                        labelledValue(clean(item))?.let { groups.getOrPut(group) { mutableListOf() } += it }
                    }
                }
            }
        }
        return groups.map { (title, values) -> WeaponDataSection(title, values.distinct()) }
    }

    private fun labelledValue(text: String): WeaponDataValue? {
        val parts = text.split('：', ':', limit = 2)
        return if (parts.size == 2 && parts.none { it.isBlank() }) WeaponDataValue(parts[0].trim(), parts[1].trim()) else null
    }

    private fun representedFields(sections: List<WeaponDataSection>) = sections.flatMap { section ->
        section.values.map { canonical(it.label, section.title) }
    }.toSet()

    // A blank template parameter can still render its unit suffix.
    private fun hasRenderedValue(value: String) = value.isNotBlank() && value !in unitOnlyValues && "{{" !in value

    private fun canonical(label: String, title: String = ""): String {
        val key = label.removeSuffix("时间").replace(" ", "")
            .replace("移动时散布增量", "移动散布增量").replace("静止时散布衰减", "静止散布衰减")
        if (title !in directionalRecoilTitles || "后坐力" in key) return key
        // The new cards use short labels such as “随机值下限” under both recoil directions.
        return title + key.removePrefix(title.removeSuffix("后坐力"))
    }

    private fun clean(element: Element): String {
        val copy = element.clone()
        copy.select(".smwttcontent, .smwtticon, .mw-editsection, script, style").remove()
        copy.ownerDocument()?.outputSettings()?.prettyPrint(false)
        return HtmlText.clean(copy.html())
    }
}
