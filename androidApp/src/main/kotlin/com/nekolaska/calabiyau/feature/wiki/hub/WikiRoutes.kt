package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropTask
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind

/** 子页面路由（替代上帝变量状态的路由密封接口） */
sealed interface WikiRoute {
    data object Home : WikiRoute
    data object QuickEntryEditor : WikiRoute
    data object Characters : WikiRoute
    data class CharDetail(val name: String, val portrait: String?, val source: String = "list") : WikiRoute
    data object Weapons : WikiRoute
    data class WeaponDetail(val name: String, val imageUrl: String? = null) : WikiRoute
    data object Maps : WikiRoute
    data class ModeMaps(val templateName: String) : WikiRoute
    data class MapDetail(val name: String, val imageUrl: String?, val source: String = "list") : WikiRoute
    data object Items : WikiRoute
    data object MobileItems : WikiRoute
    data class Costumes(val character: String? = null) : WikiRoute
    data class WeaponSkins(val weapon: String? = null) : WikiRoute
    data object Activities : WikiRoute
    data object Announcements : WikiRoute
    data object GameModes : WikiRoute
    data object MobileGameModes : WikiRoute
    data object QiuqiuBattle : WikiRoute
    data object SoloBattle : WikiRoute
    data object ExtractionHub : WikiRoute
    data object ExtractionMode : WikiRoute
    data object ExtractionSources : WikiRoute
    data object ExtractionGuns : WikiRoute
    data object ExtractionArmor : WikiRoute
    data object ExtractionWorkshop : WikiRoute
    data class ExtractionCatalog(val kind: ExtractionCatalogKind, val difficulty: DropDifficulty = DropDifficulty.BASE) : WikiRoute
    data object WeaponRanking : WikiRoute
    data object BalanceData : WikiRoute
    data class BalanceTrend(val character: String? = null) : WikiRoute
    data object Voting : WikiRoute
    data object BioCards : WikiRoute
    data object BioMobileCards : WikiRoute
    data object Story : WikiRoute
    data object GameHistory : WikiRoute
    data object Submissions : WikiRoute
    data object Memes : WikiRoute
    data object Collaborations : WikiRoute
    data object Bgm : WikiRoute
    data object Navigation : WikiRoute
    data object Wallpapers : WikiRoute
    data object Stickers : WikiRoute
    data object Comics : WikiRoute
    data object MeowLanguage : WikiRoute
    data object GameTips : WikiRoute
    data object PcGameSettings : WikiRoute
    data object BeginnerGuide : WikiRoute
    data class Mechanics(val kind: MechanicsKind) : WikiRoute
    data object Baseplates : WikiRoute
    data object PersonalCards : WikiRoute
    data object Encasings : WikiRoute
    data object Medals : WikiRoute
    data object MobileMedals : WikiRoute
    data object Sprays : WikiRoute
    data object ChatBubbles : WikiRoute
    data object MobileChatBubbles : WikiRoute
    data object Headgear : WikiRoute
    data object StringerActions : WikiRoute
    data object StringerTalents : WikiRoute
    data object StringerPushCards : WikiRoute
    data object AvatarFrames : WikiRoute
    data object RoomAppearances : WikiRoute
    data object LoungeFigures : WikiRoute
    data object VehicleSkins : WikiRoute
    data object Oath : WikiRoute
    data object Imprints : WikiRoute
    data object Achievements : WikiRoute
    data object PlayerLevels : WikiRoute
    data object InteractionItems : WikiRoute
    data object GameplayHub : WikiRoute
    data object DecorationHub : WikiRoute
    data object CatalogHub : WikiRoute
    data object ExtensionHub : WikiRoute
}

internal fun DropTask.toWikiRoute(): WikiRoute = when (this) {
    DropTask.ITEMS -> WikiRoute.ExtractionCatalog(ExtractionCatalogKind.DROPS)
    DropTask.SOURCES -> WikiRoute.ExtractionSources
}

internal val WikiRoute.isDetailRoute: Boolean
    get() = this is WikiRoute.CharDetail ||
        this is WikiRoute.WeaponDetail ||
        this is WikiRoute.MapDetail

/** Pages given the Hub's wallpaper backdrop for their glass cards. Other pages can still show wallpaper. */
internal val WikiRoute.readsHubBackdrop: Boolean
    get() = this == WikiRoute.Home || this == WikiRoute.GameplayHub || this == WikiRoute.DecorationHub ||
        this == WikiRoute.CatalogHub || this == WikiRoute.ExtensionHub || this == WikiRoute.ExtractionHub
