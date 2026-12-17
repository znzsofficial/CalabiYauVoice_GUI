package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Speed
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
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekolaska.calabiyau.feature.wiki.map.model.RIFT_MAP
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind

internal val hubSearchEntries = listOf(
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
        "weapon_ranking",
        "主武器理论排行",
        "比较不同距离的秒伤和击杀时间",
        listOf("武器排行", "DPS", "TTK", "武器数据", "主武器理论数据表", "击杀时间", "秒伤"),
        Icons.Outlined.Speed,
        WikiRoute.WeaponRanking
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
