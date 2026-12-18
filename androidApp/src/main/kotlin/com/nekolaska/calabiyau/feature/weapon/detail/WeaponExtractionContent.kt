package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.TacticalSpecTileFrame
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataValue
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponExtractionGrade
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponExtractionProfile
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponExtractionSlot
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.EquipmentQualityLabel
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.model.EquipmentQuality

internal fun LazyListScope.weaponExtractionItems(profile: WeaponExtractionProfile, onOpenWikiUrl: (String) -> Unit) {
    if (profile.grades.isNotEmpty()) item("extraction-grades") { ExtractionGrades(profile.grades) }
    if (profile.attributes.isNotEmpty()) item("extraction-attributes") { ExtractionAttributes(profile.attributes) }
    if (profile.attachmentSlotCount != null || profile.attachments.isNotEmpty()) {
        item("extraction-attachments") { ExtractionAttachments(profile.attachmentSlotCount, profile.attachments) }
    }
    profile.previewUrl?.let { url ->
        item("extraction-preview") {
            WeaponDetailAction(Icons.AutoMirrored.Outlined.OpenInNew, androidx.compose.ui.res.stringResource(R.string.combat_preview_modifications)) { onOpenWikiUrl(url) }
        }
    }
}

@Composable
private fun ExtractionAttributes(attributes: List<WeaponDataValue>) {
    val texts = LocalResources.current
    Card(shape = weaponCardShape(), colors = weaponCardColors(), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            Box(Modifier.semantics(mergeDescendants = true) { heading() }) {
                SectionTitle(Icons.Outlined.Tune, texts.getString(R.string.combat_base_stats_fine))
            }
            WeaponSpecGrid(attributes.map { field ->
                val value = when (field.label) {
                    "散射控制", "后坐力控制", "操控速度" -> "${field.value}/100"
                    "弹种" -> gameName(field.value)
                    else -> field.value
                }
                field.label to value
            })
        }
    }
}

private val GradeMetrics = listOf("伤害", "交易行参考价", "系统售价")
private val GradeMetricWeights = listOf(0.75f, 1.25f, 1.05f)

@Composable
private fun ExtractionGrades(grades: List<WeaponExtractionGrade>) {
    val texts = LocalResources.current
    val metrics = GradeMetrics.map { texts.weaponLabel(it) }
    Card(shape = weaponCardShape(), colors = weaponCardColors(), modifier = Modifier.fillMaxWidth()) {
        val colors = MaterialTheme.colorScheme
        Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                Box(Modifier.semantics(mergeDescendants = true) { heading() }) {
                    SectionTitle(Icons.Outlined.BarChart, texts.getString(R.string.combat_damage_and_price_by_rarity))
                }
                if (grades.any { it.referencePrice != null || it.systemPrice != null }) {
                    Text(texts.getString(R.string.combat_prices_in_union_coins), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // The price header and the widest missing label both need room at large font scales.
                val useColumns = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) >= 300.dp
                TacticalSpecTileFrame(Modifier.fillMaxWidth(), highlighted = false) {
                    if (useColumns) {
                        GradeMetricRow {
                            Text(texts.getString(R.string.combat_rarity), Modifier.weight(0.95f), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            metrics.forEachIndexed { index, label ->
                                Text(
                                    label, Modifier.weight(GradeMetricWeights[index]), style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant, textAlign = TextAlign.End
                                )
                            }
                        }
                    }
                    grades.forEachIndexed { index, grade ->
                        if (useColumns || index > 0) HorizontalDivider(color = TacticalStyle.dividerColor())
                        val quality = EquipmentQuality(grade.code, grade.name)
                        val values = listOf(grade.damage, grade.referencePrice, grade.systemPrice)
                        if (useColumns) {
                            GradeMetricRow {
                                Box(Modifier.weight(0.95f)) { EquipmentQualityLabel(quality) }
                                values.forEachIndexed { metricIndex, value ->
                                    GradeMetricValue(value, Modifier.weight(GradeMetricWeights[metricIndex]))
                                }
                            }
                        } else {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = AppSpacing.small),
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                            ) {
                                EquipmentQualityLabel(quality)
                                metrics.zip(values).forEach { [label, value] ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                                        Text(label, Modifier.weight(1.4f), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                                        GradeMetricValue(value, Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GradeMetricRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = AppSpacing.small),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun GradeMetricValue(value: String?, modifier: Modifier) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Text(
        value ?: texts.getString(R.string.combat_unpublished), modifier, style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
        color = if (value == null) colors.onSurfaceVariant else colors.onSurface,
        fontWeight = if (value == null) FontWeight.Normal else FontWeight.SemiBold,
        textAlign = TextAlign.End
    )
}

@Composable
private fun ExtractionAttachments(count: String?, slots: List<WeaponExtractionSlot>) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Card(shape = weaponCardShape(), colors = weaponCardColors(), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.large, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                Box(Modifier.align(Alignment.CenterVertically).semantics(mergeDescendants = true) { heading() }) {
                    SectionTitle(Icons.Outlined.Construction, if (slots.isNotEmpty()) texts.getString(R.string.combat_available_attachments) else texts.getString(R.string.combat_attachments))
                }
                if (count != null) {
                    Text(
                        texts.getString(R.string.combat_slots, count), modifier = Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = colors.onSurfaceVariant
                    )
                }
            }
            slots.forEachIndexed { index, slot ->
                key(slot.name) {
                    if (index > 0) HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.38f))
                    ExtractionSlot(slot)
                }
            }
        }
    }
}

@Composable
private fun ExtractionSlot(slot: WeaponExtractionSlot) {
    val texts = LocalResources.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "attachmentChevron"
    )
    val colors = MaterialTheme.colorScheme
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(AppShapes.chip)
                .clickable(role = Role.Button, onClickLabel = if (expanded) texts.getString(R.string.page_collapse) else texts.getString(R.string.combat_expand)) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) texts.getString(R.string.page_expanded) else texts.getString(R.string.csv_collapsed) }
                .padding(horizontal = AppSpacing.itemGap, vertical = AppSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                Text(texts.weaponLabel(slot.name), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (slot.name == "枪械增幅器") {
                    Text(texts.getString(R.string.combat_refined_or_higher), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            Text(texts.getString(R.string.combat_options, slot.options.size), style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = colors.onSurfaceVariant)
            Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.rotate(chevronRotation), tint = colors.onSurfaceVariant)
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing))
        ) {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = AppSpacing.itemGap).padding(bottom = AppSpacing.itemGap),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
            ) {
                slot.options.forEach { option ->
                    Surface(shape = AppShapes.capsule, color = colors.surfaceContainer, contentColor = colors.onSurface) {
                        Text(
                            gameName(option), style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                            modifier = Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.xSmall)
                        )
                    }
                }
            }
        }
    }
}
