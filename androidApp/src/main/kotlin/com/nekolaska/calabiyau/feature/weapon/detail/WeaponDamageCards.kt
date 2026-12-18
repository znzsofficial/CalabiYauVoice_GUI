package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalSpecTileFrame
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular

@Composable
internal fun WeaponDamageCard(weaponName: String, data: WeaponDetailData) {
    val texts = LocalResources.current
    var selectedPlatform by rememberSaveable(weaponName) { mutableStateOf("PC") }
    val platforms = data.platforms
    val effectivePlatform = selectedPlatform.takeIf { it in platforms } ?: platforms.first()

    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.large, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                Box(Modifier.align(Alignment.CenterVertically).semantics(mergeDescendants = true) { heading() }) {
                    SectionTitle(Icons.Outlined.GpsFixed, texts.getString(R.string.combat_weapon_damage))
                }
                if (platforms.size > 1) {
                    FlowRow(
                        Modifier.align(Alignment.CenterVertically),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                    ) {
                        platforms.forEach { platform ->
                            FilterChip(
                                selected = effectivePlatform == platform,
                                onClick = { selectedPlatform = platform },
                                label = { Text(gameName(platform)) },
                                shape = AppShapes.capsule,
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            )
                        }
                    }
                } else if (effectivePlatform == "移动端") {
                    Text(
                        gameName(effectivePlatform), modifier = Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val rows = data.tables[effectivePlatform].orEmpty()
            if (rows.isNotEmpty()) WeaponDistanceTable(rows)

            val specs = data.multipliers[effectivePlatform].orEmpty()
            if (specs.isNotEmpty()) WeaponSpecGrid(specs)
        }
    }
}

@Composable
private fun WeaponDistanceTable(rows: List<WeaponDetailApi.DamageRow>) {
    val texts = LocalResources.current
    val pelletOnly = rows.all { it.upper.isBlank() && it.lower.isBlank() }
    val labels = if (pelletOnly) listOf(texts.getString(R.string.combat_total_pellet_damage)) else listOf(texts.getString(R.string.combat_head), texts.getString(R.string.combat_upper), texts.getString(R.string.combat_lower))
    val [chargedRows, normalRows] = remember(rows) { rows.partition { "蓄力" in it.distance } }
    val hasCharged = chargedRows.isNotEmpty()
    val groupedCharged = normalRows.isNotEmpty() && hasCharged
    val colors = MaterialTheme.colorScheme
    val headingStyle = MaterialTheme.typography.labelMedium

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val readableWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columnThreshold = when {
            pelletOnly -> 190.dp
            hasCharged -> 260.dp
            else -> 240.dp
        }
        val useColumns = readableWidth >= columnThreshold
        TacticalSpecTileFrame(Modifier.fillMaxWidth(), highlighted = false) {
            if (useColumns) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = AppSpacing.xSmall),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                ) {
                    Text(texts.getString(R.string.combat_range), Modifier.weight(1.25f), style = headingStyle, color = colors.onSurfaceVariant)
                    labels.forEach { label ->
                        Text(label, Modifier.weight(1f), style = headingStyle, color = colors.onSurfaceVariant, textAlign = TextAlign.End)
                    }
                }
            }
            if (groupedCharged) {
                normalRows.forEachIndexed { index, row ->
                    if (useColumns || index > 0) HorizontalDivider(color = TacticalStyle.dividerColor())
                    WeaponDistanceRow(row, labels, pelletOnly, useColumns, isCharged = false, stripCharged = false)
                }
                HorizontalDivider(color = TacticalStyle.dividerColor())
                TacticalBadge(texts.getString(R.string.combat_charged), modifier = Modifier.padding(top = AppSpacing.xSmall, bottom = AppSpacing.tiny))
                chargedRows.forEach { row ->
                    WeaponDistanceRow(row, labels, pelletOnly, useColumns, isCharged = true, stripCharged = true)
                }
            } else {
                rows.forEachIndexed { index, row ->
                    val isCharged = "蓄力" in row.distance
                    if ((useColumns && index == 0) || (!isCharged && index > 0)) {
                        HorizontalDivider(color = TacticalStyle.dividerColor())
                    }
                    WeaponDistanceRow(row, labels, pelletOnly, useColumns, isCharged = isCharged, stripCharged = false)
                }
            }
        }
    }
}

