package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail

/** Defines stat order, labels and Wiki keys; entries without a dedicated field use `extraStats`. */
internal enum class WeaponStat(
    val label: String,
    val detailValue: ((WeaponDetail) -> String)? = null,
    private val sourceKey: String = label,
    private val aliasKey: String? = null
) {
    FIRE_RATE("射速", WeaponDetail::fireRate),
    MOBILE_FIRE_RATE("移动端射速", WeaponDetail::mobileFireRate, aliasKey = "射速移动端"),
    AIM_SPEED("瞄准速度", WeaponDetail::aimSpeed),
    SPREAD_CONTROL("散射控制", WeaponDetail::spreadControl),
    MOBILE_SPREAD_CONTROL(
        "移动端散射控制", WeaponDetail::mobileSpreadControl,
        sourceKey = "散射控制移动端"
    ),
    RECOIL_CONTROL("后坐力控制", WeaponDetail::recoilControl),
    MOBILE_RECOIL_CONTROL(
        "移动端后坐力控制", WeaponDetail::mobileRecoilControl,
        sourceKey = "后坐力控制移动端"
    ),
    RELOAD_SPEED("装填速度", WeaponDetail::reloadSpeed),
    MOBILE_RELOAD_SPEED(
        "移动端装填速度", WeaponDetail::mobileReloadSpeed,
        sourceKey = "装填速度移动端"
    ),
    MOVE_SPEED_CHANGE("移速变化", WeaponDetail::moveSpeedChange),
    MOBILE_MOVE_SPEED_CHANGE(
        "移动端移速变化", WeaponDetail::mobileMoveSpeedChange,
        sourceKey = "移速变化移动端"
    ),
    STRING_DAMAGE("弦化伤害", WeaponDetail::stringDamage),
    MAG_CAPACITY("弹匣容量", WeaponDetail::magCapacity),
    MOBILE_MAG_CAPACITY(
        "移动端弹匣", WeaponDetail::mobileMagCapacity,
        sourceKey = "移动端弹匣容量", aliasKey = "弹匣容量移动端"
    ),
    MAX_AMMO("最大备弹数", WeaponDetail::maxAmmo),
    SECONDARY_ATTACK("辅助攻击", WeaponDetail::secondaryAttack),
    MAGNIFICATION("放大倍率", WeaponDetail::magnification),
    CHARGE_SPEED("蓄力速度"),
    MOBILE_CHARGE_SPEED("蓄力速度移动端"),
    MOBILE_AIM_SPEED("瞄准速度移动端"),
    MOBILE_STRING_DAMAGE("弦化伤害移动端");

    fun read(parameters: Map<String, String>): String =
        (parameters[sourceKey] ?: aliasKey?.let(parameters::get)).orEmpty()
}

internal fun weaponStats(detail: WeaponDetail): List<Pair<String, String>> = buildList {
    for (stat in WeaponStat.entries) {
        val value = stat.detailValue?.invoke(detail) ?: continue
        if (value.isNotBlank()) add(stat.label to value)
    }
    detail.extraStats.forEach { (label, value) -> add(label to value) }
}
