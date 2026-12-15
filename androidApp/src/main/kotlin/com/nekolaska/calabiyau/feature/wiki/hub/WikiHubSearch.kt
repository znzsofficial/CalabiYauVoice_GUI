package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.EmojiEvents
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
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategory
import com.nekolaska.calabiyau.feature.wiki.map.api.MapListApi
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData
import com.nekolaska.calabiyau.feature.wiki.map.model.RIFT_MAP
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind
import data.ApiResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
) {
    val searchAliases = HubSearchAliases.forTitle(kind, title)
    val localTitle = if (kind == SearchEntryKind.Local) normalizeSearchText(title) else ""
}

internal data class GroupedSearchResults(
    val characters: List<HubSearchEntry> = emptyList(),
    val relatedWeapons: List<HubSearchEntry> = emptyList(),
    val maps: List<HubSearchEntry> = emptyList(),
    val entries: List<HubSearchEntry> = emptyList(),
) {
    val isEmpty: Boolean get() = characters.isEmpty() && relatedWeapons.isEmpty() && maps.isEmpty() && entries.isEmpty()
}

private object HubWeaponSearchIndex {
    private val mutex = Mutex()

    suspend fun load(): List<WeaponListApi.WeaponCategoryData> = mutex.withLock {
        // 用户进过武器页时快照已是完整数据：直接复用，零请求
        HubListDataSnapshot.weaponCategories?.takeIf { it.isNotEmpty() }?.let {
            return@withLock it
        }
        val lightweight = when (val result =
            WeaponListApi.fetchAllCategories(forceRefresh = false, includeImages = false, allowMemoryCache = false)) {
            is ApiResult.Success -> result.value
            is ApiResult.Error -> emptyList()
        }
        val loaded = lightweight.ifEmpty {
            when (val result =
                WeaponListApi.fetchAllCategories(forceRefresh = false, includeImages = true)) {
                is ApiResult.Success -> result.value
                is ApiResult.Error -> emptyList()
            }
        }
        loaded
    }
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

private val hubSearchEntries = listOf(
    searchEntry(
        "characters",
        "角色",
        "超弦体与晶源体资料",
        listOf("角色", "超弦体", "晶源体", "人物", "角色详情", "角色列表", "角色筛选", "超弦体设定"),
        Icons.Outlined.People,
        WikiRoute.Characters
    ),
    searchEntry(
        "weapons",
        "武器一览",
        "查看全部武器数据",
        listOf("武器", "枪械", "枪", "枪械数据", "武器详情", "武器列表", "武器筛选"),
        Icons.Outlined.GpsFixed,
        WikiRoute.Weapons
    ),
    searchEntry(
        "maps",
        "地图",
        "地图列表与点位资料",
        listOf("地图", "场景", "点位", "地图详情", "地图一览", "模式地图"),
        Icons.Outlined.Map,
        WikiRoute.Maps
    ),
    searchEntry(
        "items",
        "PC 道具图鉴",
        "PC 端及双端共有道具、货币与礼包",
        listOf("图鉴", "道具", "物品", "目录", "货币", "礼盒", "礼包", "道具图鉴", "PC道具", "功能道具图鉴PC端"),
        Icons.Outlined.Inventory2,
        WikiRoute.Items
    ),
    searchEntry(
        "mobile_items",
        "移动端道具图鉴",
        "移动端独有道具、货币与礼包",
        listOf("图鉴", "道具", "手机道具", "移动端道具", "手游道具", "道具图鉴", "功能道具图鉴移动端"),
        Icons.Outlined.Inventory2,
        WikiRoute.MobileItems
    ),
    searchEntry(
        "voting",
        "投票",
        "查看并参与当前 Wiki 投票",
        listOf("投票", "时装投票", "角色时装投票", "票选", "投票页"),
        Icons.Outlined.HowToVote,
        WikiRoute.Voting
    ),
    searchEntry(
        "costumes",
        "角色时装",
        "浏览全部角色时装与外观",
        listOf("时装", "皮肤", "角色外观", "服装", "衣服", "角色皮肤", "时装筛选", "角色时装筛选"),
        Icons.Outlined.Checkroom,
        WikiRoute.Costumes()
    ),
    searchEntry(
        "weapon_skins",
        "武器外观",
        "浏览全部武器外观与皮肤",
        listOf("枪皮", "武器皮肤", "武器外观", "外观", "皮肤", "枪械皮肤", "武器外观筛选"),
        Icons.Outlined.Palette,
        WikiRoute.WeaponSkins()
    ),
    searchEntry(
        "bio_cards",
        "卡牌",
        "生化卡牌与卡组分享",
        listOf("卡牌", "生化", "晶源感染", "卡组", "卡组分享", "晶源感染卡组分享", "PC卡牌", "PC端晶源感染卡牌", "PC端卡牌筛选", "生化卡牌"),
        Icons.Outlined.Style,
        WikiRoute.BioCards
    ),
    searchEntry(
        "bio_mobile_cards",
        "移动端晶源感染卡牌",
        "直接浏览移动端生化卡牌",
        listOf("移动端卡牌", "移动端晶源感染卡牌", "移动端卡牌筛选", "手游卡牌", "移动端生化卡牌", "晶源感染", "生化", "卡牌"),
        Icons.Outlined.Style,
        WikiRoute.BioMobileCards
    ),
    searchEntry(
        "activities",
        "活动",
        "当前与历史活动",
        listOf("活动", "活动页", "限时", "历史活动", "当前活动", "往期活动"),
        Icons.Outlined.Event,
        WikiRoute.Activities
    ),
    searchEntry(
        "announcements",
        "公告资讯",
        "游戏公告和更新信息",
        listOf("公告", "资讯", "更新", "新闻", "公告资讯", "维护公告", "往期公告"),
        Icons.Outlined.Campaign,
        WikiRoute.Announcements
    ),
    searchEntry(
        "balance_data",
        "平衡数据",
        "胜率、选取率、KD 与评分",
        listOf("平衡", "胜率", "选取率", "KD", "伤害", "评分", "场均伤害", "场均得分", "数据", "角色平衡数据"),
        Icons.Outlined.BarChart,
        WikiRoute.BalanceData
    ),
    searchEntry(
        "balance_trend",
        "平衡数据趋势",
        "对比角色跨赛季的胜率、选取率与 K/D",
        listOf("趋势", "折线图", "赛季趋势", "角色平衡数据变化趋势"),
        Icons.Outlined.BarChart,
        WikiRoute.BalanceTrend()
    ),
    searchEntry(
        "gameplay_hub",
        "玩法与养成",
        "角色培养、玩法系统与移动端内容",
        listOf("玩法", "养成", "玩法系统", "角色培养", "移动端内容", "系统"),
        Icons.Outlined.Extension,
        WikiRoute.GameplayHub
    ),
    searchEntry(
        "game_modes",
        "战斗模式",
        "查看所有战斗模式详情",
        listOf("战斗模式", "模式", "玩法", "爆破", "推车", "团队", "娱乐模式", "超弦推进模式"),
        Icons.Outlined.SportsEsports,
        WikiRoute.GameModes
    ),
    searchEntry(
        "mobile_game_modes",
        "移动端战斗模式",
        "弦能排位、晶源排位、赛季时间和段位奖励",
        listOf(MobileGameModes.PAGE_NAME, "手游战斗模式", "弦能匹配", "弦能排位", "晶源排位", "历史赛季时间", "段位奖励"),
        Icons.Outlined.PhoneAndroid,
        WikiRoute.MobileGameModes
    ),
    searchEntry(
        "qiuqiu_battle",
        MobileGameModes.QIUQIU.displayName,
        "移动端独有模式 · 玩法与催化能力",
        listOf("丘丘大作战", "晶源演算域", "催化能力"),
        Icons.Outlined.SportsEsports,
        WikiRoute.QiuqiuBattle
    ),
    searchEntry(
        "solo_battle",
        MobileGameModes.SOLO.displayName,
        "移动端独有模式 · 玩法与地图",
        listOf("个人乱斗模式", "个人乱斗玩法"),
        Icons.Outlined.SportsEsports,
        WikiRoute.SoloBattle
    ),
    searchEntry(
        "extraction_hub", "弦溯战线", "物资装备、掉落查询与阵列芯元",
        listOf("弦溯战线专题", "搜打撤", "搜打撤专题", "撤离", "阵列芯元", "芯元阵列", "阵列", "芯元"),
        Icons.Outlined.Explore, WikiRoute.ExtractionHub
    ),
    searchEntry(
        "extraction_mode", "弦溯战线模式介绍", "调查等级、角色等级与天赋、任务和局内事件",
        listOf("搜打撤等级", "等级成长系统", "调查等级", "弦溯玩家等级", "弦溯角色等级", "弦溯天赋", "弦溯任务", "任务系统", "局内事件"),
        Icons.Outlined.Explore, WikiRoute.ExtractionMode
    ),
    searchEntry(
        "extraction_map_guide", "维里昂裂隙地图资料", "互动地图、难度准入、区域与钥匙房",
        listOf("弦溯互动地图", "搜打撤地图", "互动地图", "弦溯地图", "钥匙房", "楼层结构"),
        Icons.Outlined.Map, WikiRoute.MapDetail(RIFT_MAP, null)
    ),
    searchEntry(
        "extraction_loot", "弦溯战线物资图鉴", "材料、消耗品、收藏品、弹药、背包与钥匙卡",
        listOf("弦溯战线", "搜打撤", "物资", "物资图鉴", "搜打撤物资图鉴", "搜打撤图鉴", "弹药", "背包", "钥匙卡",
            "战利品", "搜打撤物品图鉴", "弦溯战线物品图鉴", "弦溯战线战利品图鉴"),
        Icons.Outlined.Inventory2, WikiRoute.ExtractionCatalog(ExtractionCatalogKind.LOOT)
    ),
    searchEntry(
        "extraction_guns", "弦溯战线枪械图鉴", "伤害、射速与弹匣容量",
        listOf("枪械图鉴", "搜打撤枪械", "搜打撤枪械图鉴", "弦溯战线枪械图鉴"),
        Icons.Outlined.GpsFixed, WikiRoute.ExtractionGuns
    ),
    searchEntry(
        "extraction_armor", "弦溯战线防具图鉴", "护甲、生命与占格",
        listOf("防具图鉴", "搜打撤防具", "搜打撤防具图鉴", "弦溯战线防具图鉴"),
        Icons.Outlined.Shield, WikiRoute.ExtractionArmor
    ),
    searchEntry(
        "extraction_workshop", "弦溯战线工坊", "制作配方、舱室升级与派驻",
        listOf("工坊", "搜打撤工坊", "舱室", "制作配方"),
        Icons.Outlined.Extension, WikiRoute.ExtractionWorkshop
    ),
    searchEntry(
        "extraction_attachments", "弦溯战线配件图鉴", "槽位、效果与适用武器",
        listOf("弦溯战线", "搜打撤", "配件图鉴", "搜打撤配件", "搜打撤配件图鉴", "弦溯战线配件图鉴"),
        Icons.Outlined.Tune, WikiRoute.ExtractionCatalog(ExtractionCatalogKind.ATTACHMENTS)
    ),
    searchEntry(
        "extraction_drops", "弦溯战线掉落查询", "各品质物品的掉落来源",
        listOf("弦溯战线", "搜打撤", "掉落查询", "掉落图鉴", "搜打撤掉落", "搜打撤掉落图鉴", "弦溯战线掉落图鉴", "找物品", "按物品"),
        Icons.Outlined.Inventory2, WikiRoute.ExtractionCatalog(ExtractionCatalogKind.DROPS)
    ),
    searchEntry(
        "extraction_sources", "弦溯战线掉落来源", "晶源体、首领与容器的候选物品",
        listOf("查来源", "按来源", "掉落来源", "搜打撤查来源"),
        Icons.Outlined.Explore, WikiRoute.ExtractionSources
    ),
    searchEntry(
        "achievements",
        "成就",
        "战斗勋章、荣耀成就与光辉事迹",
        listOf("成就", "奖杯", "战斗勋章", "荣耀成就", "光辉事迹"),
        Icons.Outlined.EmojiEvents,
        WikiRoute.Achievements
    ),
    searchEntry(
        "oath",
        "誓约",
        "角色培养与誓约资料",
        listOf("誓约", "角色培养", "好感", "礼物", "生日"),
        Icons.Outlined.FavoriteBorder,
        WikiRoute.Oath
    ),
    searchEntry(
        "imprints",
        "印迹",
        "印迹资料与养成内容",
        listOf("印迹", "角色培养", "养成"),
        Icons.Outlined.MilitaryTech,
        WikiRoute.Imprints
    ),
    searchEntry(
        "player_levels",
        "玩家等级",
        "等级奖励和经验",
        listOf("等级", "玩家等级", "经验", "奖励", "等级奖励"),
        Icons.Outlined.MilitaryTech,
        WikiRoute.PlayerLevels
    ),
    searchEntry(
        "interaction_items",
        "互动道具",
        "好友互动道具列表",
        listOf("互动", "互动道具", "好友", "礼物", "道具"),
        Icons.Outlined.People,
        WikiRoute.InteractionItems
    ),
    searchEntry(
        "stringer_talents",
        "超弦体天赋",
        "移动端超弦体天赋",
        listOf("天赋", "超弦体天赋", "移动端", "手游天赋"),
        Icons.Outlined.PhoneAndroid,
        WikiRoute.StringerTalents
    ),
    searchEntry(
        "stringer_push_cards",
        "超弦推进卡牌",
        "超弦推进模式卡牌",
        listOf("超弦推进", "推进", "移动端卡牌", "推进卡牌", "卡牌"),
        Icons.Outlined.PhoneAndroid,
        WikiRoute.StringerPushCards
    ),
    searchEntry(
        "catalog_hub",
        "外观与图鉴",
        "道具图鉴、时装筛选与武器外观",
        listOf("外观", "图鉴", "时装", "枪皮", "道具", "目录"),
        Icons.Outlined.Inventory2,
        WikiRoute.CatalogHub
    ),
    searchEntry(
        "decoration_hub",
        "玩家装饰",
        "基板、封装、勋章、喷漆等装饰",
        listOf("装饰", "玩家装饰", "身份展示", "局内装饰", "社交装饰"),
        Icons.Outlined.Palette,
        WikiRoute.DecorationHub
    ),
    searchEntry(
        "baseplates",
        "基板",
        "身份展示基板",
        listOf("基板", "玩家装饰", "身份展示", "名片"),
        Icons.Outlined.MilitaryTech,
        WikiRoute.Baseplates
    ),
    searchEntry(
        "encasings",
        "封装",
        "身份展示封装",
        listOf("封装", "玩家装饰", "身份展示"),
        Icons.Outlined.MilitaryTech,
        WikiRoute.Encasings
    ),
    searchEntry(
        "personal_cards",
        "个性名片",
        "名片外观与获取方式",
        listOf("个性名片", "名片", "玩家装饰", "身份展示"),
        Icons.Outlined.MilitaryTech,
        WikiRoute.PersonalCards
    ),
    searchEntry(
        "medals",
        "勋章（PC端）",
        "PC 版勋章与荣誉展示",
        listOf("勋章", "徽章", "荣誉", "玩家装饰"),
        Icons.Outlined.MilitaryTech,
        WikiRoute.Medals
    ),
    searchEntry(
        "mobile_medals",
        "勋章（移动端）",
        "移动端勋章与荣誉展示",
        listOf("勋章移动端", "徽章", "荣誉", "手游"),
        Icons.Outlined.Palette,
        WikiRoute.MobileMedals
    ),
    searchEntry(
        "avatar_frames",
        "头像框",
        "头像框外观",
        listOf("头像框", "头像", "相框", "移动端", "身份展示"),
        Icons.Outlined.Palette,
        WikiRoute.AvatarFrames
    ),
    searchEntry(
        "sprays",
        "喷漆",
        "局内喷漆装饰",
        listOf("喷漆", "喷涂", "局内装饰", "贴纸"),
        Icons.Outlined.Palette,
        WikiRoute.Sprays
    ),
    searchEntry(
        "chat_bubbles",
        "聊天气泡（PC端）",
        "PC 版聊天气泡外观",
        listOf("聊天气泡", "气泡", "聊天框", "社交装饰", "PC端"),
        Icons.Outlined.Palette,
        WikiRoute.ChatBubbles
    ),
    searchEntry(
        "mobile_chat_bubbles",
        "聊天气泡（移动端）",
        "移动端聊天气泡外观",
        listOf("聊天气泡移动端", "气泡", "聊天框", "社交装饰", "手游"),
        Icons.Outlined.Palette,
        WikiRoute.MobileChatBubbles
    ),
    searchEntry(
        "headgear",
        "头套",
        "头套与头饰外观",
        listOf("头套", "头饰", "帽子", "局内装饰"),
        Icons.Outlined.Palette,
        WikiRoute.Headgear
    ),
    searchEntry(
        "stringer_actions",
        "超弦体动作",
        "角色动作与表演",
        listOf("动作", "超弦体动作", "角色动作", "局内动作"),
        Icons.Outlined.Palette,
        WikiRoute.StringerActions
    ),
    searchEntry(
        "room_appearances",
        "房间外观",
        "房间装饰外观",
        listOf("房间", "房间外观", "房间装饰", "宿舍"),
        Icons.Outlined.Extension,
        WikiRoute.RoomAppearances
    ),
    searchEntry(
        "vehicle_skins",
        "载具外观",
        "极限推进模式载具外观",
        listOf("载具", "载具外观", "极限推进模式载具外观", "车皮", "极限推进", "移动端"),
        Icons.Outlined.Extension,
        WikiRoute.VehicleSkins
    ),
    searchEntry(
        "lounge_figures",
        "休息室手办",
        "休息室手办图鉴与获取方式",
        listOf("休息室手办", "休息室", "手办", "人偶", "玩家装饰", "外观扩展"),
        Icons.Outlined.Extension,
        WikiRoute.LoungeFigures
    ),
    searchEntry(
        "extension_hub",
        "游戏延伸",
        "实用指南、剧情、历史与影音资料",
        listOf("延伸", "资料", "实用指南", "世界观", "剧情", "历史", "BGM", "音乐", "百科"),
        Icons.Outlined.MoreHoriz,
        WikiRoute.ExtensionHub
    ),
    searchEntry(
        "story",
        "剧情故事",
        "角色与世界观故事",
        listOf("剧情", "故事", "世界观", "资料", "角色故事"),
        Icons.Outlined.Style,
        WikiRoute.Story
    ),
    searchEntry(
        "history",
        "游戏历史",
        "版本和游戏历史记录",
        listOf("历史", "版本历史", "游戏历史", "记录", "年表"),
        Icons.Outlined.AccountTree,
        WikiRoute.GameHistory
    ),
    searchEntry(
        "submissions",
        "投稿作品",
        "引航者投稿的视频、文章与游戏作品",
        listOf("投稿", "投稿作品", "同人", "作品", "视频", "文章", "手书", "AMV"),
        Icons.Outlined.UploadFile,
        WikiRoute.Submissions
    ),
    searchEntry(
        "comics",
        "四格漫画",
        "官方四格漫画",
        listOf("四格", "漫画", "四格漫画", "官方漫画"),
        Icons.Outlined.AutoAwesome,
        WikiRoute.Comics
    ),
    searchEntry(
        "collaborations",
        "联动",
        "联动活动与内容",
        listOf("联动", "合作", "联动活动"),
        Icons.Outlined.Handshake,
        WikiRoute.Collaborations
    ),
    searchEntry(
        "memes",
        "梗百科",
        "社区梗与百科内容",
        listOf("梗", "梗百科", "百科", "社区梗"),
        Icons.Outlined.AutoAwesome,
        WikiRoute.Memes
    ),
    searchEntry(
        "game_tips",
        "游戏小贴士",
        "游戏提示与技巧",
        listOf("小贴士", "提示", "技巧", "tips", "游戏Tips", "游戏提示"),
        Icons.Outlined.AutoAwesome,
        WikiRoute.GameTips
    ),
    searchEntry(
        "pc_game_settings",
        "游戏设置（PC）",
        "设置说明、默认值与 Wiki 画质推荐",
        listOf("游戏设置", "游戏设置PC端", "PC", "画质", "帧率", "灵敏度", "准星", "按键", "手柄", "DLSS", "XeSS", "实用指南"),
        Icons.Outlined.Tune,
        WikiRoute.PcGameSettings
    ),
    searchEntry(
        "beginner_guide",
        "新人入坑指南",
        "版本与配置、玩法入门和常见问题",
        listOf("新人", "新手", "入坑", "指南", "配置需求", "最低配置", "推荐配置", "下载游戏", "腾讯服", "创梦服", "国际服", "Steam", "实用指南",
            "装备类型", "游戏设置建议", "常见问题", "开始游戏前需要了解什么"),
        Icons.Outlined.SportsEsports,
        WikiRoute.BeginnerGuide
    ),
    searchEntry("stringify", "弦化", "形态转换、减伤与操作教学",
        listOf("弦化", "纸片人", "爬墙", "飘飞", "减伤"), Icons.Outlined.SportsEsports,
        WikiRoute.Mechanics(MechanicsKind.STRINGIFY)),
    searchEntry("character_roles", "超弦体定位", "定位职责与角色名单",
        listOf("定位", "职能", "突击", "决斗", "守护", "支援", "先锋", "控场"), Icons.Outlined.People,
        WikiRoute.Mechanics(MechanicsKind.ROLES)),
    searchEntry("augmentation", "弦能增幅网络", "升级规则与模式能量点",
        listOf("弦能增幅网络", "加点", "能量点", "升级", "觉醒"), Icons.Outlined.AccountTree,
        WikiRoute.Mechanics(MechanicsKind.AUGMENTATION)),
    searchEntry(
        "wallpapers",
        "壁纸",
        "官方壁纸与视觉图",
        listOf("壁纸", "画廊", "图片", "视觉图", "官方壁纸"),
        Icons.Outlined.Wallpaper,
        WikiRoute.Wallpapers
    ),
    searchEntry(
        "stickers",
        "表情包",
        "官方表情包资源",
        listOf("表情", "表情包", "贴图", "官方表情包"),
        Icons.Outlined.EmojiEmotions,
        WikiRoute.Stickers
    ),
    searchEntry(
        "meow_language",
        "喵言喵语",
        "喵言喵语词条内容",
        listOf("喵言喵语", "喵语", "词条", "语言"),
        Icons.Outlined.Pets,
        WikiRoute.MeowLanguage
    ),
    searchEntry(
        "bgm",
        "BGM",
        "原声音乐、专辑与场景曲目",
        listOf("BGM", "音乐", "歌曲", "曲目", "原声", "专辑", "OST"),
        Icons.Outlined.MusicNote,
        WikiRoute.Bgm
    ),
    searchEntry(
        "navigation",
        "完整导航",
        "浏览 Wiki 全部分类目录",
        listOf("导航", "目录", "分类", "全部", "完整导航", "Wiki导航"),
        Icons.Outlined.AccountTree,
        WikiRoute.Navigation
    ),
)

private fun searchEntry(
    id: String,
    title: String,
    subtitle: String,
    keywords: List<String>,
    icon: ImageVector,
    targetRoute: WikiRoute,
) = HubSearchEntry(id, title, subtitle, keywords, icon, targetRoute)

@Composable
internal fun HubSearchPanel(
    textFieldState: TextFieldState,
    placeholder: String,
    onNavigateTo: (WikiRoute) -> Unit,
    factions: List<CharacterListApi.FactionData> = emptyList(),
    gameModes: List<GameModeData> = emptyList(),
    supplementalMapNames: List<String> = emptyList(),
    isIndexLoading: Boolean = false,
    isPageActive: Boolean = true,
    backdrop: Backdrop,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val history = rememberHubSearchHistory()
    val navigation = LocalHubSearchNavigation.current
    val snapshotGeneration = HubListDataSnapshot.generation
    val normalizedQuery = textFieldState.text.toString().trim()
    var searchActive by remember { mutableStateOf(false) }

    fun collapseSearch() {
        focusManager.clearFocus(force = true)
        searchActive = false
    }

    fun selectResult(entry: HubSearchEntry) {
        // A retained result row can still receive a click during collapse or before the next frame.
        if (!searchActive || !isPageActive || textFieldState.text.toString().trim() != normalizedQuery) return
        if (snapshotGeneration != HubListDataSnapshot.generation) return
        history.submit(normalizedQuery)
        navigation?.prepare(entry.selection)
        textFieldState.edit { replace(0, length, "") }
        collapseSearch()
        onNavigateTo(entry.targetRoute)
    }

    BackHandler(enabled = searchActive && isPageActive) { collapseSearch() }

    val weaponSnapshot = HubListDataSnapshot.weaponCategories
    val searching = searchActive && isPageActive
    val readLocal = searching && normalizeSearchText(normalizedQuery).isNotEmpty()
    val needsWeaponIndex = readLocal && weaponSnapshot == null
    // Focusing the empty field only shows history. Reuse a loaded index across edits in this session.
    var lightweightWeapons by remember(snapshotGeneration, searching) {
        mutableStateOf<List<WeaponListApi.WeaponCategoryData>?>(null)
    }
    LaunchedEffect(snapshotGeneration, needsWeaponIndex) {
        if (needsWeaponIndex && lightweightWeapons == null) lightweightWeapons = HubWeaponSearchIndex.load()
    }
    val weaponCategories = weaponSnapshot ?: lightweightWeapons.orEmpty()
    val isLoadingWeapons = needsWeaponIndex && lightweightWeapons == null
    val localIndex = if (readLocal) rememberLocalSearchEntries(factions, snapshotGeneration) else LocalSearchIndex()
    val localMatches = remember(normalizedQuery, localIndex) {
        matchingLocalEntries(normalizedQuery, localIndex.entries)
    }

    val shape = smoothCornerShape(28.dp)
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(0.22f, tone = colors.surfaceContainerHigh, wallpaperAlpha = 0.86f)

    Surface(
        shape = shape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, shape, material)
    ) {
        Column {
            TextField(
                state = textFieldState,
                placeholder = {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Surface(
                        shape = smoothCapsuleShape(),
                        color = colors.primaryContainer.copy(alpha = 0.72f),
                        contentColor = colors.onPrimaryContainer,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                trailingIcon = if (normalizedQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { textFieldState.edit { replace(0, length, "") } }
                        ) {
                            Surface(
                                shape = smoothCapsuleShape(),
                                color = colors.surfaceContainerHighest.copy(alpha = 0.72f),
                                contentColor = colors.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "清空",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                } else null,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = {
                    if (searchActive && isPageActive) {
                        history.submit(textFieldState.text.toString())
                        keyboard?.hide()
                    }
                },
                shape = shape,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) searchActive = true }
            )

            AnimatedVisibility(
                visible = searchActive,
                enter = expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(durationMillis = 220)),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(durationMillis = 160)),
            ) {
                Column {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = colors.outlineVariant.copy(alpha = 0.36f)
                    )
                    Column(
                        modifier = Modifier.padding(
                            PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 14.dp)
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // The empty prompt never consumes the index. In particular, first-page data
                        // arrivals shouldn't build character, weapon and map entries before typing.
                        val groupedResults = if (normalizedQuery.isEmpty()) null else {
                            val entries = remember(factions, weaponCategories, gameModes, supplementalMapNames) {
                                buildDynamicSearchEntries(factions, weaponCategories, gameModes, supplementalMapNames)
                            }
                            remember(normalizedQuery, entries) { buildGroupedSearchResults(normalizedQuery, entries) }
                        }
                        when {
                            groupedResults == null && history.terms.isNotEmpty() -> {
                                HubSearchHistoryRows(history) { term ->
                                    if (searchActive && isPageActive && textFieldState.text.isBlank()) {
                                        textFieldState.edit { replace(0, length, term) }
                                    }
                                }
                            }

                            groupedResults == null -> {
                                Text(
                                    "已读资料：技能、活动、玩家装饰、弦溯物资",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                                )
                            }

                            (isIndexLoading || isLoadingWeapons || localIndex.loading) && groupedResults.isEmpty && localMatches.isEmpty() -> {
                                Text(
                                    "正在搜索…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                )
                            }

                            groupedResults.isEmpty && localMatches.isEmpty() -> {
                                Text(
                                    "未找到相关结果",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                )
                            }

                            else -> {
                                SearchResultSection(
                                    "角色",
                                    groupedResults.characters,
                                    ::selectResult
                                )
                                SearchResultSection(
                                    "相关武器",
                                    groupedResults.relatedWeapons,
                                    ::selectResult
                                )
                                SearchResultSection("已读资料", localMatches, ::selectResult)
                                // The mode directory and a map-mode filter can have the same title.
                                val entryBeforeMaps = groupedResults.entries.firstOrNull()?.title == normalizedQuery &&
                                    groupedResults.maps.any { it.kind == SearchEntryKind.MapMode && it.title == normalizedQuery }
                                if (!entryBeforeMaps) SearchResultSection("地图", groupedResults.maps, ::selectResult)
                                SearchResultSection("入口", groupedResults.entries, ::selectResult)
                                if (entryBeforeMaps) SearchResultSection("地图", groupedResults.maps, ::selectResult)
                            }
                        }
                    }
                }
            }
        }
    }
}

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
                subtitle = "角色 · ${faction.faction}",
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
                    .joinToString(" · "),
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
                ?: "地图 · ${mode.displayName}"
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
            subtitle = if (mode.maps.isEmpty()) "地图模式" else "地图模式 · ${mode.maps.size} 张地图",
            keywords = listOf(mode.displayName, mode.templateName, "地图", "模式地图"),
            icon = Icons.Outlined.Map,
            targetRoute = WikiRoute.ModeMaps(mode.templateName),
            kind = SearchEntryKind.MapMode,
        )
    } else MapListApi.GAME_MODES.map { (displayName, templateName) ->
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

internal fun buildGroupedSearchResults(
    query: String,
    dynamicEntries: List<HubSearchEntry>,
): GroupedSearchResults {
    if (query.isBlank()) return GroupedSearchResults()

    val normalized = normalizeSearchText(query)
    if (normalized.isEmpty()) return GroupedSearchResults()
    val characters = dynamicEntries
        .filter { it.kind == SearchEntryKind.Character }
        .rankedMatches(query)
        .take(4)
    val matchedCharacterNames = characters.map { normalizeSearchText(it.title) }.toSet()
    val weapons = dynamicEntries.filter { it.kind == SearchEntryKind.Weapon }
    val exactWeapons = weapons.filter { normalizeSearchText(it.title) == normalized || normalized in it.searchAliases }
        .sortedBy { normalizeSearchText(it.title) != normalized }
    val relatedWeapons = weapons
        .mapNotNull { weapon ->
            val userMatch = weapon.aliases
                .map(::normalizeSearchText)
                .any { alias ->
                    alias.isNotBlank() && (alias in matchedCharacterNames || aliasMatchesQuery(
                        alias,
                        query
                    ))
                }
            if (userMatch) weapon.weaponRelationScore(query) to weapon else null
        }
        .sortedBy { it.first }
        .map { it.second }
    val directWeapons = weapons
        .rankedMatches(query)
    val maps = dynamicEntries
        .filter { it.kind == SearchEntryKind.Map || it.kind == SearchEntryKind.MapMode }
        .rankedMatches(query)
        .take(5)
    return GroupedSearchResults(
        characters = characters,
        relatedWeapons = (exactWeapons + relatedWeapons + directWeapons).distinctBy { it.id }.take(5),
        maps = maps,
        entries = matchingHubEntries(query),
    )
}

internal fun matchingHubEntries(query: String): List<HubSearchEntry> = hubSearchEntries.rankedMatches(query).take(4)

private fun List<HubSearchEntry>.rankedMatches(query: String): List<HubSearchEntry> {
    return mapNotNull { entry ->
        entry.matchScore(query)?.let { score -> score to entry }
    }
        .sortedBy { it.first }
        .map { it.second }
}

private fun aliasMatchesQuery(alias: String, query: String): Boolean {
    val q = normalizeSearchText(query)
    return q.isNotBlank() && (alias == q || alias.startsWith(q) || (!isShortSearchQuery(q) && alias.contains(
        q
    )))
}

private fun HubSearchEntry.weaponRelationScore(query: String): Int {
    val categoryScore = when (weaponCategory) {
        WeaponCategory.PRIMARY -> 0
        WeaponCategory.SECONDARY -> 10
        WeaponCategory.MELEE -> 20
        WeaponCategory.TACTICAL -> 30
        null -> 40
    }
    return categoryScore + (matchScore(query) ?: 25)
}

private fun HubSearchEntry.matchScore(query: String): Int? {
    val q = normalizeSearchText(query)
    if (q.isBlank()) return null
    val titleText = normalizeSearchText(title)
    val subtitleText = normalizeSearchText(subtitle)
    val keywordTexts = keywords.map(::normalizeSearchText).filter { it.isNotBlank() }
    val aliasTexts = aliases.map(::normalizeSearchText).filter { it.isNotBlank() }
    val isShortQuery = isShortSearchQuery(q)

    val baseScore = when {
        titleText == q -> 0
        q in searchAliases -> 5
        titleText.startsWith(q) -> 10
        kind == SearchEntryKind.Weapon && aliasTexts.any { it == q } -> 18
        titleText.contains(q) && kind != SearchEntryKind.Static -> 20
        keywordTexts.any { it == q && it.length >= 2 } -> 35
        !isShortQuery && aliasTexts.any { it.contains(q) } -> 40
        !isShortQuery && keywordTexts.any { it.startsWith(q) && it.length >= 2 } -> 50
        !isShortQuery && subtitleText.contains(q) && kind != SearchEntryKind.Static -> 70
        !isShortQuery && keywordTexts.any { it.contains(q) && it.length >= 3 } -> 80
        else -> return null
    }
    return baseScore + kind.sortOffset()
}

private fun isShortSearchQuery(query: String): Boolean {
    return query.length <= 1 || query.all { it.isLetterOrDigit() } && query.length <= 2
}

private fun SearchEntryKind.sortOffset(): Int = when (this) {
    SearchEntryKind.Character -> 0
    SearchEntryKind.Weapon -> 2
    SearchEntryKind.Map -> 4
    SearchEntryKind.MapMode -> 8
    SearchEntryKind.Local -> 0
    SearchEntryKind.Static -> 20
}

internal fun normalizeSearchText(value: String): String {
    return value.lowercase().filterNot { it.isWhitespace() || it in "·•・-_" }
}

@Composable
private fun SearchResultSection(
    title: String,
    entries: List<HubSearchEntry>,
    onEntryClick: (HubSearchEntry) -> Unit,
) {
    if (entries.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurfaceVariant
        )
        Surface(
            shape = smoothCapsuleShape(),
            color = colors.secondaryContainer.copy(alpha = 0.72f),
            contentColor = colors.onSecondaryContainer
        ) {
            Text(
                entries.size.toString(),
                style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
            )
        }
    }
    entries.forEach { entry ->
        HubSearchResultRow(entry = entry, onClick = { onEntryClick(entry) })
    }
}

@Composable
private fun HubSearchResultRow(
    entry: HubSearchEntry,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val rowContainerColor = if (isDark) {
        colors.surfaceContainerHighest.copy(alpha = 0.46f)
    } else {
        colors.surface.copy(alpha = 0.74f)
    }
    val (badgeContainer, badgeContent) = when (entry.kind) {
        SearchEntryKind.Character -> colors.primaryContainer.copy(alpha = 0.78f) to colors.onPrimaryContainer
        SearchEntryKind.Weapon -> colors.secondaryContainer.copy(alpha = 0.82f) to colors.onSecondaryContainer
        SearchEntryKind.Map, SearchEntryKind.MapMode -> colors.tertiaryContainer.copy(alpha = 0.82f) to colors.onTertiaryContainer
        SearchEntryKind.Local, SearchEntryKind.Static -> colors.primaryContainer.copy(alpha = 0.68f) to colors.onPrimaryContainer
    }
    Surface(
        onClick = onClick,
        shape = smoothCornerShape(16.dp),
        color = rowContainerColor,
        contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = smoothCornerShape(12.dp),
                color = badgeContainer,
                contentColor = badgeContent,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(entry.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.onSurfaceVariant.copy(alpha = 0.55f)
            )
        }
    }
}
