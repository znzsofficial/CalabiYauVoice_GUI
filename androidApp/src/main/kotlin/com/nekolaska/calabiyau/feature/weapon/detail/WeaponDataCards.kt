package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.TacticalSpecTileFrame
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail

internal fun LazyListScope.weaponDataItems(detail: WeaponDetail, data: WeaponDetailData) {
    if (data.platforms.isNotEmpty()) item("damage") { WeaponDamageCard(detail.name, data) }
    if (data.simpleRows.isNotEmpty()) item("simple_damage") { WeaponSimpleDamageCard(data.simpleRows) }
    if (detail.damageDescription.isNotBlank()) item("damage_description") {
        WeaponDescriptionCard(detail.damageDescription, stringResource(R.string.combat_damage_notes))
    }
    if (detail.cooldowns.isNotEmpty()) item("cooldowns") { WeaponCooldownCard(detail.cooldowns) }
    if (data.stats.isNotEmpty()) item("stats") { WeaponStatsCard(data.stats) }
    if (detail.performanceData.isNotEmpty()) item("reference") {
        WeaponSupplementaryCard(stringResource(R.string.combat_detailed_stats_wiki_reference), detail.performanceData)
    }
}

@Composable
private fun WeaponStatsCard(stats: List<Pair<String, String>>) {
    val texts = LocalResources.current
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            SectionTitle(Icons.Outlined.BarChart, texts.getString(R.string.combat_weapon_stats))
            WeaponSpecGrid(stats.map { [label, value] -> label to weaponBaseValue(label, value, texts::getString) })
        }
    }
}

@Composable
internal fun WeaponSpecGrid(specs: List<Pair<String, String>>) {
    val texts = LocalResources.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Leave room for the longest base label (移动端后坐力控制) plus the tile insets.
        val readableWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = when {
            readableWidth >= 376.dp -> 3
            readableWidth >= 240.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
            specs.chunked(columns).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                ) {
                    row.forEach { [label, value] ->
                        TacticalSpecTile(texts.weaponLabel(label), texts.weaponValue(value), Modifier.weight(1f).fillMaxHeight())
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun WeaponCooldownCard(cooldowns: Map<String, Int>) {
    val texts = LocalResources.current
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            SectionTitle(Icons.Outlined.Timer, texts.getString(R.string.combat_cooldown))
            TacticalSpecTileFrame(Modifier.fillMaxWidth(), highlighted = false) {
                cooldowns.entries.forEachIndexed { index, [mode, seconds] ->
                    if (index > 0) HorizontalDivider(color = TacticalStyle.dividerColor())
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = AppSpacing.small),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(gameName(mode), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.tacticalTabular())
                        Text(texts.getString(R.string.combat_s, seconds), style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                            fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
