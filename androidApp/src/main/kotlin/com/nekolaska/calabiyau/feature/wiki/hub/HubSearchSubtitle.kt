package com.nekolaska.calabiyau.feature.wiki.hub

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.CalabiYauApplication
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.i18n.gameTerms
import com.nekolaska.calabiyau.core.i18n.isEnglishUi
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategory
import java.util.Locale

// A fixed lookup locale keeps English titles searchable in Chinese, including after a language switch.
private val englishResources by lazy {
    CalabiYauApplication.instanceOrNull?.createConfigurationContext(
        Configuration().apply { setLocale(Locale.ENGLISH) }
    )?.resources
}

internal fun hubEnglishTitle(id: Int): String? = englishResources?.getString(id)

private fun modeTitle(name: String): Int? = when (name) {
    "弦溯战线" -> R.string.quick_extraction_hub
    "个人乱斗" -> R.string.hub_solo_battle
    "爆破/团队乱斗" -> R.string.hub_mode_demolition
    "无限团竞" -> R.string.hub_mode_team
    "极限推进" -> R.string.hub_mode_extreme
    "超弦推进" -> R.string.hub_mode_push
    "大头乱斗" -> R.string.hub_mode_big_head
    "晶源感染" -> R.string.hub_mode_outbreak
    "极限刀战" -> R.string.hub_mode_melee
    "弦区争夺" -> R.string.hub_mode_zone
    "枪王乱斗" -> R.string.hub_mode_guns
    "晶能冲突" -> R.string.hub_mode_clash
    "炸弹派对" -> R.string.hub_mode_bomb
    else -> null
}

internal fun hubEnglishName(name: String): String? = gameTerms.english(name) ?: modeTitle(name)?.let(::hubEnglishTitle)

@Composable
internal fun hubModeName(name: String): String = if (isEnglishUi()) hubEnglishName(name) ?: name else name

internal sealed interface HubSubtitle {
    data class Directory(val hint: Int) : HubSubtitle
    data class Character(val faction: String) : HubSubtitle
    data class Weapon(val category: WeaponCategory, val users: List<String>, val type: String) : HubSubtitle
    data class MapDetails(val modes: List<String>) : HubSubtitle
    data class MapMode(val count: Int) : HubSubtitle
    data class Skill(val owner: String, val slot: String) : HubSubtitle
    data class Activity(val startTime: String) : HubSubtitle
    data class Loot(val category: String) : HubSubtitle
    data class Decoration(val page: String, val group: String) : HubSubtitle
}

@Composable
internal fun HubSubtitle.displayText(): String = when (this) {
    is HubSubtitle.Directory -> stringResource(hint)
    is HubSubtitle.Character -> labeled(R.string.search_agent, listOf(gameName(faction)))
    is HubSubtitle.Weapon -> {
        val categoryName = when (category) {
            WeaponCategory.PRIMARY -> R.string.combat_primary
            WeaponCategory.SECONDARY -> R.string.combat_secondary
            WeaponCategory.MELEE -> R.string.combat_melee
            WeaponCategory.TACTICAL -> R.string.combat_tactical
        }
        labeled(R.string.search_weapon, listOf(stringResource(categoryName)) + users.map { gameName(it) } + gameName(type))
    }
    is HubSubtitle.MapDetails -> if (modes.isEmpty()) stringResource(R.string.hub_map_details)
        else labeled(R.string.search_map, modes.map { hubModeName(it) })
    is HubSubtitle.MapMode -> when (count) {
        0 -> stringResource(R.string.hub_map_mode)
        1 -> stringResource(R.string.hub_one_map)
        else -> stringResource(R.string.hub_mode_count, count)
    }
    is HubSubtitle.Skill -> stringResource(R.string.search_skill, gameName(owner), slot).trimEnd()
    is HubSubtitle.Activity -> labeled(R.string.search_activity, listOf(startTime))
    is HubSubtitle.Loot -> labeled(R.string.search_loot, listOf(gameName(category)))
    is HubSubtitle.Decoration -> labeled(R.string.search_decoration, listOf(gameName(page), gameName(group)))
}

@Composable
private fun labeled(label: Int, details: List<String>): String {
    val title = stringResource(label)
    val text = details.filter(String::isNotBlank).distinct().joinToString(stringResource(R.string.page_separator))
    return if (text.isEmpty()) title else stringResource(R.string.search_with_detail, title, text)
}
