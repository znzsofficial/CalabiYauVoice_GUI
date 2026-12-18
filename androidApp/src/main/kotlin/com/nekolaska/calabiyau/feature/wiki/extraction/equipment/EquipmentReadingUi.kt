package com.nekolaska.calabiyau.feature.wiki.extraction.equipment

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionValue
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionArtworkFrame
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionControlsSkeleton
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionQualityDot
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionSpecGrid
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.model.EquipmentQuality
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionQualityMark
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionSkeletonLineHeight
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionField

// Equipment Q5 and Q8 have distinct names; invalid pairs are still printed with a neutral mark.
private val equipmentQualityNames = mapOf(1 to "优秀", 2 to "精致", 3 to "卓越", 4 to "完美", 5 to "传说", 8 to "臻藏")

@Composable
internal fun equipmentQualityColor(quality: EquipmentQuality, background: Color): Color =
    extractionQualityMark(quality.code.takeIf { equipmentQualityNames[it] == quality.name }, background)

@Composable
internal fun EquipmentQualityLabel(quality: EquipmentQuality, asBadge: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val background = if (asBadge) colors.surfaceContainerHigh else colors.surfaceContainer
    val dot = equipmentQualityColor(quality, background)
    if (asBadge) {
        TacticalBadge(LocalResources.current.extractionLabel(quality.label), tabular = true, dotColor = dot, contentColor = colors.onSurface)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ExtractionQualityDot(dot)
            Text(LocalResources.current.extractionLabel(quality.label), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun EquipmentValues(current: EquipmentQuality, fields: Map<String, String>, peer: EquipmentQuality?, comparison: Map<String, String>) {
    val texts = LocalResources.current
    if (peer == null) {
        ExtractionSpecGrid(fields.map { [label, value] -> ExtractionField(label, value) })
        return
    }
    val labels = fields.keys + comparison.keys
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val effectiveWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        if (effectiveWidth >= 420.dp) {
            TacticalCard(compact = true) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    EquipmentFieldLabel(texts.getString(R.string.combat_stat), Modifier.weight(1f))
                    ComparisonHeading(texts.getString(R.string.weapon_current), current, Modifier.weight(1f))
                    ComparisonHeading(texts.getString(R.string.combat_compare), peer, Modifier.weight(1f))
                }
                labels.forEach { label ->
                    val value = texts.extractionValue(fields.valueForComparison(label))
                    val other = texts.extractionValue(comparison.valueForComparison(label))
                    HorizontalDivider(color = TacticalStyle.dividerColor())
                    Row(
                        Modifier.fillMaxWidth().comparisonSemantics(texts, label, current, value, peer, other).padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EquipmentFieldLabel(texts.extractionLabel(label), Modifier.weight(1f))
                        ComparisonValueText(value, Modifier.weight(1f), emphasized = value != other)
                        ComparisonValueText(other, Modifier.weight(1f))
                    }
                }
            }
        } else {
            val twoColumns = effectiveWidth >= 285.dp
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.forEach { label ->
                    val value = texts.extractionValue(fields.valueForComparison(label))
                    val other = texts.extractionValue(comparison.valueForComparison(label))
                    TacticalSpecTileFrame(Modifier.fillMaxWidth().comparisonSemantics(texts, label, current, value, peer, other), highlighted = false) {
                        EquipmentFieldLabel(texts.extractionLabel(label))
                        if (twoColumns) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ComparisonTileValue(texts.getString(R.string.weapon_current), current, value, Modifier.weight(1f), emphasized = value != other)
                                ComparisonTileValue(texts.getString(R.string.combat_compare), peer, other, Modifier.weight(1f))
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ComparisonTileValue(texts.getString(R.string.weapon_current), current, value, emphasized = value != other)
                                ComparisonTileValue(texts.getString(R.string.combat_compare), peer, other)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Map<String, String>.valueForComparison(label: String): String =
    get(label)?.takeIf { it.isNotBlank() } ?: if (label == "价值") "未公布" else "未给出"

private fun Modifier.comparisonSemantics(texts: android.content.res.Resources,
    label: String, current: EquipmentQuality, value: String, peer: EquipmentQuality, other: String
) = clearAndSetSemantics {
    contentDescription = texts.getString(R.string.combat_current_compared_with, texts.extractionLabel(label), texts.extractionLabel(current.label), value, texts.extractionLabel(peer.label), other)
}

@Composable
private fun ComparisonHeading(role: String, quality: EquipmentQuality, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        EquipmentFieldLabel(role)
        EquipmentQualityLabel(quality)
    }
}

@Composable
private fun ComparisonTileValue(
    role: String, quality: EquipmentQuality, value: String, modifier: Modifier = Modifier, emphasized: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ExtractionQualityDot(equipmentQualityColor(quality, colors.surfaceContainer))
            EquipmentFieldLabel("$role ${LocalResources.current.extractionLabel(quality.label)}", Modifier.weight(1f, fill = false))
        }
        ComparisonValueText(value, emphasized = emphasized, alignment = TextAlign.Start)
    }
}

@Composable
private fun EquipmentFieldLabel(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier, style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun ComparisonValueText(
    text: String, modifier: Modifier = Modifier, emphasized: Boolean = false, alignment: TextAlign = TextAlign.End
) = Text(
    text,
    modifier,
    textAlign = alignment,
    style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
    fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
    color = MaterialTheme.colorScheme.onSurface
)

@Composable
internal fun EquipmentSkeleton(kind: EquipmentKind, modifier: Modifier = Modifier) = ShimmerGroup {
    val texts = LocalResources.current
    val typography = MaterialTheme.typography
    val titleHeight = extractionSkeletonLineHeight(typography.titleMedium)
    val badgeHeight = extractionSkeletonLineHeight(typography.labelSmall) + 6.dp
    val statHeight = extractionSkeletonLineHeight(typography.labelMedium)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    LazyColumn(
        modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = texts.getString(R.string.combat_loading, texts.extractionLabel(kind.title))
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        contentPadding = equipmentListPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        userScrollEnabled = false
    ) {
        item("controls") { ExtractionControlsSkeleton() }
        items(if (kind == EquipmentKind.ARMOR) 3 else 6, key = { "equipment-skeleton-$it" }) {
            EquipmentSeriesCardFrame(
                accent = MaterialTheme.colorScheme.outlineVariant,
                thumbnail = { modifier ->
                    ExtractionArtworkFrame(modifier) {
                        ShimmerBox(Modifier.fillMaxSize().padding(6.dp), shape = TacticalStyle.badgeShape)
                    }
                }
            ) {
                SkeletonTextLine(widthFraction = 0.65f, height = titleHeight)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShimmerBox(Modifier.width(62.dp * fontScale).height(badgeHeight), shape = TacticalStyle.badgeShape)
                    if (kind == EquipmentKind.GUNS) {
                        ShimmerBox(Modifier.width(42.dp * fontScale).height(badgeHeight), shape = TacticalStyle.badgeShape)
                    }
                    ShimmerBox(Modifier.width(48.dp * fontScale).height(badgeHeight), shape = TacticalStyle.badgeShape)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShimmerBox(Modifier.width(48.dp * fontScale).height(statHeight), shape = TacticalStyle.pillShape)
                    ShimmerBox(Modifier.width(46.dp * fontScale).height(statHeight), shape = TacticalStyle.pillShape)
                }
            }
        }
    }
}