@Composable
private fun WeaponDistanceRow(
    row: WeaponDetailApi.DamageRow,
    labels: List<String>,
    pelletOnly: Boolean,
    useColumns: Boolean,
    isCharged: Boolean,
    stripCharged: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val headingStyle = MaterialTheme.typography.labelMedium
    val valueStyle = MaterialTheme.typography.bodyMedium.tacticalTabular()
    val values = if (pelletOnly) listOf(row.head) else listOf(row.head, row.upper, row.lower)
    val texts = LocalResources.current
    val distanceLabel = damageDistance(row.distance, stripCharged, texts::getString)
    val rowModifier = if (isCharged) {
        Modifier.fillMaxWidth()
            .background(colors.surfaceContainerHigh, TacticalStyle.tileShape)
            .padding(horizontal = 8.dp, vertical = AppSpacing.small)
    } else {
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = AppSpacing.small)
    }
    if (useColumns) {
        Row(rowModifier, horizontalArrangement = Arrangement.spacedBy(AppSpacing.xSmall), verticalAlignment = Alignment.CenterVertically) {
            Text(distanceLabel, Modifier.weight(1.25f), style = valueStyle, fontWeight = FontWeight.SemiBold)
            values.forEach { value ->
                Text(
                    texts.weaponValue(value), Modifier.weight(1f), style = valueStyle, textAlign = TextAlign.End,
                    color = if (value.isMissingDamage()) colors.onSurfaceVariant else colors.onSurface
                )
            }
        }
    } else {
        Column(rowModifier, verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
            Text(distanceLabel, style = valueStyle, fontWeight = FontWeight.SemiBold)
            labels.zip(values).forEach { [label, value] ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                    Text(label, Modifier.weight(1f), style = headingStyle, color = colors.onSurfaceVariant)
                    Text(
                        texts.weaponValue(value), Modifier.weight(1f), style = valueStyle, textAlign = TextAlign.End,
                        color = if (value.isMissingDamage()) colors.onSurfaceVariant else colors.onSurface
                    )
                }
            }
        }
    }
}

@Composable
internal fun WeaponSimpleDamageCard(parsedRows: List<SimpleDamageDisplayRow>) {
    val texts = LocalResources.current
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(Icons.Outlined.Info, texts.getString(R.string.combat_other_damage_and_notes))
            Spacer(Modifier.height(12.dp))

            var lastSectionTitle: String? = null
            var lastGroupTitle: String? = null

            parsedRows.forEachIndexed { index, row ->
                if (row.sectionTitle != lastSectionTitle) {
                    if (index > 0) Spacer(Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = AppShapes.capsule
                    ) {
                        Text(
                            text = texts.weaponLabel(row.sectionTitle),
                            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    lastSectionTitle = row.sectionTitle
                    lastGroupTitle = null
                }

                if (row.groupTitle != null && row.groupTitle != lastGroupTitle) {
                    Text(
                        text = texts.weaponLabel(row.groupTitle),
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                    )
                    lastGroupTitle = row.groupTitle
                }

                if (row.actionTitle == "补充" || row.value.length > 20) {
                    Surface(
                        shape = weaponMediaShape(),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(texts.weaponLabel(row.actionTitle), style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(AppSpacing.xSmall))
                            Text(row.value, style = MaterialTheme.typography.bodyMedium.tacticalTabular())
                        }
                    }
                } else {
                    TacticalSpecTileFrame(Modifier.fillMaxWidth(), highlighted = false) {
                        Text(texts.weaponLabel(row.actionTitle), style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(texts.weaponValue(row.value), style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                            fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}
