package com.nekolaska.calabiyau.feature.wiki.extraction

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
    WikiSheetFrame(onDismiss) {
        ExtractionFilterPanel(onClear, onDismiss) {
            if (categories.isNotEmpty()) item("category") {
                val label = if (kind == ExtractionCatalogKind.ATTACHMENTS) "槽位" else "分类"
                ExtractionFilterGroup(label) {
                    TacticalFilterChip("全部$label", category == null, onClick = { onCategory(null) })
                    categories.forEach { value ->
                        TacticalFilterChip(value, value == category, onClick = { onCategory(value.takeUnless { it == category }) })
                    }
                }
            }
            if (qualities.isNotEmpty()) item("quality") {
                ExtractionFilterGroup("品质") {
                    TacticalFilterChip("全部品质", quality == null, onClick = { onQuality(null) })
                    qualities.forEach { (code, label) ->
                        val selected = code == quality
                        TacticalFilterChip(
                            label, selected, onClick = { onQuality(code.takeUnless { selected }) },
                            colorDot = catalogQualityMark(code, extractionChoiceBackground(selected))
                        )
                    }
                }
            }
            if (kind == ExtractionCatalogKind.LOOT && materialTags.isNotEmpty()) item("materialTags") {
                MaterialTagFilter(materialTags, materialTag, onMaterialTag)
            }
            if (sorts.size > 1) item("sort") {
                ExtractionFilterGroup("排序") {
                    sorts.forEach { TacticalFilterChip(it.label, it == sort, onClick = { onSort(it) }) }
                }
            }
            if (sort != ExtractionSort.DEFAULT) item("direction") {
                ExtractionFilterGroup("排序方向") {
                    TacticalFilterChip("降序", descending, onClick = { onDescending(true) })
                    TacticalFilterChip("升序", !descending, onClick = { onDescending(false) })
                }
            }
        }
    }
}

@Composable
internal fun ExtractionFilterPanel(onReset: (() -> Unit)?, onDismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    ExtractionSheetBody(footer = {
        ExtractionSheetFooter("完成", onDismiss) {
            TextButton(onClick = { onReset?.invoke() }, enabled = onReset != null,
                modifier = Modifier.heightIn(min = 48.dp), shape = TacticalStyle.tileShape) { Text("重置") }
        }
    }) {
        item("filter-title") {
            Text("筛选与排序", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
internal fun MaterialTagFilter(options: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    ExtractionFilterGroup("材料标签") {
        TacticalFilterChip("全部标签", selected == null, onClick = { onSelect(null) })
        options.forEach { tag ->
            TacticalFilterChip(tag, selected == tag, onClick = { onSelect(tag.takeUnless { it == selected }) })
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
