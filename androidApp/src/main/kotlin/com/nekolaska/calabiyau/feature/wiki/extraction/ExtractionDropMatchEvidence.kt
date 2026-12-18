package com.nekolaska.calabiyau.feature.wiki.extraction

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropArtworkIndex
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionDropItem
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionDropPoolGroup
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry

/** Evidence for the same searchable values as ExtractionEntry.matches; no inferred item membership. */
internal data class ExtractionDropMatchEvidence(
    val label: String,
    val snippet: String = "",
    val items: List<ExtractionDropItem> = emptyList(),
    val isNameMatch: Boolean = false
) {
    fun displayCaption(texts: Resources, pictured: ExtractionDropItem? = null): String? {
        if (isNameMatch) return null
        val value = when {
            items.isNotEmpty() -> {
                val preview = previewItems(pictured)
                    .joinToString(texts.getString(R.string.extraction_separator)) {
                        texts.getString(R.string.extraction_match, it.name, texts.extractionLabel(it.qualityLabel))
                    }
                if (items.size > 3) texts.getString(R.string.extraction_match_total, preview, items.size) else preview
            }
            label == "物品品质" -> texts.extractionLabel(snippet)
            else -> snippet
        }
        return texts.getString(R.string.extraction_field, texts.extractionLabel(label), value)
    }

    // Keep the pictured name and its exact quality together, even if only a later match has artwork.
    fun previewItems(pictured: ExtractionDropItem?): List<ExtractionDropItem> =
        if (pictured == null) items.take(3)
        else (sequenceOf(pictured) + items.asSequence().filterNot { it == pictured }).take(3).toList()
}

internal fun dropPreviewArtwork(query: String, evidence: ExtractionDropMatchEvidence?, groups: List<ExtractionDropPoolGroup>,
    artwork: DropArtworkIndex): Pair<ExtractionDropItem, String>? {
    if (artwork === DropArtworkIndex.Empty) return null
    if (query.isBlank()) return groups.firstNotNullOfOrNull(artwork::firstImageIn)
    return evidence?.items?.firstNotNullOfOrNull { item -> artwork.imageFor(item.name, item.qualityLabel)?.let { item to it } }
}

internal fun extractionDropMatchEvidence(entry: ExtractionEntry, query: String,
    groups: List<ExtractionDropPoolGroup> = entry.dropPoolGroups): ExtractionDropMatchEvidence? {
    val keyword = query.trim().takeIf { it.isNotEmpty() } ?: return null
    val items = groups.flatMap { group ->
        group.items.filter { it.contains(keyword, ignoreCase = true) }
            .map { ExtractionDropItem(it, group.label, group.qualityCode) }
    }.distinctBy { it.key }
    if (items.isNotEmpty()) return ExtractionDropMatchEvidence("候选物品", items = items)
    fun excerpt(label: String, value: String, isName: Boolean = false): ExtractionDropMatchEvidence? {
        val matchStart = value.indexOf(keyword, ignoreCase = true)
        if (matchStart < 0) return null
        val start = (matchStart - 20).coerceAtLeast(0)
        val end = (matchStart + keyword.length + 40).coerceAtMost(value.length)
        return ExtractionDropMatchEvidence(label,
            (if (start > 0) "…" else "") + value.substring(start, end) + if (end < value.length) "…" else "", isNameMatch = isName)
    }
    excerpt("名称", entry.name, isName = true)?.let { return it }
    val values = groups.map { "物品品质" to it.label } +
        entry.fields.map { it.label to it.value } + listOf("分类" to entry.category) +
        entry.tags.map { "标签" to it } + listOf("说明" to entry.description)
    return values.firstNotNullOfOrNull { [label, value] -> excerpt(label, value) }
}
