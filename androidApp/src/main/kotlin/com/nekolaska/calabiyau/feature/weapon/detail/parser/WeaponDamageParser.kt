package com.nekolaska.calabiyau.feature.weapon.detail.parser

import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.DamageRow
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients

/** Reconcile declared template values with the matching platform's rendered tables. */
internal class WeaponDamageParser(
    private val weapon: Map<String, String>,
    private val damage: Map<String, String>
) {
    private fun value(key: String): String? =
        damage[key]?.takeIf(String::isNotBlank) ?: weapon[key]?.takeIf(String::isNotBlank)

    internal data class Profile(
        val rows: List<DamageRow>,
        val pc: WeaponDamageCoefficients,
        val mobile: WeaponDamageCoefficients?
    )

    fun parse(sections: WeaponArticleSections, melee: Boolean): Profile {
        val tables = sections.tables()
        val pc = coefficients(WeaponDamageTables.coefficients(tables), mobile = false)
        val mobile = coefficients(WeaponDamageTables.coefficients(tables, mobile = true), mobile = true)
        return Profile(rows(sections, melee), pc, mobile.takeIf {
            listOf(it.baseDamage, it.head, it.upper, it.lower).any(String::isNotBlank)
        })
    }

    private fun coefficients(rendered: WeaponDamageCoefficients?, mobile: Boolean): WeaponDamageCoefficients {
        fun field(key: String, fallback: String?): String {
            val raw = if (mobile) value("${key}移动端") ?: value("移动端$key") else value(key)
            return raw ?: fallback.orEmpty()
        }
        return WeaponDamageCoefficients(
            field("基础伤害", rendered?.baseDamage), field("头部倍率", rendered?.head),
            field("上肢倍率", rendered?.upper), field("下肢倍率", rendered?.lower)
        )
    }

    private fun rows(sections: WeaponArticleSections, melee: Boolean) = buildList<DamageRow> {
        addAll(templateRows())
        // Only compare rendered labels against the original template labels. Multiple rendered
        // tables can legitimately repeat a label (e.g. supplementary explanations).
        val declared = mapTo(mutableSetOf()) { it.distance }
        for (row in WeaponDamageTables.rows(sections, melee)) {
            if (row.distance !in declared && performanceKeys.none { it in row.distance }) add(row)
        }
        if (melee) for (row in parseMeleeDamageParams(weapon)) {
            if (none { it.distance == row.distance || ('·' !in row.distance && "移动端" !in it.distance &&
                    it.distance.substringAfterLast('·') == row.distance) }) add(row)
        }
    }

    private fun templateRows(): List<DamageRow> = buildList {
        // For shotguns, pellet totals must not be replaced by enhanced slug headshots.
        val shotgun = (weapon["类型"] ?: weapon["武器种类"]).orEmpty().contains("霰弹")
        val pelletsOnly = shotgun && distances.any { value(it) != null }
        val hasHead = distances.any { "${it}头部" in weapon || "${it}头部伤害" in weapon }
        if (!pelletsOnly && damage.isEmpty() && "基础伤害" !in weapon && !hasHead) return@buildList

        for (distance in distances) {
            val standard = if (pelletsOnly) null else bodyRow(distance, "")
            val charged = if (pelletsOnly) null else bodyRow(distance, "蓄力")
            standard?.let { add(it) }
            charged?.let { add(it) }
            if (standard == null && charged == null) {
                value(distance)?.let { add(DamageRow(distance, it, "", "")) }
            }
        }
        for (distance in distances) {
            val label = "移动端·$distance"
            val pellet = value("${distance}移动端") ?: value("移动端$distance")
            if (pellet != null) add(DamageRow(label, pellet, "", ""))
            else if (!pelletsOnly) {
                val head = value("${distance}头部移动端") ?: continue
                add(DamageRow(label, head, value("${distance}上肢移动端") ?: "-", value("${distance}下肢移动端") ?: "-"))
            }
        }
    }

    private fun bodyRow(distance: String, variant: String): DamageRow? {
        fun part(name: String): String? {
            val key = distance + name + variant
            return value(key) ?: value("${key}伤害")
        }
        val head = part("头部")
        val upper = part("上肢")
        val lower = part("下肢")
        if (head == null && upper == null && lower == null) return null
        val label = if (variant.isEmpty()) distance else "$distance·$variant"
        return DamageRow(label, head ?: "-", upper ?: "-", lower ?: "-")
    }

    private fun parseMeleeDamageParams(params: Map<String, String>): List<DamageRow> = buildList {
        fun addValue(key: String, label: String) {
            val raw = params[key]?.takeIf { it.isNotBlank() } ?: return
            val value = TacticalItemEffectParser.parse("", raw)
            if (value.isNotBlank()) add(DamageRow(label, value, "", ""))
        }
        val damageGroups = listOf(
            "" to "伤害·3D状态的敌方角色",
            "弦化" to "伤害·弦化状态的敌方角色",
            "移动端" to "伤害（移动端）·3D状态的敌方角色",
            "移动端弦化" to "伤害（移动端）·弦化状态的敌方角色"
        )
        for ((prefix, label) in damageGroups) {
            for (action in listOf("轻击", "冲刺攻击", "重击")) {
                addValue(prefix + action, "$label·$action")
            }
        }
        val attributes = listOf(
            "攻击距离" to "攻击距离",
            "攻击判定" to "攻击判定范围",
            "冲刺判定" to "冲刺攻击触发判定范围",
            "部位倍率" to "部位伤害倍率"
        )
        for ((key, label) in attributes) {
            addValue(key, label)
        }
    }

    private companion object {
        val distances = listOf("10米", "15米", "20米", "25米", "30米", "40米", "50米")
        val performanceKeys = listOf(
            "单发间隔", "快速换弹", "空仓换弹", "换弹时间", "拉栓时间",
            "散布", "衰减速度", "射速", "弹匣容量", "有效射程", "切枪"
        )
    }
}
