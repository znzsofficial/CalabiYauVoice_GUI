package com.nekolaska.calabiyau.feature.wiki.extraction.equipment

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionLabel
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.AppDropdownMenu
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalSelectionRow
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionArtworkFrame
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionDetailHeader
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionDetailInfoCard
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionOriginalButton
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionQualityDot
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionSheetBody
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionSheetFooter
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.model.*
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionChoiceBackground
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionField

@Composable
internal fun EquipmentDetail(
    kind: EquipmentKind, series: EquipmentSeries, item: EquipmentVariant,
    isActive: () -> Boolean, onSelect: (EquipmentVariant) -> Unit, onOriginal: () -> Unit, onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    var compareId by rememberSaveable(series.key) { mutableStateOf<Int?>(null) }
    var showImage by rememberSaveable(series.key, item.id) { mutableStateOf(false) }
    val peer = series.variants.find { it.id == compareId && it.id != item.id }
    WikiSheetFrame(onDismiss) {
        EquipmentDetailPanel(
            kind, series, item, peer, isActive, onSelect,
            onCompare = { if (isActive()) compareId = it?.id },
            onOriginal = onOriginal,
            onDismiss = onDismiss,
            onPreview = { if (isActive()) showImage = true }
        )
    }
    val image = item.imageUrl
    if (showImage && !image.isNullOrBlank() && isActive()) {
        ImagePreviewDialog(
            model = WikiImageUrls.originalFromThumbnail(image),
            contentDescription = texts.getString(R.string.combat_equipment_image, series.name, texts.extractionLabel(item.quality.label)),
            onDismiss = { if (isActive()) showImage = false }
        )
    }
}

@Composable
internal fun EquipmentDetailPanel(
    kind: EquipmentKind, series: EquipmentSeries, item: EquipmentVariant, peer: EquipmentVariant?, isActive: () -> Boolean,
    onSelect: (EquipmentVariant) -> Unit, onCompare: (EquipmentVariant?) -> Unit,
    onOriginal: () -> Unit, onDismiss: () -> Unit, onPreview: () -> Unit
) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val fields = remember(item) { item.displayFields() }
    val peerFields = remember(peer) { peer?.displayFields().orEmpty() }
    val proseFields = remember(item) {
        buildList {
            if (item.lootText.isNotBlank()) add(ExtractionField("来源", item.lootText))
            item.sourceTags.forEach { [label, text] ->
                // Cost and search duration also appear in the comparison.
                val remaining = if (label == "用途") {
                    text.split(" · ").filterNot { it.startsWith("售价 ") || it.startsWith("搜刮 ") }.joinToString("、")
                } else text
                if (remaining.isNotBlank()) add(ExtractionField(label, remaining))
            }
            if (item.description.isNotBlank()) add(ExtractionField("描述", item.description))
        }
    }
    ExtractionSheetBody(footer = {
        ExtractionSheetFooter(texts.getString(R.string.core_ui_close), onDismiss) { ExtractionOriginalButton(onOriginal) }
    }) {
        item(key = "header") {
            ExtractionDetailHeader(
                title = series.name,
                accent = equipmentQualityColor(item.quality, colors.surfaceContainerLow),
                artwork = if (item.imageUrl.isNullOrBlank()) null else { modifier ->
                    EquipmentThumbnail(kind, item, modifier, previewLabel = texts.getString(R.string.combat_view_original_image_of_alt, series.name, texts.extractionLabel(item.quality.label)), onPreview = onPreview)
                }
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    EquipmentQualityLabel(item.quality, asBadge = true)
                    item.tags.filter { it.isNotBlank() }.forEach { TacticalBadge(it, tabular = true) }
                    TacticalBadge(texts.getString(R.string.combat_id, item.id), tabular = true)
                }
            }
        }
        if (series.variants.size > 1) item(key = "qualities") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TacticalSectionHeader(texts.getString(R.string.combat_compare_rarities))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VariantMenu(
                        label = texts.getString(R.string.combat_current, texts.extractionLabel(item.quality.label)),
                        quality = item.quality,
                        variants = series.variants,
                        selectedId = item.id,
                        isActive = isActive
                    ) { chosen ->
                        if (chosen.id == peer?.id) onCompare(item)
                        onSelect(chosen)
                    }
                    VariantMenu(
                        label = if (peer == null) texts.getString(R.string.combat_choose_rarity) else texts.getString(R.string.page_vs, texts.extractionLabel(peer.quality.label)),
                        quality = peer?.quality,
                        variants = series.variants.filterNot { it.id == item.id },
                        selectedId = peer?.id,
                        isActive = isActive
                    ) { onCompare(it) }
                }
                if (peer != null) FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedButton(
                        onClick = { if (isActive()) { onCompare(item); onSelect(peer) } },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = TacticalStyle.tileShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                        border = TacticalStyle.cardBorder()
                    ) {
                        Icon(Icons.Outlined.SwapHoriz, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(texts.getString(R.string.combat_swap_rarities))
                    }
                    TextButton(
                        onClick = { if (isActive()) onCompare(null) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = TacticalStyle.tileShape,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)
                    ) { Text(texts.getString(R.string.combat_stop_comparing)) }
                }
            }
        }
        item(key = "numbers") { EquipmentValues(item.quality, fields, peer?.quality, peerFields) }
        if (proseFields.isNotEmpty()) item(key = "prose") { ExtractionDetailInfoCard(proseFields) }
    }
}

