package com.nekolaska.calabiyau.feature.weapon.stats

import com.nekolaska.calabiyau.core.i18n.weaponBuild
import com.nekolaska.calabiyau.core.i18n.gameName
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle
import com.nekolaska.calabiyau.core.ui.*
import data.WeaponMetric
import data.WeaponSample
import data.WeaponStat
import kotlin.math.abs

private val WeaponMetric.unit get() = if (this == WeaponMetric.DPS) "DPS" else "ms"

@Composable
private fun RowScope.Segment(
    label: String,
    active: Boolean,
    first: Boolean,
    last: Boolean,
    weight: Float = 1f,
    secondary: Boolean = false,
    select: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val inner by animateDpAsState(if (active) 9.dp else 4.dp,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "切换指标")
    val start = if (first) 12.dp else inner
    val end = if (last) 12.dp else inner
    val activeFill = if (secondary) colors.secondaryContainer else colors.primaryContainer
    val activeInk = if (secondary) colors.onSecondaryContainer else colors.onPrimaryContainer
    val border = if (secondary) {
        TacticalStyle.tileBorder(highlighted = false)
    } else {
        TacticalStyle.cardBorder(highlighted = active)
    }
    Box(Modifier.weight(weight).heightIn(min = 48.dp)
        .selectable(active, role = Role.RadioButton, onClick = select), contentAlignment = Alignment.Center) {
        Surface(shape = ContinuousRoundedRectangle(start, end, end, start),
            border = border,
            color = if (active) activeFill else colors.surfaceContainerLow,
            contentColor = if (active) activeInk else colors.onSurface) {
            Box(Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(horizontal = 4.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center) {
                val largeText = LocalDensity.current.fontScale > 1.15f
                val type = MaterialTheme.typography
                Text(if (largeText) label.replace(" 血", "血") else label,
                    style = (if (largeText) type.labelMedium else type.labelLarge).tacticalTabular(),
                    textAlign = TextAlign.Center,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun WeaponMetric.displayLabel() = when (this) {
    WeaponMetric.DPS -> label
    WeaponMetric.BODY210 -> stringResource(R.string.ttk210)
    WeaponMetric.BODY230 -> stringResource(R.string.ttk230)
}

@Composable
internal fun WeaponMetricSelector(metric: WeaponMetric, onSelect: (WeaponMetric) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        WeaponMetric.entries.forEach { m ->
            val label = m.displayLabel()
            Segment(label, metric == m, m == WeaponMetric.DPS, m == WeaponMetric.BODY230,
                weight = if (m == WeaponMetric.DPS) .65f else 1f) { onSelect(m) }
        }
    }
}

@Composable
internal fun WeaponRankingControls(
    metric: WeaponMetric, distance: Int, distances: List<Int>, baseOnly: Boolean, count: Int,
    selectMetric: (WeaponMetric) -> Unit, selectDistance: (Int) -> Unit, selectBase: (Boolean) -> Unit
) {
    WeaponMetricSelector(metric, selectMetric)
    val track = rememberLazyListState()
    LaunchedEffect(distance, distances) {
        val index = distances.indexOf(distance)
        if (index >= 0 && track.layoutInfo.visibleItemsInfo.none {
                it.index == index && it.offset >= 0 && it.offset + it.size <= track.layoutInfo.viewportEndOffset
            }) track.scrollToItem(index)
    }
    LazyRow(Modifier.fillMaxWidth().selectableGroup(), state = track,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        items(distances, key = { it }) { d ->
            DistancePill(d, d == distance) { selectDistance(d) }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Segment(stringResource(R.string.base_only), baseOnly, true, false, .65f, secondary = true) { selectBase(true) }
            Segment(stringResource(R.string.all_builds), !baseOnly, false, true, secondary = true) { selectBase(false) }
        }
        Text(stringResource(R.string.weapon_count, count), Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium.tacticalTabular())
    }
}

@Composable
private fun DistancePill(meters: Int, selected: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.range_meters, meters)
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                this.selected = selected
                role = Role.RadioButton
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = TacticalStyle.badgeShape,
            color = if (selected) colors.primary else colors.surfaceContainerLow,
            contentColor = if (selected) colors.onPrimary else colors.onSurface,
            border = TacticalStyle.tileBorder(highlighted = selected)
        ) {
            Box(
                Modifier.defaultMinSize(minWidth = 46.dp, minHeight = 34.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${meters}m",
                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
internal fun WeaponBaselineStrip(row: WeaponStat, metric: WeaponMetric, distance: Int,
                                onDistance: (Int) -> Unit, compare: () -> Unit, clear: () -> Unit) {
    val current = row.sampleAt(distance)
    val nearest = row.nearestDistance(distance)
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    TacticalCard(
        modifier = Modifier.padding(top = 4.dp),
        compact = true,
        highlighted = true,
        accentColor = colors.primary,
        containerColor = colors.surfaceContainerHigh
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    TacticalBadge(stringResource(R.string.baseline), highlighted = true)
                    Text(gameName(row.name), style = type.titleSmall, fontWeight = FontWeight.Bold)
                    TacticalBadge(weaponBuild(row.state))
                }
                Text(
                    if (current == null) stringResource(R.string.weapon_compare_leader, distance)
                    else stringResource(R.string.range_meters, distance) + "  " + metric.reading(current.value(metric)),
                    style = type.labelMedium.tacticalTabular(),
                    color = if (current == null) colors.onSurfaceVariant else colors.primary,
                    fontWeight = if (current == null) FontWeight.Normal else FontWeight.SemiBold
                )
            }
            OutlinedButton(
                onClick = { if (current == null) onDistance(nearest) else compare() },
                shape = TacticalStyle.tileShape,
                border = TacticalStyle.cardBorder(highlighted = true),
                modifier = Modifier.heightIn(min = 40.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    if (current == null) stringResource(R.string.weapon_return, nearest) else stringResource(R.string.compare),
                    style = type.labelMedium.tacticalTabular(),
                    fontWeight = FontWeight.SemiBold
                )
            }
            IconButton(onClick = clear) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_baseline)) }
        }
    }
}

@Composable
internal fun WeaponRankingCard(
    sample: WeaponSample, metric: WeaponMetric, baseOnly: Boolean, leader: Int, tied: Boolean,
    baseline: WeaponSample?, hasNote: Boolean, modifier: Modifier, open: () -> Unit
) {
    val row = sample.row
    val rank = requireNotNull(sample.rank)
    val value = sample.value(metric)
    val delta = sample.deltaFrom(baseline?.value(metric) ?: leader, metric)
    val dps = metric == WeaponMetric.DPS
    val better = if (dps) delta > 0 else delta < 0
    val difference = when {
        baseline?.row?.key == row.key -> stringResource(R.string.active_baseline)
        baseline == null && rank == 1 -> if (tied) stringResource(R.string.tie) else stringResource(R.string.leader)
        delta == 0 -> stringResource(R.string.equal)
        dps && baseline != null -> (if (better) "+" else "") + "$delta\u00a0DPS"
        else -> {
            val direction = if (dps) (if (better) stringResource(R.string.higher) else stringResource(R.string.lower)) else (if (better) stringResource(R.string.faster) else stringResource(R.string.slower))
            "$direction ${abs(delta)}\u00a0${metric.unit}"
        }
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val state = weaponBuild(row.state)
    val damageText = stringResource(R.string.rank_damage, row.damage[sample.index])
    val rpmText = stringResource(R.string.rank_rpm, row.rpm)
    val ammoText = stringResource(R.string.rank_ammo, row.ammo)
    val comparison = when {
        delta == 0 -> difference
        baseline == null -> stringResource(R.string.rank_vs_first, difference)
        else -> stringResource(R.string.rank_vs_baseline, difference)
    }
    val summary = stringResource(
        R.string.rank_summary, rank, gameName(row.name), state, value, metric.unit,
        comparison, damageText, rpmText, ammoText, if (hasNote) stringResource(R.string.rank_note) else ""
    )
    val isBaseline = baseline?.row?.key == row.key
    TacticalCard(modifier = modifier, compact = true, onClick = open, highlighted = rank == 1 || isBaseline,
        accentColor = colors.primary.takeIf { rank <= 3 || isBaseline }) {
        BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary }
            .padding(horizontal = 12.dp, vertical = 9.dp)) {
            val compact = maxWidth < 260.dp * LocalDensity.current.fontScale
            val identity: @Composable () -> Unit = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    TacticalBadge("#$rank", highlighted = rank <= 3, tabular = true)
                    Text(gameName(row.name), style = type.titleSmall, fontWeight = FontWeight.Bold)
                    if (hasNote) Icon(Icons.Outlined.Info, null, Modifier.size(15.dp), tint = colors.onSurfaceVariant)
                    if (!baseOnly || row.state != "无") TacticalBadge(state)
                }
            }
            val specs: @Composable () -> Unit = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val style = type.labelSmall.tacticalTabular()
                    Text(damageText, style = style, color = colors.onSurfaceVariant)
                    Text(rpmText, style = style, color = colors.onSurfaceVariant)
                    Text(ammoText, style = style, color = colors.onSurfaceVariant)
                }
            }
            val reading: @Composable () -> Unit = {
                Text(
                    "$value\u00a0${metric.unit}",
                    style = type.titleMedium.tacticalTabular(),
                    fontWeight = FontWeight.Bold,
                    color = if (rank == 1 || isBaseline) colors.primary else colors.onSurface
                )
            }
            val gap: @Composable () -> Unit = {
                Text(
                    difference,
                    style = type.labelMedium.tacticalTabular(),
                    fontWeight = if (better || isBaseline) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        better -> colors.tertiary
                        isBaseline -> colors.primary
                        else -> colors.onSurfaceVariant
                    }
                )
            }
            if (compact) {
                Column {
                    identity()
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically) { reading(); gap() }
                    specs()
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { identity(); specs() }
                    Column(horizontalAlignment = Alignment.End) { reading(); gap() }
                }
            }
        }
    }
}
