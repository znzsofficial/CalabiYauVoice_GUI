package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionSort

@Composable
internal fun ExtractionFilterSheet(
    kind: ExtractionCatalogKind, categories: List<String>, qualities: List<Pair<Int, String>>, materialTags: List<String>, sorts: List<ExtractionSort>,
    category: String?, quality: Int?, materialTag: String?, sort: ExtractionSort, descending: Boolean,
    onCategory: (String?) -> Unit, onQuality: (Int?) -> Unit, onMaterialTag: (String?) -> Unit,
    onSort: (ExtractionSort) -> Unit, onDescending: (Boolean) -> Unit, onClear: (() -> Unit)?, onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    WikiSheetFrame(onDismiss) {
        ExtractionFilterPanel(onClear, onDismiss) {
            if (categories.isNotEmpty()) item("category") {
                val label = if (kind == ExtractionCatalogKind.ATTACHMENTS) texts.getString(R.string.combat_slot_alt) else texts.getString(R.string.ui_category_tab)
                ExtractionFilterGroup(label) {
                    TacticalFilterChip(texts.getString(R.string.combat_all, label), category == null, onClick = { onCategory(null) })
                    categories.forEach { value ->
                        TacticalFilterChip(value.dropLabelParts().joinToString(" ") { texts.extractionLabel(it) }, value == category, onClick = { onCategory(value.takeUnless { it == category }) })
                    }
                }
            }
            if (qualities.isNotEmpty()) item("quality") {
                ExtractionFilterGroup(texts.getString(R.string.combat_rarity)) {
                    TacticalFilterChip(texts.getString(R.string.ui_rarity), quality == null, onClick = { onQuality(null) })
                    qualities.forEach { [code, label] ->
                        val selected = code == quality
                        TacticalFilterChip(
                            texts.extractionLabel(label), selected, onClick = { onQuality(code.takeUnless { selected }) },
                            colorDot = catalogQualityMark(code, extractionChoiceBackground(selected))
                        )
                    }
                }
            }
            if (kind == ExtractionCatalogKind.LOOT && materialTags.isNotEmpty()) item("materialTags") {
                MaterialTagFilter(materialTags, materialTag, onMaterialTag)
            }
            if (sorts.size > 1) item("sort") {
                ExtractionFilterGroup(texts.getString(R.string.combat_sort_by)) {
                    sorts.forEach { TacticalFilterChip(texts.extractionLabel(it.label), it == sort, onClick = { onSort(it) }) }
                }
            }
            if (sort != ExtractionSort.DEFAULT) item("direction") {
                ExtractionFilterGroup(texts.getString(R.string.combat_sort_direction)) {
                    TacticalFilterChip(texts.getString(R.string.combat_descending), descending, onClick = { onDescending(true) })
                    TacticalFilterChip(texts.getString(R.string.combat_ascending), !descending, onClick = { onDescending(false) })
                }
            }
        }
    }
}

@Composable
internal fun ExtractionFilterPanel(onReset: (() -> Unit)?, onDismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    val texts = LocalResources.current
    ExtractionSheetBody(footer = {
        ExtractionSheetFooter(texts.getString(R.string.page_done), onDismiss) {
            TextButton(onClick = { onReset?.invoke() }, enabled = onReset != null,
                modifier = Modifier.heightIn(min = 48.dp), shape = TacticalStyle.tileShape) { Text(texts.getString(R.string.combat_reset)) }
        }
    }) {
        item("filter-title") {
            Text(texts.getString(R.string.combat_filter_and_sort), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
internal fun MaterialTagFilter(options: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    val texts = LocalResources.current
    ExtractionFilterGroup(texts.getString(R.string.combat_material_tags)) {
        TacticalFilterChip(texts.getString(R.string.combat_all_tags), selected == null, onClick = { onSelect(null) })
        options.forEach { tag ->
            TacticalFilterChip(texts.extractionLabel(tag), selected == tag, onClick = { onSelect(tag.takeUnless { it == selected }) })
        }
    }
}

@Composable
internal fun ExtractionFilterGroup(label: String, options: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TacticalSectionHeader(label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options()
        }
    }
}

@Composable
internal fun extractionChoiceBackground(selected: Boolean) = MaterialTheme.colorScheme.let { colors ->
    if (selected) colors.primaryContainer else colors.surfaceContainerLow
}
