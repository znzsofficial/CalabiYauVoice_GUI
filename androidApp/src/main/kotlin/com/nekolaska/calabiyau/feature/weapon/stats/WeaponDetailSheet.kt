package com.nekolaska.calabiyau.feature.weapon.stats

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
    WeaponSheet(onDismiss, "对比另一把武器", { onCompare(row.key) }) {
        item("title") {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(row.name, style = type.headlineSmall, fontWeight = FontWeight.Bold)
                TextButton({ onBaseline(if (pinned) null else row.key) }, shape = TacticalStyle.tileShape) {
                    Text(if (pinned) "取消基准" else "设为基准")
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                TacticalBadge(formatWeaponState(row.state), highlighted = true)
                if (sample.row.key == row.key && sample.rank != null && display == metric) {
                    val scope = when {
                        filtered -> "搜索结果"
                        baseOnly -> "基础状态榜"
                        else -> "全部状态榜"
                    }
                    SheetLabel("${distance} 米${scope}第 ${sample.rank} 名")
                }
            }
        }
        item("specs") { SpecGrid(row) }
        item("metric") {
            TacticalSectionHeader("各距离表现", Modifier.padding(vertical = 8.dp))
            WeaponMetricSelector(display) { display = it }
            Spacer(Modifier.height(6.dp))
            SheetLabel(if (display == WeaponMetric.DPS) "按打空一个弹匣计算，条越长秒伤越高。"
                else "从首发命中身体开始计时，耗时条越短，击杀越快。")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SheetLabel(if (display == WeaponMetric.DPS) "0 DPS" else "0 ms")
                SheetLabel(display.reading(cap))
            }
        }
        items(row.meters, key = { "distance-$it" }) { meters ->
            val entry = requireNotNull(row.sampleAt(meters))
            DistanceBand(entry, display, cap, meters == distance)
        }
        item("hits") { TacticalSectionHeader("10 米伤害与击杀弹数", Modifier.padding(top = 8.dp)) }
        items(row.hitProfiles(), key = { "hit-${it.label}" }) { hit ->
            DataBand {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SheetLabel(hit.label, true)
                    SheetLabel("单发伤害 ${hit.damage ?: "—"}")
                }
                Row {
                    listOf(210, 230).forEach { hp ->
                        Column(Modifier.weight(1f)) {
                            SheetLabel("$hp 血目标")
                            SheetLabel(hit.result(hp), true)
                        }
                    }
                }
            }
        }
        item("variants") {
            TacticalSectionHeader("${row.name}的状态对照", Modifier.padding(top = 8.dp))
            SheetLabel(if (base == null) "$distance 米处没有基础状态数据，仅列出实测值。"
                else "以下增减值均与 $distance 米处的基础状态相比。点选状态可查看详情。")
        }
        items(states, key = { "state-${it.key}" }) { option ->
            StateBand(option, distance, base, row.key == option.key) { activeKey = option.key }
        }
        table.notes[row.name]?.let { note ->
            item("note") { DataBand { SheetLabel("特殊机制", true); SheetLabel(note) } }
        }
    }
}

@Composable
private fun DistanceBand(sample: WeaponSample, metric: WeaponMetric, cap: Int, active: Boolean) {
    val value = sample.value(metric)
    DataBand(selected = active) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            SheetLabel("${sample.row.meters[sample.index]} 米", true)
            SheetLabel("伤害 ${sample.row.damage[sample.index]}")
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
            SheetLabel(formatWeaponState(row.state), true)
            if (active) SheetLabel("当前")
        }
        if (sample == null) {
            SheetLabel("$distance 米暂无记录")
        } else {
            Row {
                WeaponMetric.entries.forEach { metric ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        SheetLabel(when (metric) {
                            WeaponMetric.DPS -> "秒伤"
                            WeaponMetric.BODY210 -> "210 血"
                            WeaponMetric.BODY230 -> "230 血"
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
