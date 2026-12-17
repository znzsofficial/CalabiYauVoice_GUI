package com.nekolaska.calabiyau.feature.weapon.stats

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import data.*
import kotlin.math.abs

@Composable
internal fun WeaponCompareSheet(
    table: WeaponStats,
    initialKey: String,
    metric: WeaponMetric,
    initialOtherKey: String? = null,
    onDismiss: () -> Unit
) {
    var leftKey by rememberSaveable(initialKey) { mutableStateOf(initialKey) }
    var rightKey by rememberSaveable(initialKey) {
        mutableStateOf(initialOtherKey?.takeUnless { it == initialKey })
    }
    var display by rememberSaveable(metric) { mutableStateOf(metric) }
    var selecting by rememberSaveable { mutableStateOf<String?>(null) }
    val a = table.rows.firstOrNull { it.key == leftKey } ?: table.rows.first()
    val b = table.rows.firstOrNull { it.key == rightKey && it.key != a.key }
    val slot = selecting
    if (slot != null) {
        WeaponPicker(table, slot, if (slot == "A") a else b, if (slot == "A") b else a,
            onDismiss = { selecting = null }) { next ->
            if (slot == "A") leftKey = next.key else rightKey = next.key
            selecting = null
        }
        return
    }
    WeaponSheet(onDismiss, "互换 A 和 B", {
        if (b != null) {
            leftKey = b.key
            rightKey = a.key
        }
    }, enabled = b != null) {
        item("slots") {
            Text("双武器对比", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth / LocalDensity.current.fontScale < 258.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeaponSlot("A", a) { selecting = "A" }
                        WeaponSlot("B", b) { selecting = "B" }
                    }
                } else {
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WeaponSlot("A", a, Modifier.weight(1f).fillMaxHeight()) { selecting = "A" }
                        WeaponSlot("B", b, Modifier.weight(1f).fillMaxHeight()) { selecting = "B" }
                    }
                }
            }
        }
        if (b == null) {
            item("hint") { SheetLabel("选择另一把武器，或对比${a.name}的不同强化状态。") }
        } else {
            item("specs") {
                TacticalSectionHeader("基础参数", Modifier.padding(vertical = 8.dp))
                TacticalCard(compact = true) {
                    val pairs = a.specs().zip(b.specs())
                    pairs.forEachIndexed { index, (left, right) ->
                        val pref = if (left.preference != null && right.preference != null) {
                            left.preference.compareTo(right.preference)
                        } else 0
                        CompactSpecCompareRow(left.label, left.value, right.value, pref)
                        if (index < pairs.lastIndex) {
                            HorizontalDivider(color = TacticalStyle.dividerColor())
                        }
                    }
                }
            }
            item("metric") {
                TacticalSectionHeader("各距离表现", Modifier.padding(vertical = 8.dp))
                WeaponMetricSelector(display) { display = it }
                Spacer(Modifier.height(6.dp))
                SheetLabel("差值以 A 为基准。没有对应距离的数据时显示「—」。")
            }
            items(unionMeters(a, b), key = { "distance-$it" }) { distance ->
                DistancePair(a, b, distance, display)
            }
            item("hits") { TacticalSectionHeader("10 米伤害与击杀弹数", Modifier.padding(top = 8.dp)) }
            items(a.hitProfiles().zip(b.hitProfiles()), key = { "hits-${it.first.label}" }) { (left, right) ->
                HitPair(left, right)
            }
            items(listOf(a, b).distinctBy { it.name }.filter { it.name in table.notes },
                key = { "note-${it.name}" }) { row ->
                DataBand {
                    SheetLabel("${row.name}的特殊机制", true)
                    SheetLabel(table.notes.getValue(row.name))
                }
            }
        }
    }
}

@Composable
private fun WeaponSlot(slot: String, row: WeaponStat?, modifier: Modifier = Modifier, open: () -> Unit) {
    Surface(onClick = open, shape = TacticalStyle.tileShape, border = TacticalStyle.cardBorder(),
        color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TacticalBadge(slot, highlighted = true)
                Spacer(Modifier.weight(1f))
                SheetLabel(if (row == null) "选择" else "更换")
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp))
            }
            SheetLabel(row?.name ?: "选择对比对象", true)
            row?.let { SheetLabel(formatWeaponState(it.state)) }
        }
    }
}

