package com.nekolaska.calabiyau.feature.weapon.stats

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import data.WeaponMetric
import data.WeaponStat
import java.util.Locale

internal fun WeaponMetric.reading(value: Int?): String = when {
    value == null -> "—"
    this == WeaponMetric.DPS -> "$value DPS"
    value == 0 -> "瞬杀"
    else -> "$value ms"
}

internal data class WeaponSpec(val label: String, val value: String, val preference: Double?)

internal fun WeaponStat.specs() = listOf(
    WeaponSpec("射速", "$rpm 发/分", rpm.toDouble()),
    WeaponSpec("弹匣容量", "$ammo 发", ammo.toDouble()),
    WeaponSpec("射击间隔", "%.4f 秒".format(Locale.ROOT, shotIntervalSec), -shotIntervalSec),
    WeaponSpec("清空弹匣", "%.3f 秒".format(Locale.ROOT, magEmptySec), null)
)

internal data class HitProfile(
    val label: String, val damage: Int?, val time210: Int?, val time230: Int?,
    val shots210: Int?, val shots230: Int?
) {
    fun result(hp: Int): String {
        val ms = if (hp == 210) time210 else time230
        val count = if (hp == 210) shots210 else shots230
        return if (count == null && ms == null) "—"
            else WeaponMetric.BODY210.reading(ms) + "\n" + (count?.let { "$it 发" } ?: "—")
    }
}

internal fun WeaponStat.hitProfiles() = listOf(
    HitProfile("身体", damage.first(), ttk210.first(), ttk230.first(), btk210[0], btk230[0]),
    HitProfile("爆头", head, head210[0], head230[0], btk210[1], btk230[1]),
    HitProfile("头伤强化", bonus, head210[1], head230[1], btk210[2], btk230[2])
)

@Composable
internal fun WeaponSheet(
    onDismiss: () -> Unit,
    action: String,
    onAction: () -> Unit,
    enabled: Boolean = true,
    content: LazyListScope.() -> Unit
) {
    WikiSheetFrame(onDismiss) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
        HorizontalDivider(color = TacticalStyle.dividerColor())
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onAction, enabled = enabled, shape = TacticalStyle.tileShape,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) { Text(action) }
            OutlinedButton(
                onClick = onDismiss, shape = TacticalStyle.tileShape,
                border = TacticalStyle.tileBorder(),
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 18.dp)
            ) { Text("关闭") }
        }
    }
}

@Composable
internal fun SpecGrid(table: WeaponStat) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth / LocalDensity.current.fontScale >= 448.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            table.specs().chunked(columns).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { spec ->
                        com.nekolaska.calabiyau.core.ui.TacticalSpecTile(spec.label, spec.value, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DataBand(
    selected: Boolean = false,
    click: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val fill = if (selected) colors.primaryContainer else colors.surfaceContainer
    val ink = if (selected) colors.onPrimaryContainer else colors.onSurface
    val border = TacticalStyle.tileBorder(highlighted = selected)
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp), content = content)
    }
    if (click == null) Surface(shape = TacticalStyle.tileShape, color = fill, contentColor = ink, border = border, content = body)
    else Surface(onClick = click, modifier = Modifier.heightIn(min = 48.dp), shape = TacticalStyle.tileShape,
        color = fill, contentColor = ink, border = border, content = body)
}

@Composable
internal fun SheetLabel(text: String, strong: Boolean = false, modifier: Modifier = Modifier) {
    val style = if (strong) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall
    Text(text, modifier, style = style.tacticalTabular(),
        fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal)
}
