package com.nekolaska.calabiyau.feature.wiki.extraction.parser

import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** Paired overview/colspan panel tables, including the pre-split container snapshots. */
internal object ExtractionContainerParser {
    private val columns = setOf("名称", "来源类别", "子类", "件数概率", "掉落池")
    private val legacyColumns = columns + setOf("档次", "专属池")
    private const val togglePrefix = "mw-customtoggle-sec-"
    private const val panelPrefix = "mw-customcollapsible-sec-"
    private const val panelSelector = "[id^=$panelPrefix]"
    private val rawContainerId = Regex("""\d+""")
    private val expandPoolCount = Regex("""展开\s+(\d+)\s*项(?:\s*[（(]\s*新增\s*(\d+)\s*[）)])?""")
    private val containerTableCount = Regex("""(容器|基点难度|升变难度|危峰难度)掉落全表[（(]\s*(\d+)\s*个容器[）)]""")

    fun parseResult(html: String, difficulty: DropDifficulty = DropDifficulty.LEGACY): ExtractionParseResult {
        val root = Jsoup.parse(html)
        val heading = root.select("h2").map { content(it) }.singleOrNull { "掉落全表" in it }
        val declaration = heading?.let {
            if (difficulty.isLegacy) containerTableCount.find(it) else containerTableCount.matchEntire(it)
        }
        val expectedHeadingPrefix = if (difficulty.isLegacy) "容器" else "${difficulty.label}难度"
        if (declaration != null && declaration.groupValues[1] != expectedHeadingPrefix) {
            return ExtractionParseResult(emptyList(), listOf("container-table: difficulty mismatch"))
        }
        val declared = declaration?.groupValues?.get(2)?.toIntOrNull()
        val scope = if (difficulty.isLegacy) "c" else difficulty.key
        val scopedPanelPrefix = "$panelPrefix$scope-"
        val scopedTogglePrefix = "$togglePrefix$scope-"
        val issues = mutableListOf<String>()
        val entries = mutableListOf<ExtractionEntry>()
        val usedIds = mutableSetOf<String>()
        val usedPanels = mutableSetOf<Element>()
        root.select("table").forEach { table ->
            val rows = table.select("tr").filter { it.closest("table") === table }
            val header = rows.firstOrNull { row ->
                row.childrenSize() >= columns.size && row.children().map { headerKey(content(it)) }.containsAll(columns)
            } ?: return@forEach
            val headers = header.children().map { headerKey(content(it)) }
            val keys = headers.toSet()
            if ((keys != columns && (!difficulty.isLegacy || keys != legacyColumns)) || headers.size != keys.size ||
                header.children().any { it.hasAttr("rowspan") || it.hasAttr("colspan") }) {
                issues += "container-table: unsupported/ambiguous headers"
                return@forEach
            }
            // Index panels only from standalone, full-width rows in this table. Order is immaterial.
            val panelsById = mutableMapOf<String, Element>()
            val metadataRows = rows.dropWhile { it !== header }.drop(1).filter { row ->
                val panels = row.select(panelSelector).filter { it.closest("table") === table }
                if (panels.isEmpty()) return@filter true
                val panel = panels.singleOrNull()
                val id = panel?.id()?.removePrefix(scopedPanelPrefix)?.takeIf(rawContainerId::matches)
                val cell = row.children().singleOrNull()
                if (cell == null || cell.tagName() != "td" || cell.hasAttr("rowspan") ||
                    cell.attr("colspan") != headers.size.toString() || panel == null || id == null) {
                    issues += "container-table: malformed panel row"
                } else if (panelsById.put(id, panel) != null) issues += "container-table: duplicate panel $id"
                false
            }
            metadataRows.forEach rowLoop@{ row ->
                val cells = row.children().filter { it.tagName() in setOf("td", "th") }
                if (cells.size != headers.size || cells.any { it.hasAttr("rowspan") || it.hasAttr("colspan") }) {
                    issues += "container-table: incomplete metadata row"
                    return@rowLoop
                }
                val values = cells.map { content(it) }
                if (values.map(::headerKey) == headers) return@rowLoop
                val fields = headers.zip(values).toMap()
                val name = fields.getValue("名称")
                val category = fields.getValue("来源类别")
                val pool = fields.getValue("掉落池")
                val poolCell = cells[headers.indexOf("掉落池")]
                val toggles = poolCell.allElements.flatMap { element ->
                    element.classNames().filter { it.startsWith(togglePrefix) }
                }
                val id = toggles.singleOrNull()?.removePrefix(scopedTogglePrefix)?.takeIf(rawContainerId::matches)
                if (id == null && !difficulty.isLegacy) {
                    issues += "container-table: missing/mismatched toggle ($name)"
                    return@rowLoop
                }
                // Blank cells are lost metadata. An explicit dash still reports a count as unknown.
                fields.filterValues { it.isBlank() }.keys.forEach { issues += "container-table: missing $it ($name)" }
                val groups = if (id == null) {
                    // An explicit dash (as in the old airdrop row) publishes neither an ID nor a pool.
                    if (toggles.isNotEmpty() || pool != "—") issues += "container-table: missing toggle"
                    emptyList()
                } else {
                    if (!usedIds.add(id)) issues += "container-table: duplicate container $id"
                    val panel = panelsById[id]
                    if (panel == null) {
                        issues += "container-table: missing panel $id"
                        emptyList()
                    } else {
                        usedPanels.add(panel)
                        val counts = expandPoolCount.matchEntire(pool)?.groups
                        val expected = counts?.get(1)?.value?.toIntOrNull()
                        if (expected == null) issues += "container-table: missing total $id"
                        val exclusive = counts?.get(2)?.value
                        if (exclusive != null && (difficulty.isLegacy ||
                                exclusive.toIntOrNull() != panel.select(dropChipSelector).count { it.isExclusiveDropChip() })) {
                            issues += "container-table: exclusive total mismatch $id"
                        }
                        parseGroups(panel, issues).also { groups ->
                            if (expected != groups.sumOf { it.items.size }) issues += "container-table: total mismatch $id"
                        }
                    }
                }
                val containerId = id?.let(difficulty::containerId)
                val rawCount = fields.getValue("件数概率")
                val countState = dropCountState(rawCount)
                val displayCount = if (!difficulty.isLegacy && countState == DropCountState.UNKNOWN && rawCount != "—") {
                    "暂不可用"
                } else rawCount
                entries += ExtractionEntry(
                    id = "container:${containerId ?: "unpublished:$name:$category"}", name = name,
                    category = category, sourceCategory = category,
                    tags = listOfNotNull(fields["子类"], fields["档次"]).filter { it.isNotBlank() },
                    fields = fields.filterKeys { it !in setOf("名称", "掉落池", "来源类别") }
                        .map { (key, value) -> ExtractionField(key, if (key == "件数概率") displayCount else value) },
                    type = ExtractionEntryType.DROP_POOL, containerId = containerId, dropPoolGroups = groups,
                    dropCountState = countState
                )
            }
            // Difficulty-wide material lists outside the table are page metadata.
            if (table.select(dropChipSelector).any { it.closest("table") === table && it.closest(panelSelector) == null }) {
                issues += "container-table: chip outside panel"
            }
        }
        root.select(panelSelector).forEach {
            if (it !in usedPanels) issues += "container-table: orphan panel"
        }
        if (declared == null) issues += "container-table: missing/ambiguous declared container count"
        else if (declared != entries.size) issues += "container-table: declared container count mismatch"
        if (entries.map { it.id }.distinct().size != entries.size) issues += "container-table: ambiguous records"
        return ExtractionParseResult(entries, issues)
    }

