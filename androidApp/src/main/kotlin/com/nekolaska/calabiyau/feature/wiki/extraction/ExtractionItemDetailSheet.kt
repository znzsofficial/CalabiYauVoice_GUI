package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*

@Composable
internal fun ExtractionItemDetailSheet(
    entry: ExtractionEntry,
    kind: ExtractionCatalogKind,
    onOpenOriginal: () -> Unit,
    onDismiss: () -> Unit
) {
    var preview by rememberSaveable(entry.id) { mutableStateOf(false) }
    val image = entry.imageUrl?.takeIf { it.isNotBlank() }
    WikiSheetFrame(onDismiss) {
        ExtractionItemDetailPanel(entry, kind, onOpenOriginal, onDismiss, onPreview = { preview = true })
    }
    if (preview && image != null) ImagePreviewDialog(model = image, contentDescription = entry.name, onDismiss = { preview = false })
}

@Composable
internal fun ExtractionItemDetailPanel(
    entry: ExtractionEntry,
    kind: ExtractionCatalogKind,
    onOpenOriginal: () -> Unit,
    onDismiss: () -> Unit,
    onPreview: () -> Unit
) {
    val texts = LocalResources.current
    val image = entry.imageUrl?.takeIf { it.isNotBlank() }
    var imageReady by remember(image) { mutableStateOf(false) }
    val isAttachment = kind == ExtractionCatalogKind.ATTACHMENTS
    val colors = MaterialTheme.colorScheme
    val fields = remember(entry.fields) { entry.fields.filter { it.value.isNotBlank() }.distinct() }
    val [metrics, prose] = remember(fields) {
        val [values, descriptions] = fields.partition { it.label in itemMetricLabels }
        val price = if (values.none { it.label == "价值" }) listOf(ExtractionField("价值", "未公布")) else emptyList()
        (price + values) to descriptions
    }
    val [effects, other] = remember(prose) { prose.partition { it.label in itemEffectLabels } }
    val descriptionField = remember(entry.description, fields) {
        entry.description.takeIf { it.isNotBlank() && fields.none { f -> f.value == it } }
            ?.let { ExtractionField("描述", it) }
    }
    val primaryProse = remember(effects, descriptionField) { effects + listOfNotNull(descriptionField) }
    val tags = remember(entry.tags, entry.materialTags, entry.category, entry.qualityLabel) {
        entry.tags.distinct().filter { it.isNotBlank() && it != entry.category && it != entry.qualityLabel && it !in entry.materialTags }
    }
    val secondaryProse = remember(other, tags, entry.materialTags) {
        other + listOfNotNull(
            entry.materialTags.takeIf { it.isNotEmpty() }?.let { ExtractionField("材料标签", it.joinToString("、")) },
            tags.takeIf { it.isNotEmpty() }?.let { ExtractionField("标签", it.joinToString("、")) }
        )
    }
    ExtractionSheetBody(footer = {
        ExtractionSheetFooter(texts.getString(R.string.core_ui_close), onDismiss) { ExtractionOriginalButton(onOpenOriginal) }
    }) {
        item("title") {
            ExtractionDetailHeader(
                title = entry.name,
                accent = catalogQualityMark(entry.quality, colors.surfaceContainerLow),
                artwork = if (image == null) null else { modifier ->
                    ExtractionArtworkFrame(modifier, previewLabel = texts.getString(R.string.combat_view_original_image_of, entry.name), onPreview = onPreview.takeIf { imageReady }) {
                        ExtractionCatalogArtwork(entry, Modifier.fillMaxSize().padding(6.dp), onReady = { imageReady = it })
                    }
                }
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (entry.qualityLabel.isNotBlank()) ExtractionCatalogQualityBadge(entry.qualityLabel, entry.quality)
                    if (entry.category.isNotBlank()) TacticalBadge(if (isAttachment) texts.getString(R.string.combat_slot, texts.extractionLabel(entry.category)) else texts.extractionLabel(entry.category), tabular = true)
                }
            }
        }
        if (!isAttachment) item("metrics") { ExtractionSpecGrid(metrics) }
        if (primaryProse.isNotEmpty()) item("primary-prose") { ExtractionDetailInfoCard(primaryProse) }
        if (isAttachment) item("metrics") { ExtractionSpecGrid(metrics) }
        if (secondaryProse.isNotEmpty()) item("secondary-prose") { ExtractionDetailInfoCard(secondaryProse) }
    }
}

private val itemMetricLabels = setOf("价值", "占格", "重量", "售价", "搜刮耗时", "叠加上限")
private val itemEffectLabels = setOf("实际效果", "适用", "使用效果")

@Composable
internal fun ExtractionDetailInfoCard(fields: List<ExtractionField>) {
    TacticalCard(compact = true) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            fields.forEachIndexed { index, field ->
                if (index > 0) HorizontalDivider(color = TacticalStyle.dividerColor())
                ExtractionDetailField(label = field.label, value = field.value)
            }
        }
    }
}
