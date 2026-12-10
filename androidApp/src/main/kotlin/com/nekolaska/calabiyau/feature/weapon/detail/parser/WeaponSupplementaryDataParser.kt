package com.nekolaska.calabiyau.feature.weapon.detail.parser

import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.core.wiki.readWikiTableDeclaration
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
    private val unpublishedValues = setOf("未公布", "尚未公布", "暂无数据", "暂未公布", "未公开", "未提供", "不适用")
    private val unavailableValues = unpublishedValues + setOf("—", "－", "-")
    private const val REFERENCE_FORMULA = "参考公式"
    private const val DETAIL_SECTION = "武器详细数据"

    data class PerformanceRead(
        val sections: List<WeaponDataSection>,
        val sourceOnly: List<WeaponDataSection>,
        val missing: List<String>
    )

    fun performance(html: String, detailParams: Map<String, String>): List<WeaponDataSection> =
        performance(WeaponArticleSections(Jsoup.parse(html)), detailParams, html.isBlank()).sections

    fun performance(
        article: WeaponArticleSections,
        detailParams: Map<String, String>,
        hasOnlyWikitext: Boolean,
        expectRenderedTemplateValues: Boolean = false,
        sourceDetailSection: String = ""
    ): PerformanceRead {
        val sections = mutableListOf<WeaponDataSection>()
        val missing = mutableListOf<String>()
        val withheld = mutableSetOf<String>()
        var sourceNotice = ""
        var wholeSectionWithheld = isSectionUnavailable(sourceDetailSection)
        var renderedTableCount = 0
        for (heading in article.dataHeadings(detailHeadings)) {
            val elements = article.content(heading, includeSubsections = true).toList()
            val notice = elements.asSequence().flatMap { it.select(".alert, .klbq-detail-empty, p, small, div").asSequence() }
                .filter { isSourceNotice(it.ownText()) || it.hasClass("alert") || it.hasClass("klbq-detail-empty") }
                .map(::clean).filter(::isSourceNotice)
                .firstOrNull().orEmpty()
            if (notice.isNotBlank()) sourceNotice = notice
            if (WeaponArticleSections.headingTitle(heading) == DETAIL_SECTION) {
                wholeSectionWithheld = wholeSectionWithheld || elements.any { isSectionUnavailable(it.text()) }
            }
            val readCardValues = mutableSetOf<Element>()
            val cards = elements.flatMap { it.select(".klbq-detail-overview") }
                .flatMap { readPerformanceCards(it, readCardValues) }
            cards.firstOrNull()?.let { sections += it.copy(notice = notice) }
            sections += cards.drop(1)

            val cardFields = representedFields(cards)
            val tableFields = mutableSetOf<String>()
            val tables = elements.flatMap { it.select("table") }
            if (WeaponArticleSections.headingTitle(heading) == DETAIL_SECTION) {
                renderedTableCount += tables.count { table -> table.select("td").any { it.text().isNotBlank() } }
            }
            for (table in tables) {
                if (table.text().contains("武器部位伤害系数")) continue
                val rows = readPerformanceRows(table)
                val published = rows.filter { hasRenderedValue(it.value) }
                val title = table.selectFirst("caption")?.text()?.takeIf { it.isNotBlank() }
                    ?: if (rows.any { "后坐力" in it.label }) "后坐力" else "射击、换弹与散布"
                withheld += rows.filter { isUnavailable(it.value) }.map { canonical(it.label, title) }
                if (!table.hasClass("klbqtable")) {
                    tableFields += published.map { canonical(it.label, title) }
                    continue
                }
                val missingRows = published.filterNot { canonical(it.label, title) in cardFields }
                if (missingRows.isNotEmpty()) sections += WeaponDataSection(title, missingRows, notice)
            }

            // Before cards the public formula label and code were in a list item.
            if (cards.none { it.title == REFERENCE_FORMULA }) {
                val formulaCandidates = elements.flatMap { it.select("li, p, div, .klbq-detail-note") }
                    .filter { "公式" in it.ownText() || (it.hasClass("klbq-detail-note") && "公式" in it.text()) }
                val formula = formulaCandidates.firstNotNullOfOrNull(::readFormula)
                if (formula != null) sections += WeaponDataSection(REFERENCE_FORMULA, listOf(formula), notice)
                else if (formulaCandidates.any { it.selectFirst("code")?.let(::clean)?.let(::hasRenderedValue) == true }) {
                    missing += REFERENCE_FORMULA
                }
            }

            val represented = representedFields(sections)
            missing += tableFields.filterNot { it in represented }.map { "表格·$it" }
            // A known value node may outlive a renamed panel, group or row class. It still
            // proves that a native card field was published, even if its container was lost.
            val publishedCardRows = elements.flatMap { it.select(".klbq-detail-stat__val, .klbq-detail-stat > code") }
            for (value in publishedCardRows) {
                if (value in readCardValues) continue
                val row = value.parent() ?: continue
                val label = row.selectFirst("> .klbq-detail-stat__label")?.let(::clean).orEmpty()
                val group = row.parent()?.previousElementSibling()?.let(::clean).orEmpty()
                val raw = clean(value)
                if (label.isNotBlank() && isUnavailable(raw)) withheld += canonical(label, group)
                if (hasRenderedValue(raw)) missing += "卡片·${label.ifBlank { "字段标签" }}"
            }
        }
        // A wikitext-only cache still has exact source numbers, but not the rendered units.
        // Do not infer units from a stat name (some values are coefficients, not seconds).
        val represented = representedFields(sections)
        val sourceValues = if (wholeSectionWithheld) emptyList() else detailParams.mapNotNull { (key, value) ->
            if (performanceTerms.none { key.contains(it) } || canonical(key) in withheld) return@mapNotNull null
            val text = TacticalItemEffectParser.parse("", value)
            if (hasRenderedValue(text)) WeaponDataValue(key, text) else null
        }
        val fallback = sourceValues.filterNot { canonical(it.label) in represented }
        if (!hasOnlyWikitext && expectRenderedTemplateValues) {
            missing += fallback.map { "性能项·${it.label}" }
            // A literal populated table is independently published by the article. Count only
            // tables in this revision; transcluded templates can legitimately change shape.
            if (!wholeSectionWithheld && countDeclaredTables(sourceDetailSection) > renderedTableCount) missing += "详细性能表格"
        }
        fun rawSection(values: List<WeaponDataValue>, notice: String) = WeaponDataSection("详细参数（Wiki 原值）", values, notice)
        if (fallback.isNotEmpty()) sections += rawSection(fallback, sourceNotice.ifBlank {
            if (hasOnlyWikitext) "Wiki 模板原值，单位及来源说明请以原页面为准。" else ""
        })
        val sourceOnly = if (sourceValues.isEmpty()) emptyList() else listOf(rawSection(
            sourceValues, "Wiki 模板原值，单位及来源说明请以原页面为准。"
        ))
        return PerformanceRead(sections.distinct(), sourceOnly, missing.distinct())
    }

    private fun readPerformanceRows(table: Element): List<WeaponDataValue> = table.select("tr").mapNotNull { row ->
        val cells = row.select("> th, > td")
        if (cells.size != 2) return@mapNotNull null
        val label = clean(cells[0]).trimEnd('：', ':')
        if (performanceTerms.none { label.contains(it) }) return@mapNotNull null
        WeaponDataValue(label, clean(cells[1]))
    }.distinct()

    private fun countDeclaredTables(source: String): Int {
        val lines = source.lineSequence().iterator()
        var count = 0
        while (lines.hasNext()) {
            if (lines.next().trimStart().startsWith("{|") && (readWikiTableDeclaration(lines)?.records ?: 0) > 0) count++
        }
        return count
    }

    private fun readPerformanceCards(overview: Element, readValues: MutableSet<Element>): List<WeaponDataSection> = buildList {
        for (heading in overview.select("> .klbq-detail-grid > .klbq-detail-panel > .klbq-detail-section-title")) {
            val title = clean(heading)
            val stats = heading.nextElementSibling()?.takeIf { it.hasClass("klbq-detail-stats") } ?: continue
            if (title.isBlank()) continue
            val values = stats.select("> .klbq-detail-stat").mapNotNull { row ->
                val label = row.selectFirst("> .klbq-detail-stat__label")?.let(::clean).orEmpty()
                val valueNode = row.selectFirst("> .klbq-detail-stat__val") ?: return@mapNotNull null
                val value = clean(valueNode)
                if (label.isBlank() || !hasRenderedValue(value)) return@mapNotNull null
                readValues.add(valueNode)
                WeaponDataValue(label, value)
            }.distinct()
            if (values.isNotEmpty()) add(WeaponDataSection(title, values))
        }

        val note = overview.selectFirst("> .klbq-detail-note") ?: return@buildList
        readFormula(note)?.let { add(WeaponDataSection(REFERENCE_FORMULA, listOf(it))) }
    }

    private fun readFormula(note: Element): WeaponDataValue? {
        val formula = note.selectFirst("code")?.let(::clean).orEmpty()
            .ifBlank { clean(note).split('：', ':', limit = 2).getOrNull(1)?.trim().orEmpty() }
        val labelElement = note.clone().also { it.select(".klbq-detail-note__symbol, code").remove() }
        val label = clean(labelElement).split('：', ':', limit = 2).first().trim()
        return if (label.isNotBlank() && hasRenderedValue(formula)) WeaponDataValue(label, formula) else null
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
    private fun hasRenderedValue(value: String) = value.isNotBlank() && value !in unitOnlyValues && !isUnavailable(value) && "{{" !in value

    private fun isSourceNotice(text: String) = "仅供参考" in text && "分析" in text

    private fun isUnavailable(value: String): Boolean = value.trimEnd('。').removeSuffix("秒/发").removeSuffix("秒").trim() in unavailableValues

    private fun isSectionUnavailable(value: String): Boolean = value.trim().trimEnd('。', '！', '!', '：', ':')
        .removePrefix("武器详细数据").removePrefix("详细数据").trimStart('：', ':', ' ') in unpublishedValues

    private fun canonical(label: String, title: String = ""): String {
        val key = label.trimEnd('：', ':').removeSuffix("时间").replace(" ", "")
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
