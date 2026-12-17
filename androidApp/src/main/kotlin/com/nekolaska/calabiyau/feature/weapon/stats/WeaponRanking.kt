package com.nekolaska.calabiyau.feature.weapon.stats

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
import data.formatWeaponState
import kotlin.math.abs

private val WeaponMetric.unit get() = if (this == WeaponMetric.DPS) "DPS" else "ms"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
internal fun WeaponMetricSelector(metric: WeaponMetric, onSelect: (WeaponMetric) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        WeaponMetric.entries.forEach { m ->
            Segment(m.label, metric == m, m == WeaponMetric.DPS, m == WeaponMetric.BODY230,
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
            Segment("仅基础", baseOnly, true, false, .65f, secondary = true) { selectBase(true) }
            Segment("含强化与技能", !baseOnly, false, true, secondary = true) { selectBase(false) }
        }
        Text("共 $count 项", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium.tacticalTabular())
    }
}

@Composable
private fun DistancePill(meters: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "$meters 米"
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
                    TacticalBadge("基准", highlighted = true)
                    Text(row.name, style = type.titleSmall, fontWeight = FontWeight.Bold)
                    TacticalBadge(formatWeaponState(row.state))
                }
                Text(
                    if (current == null) "$distance 米无数据，暂与榜首比较"
                    else "${distance} 米  ${current.value(metric)}\u00a0${metric.unit}",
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
                    if (current == null) "切回 $nearest 米" else "双武器对比",
                    style = type.labelMedium.tacticalTabular(),
                    fontWeight = FontWeight.SemiBold
                )
            }
            IconButton(onClick = clear) { Icon(Icons.Outlined.Close, "取消基准") }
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
        baseline?.row?.key == row.key -> "当前基准"
        baseline == null && rank == 1 -> if (tied) "并列第一" else "当前榜首"
        delta == 0 -> "持平"
        dps && baseline != null -> (if (better) "+" else "") + "$delta\u00a0DPS"
        else -> {
            val direction = if (dps) (if (better) "高" else "低") else (if (better) "快" else "慢")
            "$direction ${abs(delta)}\u00a0${metric.unit}"
        }
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val state = formatWeaponState(row.state)
    val summary = buildString {
        append("第 $rank 名，${row.name}，$state，$value ${metric.unit}，")
        if (delta != 0) append(if (baseline == null) "比榜首" else "比基准")
        append("$difference，单发伤害 ${row.damage[sample.index]}，射速每分钟 ${row.rpm} 发，载弹 ${row.ammo} 发")
        if (hasNote) append("，有备注")
    }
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
                    Text(row.name, style = type.titleSmall, fontWeight = FontWeight.Bold)
                    if (hasNote) Icon(Icons.Outlined.Info, null, Modifier.size(15.dp), tint = colors.onSurfaceVariant)
                    if (!baseOnly || row.state != "无") TacticalBadge(state)
                }
            }
            val specs: @Composable () -> Unit = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val style = type.labelSmall.tacticalTabular()
                    Text("伤害\u00a0${row.damage[sample.index]}", style = style, color = colors.onSurfaceVariant)
                    Text("${row.rpm}\u00a0发/分", style = style, color = colors.onSurfaceVariant)
                    Text("载弹\u00a0${row.ammo}", style = style, color = colors.onSurfaceVariant)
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