private fun EquipmentVariant.displayFields(): Map<String, String> = buildMap {
    putAll(attributes)
    val exact = numericValue?.toString()
    val caption = value
    if (caption != null) {
        put("价值", if (exact != null && (caption.endsWith('万') || caption.endsWith('亿'))) exact else caption)
    } else if (get("价值").isNullOrBlank()) {
        put("价值", "未公布")
    }
    if (!containsKey("重量")) put("重量", weight)
    val costs = sourceTags["用途"].orEmpty().split(" · ")
    costs.firstOrNull { it.startsWith("售价 ") }?.let { put("售价", it.removePrefix("售价 ")) }
    val duration = costs.firstOrNull { it.startsWith("搜刮 ") }?.removePrefix("搜刮 ")
        ?: searchTimeCentiseconds.toBigDecimalOrNull()?.movePointLeft(2)?.stripTrailingZeros()?.toPlainString()?.let { "$it s" }
    if (duration != null) put("搜刮耗时", duration)
}

@Composable
private fun VariantMenu(
    label: String, quality: EquipmentQuality?, variants: List<EquipmentVariant>, selectedId: Int?,
    isActive: () -> Boolean, choose: (EquipmentVariant) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val background = extractionChoiceBackground(quality != null)
    Box {
        Surface(
            onClick = { if (isActive()) open = true },
            modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.Button },
            shape = TacticalStyle.tileShape,
            color = background,
            contentColor = if (quality == null) colors.onSurface else colors.onPrimaryContainer,
            border = TacticalStyle.cardBorder(highlighted = quality != null)
        ) {
            Row(
                Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (quality != null) ExtractionQualityDot(equipmentQualityColor(quality, background))
                Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                    fontWeight = FontWeight.SemiBold)
                Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(18.dp))
            }
        }
        AppDropdownMenu(
            expanded = open && isActive(),
            onDismissRequest = { open = false },
            modifier = Modifier.widthIn(min = 184.dp, max = 280.dp).heightIn(max = 320.dp),
            shape = TacticalStyle.tileShape,
            border = TacticalStyle.tileBorder()
        ) {
            Column(Modifier.selectableGroup().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                variants.forEach { variant ->
                    val selected = selectedId == variant.id
                    TacticalSelectionRow(
                        title = LocalResources.current.extractionLabel(variant.quality.label),
                        selected = selected,
                        colorDot = equipmentQualityColor(variant.quality, extractionChoiceBackground(selected)),
                        onClick = { if (isActive()) { open = false; choose(variant) } }
                    )
                }
            }
        }
    }
}

@Composable
internal fun EquipmentThumbnail(
    kind: EquipmentKind, item: EquipmentVariant, modifier: Modifier, previewLabel: String? = null,
    onPreview: (() -> Unit)? = null
) {
    val image = item.imageUrl?.takeIf { it.isNotBlank() }
    var ready by remember(image) { mutableStateOf(false) }
    ExtractionArtworkFrame(modifier, previewLabel, onPreview.takeIf { image != null }, showZoom = ready && onPreview != null) {
        if (!ready) Icon(
            if (kind == EquipmentKind.ARMOR) Icons.Outlined.Shield else Icons.Outlined.CenterFocusStrong,
            null,
            Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (image != null) AsyncImage(
            model = image,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(6.dp),
            onLoading = { ready = false },
            onSuccess = { ready = true },
            onError = { ready = false }
        )
    }
}
