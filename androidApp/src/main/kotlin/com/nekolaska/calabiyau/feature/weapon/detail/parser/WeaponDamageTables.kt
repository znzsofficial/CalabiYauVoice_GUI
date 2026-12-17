package com.nekolaska.calabiyau.feature.weapon.detail.parser

import com.nekolaska.calabiyau.core.wiki.htmlHeadingLevel
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.DamageRow
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients
import org.jsoup.nodes.Element

/** Only rendered, regular-mode tables. No template or cache fallback here. */
internal object WeaponDamageTables {
    /** Wiki 将"武器伤害"章节改名为"武器详细数据"，两个标题都要能定位。 */
    private val damageSectionHeadings = setOf("武器伤害", "武器详细数据")
    private val distanceLabel = Regex("""\d+米""")

    fun rows(sections: WeaponArticleSections, isMelee: Boolean): List<DamageRow> {
        val normal = sections.regularHeadings(damageSectionHeadings)
        val sectionStart = if (normal != null) {
            damageSectionHeadings.firstNotNullOfOrNull { title ->
                normal.firstOrNull { WeaponArticleSections.headingTitle(it) == title }
            } ?: return emptyList()
        } else {
            val document = sections.document
            val headline = damageSectionHeadings.firstNotNullOfOrNull { document.getElementById(it) }
                ?: document.select("span.mw-headline").firstOrNull { it.text().trim() in damageSectionHeadings }?.parent()
                ?: return emptyList()
            headline.parent()?.takeIf { it.htmlHeadingLevel() != null } ?: headline
        }

        return sections.content(sectionStart).flatMap { element ->
            when {
                element.tagName() == "table" && element.hasClass("klbqtable") -> parseDamageTable(element, isMelee)
                // 章节内的补充说明段落（如重焰的「补充：射速为200发/分钟。」）
                element.tagName() == "p" -> supplement(element.text().trim())
                else -> emptyList()
            }
        }.toList()
    }

    /**
     * 从「武器部位伤害系数」表提取基础伤害与部位倍率（重焰等副武器页面：
     * 模板不带这些参数，仅存在于渲染的系数表中）。按 mobile 分别读取 PC/移动端，不能交叉回填。
     */
    fun coefficients(tables: List<Element>, mobile: Boolean = false): WeaponDamageCoefficients? {
        val table = tables.firstOrNull { t ->
            val title = t.selectFirst("tr")?.text().orEmpty()
            title.contains("武器部位伤害系数") && title.contains("移动端") == mobile
        } ?: return null

        var base = ""
        var head = ""
        var upper = ""
        var lower = ""
        table.select("tr").forEach { row ->
            val cells = row.select("> th, > td").map { it.text().trim() }
            var i = 0
            while (i + 1 < cells.size) {
                when (cells[i]) {
                    "基础伤害" -> base = cells[i + 1]
                    "头部" -> head = cells[i + 1]
                    "上肢" -> upper = cells[i + 1]
                    "下肢" -> lower = cells[i + 1]
                }
                i += 2
            }
        }
        if (base.isBlank() && head.isBlank()) return null
        return WeaponDamageCoefficients(base, head, upper, lower)
    }

    private fun parseDamageTable(table: Element, isMelee: Boolean): List<DamageRow> {
        val caption = table.selectFirst("caption")?.text()?.trim().orEmpty()
        // 重焰等副武器页面的"武器部位伤害系数"表是倍率说明，不是伤害值，整体排除
        if (table.text().contains("武器部位伤害系数")) return emptyList()
        val rows = table.select("tr")

        if (rows.isEmpty()) return supplement(caption)

        // 转置表（重焰等）：首行为距离列（10米/15米/20米），后续行首为部位名。
        // wiki 源码用 "|  | 10米 || 15米" 语法，距离列渲染为 td 而非 th
        val transposedHeader = rows.firstOrNull()?.select("> th, > td") ?: emptyList()
        if (transposedHeader.count { distanceLabel.matches(it.text().trim()) } >= 2) {
            return parseTransposedDamageTable(table)
        }

        val hasDistanceHeader = rows.any { row ->
            row.select("th").any { cell -> distanceLabel.matches(cell.text().trim()) }
        }

        return if (hasDistanceHeader) {
            parseDistanceDamageTable(table, caption)
        } else {
            parseSimpleDamageTable(table, caption, isMelee)
        }
    }