@Composable
private fun WeaponPicker(
    table: WeaponStats, slot: String, current: WeaponStat?, other: WeaponStat?,
    onDismiss: () -> Unit, choose: (WeaponStat) -> Unit
) {
    var query by rememberSaveable(slot) { mutableStateOf("") }
    val priority = current?.name ?: other?.name
    val choices = remember(table, query, priority, other) {
        table.rows.filter { it.key != other?.key && it.matches(query) }
            .sortedByDescending { it.name == priority }
    }
    WikiSelectionSheet("选择武器 $slot", onDismiss, query, { query = it }, "搜索角色或强化状态") {
        if (choices.isEmpty()) item("empty") { SheetLabel("没有其他匹配的武器或状态，换个关键词试试。") }
        items(choices, key = { it.key }) { row ->
            TacticalSelectionRow(row.name, row.key == current?.key, { choose(row) },
                subtitle = formatWeaponState(row.state))
        }
    }
}

@Composable
private fun CompactSpecCompareRow(title: String, left: String, right: String, preference: Int) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        val stacked = maxWidth / LocalDensity.current.fontScale < 280.dp
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SheetLabel(title, true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompareValue("A", left, preference > 0)
                    CompareValue("B", right, preference < 0)
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    title,
                    Modifier.width(62.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
                CompareValue("A", left, preference > 0)
                CompareValue("B", right, preference < 0)
            }
        }
    }
}

@Composable
private fun ComparePair(
    title: String,
    left: String,
    right: String,
    preference: Int,
    delta: String? = null,
    deltaPositive: Boolean = false
) {
    DataBand {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            SheetLabel(title, true)
            if (delta != null) {
                Text(
                    delta,
                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                    fontWeight = if (deltaPositive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (deltaPositive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompareValue("A", left, preference > 0)
            CompareValue("B", right, preference < 0)
        }
    }
}

@Composable
private fun RowScope.CompareValue(slot: String, value: String, better: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.weight(1f), shape = TacticalStyle.badgeShape,
        color = if (better) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (better) colors.onPrimaryContainer else colors.onSurface) {
        FlowRow(Modifier.padding(5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            SheetLabel(slot)
            SheetLabel(value, better)
        }
    }
}

@Composable
private fun DistancePair(a: WeaponStat, b: WeaponStat, distance: Int, metric: WeaponMetric) {
    val left = a.sampleAt(distance)?.value(metric)
    val right = b.sampleAt(distance)?.value(metric)
    val delta = if (left != null && right != null) right - left else null
    val dps = metric == WeaponMetric.DPS
    val label = when {
        delta == null -> "差值 —"
        delta == 0 -> "两者相同"
        dps -> "B ${if (delta > 0) "高" else "低"} ${abs(delta)} DPS"
        else -> "B ${if (delta > 0) "慢" else "快"} ${abs(delta)} ms"
    }
    val bBetter = delta != null && ((dps && delta > 0) || (!dps && delta < 0))
    ComparePair("$distance 米", metric.reading(left), metric.reading(right),
        if (dps) -(delta ?: 0) else delta ?: 0, label, deltaPositive = bBetter)
}

@Composable
private fun HitPair(a: HitProfile, b: HitProfile) {
    DataBand {
        SheetLabel(a.label, true)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth / LocalDensity.current.fontScale < 250.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HitReadout("A", a)
                    HitReadout("B", b)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HitReadout("A", a, Modifier.weight(1f))
                    HitReadout("B", b, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HitReadout(slot: String, hit: HitProfile, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TacticalBadge(slot)
            SheetLabel("单发伤害 ${hit.damage ?: "—"}")
        }
        Row {
            listOf(210, 230).forEach { hp ->
                Column(Modifier.weight(1f)) {
                    SheetLabel("$hp 血")
                    SheetLabel(hit.result(hp))
                }
            }
        }
    }
}
