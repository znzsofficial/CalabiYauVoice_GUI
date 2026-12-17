package com.nekolaska.calabiyau.feature.weapon.stats

import com.nekolaska.calabiyau.core.export.csvText
import data.WeaponStats
import data.WeaponSample
import data.WeaponMetric
import java.util.Locale

internal fun WeaponStats.exportCsv(ranked: List<WeaponSample>? = null, metric: WeaponMetric? = null): String {
    val samples = ranked ?: rows.flatMap { row -> row.meters.indices.map { WeaponSample(row, it) } }
    return csvText(buildList<List<Any?>> {
        add(listOf("版本","赛季","排行指标","排名","名称","状态","距离(m)","伤害","载弹","射速(RPM)","DPS",
            "210血身体TTK(ms)","230血身体TTK(ms)","爆头伤害","头伤强化伤害",
            "210血爆头TTK(ms)","210血头伤强化TTK(ms)","230血爆头TTK(ms)","230血头伤强化TTK(ms)",
            "210血身体BTK","210血爆头BTK","210血头伤强化BTK","230血身体BTK","230血爆头BTK","230血头伤强化BTK",
            "射击间隔(s)","清空时间(s)","备注","整理者","来源"))
        samples.forEach { (r, i, rank) ->
            val extra = if (r.meters[i] == 10) listOf(r.head, r.bonus) + r.head210 + r.head230 + r.btk210 + r.btk230
                else List(12) { null }
            add(listOf(version, seasons, metric?.label, rank, r.name, r.state, r.meters[i],
                r.damage[i], r.ammo, r.rpm, r.dps[i], r.ttk210[i], r.ttk230[i]) + extra +
                listOf("%.4f".format(Locale.ROOT, r.shotIntervalSec),
                    "%.3f".format(Locale.ROOT, r.magEmptySec), notes[r.name], author, source))
        }
    })
}
