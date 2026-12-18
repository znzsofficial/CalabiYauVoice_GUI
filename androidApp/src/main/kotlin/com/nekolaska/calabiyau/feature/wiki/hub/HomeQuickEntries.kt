package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.HowToVote
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekolaska.calabiyau.R

/** 快捷入口数据（提取到顶层避免每次重组分配） */
internal data class QuickEntry(
    val id: String,
    val label: String,
    val labelRes: Int,
    val icon: ImageVector,
    val targetRoute: WikiRoute?
)

internal val allQuickEntries = listOf(
    QuickEntry("characters", "角色", R.string.quick_characters, Icons.Outlined.People, WikiRoute.Characters),
    QuickEntry("weapons", "武器", R.string.quick_weapons, Icons.Outlined.GpsFixed, WikiRoute.Weapons),
    QuickEntry("maps", "地图", R.string.quick_maps, Icons.Outlined.Map, WikiRoute.Maps),
    QuickEntry("items", "PC 图鉴", R.string.quick_items, Icons.Outlined.Inventory2, WikiRoute.Items),
    QuickEntry("mobile_items", "移动端图鉴", R.string.quick_mobile_items, Icons.Outlined.Inventory2, WikiRoute.MobileItems),
    QuickEntry("voting", "投票", R.string.quick_voting, Icons.Outlined.HowToVote, WikiRoute.Voting),
    QuickEntry("costumes", "时装", R.string.quick_costumes, Icons.Outlined.Checkroom, WikiRoute.Costumes()),
    QuickEntry("weapon_skins", "枪皮", R.string.quick_weapon_skins, Icons.Outlined.Palette, WikiRoute.WeaponSkins()),
    QuickEntry("bio_cards", "卡牌", R.string.quick_bio_cards, Icons.Outlined.Style, WikiRoute.BioCards),
    QuickEntry("activities", "活动", R.string.quick_activities, Icons.Outlined.Event, WikiRoute.Activities),
    QuickEntry("announcements", "公告", R.string.quick_announcements, Icons.Outlined.Campaign, WikiRoute.Announcements),
    QuickEntry("oath", "誓约", R.string.quick_oath, Icons.Outlined.FavoriteBorder, WikiRoute.Oath),
    QuickEntry("imprints", "印迹", R.string.quick_imprints, Icons.Outlined.MilitaryTech, WikiRoute.Imprints),
    QuickEntry("memes", "梗百科", R.string.quick_memes, Icons.Outlined.AutoAwesome, WikiRoute.Memes),
    QuickEntry("collaborations", "联动", R.string.quick_collaborations, Icons.Outlined.Handshake, WikiRoute.Collaborations),
    QuickEntry("bgm", "BGM", R.string.quick_bgm, Icons.Outlined.MusicNote, WikiRoute.Bgm),
    QuickEntry("weapon_ranking", "武器排行", R.string.quick_weapon_ranking, Icons.Outlined.Speed, WikiRoute.WeaponRanking),
    QuickEntry("balance_data", "平衡", R.string.quick_balance_data, Icons.Outlined.BarChart, WikiRoute.BalanceData),
    QuickEntry("game_modes", "玩法", R.string.quick_game_modes, Icons.Outlined.Extension, WikiRoute.GameplayHub),
    QuickEntry("extraction_hub", "弦溯战线", R.string.quick_extraction_hub, Icons.Outlined.Explore, WikiRoute.ExtractionHub),
    QuickEntry("decorations", "装饰", R.string.quick_decorations, Icons.Outlined.Palette, WikiRoute.DecorationHub),
    QuickEntry("extension_hub", "延伸", R.string.quick_extension_hub, Icons.Outlined.MoreHoriz, WikiRoute.ExtensionHub),
    QuickEntry("wallpapers", "壁纸", R.string.quick_wallpapers, Icons.Outlined.Wallpaper, WikiRoute.Wallpapers),
    QuickEntry("navigation", "导航", R.string.quick_navigation, Icons.Outlined.AccountTree, WikiRoute.Navigation),
)
internal val defaultQuickEntryIds = listOf(
    "characters", "weapons", "maps", "voting", "costumes", "bio_cards"
)
internal val quickEntryById = allQuickEntries.associateBy(QuickEntry::id)

internal fun List<String>.resolveQuickEntries(): List<QuickEntry> {
    val selected = distinct().mapNotNull(quickEntryById::get)
        .ifEmpty { defaultQuickEntryIds.map(quickEntryById::getValue) }
    // Old partial configurations filled spare slots in catalog order. The new topic is opt-in.
    return (selected + allQuickEntries.filterNot { it.targetRoute == WikiRoute.ExtractionHub })
        .distinctBy(QuickEntry::id).take(6)
}
