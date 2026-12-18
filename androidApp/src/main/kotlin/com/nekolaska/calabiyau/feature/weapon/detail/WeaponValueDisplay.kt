package com.nekolaska.calabiyau.feature.weapon.detail

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionLabelRes

internal fun Resources.weaponLabel(raw: String): String = weaponLabelRes(raw)?.let { getString(it) } ?: raw

internal fun weaponLabelRes(raw: String): Int? = when (raw) {
    "射速" -> R.string.weapon_rate
    "弹匣容量" -> R.string.weapon_mag
    "武器机制" -> R.string.combat_weapon_mechanics
    "蓄力" -> R.string.combat_charged
    "移动散布增量" -> R.string.wd_moving
    "静止散布衰减" -> R.string.wd_still
    "垂直后坐力上限" -> R.string.wd_v_max
    "水平后坐力上限" -> R.string.wd_h_max
    "基础伤害" -> R.string.wd_base
    "头部倍率" -> R.string.wd_head
    "上肢倍率" -> R.string.wd_upper
    "下肢倍率" -> R.string.wd_lower
    "瞄准速度" -> R.string.wd_aim
    "装填速度" -> R.string.wd_reload
    "移速变化" -> R.string.wd_move
    "弦化伤害" -> R.string.wd_string
    "最大备弹数" -> R.string.wd_reserve
    "辅助攻击" -> R.string.wd_secondary
    "放大倍率" -> R.string.wd_zoom
    "蓄力速度" -> R.string.wd_charge
    "移动端射速" -> R.string.wd_mobile_rate
    "移动端散射控制" -> R.string.wd_mobile_spread
    "移动端后坐力控制" -> R.string.wd_mobile_recoil
    "移动端装填速度" -> R.string.wd_mobile_reload
    "移动端移速变化" -> R.string.wd_mobile_move
    "移动端弹匣" -> R.string.wd_mobile_mag
    "蓄力速度移动端" -> R.string.wd_mobile_charge
    "瞄准速度移动端" -> R.string.wd_mobile_aim
    "弦化伤害移动端" -> R.string.wd_mobile_string
    "数据" -> R.string.wd_stats
    "移动端" -> R.string.wd_mobile
    "伤害（移动端）" -> R.string.wd_mobile_damage
    "3D状态的敌方角色" -> R.string.wd_enemy
    "弦化状态的敌方角色" -> R.string.wd_flat
    "轻击" -> R.string.wd_light
    "冲刺攻击" -> R.string.wd_dash
    "重击" -> R.string.wd_heavy
    "攻击距离" -> R.string.wd_reach
    "攻击判定范围" -> R.string.wd_hit
    "冲刺攻击触发判定范围" -> R.string.wd_dash_range
    "部位伤害倍率" -> R.string.wd_part
    "补充" -> R.string.wd_note
    "单发间隔" -> R.string.wd_interval
    "快速换弹" -> R.string.wd_quick
    "空仓换弹" -> R.string.wd_empty
    "快速换弹时间" -> R.string.wd_quick_time
    "空仓换弹时间" -> R.string.wd_empty_time
    "换弹时间" -> R.string.wd_reload_time
    "拉栓时间" -> R.string.wd_bolt
    "切枪时间" -> R.string.wd_switch
    "有效射程" -> R.string.wd_range
    "换弹" -> R.string.wd_reload_group
    "详细参数（Wiki 原值）" -> R.string.wd_raw
    "射击、换弹与散布" -> R.string.wd_performance
    "射击散布与装填" -> R.string.wd_fire
    "散布模型" -> R.string.wd_model
    "散布" -> R.string.wd_spread
    "最小散布" -> R.string.wd_min
    "最大散布" -> R.string.wd_max
    "移动时散布增量" -> R.string.wd_moving
    "静止时散布衰减" -> R.string.wd_still
    "后坐力" -> R.string.wd_recoil
    "垂直后坐力" -> R.string.wd_vertical
    "水平后坐力" -> R.string.wd_horizontal
    "随机值下限" -> R.string.wd_random_min
    "随机值上限" -> R.string.wd_random_max
    "垂直上限" -> R.string.wd_v_max
    "水平上限" -> R.string.wd_h_max
    "后坐力恢复时间" -> R.string.wd_recovery
    "参考公式" -> R.string.wd_formula
    "实际散布公式（推测）" -> R.string.wd_estimate
    "弹速" -> R.string.wd_speed
    "爆炸箭伤害" -> R.string.wd_arrow
    "爆炸箭冷却时间" -> R.string.wd_arrow_cd
    "不蓄力" -> R.string.wd_uncharged
    "蓄力1段" -> R.string.wd_charge1
    "蓄力2段" -> R.string.wd_charge2
    "蓄力3段" -> R.string.wd_charge3
    "交易行参考价" -> R.string.wd_market
    "系统售价" -> R.string.wd_sale
    "弹种" -> R.string.wd_ammo
    "耐久消耗" -> R.string.wd_wear
    "枪口初速" -> R.string.wd_velocity
    "枪声传播距离" -> R.string.wd_sound
    "弦化伤害倍率" -> R.string.wd_flat_scale
    "枪口" -> R.string.wd_muzzle
    "枪管" -> R.string.wd_barrel
    "瞄具" -> R.string.wd_optic
    "枪栓" -> R.string.wd_bolt_slot
    "枪械增幅器" -> R.string.wd_amp
    "导轨" -> R.string.wd_rail
    "握把" -> R.string.wd_grip
    "枪托" -> R.string.wd_stock
    else -> extractionLabelRes(raw)
}

