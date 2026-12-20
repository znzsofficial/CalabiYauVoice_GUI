package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.People
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategory
import com.nekolaska.calabiyau.feature.weapon.list.labelRes
import com.nekolaska.calabiyau.feature.wiki.map.api.MapListApi
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData

internal data class HubSearchEntry(
    val id: String,
    val title: String,
    val subtitle: HubSubtitle,
    val keywords: List<String>,
    val icon: ImageVector,
    val targetRoute: WikiRoute,
    val kind: SearchEntryKind = SearchEntryKind.Static,
    val aliases: List<String> = emptyList(),
    val weaponCategory: WeaponCategory? = null,
    val selection: HubSearchSelection? = null,
    val titleRes: Int? = null,
    val englishTitle: String? = if (kind == SearchEntryKind.Local) null else hubEnglishName(title),
) {
    val keywordTexts = keywords.map(::normalizeSearchText).filter(String::isNotBlank)
    val aliasTexts = aliases.map(::normalizeSearchText).filter(String::isNotBlank)
    val titles = listOfNotNull(title, englishTitle).map(::normalizeSearchText).filter(String::isNotEmpty)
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
        val factionNames = listOfNotNull(faction.faction, hubEnglishName(faction.faction))
        faction.characters.map { character ->
            HubSearchEntry(
                id = "character_${character.name}",
                title = character.name,
                subtitle = HubSubtitle.Character(faction.faction),
                keywords = listOf(character.name, "角色", "超弦体", "晶源体") + factionNames,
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
        val categoryKeywords = listOfNotNull(
            category.category.displayName, hubEnglishTitle(category.category.labelRes), "武器", "枪械", "枪"
        )
        category.weapons.map { weapon ->
            HubSearchEntry(
                id = "weapon_${weapon.name}",
                title = weapon.name,
                subtitle = HubSubtitle.Weapon(category.category, weapon.users, weapon.type),
                keywords = categoryKeywords + weapon.searchTerms(::hubEnglishName),
                icon = Icons.Outlined.GpsFixed,
                targetRoute = WikiRoute.WeaponDetail(weapon.name),
                kind = SearchEntryKind.Weapon,
                aliases = (weapon.users + weapon.type + category.category.displayName).filter { it.isNotBlank() },
                weaponCategory = category.category,
            )
        }
    }
    val mapsByName = linkedMapOf<String, MutableSet<String>>()
    val images = mutableMapOf<String, String>()
    gameModes.forEach { mode ->
        mode.maps.forEach { map ->
            mapsByName.getOrPut(map.name) { linkedSetOf() }.add(mode.displayName)
            if (map.imageUrl.isNotBlank()) images.putIfAbsent(map.name, map.imageUrl)
        }
    }
    val mapEntries = mapsByName.map { [name, modes] ->
        HubSearchEntry(
            id = "map_$name",
            title = name,
            subtitle = HubSubtitle.MapDetails(modes.toList()),
            keywords = listOf(name, "地图", "场景", "点位", "地图详情") + modes + modes.mapNotNull(::hubEnglishName),
            icon = Icons.Outlined.Map,
            targetRoute = WikiRoute.MapDetail(name, images[name]),
            kind = SearchEntryKind.Map,
        )
    }
    val fallbackEntries = missingFallbackMaps(gameModes, supplementalMapNames).map { mapName ->
        HubSearchEntry(
            id = "fallback_map_$mapName",
            title = mapName,
            subtitle = HubSubtitle.MapDetails(emptyList()),
            keywords = listOf(mapName, "地图", "地图详情", "场景"),
            icon = Icons.Outlined.Map,
            targetRoute = WikiRoute.MapDetail(mapName, null),
            kind = SearchEntryKind.Map,
        )
    }
    val modes = gameModes.ifEmpty {
        MapListApi.GAME_MODES.map { [display, template] -> GameModeData(display, template, emptyList()) }
    }
    val mapModeEntries = modes.map { mode ->
        HubSearchEntry(
            id = "map_mode_${mode.templateName}",
            title = mode.displayName,
            subtitle = HubSubtitle.MapMode(mode.maps.distinctBy { it.name }.size),
            keywords = listOf(mode.displayName, mode.templateName, "地图", "模式地图"),
            icon = Icons.Outlined.Map,
            targetRoute = WikiRoute.ModeMaps(mode.templateName),
            kind = SearchEntryKind.MapMode,
        )
    }
    return characterEntries + weaponEntries + mapEntries + fallbackEntries + mapModeEntries
}

internal fun WeaponListApi.WeaponInfo.searchTerms(english: (String) -> String?) = buildList {
    add(name)
    add(type)
    english(type)?.let { add(it) }
    addAll(users)
    users.mapNotNullTo(this, english)
}

internal fun missingFallbackMaps(modes: List<GameModeData>, supplementalNames: List<String> = emptyList()): List<String> {
    val expected = MapListApi.GAME_MODES.map { it.second }.toSet()
    if (modes.map { it.templateName }.toSet() == expected && modes.all { it.loadError == null && it.maps.isNotEmpty() }) return emptyList()
    val present = modes.flatMap { it.maps }.map { it.name }.toSet()
    return (fallbackMapNames + supplementalNames).distinct().filterNot(present::contains)
}
