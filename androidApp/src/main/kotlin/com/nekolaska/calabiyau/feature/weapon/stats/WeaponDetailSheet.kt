package com.nekolaska.calabiyau.feature.weapon.stats

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.weaponBuild
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.i18n.weaponNote
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import data.*

@Composable
internal fun WeaponDetailSheet(
    table: WeaponStats,
    sample: WeaponSample,
    metric: WeaponMetric,
    baselineKey: String?,
    onBaseline: (String?) -> Unit,
    onCompare: (String) -> Unit,
    onDismiss: () -> Unit,
    baseOnly: Boolean = false,
    filtered: Boolean = false
) {
    var activeKey by rememberSaveable(sample.row.key) { mutableStateOf(sample.row.key) }
    var display by rememberSaveable(metric) { mutableStateOf(metric) }
    val distance = sample.row.meters[sample.index]
    val states = table.statesFor(sample.row.name)
    val row = states.firstOrNull { it.key == activeKey } ?: sample.row
    val base = states.firstOrNull { it.isBase }?.sampleAt(distance)
    val pinned = row.key == baselineKey
    val type = MaterialTheme.typography
    val cap = row.meters.indices.maxOf { WeaponSample(row, it).value(display) }.coerceAtLeast(1)
    WeaponSheet(onDismiss, stringResource(R.string.weapon_compare_other), { onCompare(row.key) }) {
        item("title") {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(gameName(row.name), style = type.headlineSmall, fontWeight = FontWeight.Bold)
                TextButton({ onBaseline(if (pinned) null else row.key) }, shape = TacticalStyle.tileShape) {
                    Text(if (pinned) stringResource(R.string.remove_baseline) else stringResource(R.string.weapon_pin))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                TacticalBadge(weaponBuild(row.state), highlighted = true)
                if (sample.row.key == row.key && sample.rank != null && display == metric) {
                    val scope = when {
                        filtered -> stringResource(R.string.weapon_scope_query)
                        baseOnly -> stringResource(R.string.weapon_scope_base)
                        else -> stringResource(R.string.weapon_scope_all)
                    }
                    SheetLabel(stringResource(R.string.weapon_rank_in, distance, scope, requireNotNull(sample.rank)))
                }
            }
        }
        item("specs") { SpecGrid(row) }
        item("metric") {
            TacticalSectionHeader(stringResource(R.string.weapon_ranges), Modifier.padding(vertical = 8.dp))
            WeaponMetricSelector(display) { display = it }
            Spacer(Modifier.height(6.dp))
            SheetLabel(if (display == WeaponMetric.DPS) stringResource(R.string.weapon_dps_help)
                else stringResource(R.string.weapon_ttk_help))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SheetLabel(if (display == WeaponMetric.DPS) "0 DPS" else "0 ms")
                SheetLabel(display.reading(cap))
            }
        }
        items(row.meters, key = { "distance-$it" }) { meters ->
            val entry = requireNotNull(row.sampleAt(meters))
            DistanceBand(entry, display, cap, meters == distance)
        }
        item("hits") { TacticalSectionHeader(stringResource(R.string.weapon_hits), Modifier.padding(top = 8.dp)) }
        items(row.hitProfiles(), key = { "hit-${it.label}" }) { hit ->
            DataBand {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SheetLabel(stringResource(hit.label), true)
                    SheetLabel(stringResource(R.string.weapon_shot, hit.damage ?: "—"))
                }
                Row {
                    listOf(210, 230).forEach { hp ->
                        Column(Modifier.weight(1f)) {
                            SheetLabel(stringResource(R.string.weapon_target, hp))
                            SheetLabel(hit.result(hp), true)
                        }
                    }
                }
            }
        }
        item("variants") {
            TacticalSectionHeader(stringResource(R.string.weapon_variants, gameName(row.name)), Modifier.padding(top = 8.dp))
            SheetLabel(if (base == null) stringResource(R.string.weapon_missing_base, distance)
                else stringResource(R.string.weapon_variant_hint, distance))
        }
        items(states, key = { "state-${it.key}" }) { option ->
            StateBand(option, distance, base, row.key == option.key) { activeKey = option.key }
        }
        table.notes[row.name]?.let { note ->
            item("note") { DataBand { SheetLabel(stringResource(R.string.weapon_mechanic), true); SheetLabel(weaponNote(note)) } }
        }
    }
}

@Composable
private fun DistanceBand(sample: WeaponSample, metric: WeaponMetric, cap: Int, active: Boolean) {
    val value = sample.value(metric)
    DataBand(selected = active) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            SheetLabel(stringResource(R.string.range_meters, sample.row.meters[sample.index]), true)
            SheetLabel(stringResource(R.string.rank_damage, sample.row.damage[sample.index]))
            SheetLabel(metric.reading(value), true)
        }
        val ink = if (active) LocalContentColor.current else MaterialTheme.colorScheme.primary
        Box(Modifier.fillMaxWidth().height(7.dp).clip(TacticalStyle.pillShape)
            .background(LocalContentColor.current.copy(alpha = .12f))) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly) {
                repeat(3) { Spacer(Modifier.width(1.dp).fillMaxHeight().background(LocalContentColor.current.copy(alpha = .16f))) }
            }
            Box(Modifier.fillMaxHeight().fillMaxWidth(value.toFloat() / cap).clip(TacticalStyle.pillShape).background(ink))
        }
    }
}

@Composable
private fun StateBand(row: WeaponStat, distance: Int, base: WeaponSample?, active: Boolean, choose: () -> Unit) {
    val sample = row.sampleAt(distance)
    DataBand(selected = active, click = choose.takeIf { sample != null }) {
        Row(Modifier.fillMaxWidth().semantics { selected = active }, horizontalArrangement = Arrangement.SpaceBetween) {
            SheetLabel(weaponBuild(row.state), true)
            if (active) SheetLabel(stringResource(R.string.weapon_current))
        }
        if (sample == null) {
            SheetLabel(stringResource(R.string.weapon_missing, distance))
        } else {
            Row {
                WeaponMetric.entries.forEach { metric ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        SheetLabel(when (metric) {
                            WeaponMetric.DPS -> stringResource(R.string.weapon_dps)
                            WeaponMetric.BODY210 -> stringResource(R.string.hp210)
                            WeaponMetric.BODY230 -> stringResource(R.string.hp230)
                        })
                        SheetLabel(metric.reading(sample.value(metric)))
                        if (base != null && !row.isBase) {
                            val delta = sample.deltaFrom(base.value(metric), metric)
                            val improved = (metric == WeaponMetric.DPS && delta > 0) || (metric != WeaponMetric.DPS && delta < 0)
                            val deltaColor = when {
                                active -> LocalContentColor.current
                                improved -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Text(
                                if (delta > 0) "+$delta" else "$delta",
                                style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                                fontWeight = if (improved) FontWeight.Bold else FontWeight.Normal,
                                color = deltaColor
                            )
                        }
                    }
                }
            }
        }
    }
}
