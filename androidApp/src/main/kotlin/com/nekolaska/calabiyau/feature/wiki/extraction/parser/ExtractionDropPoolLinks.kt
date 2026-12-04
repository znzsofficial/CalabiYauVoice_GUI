package com.nekolaska.calabiyau.feature.wiki.extraction.parser

import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import org.jsoup.nodes.Element

internal data class DropParsedRecord(val element: Element, val entry: ExtractionEntry, val scope: Int, val note: String)

internal const val ordinaryDropSection = "晶源体 · 普通档"
internal const val eliteDropSection = "晶源体 · 精英档"

internal fun dropPoolTitle(heading: Element?): String {
    val copy = heading?.clone() ?: return ""
    val titleNodes = copy.childNodes().takeWhile { it !is Element || (it.tagName() != "b" && !it.hasClass("sec-drop-pool__note")) }
    copy.childNodes().drop(titleNodes.size).forEach { it.remove() }
    return content(copy)
}
internal val tierPoolDeclaration = Regex("""^本档\s*\d+\s*只(?:晶源体|怪)共用(?:同一套|一套)\s*(\d+)\s*项掉落池\s*(?=$|[。（])""")
private val sameOrdinaryItems = Regex("""(?:^|[。\n])\s*本档与普通档物品完全相同（同为\s*(\d+)\s*项），只是各物品的单件抽中率不同。?$""")
internal fun declaredOrdinaryMembership(note: String): Int? = sameOrdinaryItems.find(note)?.groupValues?.get(1)?.toIntOrNull()

// Do not parse editorial sentences, exceptions or open-ended lists as enumerated names.
private val namedPool = Regex("""^(?:共用)?(?:掉落池|物品清单)\s*·\s*([^。，；：！？（）\n]+)$""")
internal fun namedDropSources(title: String) = namedPool.matchEntire(title)?.groupValues?.get(1)?.split('、')?.map { it.trim() }

/** November 10 removed card IDs. Use explicit pool declarations, never the numbers in pool anchors. */
internal fun linkDropSharedPools(
    records: List<DropParsedRecord>, headings: Map<Int, String>, intros: Map<Int, String>, difficulty: DropDifficulty
): List<ExtractionEntry> {
    val poolIdCounts = records.filter { it.entry.isDropPool }.groupingBy { it.entry.id }.eachCount()
    val byScope = records.groupBy { it.scope }
    val titles = records.filter { it.element.hasClass("sec-drop-pool") }.associate { pool ->
        pool.element to dropPoolTitle(pool.element.selectFirst(".sec-drop-pool__head"))
    }
    // 120524 removed the elite pool. A scoped, affirmative note explicitly directs us to
    // the ordinary tier's *item membership*. Equal sizes/nearby headings alone never link.
    val elite = headings.filterValues { it == eliteDropSection }.keys.singleOrNull()
    val ordinary = headings.filterValues { it == ordinaryDropSection }.keys.singleOrNull()
    val ordinaryPool = byScope[ordinary].orEmpty().singleOrNull { it.entry.isDropPool }?.takeIf {
        titles[it.element] == "本档共用掉落池" && poolIdCounts[it.entry.id] == 1
    }?.entry
    val membership = ordinaryPool?.takeIf { target ->
        val size = target.dropPoolGroups.sumOf { it.items.size }
        val note = target.fields.singleOrNull { it.label == "本节掉落说明" }?.value.orEmpty()
        val declared = target.fields.singleOrNull { it.label == "池规模" }?.value.orEmpty()
        size > 0 && declaredPoolItemCount(declared) == size &&
            tierPoolDeclaration.find(note)?.groupValues?.get(1)?.toIntOrNull() == size &&
            elite != null && byScope[elite].orEmpty().none { it.entry.isDropPool }
    }
    return records.map { record ->
        val source = record.entry
        if (source.type != ExtractionEntryType.DROP_SOURCE) return@map source
        val scoped = byScope.getValue(record.scope)
        val repeatedName = scoped.count { it.entry.type == ExtractionEntryType.DROP_SOURCE && it.entry.name == source.name } != 1
        val explicitMapGroups = !difficulty.isLegacy &&
            declaresGroupedMapLists(headings.getValue(record.scope), intros[record.scope].orEmpty())
        if (repeatedName && !explicitMapGroups) return@map source
        val candidates = scoped.filter { pool ->
            val title = titles[pool.element] ?: return@filter false
            when {
                title == "本档共用掉落池" -> tierPoolDeclaration.containsMatchIn(record.note)
                else -> namedDropSources(title)?.contains(source.name) == true
            }
        }
        val local = (if (explicitMapGroups) declaredGridPool(record, candidates, titles) else candidates.singleOrNull())
            ?.takeIf { poolIdCounts[it.entry.id] == 1 }
        val crossTier = if (membership != null && record.scope == elite) {
            val size = membership.dropPoolGroups.sumOf { it.items.size }
            membership.id.takeIf { tierPoolDeclaration.find(record.note)?.groupValues?.get(1)?.toIntOrNull() == size &&
                declaredOrdinaryMembership(record.note) == size }
        } else null
        val id = if (explicitMapGroups && local != null) "${source.id}:${local.element.id()}" else source.id
        source.copy(id = id, sharedPoolId = local?.entry?.id ?: crossTier)
    }
}

/** This section says each grid's pool is directly below it. Require the whole grid's names to agree. */
private fun declaredGridPool(
    source: DropParsedRecord, candidates: List<DropParsedRecord>, titles: Map<Element, String>
): DropParsedRecord? {
    val grid = source.element.parent()?.takeIf { it.hasClass("sec-drop-grid") } ?: return null
    val below = grid.nextElementSibling()?.takeIf { it.id().isNotBlank() } ?: return null
    val pool = candidates.singleOrNull { it.element === below } ?: return null
    val stated = namedDropSources(titles.getValue(below)).orEmpty()
    val actual = grid.children().filter { it.hasClass("sec-drop-card") }
        .map { content(it.selectFirst(".sec-drop-card__title")) }
    return pool.takeIf { stated.size == actual.size && stated.distinct().size == stated.size && stated.toSet() == actual.toSet() }
}
