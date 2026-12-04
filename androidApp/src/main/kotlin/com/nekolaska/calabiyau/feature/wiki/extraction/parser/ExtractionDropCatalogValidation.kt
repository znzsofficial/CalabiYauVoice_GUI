package com.nekolaska.calabiyau.feature.wiki.extraction.parser

import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntryType
import org.jsoup.nodes.Element

private val mapSection = Regex("""地图场景容器(?:[（(]\s*(\d+)\s*个[）)])?""")
private val itemListTitle = Regex("""^(?:共用)?物品清单\s*·""")
private val tierSourceCount = Regex("""^本档\s*(\d+)\s*只(?:晶源体|怪)""")
private val tierBlueprintCount = Regex("""[（·]\s*图纸\s*(\d+)\s*(?=[·）])""")
internal const val unpublishedDropChip = "【敬请期待】"

internal fun declaresGroupedMapLists(heading: String, intro: String): Boolean =
    mapSection.matches(heading) && intro.contains("组下方是该组的完整物品清单")

/** A publishable article needs its own difficulty marker and real content after the final heading. */
internal fun validateSplitDropArticle(root: Element, difficulty: DropDifficulty, entries: List<ExtractionEntry>, issues: MutableList<String>) {
    val body = root.selectFirst(".mw-parser-output")
    if (content(body?.select(".sec-rev__nav > b")?.singleOrNull()) != difficulty.label) {
        issues += "drop-catalog: missing/mismatched ${difficulty.label} article marker"
    }
    val sources = entries.filter { it.type == ExtractionEntryType.DROP_SOURCE }
    val sections = sources.groupBy { it.category }
    if (ordinaryDropSection !in sections || eliteDropSection !in sections || sections.keys.none {
            mapSection.matchEntire(it)?.groupValues?.get(1)?.isNotBlank() == true
        }) issues += "drop-catalog: missing enemy or map source section"

    val tail = sections["据点箱与空投"].orEmpty()
    if (tail.size != 2 || tail.map { it.name }.distinct().size != 2 || tail.any { it.sharedPoolId == null }) {
        issues += "drop-catalog: missing stronghold or airdrop records"
    }
    if (difficulty != DropDifficulty.BASE) {
        val stageSection = sections["首领战掉落 · 阶段递进"] ?: sections["Boss 战掉落 · 阶段递进"].orEmpty()
        if (stageSection.isEmpty() || entries.none { it.type == ExtractionEntryType.DROP_STAGE }) {
            issues += "drop-catalog: missing boss stage records"
        }
    }
}