internal val BareStatNumber = Regex("""[0-9]+(?:\.[0-9]+)?""")
private val measuredValue = Regex("""([+-]?[0-9]+(?:\.[0-9]+)?)[\s\u00a0]*(发/分|发|/ *发|米|秒|秒/发|米/秒|倍|m/s|m|g|s)""")

// Only the base template guarantees implicit units. Reference tables publish their own units.
internal fun weaponBaseValue(label: String, value: String, resolve: (Int) -> String): String {
    if (!BareStatNumber.matches(value)) return value
    val unit = when (label) {
        "射速", "移动端射速" -> R.string.wd_rpm
        "弹匣容量", "移动端弹匣", "最大备弹数" -> R.string.wd_rounds
        else -> return value
    }
    return "$value\u00a0${resolve(unit)}"
}

internal fun Resources.weaponValue(raw: String): String = weaponValue(raw, this::getString)

internal fun weaponValue(raw: String, resolve: (Int) -> String): String {
    if (raw.isMissingDamage()) return resolve(R.string.combat_unpublished)
    val match = measuredValue.matchEntire(raw.trim()) ?: return raw
    val (digits, unit) = match.destructured
    val suffix = when (unit) {
        "发/分" -> resolve(R.string.wd_rpm)
        "发" -> resolve(R.string.wd_rounds)
        "米" -> resolve(R.string.wd_meters)
        "秒" -> resolve(R.string.wd_seconds)
        "秒/发" -> resolve(R.string.wd_per_shot)
        "米/秒" -> resolve(R.string.wd_mps)
        "倍" -> resolve(R.string.wd_zoom_unit)
        else -> if (unit.startsWith('/')) resolve(R.string.wd_per_round) else unit
    }
    val gap = if (suffix == "米" || suffix == "倍" || suffix == "×") "\u2060" else "\u00a0"
    return digits + gap + suffix
}

internal fun damageDistance(raw: String, stripCharged: Boolean, resolve: (Int) -> String): String {
    val distance = raw.removePrefix("移动端·")
    val base = distance.removeSuffix("·蓄力")
    val text = weaponValue(base, resolve)
    return if (stripCharged || base == distance) text else "$text ${resolve(R.string.combat_charged)}"
}
