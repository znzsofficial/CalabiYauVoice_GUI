package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.People
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategory
import com.nekolaska.calabiyau.feature.wiki.map.api.MapListApi
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData

internal data class HubSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: List<String>,
    val icon: ImageVector,
    val targetRoute: WikiRoute,
    val kind: SearchEntryKind = SearchEntryKind.Static,
    val aliases: List<String> = emptyList(),
    val weaponCategory: WeaponCategory? = null,
    val selection: HubSearchSelection? = null,
    val titleRes: Int? = null,
    val subtitleRes: Int? = null,
) {
    val searchAliases = HubSearchAliases.forTitle(kind, title)
    val localTitle = if (kind == SearchEntryKind.Local) normalizeSearchText(title) else ""
}

internal enum class SearchEntryKind {
    Character,
    Weapon,
    Map,
    MapMode,
    Local,
    Static,
}

// Keep the known navigation names searchable before any mode is opened. Complete lists supersede these.
private val fallbackMapNames = listOf(
    "维里昂裂隙",
    "欧拉港口",
    "88区",
    "404基地",
    "空间实验室",
    "柯西街区",
    "风曳镇",
    "离岛区",
    "极点",
    "科斯玛能源中心",
    "阿玛纳生态园",
    "零区",
    "运载轨道",
    "香槟镇",
    "黑塔",
    "卡丘训练场",
    "科斯迷特", "奥卡努斯", "莱布伦城",
    "莱特园区", "2号仓库", "花明弓道馆", "鹿鹿潮玩区", "水下发电厂", "码头小镇",
    "离境区", "亚克萨工厂", "簌雪东区", "泰芙绿洲", "厄瑞洞窟", "熔岩工厂",
    "迦纳古城", "洛希街区", "极地研究所", "欧拉夜港", "猩红废墟", "虚空残岸",
    "狄拉克矿区",
)

internal fun buildDynamicSearchEntries(
    factions: List<CharacterListApi.FactionData>,
    weaponCategories: List<WeaponListApi.WeaponCategoryData>,
    gameModes: List<GameModeData>,
    supplementalMapNames: List<String> = emptyList(),
): List<HubSearchEntry> {
    val characterEntries = factions.flatMap { faction ->
        faction.characters.map { character ->
            HubSearchEntry(
                id = "character_${character.name}",
                title = character.name,
                subtitle = "角色：${faction.faction}",
                keywords = listOf(character.name, faction.faction, "角色", "超弦体", "晶源体"),
                icon = Icons.Outlined.People,
                targetRoute = WikiRoute.CharDetail(
                    character.name,
                    character.portraitUrl ?: character.imageUrl
                ),
                kind = SearchEntryKind.Character,
            )
        }
    }
    val weaponEntries = weaponCategories.flatMap { category ->
        category.weapons.map { weapon ->
            HubSearchEntry(
                id = "weapon_${weapon.name}",
                title = weapon.name,
                subtitle = listOf(
                    "武器",
                    category.category.displayName,
                    weapon.displayUsers,
                    weapon.type
                )
                    .filter { it.isNotBlank() }
                    .joinToString("、"),
                keywords = listOf(
                    weapon.name,
                    weapon.type,
                    category.category.displayName,
                    "武器",
                    "枪械",
                    "枪"
                ) + weapon.users,
                icon = Icons.Outlined.GpsFixed,
                targetRoute = WikiRoute.WeaponDetail(weapon.name),
                kind = SearchEntryKind.Weapon,
                aliases = (weapon.users + weapon.type + category.category.displayName).filter { it.isNotBlank() },
                weaponCategory = category.category,
            )
        }
    }
    val mapsByName = linkedMapOf<String, HubSearchEntry>()
    gameModes.forEach { mode ->
        mode.maps.forEach { map ->
            val existing = mapsByName[map.name]
            val subtitle = existing?.subtitle
                ?.plus("、${mode.displayName}")
                ?: "地图：${mode.displayName}"
            mapsByName[map.name] = HubSearchEntry(
                id = "map_${map.name}",
                title = map.name,
                subtitle = subtitle,
                keywords = (existing?.keywords.orEmpty() + listOf(map.name, mode.displayName, "地图", "场景", "点位", "地图详情")).distinct(),
                icon = Icons.Outlined.Map,
                targetRoute = WikiRoute.MapDetail(
                    map.name,
                    existingRouteImageUrl(existing) ?: map.imageUrl.takeIf(String::isNotBlank)
                ),
                kind = SearchEntryKind.Map,
            )
        }
    }
    missingFallbackMaps(gameModes, supplementalMapNames).forEach { mapName ->
        mapsByName.putIfAbsent(
            mapName,
            HubSearchEntry(
                id = "fallback_map_$mapName",
                title = mapName,
                subtitle = "地图详情",
                keywords = listOf(mapName, "地图", "地图详情", "场景"),
                icon = Icons.Outlined.Map,
                targetRoute = WikiRoute.MapDetail(mapName, null),
                kind = SearchEntryKind.Map,
            )
        )
    }
    val mapModeEntries = if (gameModes.isNotEmpty()) gameModes.map { mode ->
        HubSearchEntry(
            id = "map_mode_${mode.displayName}",
            title = mode.displayName,
            subtitle = if (mode.maps.isEmpty()) "地图模式" else "地图模式，共 ${mode.maps.size} 张地图",
            keywords = listOf(mode.displayName, mode.templateName, "地图", "模式地图"),
            icon = Icons.Outlined.Map,
            targetRoute = WikiRoute.ModeMaps(mode.templateName),
            kind = SearchEntryKind.MapMode,
        )
    } else MapListApi.GAME_MODES.map { [displayName, templateName] ->
        HubSearchEntry(
            id = "fallback_map_mode_$displayName",
            title = displayName,
            subtitle = "地图模式",
            keywords = listOf(displayName, templateName, "地图", "模式地图"),
            icon = Icons.Outlined.Map,
            targetRoute = WikiRoute.ModeMaps(templateName),
            kind = SearchEntryKind.MapMode,
        )
    }
    return characterEntries + weaponEntries + mapsByName.values + mapModeEntries
}

internal fun missingFallbackMaps(modes: List<GameModeData>, supplementalNames: List<String> = emptyList()): List<String> {
    val expected = MapListApi.GAME_MODES.map { it.second }.toSet()
    if (modes.map { it.templateName }.toSet() == expected && modes.all { it.loadError == null && it.maps.isNotEmpty() }) return emptyList()
    val present = modes.flatMap { it.maps }.map { it.name }.toSet()
    return (fallbackMapNames + supplementalNames).distinct().filterNot(present::contains)
}

private fun existingRouteImageUrl(entry: HubSearchEntry?): String? {
    return (entry?.targetRoute as? WikiRoute.MapDetail)?.imageUrl
}