    /**
     * 转置伤害表（重焰等副武器）：
     * ```
     * |      | 10米 | 15米 | 20米 |
     * | 头部 | 85   | 49   | 36   |
     * | 上身 | 85   | 49   | 36   |
     * ```
     * 列为距离、行为部位，且部位名用"上身/下身"而非"上肢/下肢"。
     */
    private fun parseTransposedDamageTable(table: Element): List<DamageRow> {
        val rows = table.select("tr")
        if (rows.isEmpty()) return emptyList()

        val distances = (rows.firstOrNull() ?: return emptyList())
            .select("> th, > td")
            .map { it.text().trim() }
            .filter(distanceLabel::matches)
        if (distances.isEmpty()) return emptyList()

        val valuesByPart = mutableMapOf<String, List<String>>()
        rows.drop(1).forEach { row ->
            val cells = row.select("> th, > td")
            if (cells.size < 2) return@forEach
            val part = normalizeBodyPart(cells.firstOrNull()?.text()?.trim().orEmpty())
            if (part.isBlank()) return@forEach
            valuesByPart[part] = cells.drop(1).map { it.text().trim() }
        }

        val headValues = valuesByPart["头部"]
        val upperValues = valuesByPart["上肢"]
        val lowerValues = valuesByPart["下肢"]
        if (headValues == null && upperValues == null && lowerValues == null) return emptyList()

        return distances.mapIndexed { index, distance ->
            DamageRow(
                distance = distance,
                head = headValues?.getOrNull(index).orEmpty().ifBlank { "-" },
                upper = upperValues?.getOrNull(index).orEmpty().ifBlank { "-" },
                lower = lowerValues?.getOrNull(index).orEmpty().ifBlank { "-" }
            )
        }
    }

    private fun normalizeBodyPart(raw: String): String = when (raw) {
        "上身" -> "上肢"
        "下身" -> "下肢"
        else -> raw
    }

    private fun parseDistanceDamageTable(table: Element, caption: String): List<DamageRow> {
        val isMobile = caption.contains("移动端")
        val prefix = if (isMobile) "移动端·" else ""

        return table.select("tr").mapNotNull { row ->
            val header = row.selectFirst("th")?.text()?.trim().orEmpty()
            val valueCells = row.select("td")
            if (!distanceLabel.matches(header) || valueCells.isEmpty()) return@mapNotNull null

            if (valueCells.size == 1) {
                // 移动端单值表（重焰等）：| 10米 | 85 —— 全弹丸总伤
                DamageRow(distance = "$prefix$header", head = valueCells[0].text().trim(), upper = "", lower = "")
            } else {
                DamageRow(
                    distance = "$prefix$header",
                    head = valueCells.getOrNull(0)?.text()?.trim().orEmpty(),
                    upper = valueCells.getOrNull(1)?.text()?.trim().orEmpty(),
                    lower = valueCells.getOrNull(2)?.text()?.trim().orEmpty()
                )
            }
        }
    }

    private fun parseSimpleDamageTable(table: Element, caption: String, isMelee: Boolean): List<DamageRow> {
        val tablePrefix = caption
            .removePrefix("射击目标为靶场人形靶")
            .trim()
            .ifBlank { caption }

        return table.select("tr").flatMap { row ->
            val cells = row.select("> th, > td")
            val header = cells.firstOrNull()?.text()?.trim().orEmpty()
            val value = cells.getOrNull(1) ?: return@flatMap emptyList()
            if (header.isBlank()) return@flatMap emptyList()
            if (value.select("> dl > dt").isNotEmpty() && value.select("> ul > li").isNotEmpty()) {
                parseGroupedActions(header, value, isMelee)
            } else {
                val text = value.text().trim()
                val label = if (tablePrefix.isBlank()) header else "$tablePrefix·$header"
                if (text.isBlank()) emptyList() else listOf(DamageRow(label, text, "", ""))
            }
        }.ifEmpty { supplement(caption) }
    }

    private fun supplement(text: String): List<DamageRow> {
        if (!text.startsWith("补充：")) return emptyList()
        val note = text.removePrefix("补充：").trim()
        return if (note.isBlank()) emptyList() else listOf(DamageRow("补充", note, "", ""))
    }

    private fun parseGroupedActions(header: String, cell: Element, melee: Boolean): List<DamageRow> = buildList {
        var group = ""
        for (child in cell.children()) {
            when (child.tagName().lowercase()) {
                "dl" -> group = child.selectFirst("dt")?.text()?.trim()?.removeSuffix("：").orEmpty()
                "ul" -> for (item in child.select("> li")) {
                    val raw = item.text().trim()
                    if (raw.isBlank()) continue
                    val parts = raw.split('：', ':', limit = 2)
                    val label = listOf(header, group, parts.first().trim()).filter(String::isNotBlank).joinToString("·")
                    val damage = parts.getOrNull(1)?.trim().orEmpty()
                    // Empty melee actions leave room for a source fallback. Older bare entries are values.
                    if (melee && parts.size == 2 && damage.isBlank()) continue
                    add(DamageRow(label, damage.ifBlank { raw }, "", ""))
                }
            }
        }
    }
}