/** Cross-record evidence independent of a pool's own (possibly self-consistent but truncated) counts. */
internal fun validateDropCatalog(
    root: Element, difficulty: DropDifficulty, headings: Map<Int, String>, intros: Map<Int, String>,
    notes: Map<Int, List<String>>, distributionStages: Set<Int>, records: List<DropParsedRecord>,
    linked: List<ExtractionEntry>, issues: MutableList<String>
): Set<String> {
    val body = root.selectFirst(".mw-parser-output") ?: root
    if (body.selectFirst(".error, .scribunto-error") != null) issues += "drop-catalog: template error in page content"
    if (!difficulty.isLegacy) {
        val active = body.select(".sec-rev__nav > b")
        if (active.isNotEmpty() && content(active.singleOrNull()) != difficulty.label) {
            issues += "drop-catalog: expected ${difficulty.label} difficulty"
        }
        if (body.select("#toc .toclevel-1 > a > .toctext").any { content(it) !in headings.values }) {
            issues += "drop-catalog: missing section listed in contents"
        }
        if (linked.map { it.id }.distinct().size != linked.size) issues += "drop-catalog: duplicate record identity"
    }

    // linkDropSharedPools returns one entry per raw record (before variant deduplication).
    val bySection = linked.indices.groupBy { records[it].scope }
    val pools = linked.filter { it.isDropPool }.associateBy { it.id }
    val sizes = pools.mapValues { (_, pool) -> pool.dropPoolGroups.sumOf { it.items.size } }
    val ordinaryNote = notes[headings.filterValues { it == ordinaryDropSection }.keys.singleOrNull()]?.singleOrNull().orEmpty()
    val omittedPools = mutableSetOf<String>()
    for ((scope, heading) in headings) {
        val indices = bySection[scope].orEmpty()
        val sources = indices.map { linked[it] }.filter { it.type == ExtractionEntryType.DROP_SOURCE }
        val intro = intros[scope].orEmpty()
        val map = mapSection.matchEntire(heading)
        val expectedCards = map?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }?.toIntOrNull()
        val identities = if (difficulty.isLegacy) sources.map { it.name } else sources.map { it.id }
        if (expectedCards != null && (sources.size != expectedCards || identities.distinct().size != expectedCards)) {
            issues += "drop-section $heading: expected $expectedCards distinct source cards, found ${sources.size}"
        }

        // A pool-size field alone does not promise that this page publishes the list (e.g. the Boss card).
        // Enforce full coverage only where the section explicitly says the lists are provided.
        val mapItemLists = declaresGroupedMapLists(heading, intro)
        val mapLists = mapItemLists || (map != null && (intro.contains("组下方即该组的完整掉落池") ||
            intro.contains("组内卡片下方直接给该组的完整掉落池")))
        val bothLists = heading == "据点箱与空投" && intro.contains("两者的完整掉落池见本节末")
        if (bothLists && sources.distinctBy { it.name }.size != 2) issues += "drop-section $heading: expected both source cards"
        val requireLists = mapLists || bothLists || scope in distributionStages
        if (requireLists) {
            val names = sources.map { it.name }.toSet()
            for (index in indices.filter { linked[it].isDropPool }) {
                val enumerated = namedDropSources(linked[index].name).orEmpty()
                if (enumerated.any { it !in names }) issues += "drop-section $heading: pool names an absent source card"
            }
        }
        if (heading == ordinaryDropSection || heading == eliteDropSection) {
            val localTierPools = indices.map { records[it] }.filter { record ->
                record.element.hasClass("sec-drop-pool") &&
                    dropPoolTitle(record.element.selectFirst(".sec-drop-pool__head")) == "本档共用掉落池"
            }
            if (difficulty.isLegacy) {
                val tierNotes = sources.mapNotNull { entry -> entry.fields.singleOrNull { it.label == "本节掉落说明" }?.value }
                    .mapNotNull(::declaredTierItems).distinct()
                if (tierNotes.isNotEmpty()) {
                    // In 120524 the explicit elite membership reference replaces its own list.
                    if (localTierPools.isEmpty() && sources.all { it.sharedPoolId == null }) {
                        issues += "drop-section $heading: missing declared tier item list"
                    }
                    if (localTierPools.any { sizes[it.entry.id] != tierNotes.singleOrNull() }) {
                        issues += "drop-section $heading: tier note disagrees with item list size"
                    }
                }
            } else {
                val withheld = validateSplitTier(difficulty, heading, notes[scope]?.singleOrNull().orEmpty(), ordinaryNote,
                    sources, localTierPools, sizes, issues)
                if (withheld != null) omittedPools += withheld
            }
        }
        for (source in sources) {
            val actual = source.sharedPoolId?.let(sizes::get)
            if (requireLists && actual == null) issues += "drop-section $heading: missing declared list for ${source.name}"
            // 119982's ammo card counts 25 source entries while its valid legacy pool lists 5 ammo kinds.
            // Compare like with like only under the item-list/distribution contract of the revised page.
            val pool = pools[source.sharedPoolId]
            val itemList = pool != null && itemListTitle.containsMatchIn(pool.name)
            if (actual != null && (itemList || mapItemLists || bothLists || scope in distributionStages)) {
                val redacted = !difficulty.isLegacy && mapItemLists &&
                    pool?.dropPoolGroups?.any { unpublishedDropChip in it.items } == true
                source.fields.filter { it.label == "掉落池规模" }.forEach { field ->
                    val declared = declaredPoolItemCount(field.value)
                    if (declared == actual) return@forEach
                    if (redacted && declared != null && declared > actual) {
                        // The source does not tell us how many items each redaction stands for.
                        // The independent difficulty table carries the complete candidates.
                        omittedPools += checkNotNull(pool).id
                    } else {
                        issues += "drop-source ${source.name}: declares ${field.value}, list has $actual items"
                    }
                }
            }
        }
    }
    return omittedPools
}

private fun declaredTierItems(note: String): Int? = tierPoolDeclaration.find(note)?.groupValues?.get(1)?.toIntOrNull()

private fun validateSplitTier(
    difficulty: DropDifficulty, heading: String, note: String, ordinaryNote: String, sources: List<ExtractionEntry>,
    localPools: List<DropParsedRecord>, sizes: Map<String, Int>, issues: MutableList<String>
): String? {
    val expectedCards = tierSourceCount.find(note)?.groupValues?.get(1)?.toIntOrNull()
    val names = sources.flatMap { source ->
        val pair = source.name.split(" ／ ")
        if (pair.size == 2 && source.fields.any { it.label == "共用说明" && it.value == "与 ${pair[1]} 共用同一掉落池" }) pair
        else listOf(source.name)
    }
    if (expectedCards == null || names.size != expectedCards || names.distinct().size != expectedCards) {
        issues += "drop-section $heading: tier note disagrees with source cards"
    }
    val declared = declaredTierItems(note)
    if (declared == null) {
        issues += "drop-section $heading: missing tier item declaration"
        return null
    }
    val local = localPools.singleOrNull()
    val actual = local?.entry?.id?.let(sizes::get)
    if (actual == declared && sources.all { it.sharedPoolId == local.entry.id }) return null

    if (heading == eliteDropSection && localPools.isEmpty() && declaredOrdinaryMembership(note) == declared) {
        // The supplied elite section expressly points elsewhere but its claim contradicts the ordinary
        // declaration. Keep individual source cards; the same-difficulty full table supplies membership.
        val ordinaryCount = declaredTierItems(ordinaryNote)
        if (ordinaryCount != null && (ordinaryCount != declared || sources.all { it.sharedPoolId != null })) return null
    }
    // 121773/121774 render the original ordinary pool without the blueprints counted in their tier note.
    // A missing pool or any other shortage remains a structural error.
    val blueprints = tierBlueprintCount.find(note)?.groupValues?.get(1)?.toIntOrNull()
    if (heading == ordinaryDropSection && difficulty != DropDifficulty.BASE && local != null &&
        local.element.id() == "sec-pool-20101" && actual != null && blueprints != null && blueprints > 0 &&
        actual == declared - blueprints && sources.all { it.sharedPoolId == local.entry.id }) return local.entry.id

    issues += "drop-section $heading: tier note disagrees with item list size or membership"
    return null
}