    private fun parseGroups(panel: Element, issues: MutableList<String>): List<ExtractionDropPoolGroup> {
        val groups = mutableListOf<ExtractionDropPoolGroup>()
        var label: String? = null
        var count: Int? = null
        panel.select(".sec-drop-pool__q, .sec-drop-pool__chips").forEach { element ->
            if (element.hasClass("sec-drop-pool__q")) {
                if (label != null) issues += "container-pool: missing chips"
                label = content(element.select(".sec-drop-pool__tag").singleOrNull()).takeIf { it.isNotBlank() }
                count = declaredPoolItemCount(content(element.select(".sec-drop-pool__cnt").singleOrNull()))
                if (label == null || count == null) issues += "container-pool: missing group metadata"
            } else {
                val exclusiveItems = mutableSetOf<String>()
                val items = element.select(dropChipSelector).map { chip ->
                    content(chip).also { if (chip.isExclusiveDropChip()) exclusiveItems += it }
                }
                if (label == null || items.any { it.isBlank() } || count != items.size) issues += "container-pool: group mismatch"
                label?.let { groups += ExtractionDropPoolGroup(it, items, qualityCode(it), "$it:${groups.size}", exclusiveItems) }
                label = null
                count = null
            }
        }
        if (label != null) issues += "container-pool: unfinished group"
        if (panel.select(dropChipSelector).size != groups.sumOf { it.items.size }) issues += "container-pool: orphan chips"
        return groups
    }
}
