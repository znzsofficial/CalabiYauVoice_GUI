package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.nekolaska.calabiyau.feature.character.components.LocalCharacterIndex
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.feature.character.costume.CostumeFilterScreen
import com.nekolaska.calabiyau.feature.settings.QuickEntryEditorScreen
import com.nekolaska.calabiyau.feature.weapon.skin.WeaponSkinFilterScreen
import com.nekolaska.calabiyau.feature.weapon.stats.WeaponStatsScreen
import com.nekolaska.calabiyau.feature.wiki.achievement.AchievementScreen
import com.nekolaska.calabiyau.feature.wiki.activity.ActivityScreen
import com.nekolaska.calabiyau.feature.wiki.announcement.AnnouncementScreen
import com.nekolaska.calabiyau.feature.wiki.balance.BalanceDataScreen
import com.nekolaska.calabiyau.feature.wiki.beginner.BeginnerGuideScreen
import com.nekolaska.calabiyau.feature.wiki.bgm.BgmScreen
import com.nekolaska.calabiyau.feature.wiki.bio.BioCardScreen
import com.nekolaska.calabiyau.feature.wiki.collaboration.CollaborationScreen
import com.nekolaska.calabiyau.feature.wiki.decoration.PlayerDecorationScreen
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionCatalogScreen
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionDropsScreen
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.EquipmentKind
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.ExtractionEquipmentScreen
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropTask
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.ExtractionWorkshopScreen
import com.nekolaska.calabiyau.feature.wiki.gallery.GalleryScreen
import com.nekolaska.calabiyau.feature.wiki.game.MobileGameModesScreen
import com.nekolaska.calabiyau.feature.wiki.gamesettings.PcGameSettingsScreen
import com.nekolaska.calabiyau.feature.wiki.history.GameHistoryScreen
import com.nekolaska.calabiyau.feature.wiki.imprint.ImprintScreen
import com.nekolaska.calabiyau.feature.wiki.interactionitem.InteractionItemScreen
import com.nekolaska.calabiyau.feature.wiki.item.ItemCatalogScreen
import com.nekolaska.calabiyau.feature.wiki.item.model.ItemCatalogPlatform
import com.nekolaska.calabiyau.feature.wiki.meme.MemeScreen
import com.nekolaska.calabiyau.feature.wiki.meow.MeowLanguageScreen
import com.nekolaska.calabiyau.feature.wiki.oath.OathScreen
import com.nekolaska.calabiyau.feature.wiki.playerlevel.PlayerLevelScreen
import com.nekolaska.calabiyau.feature.wiki.story.StoryScreen
import com.nekolaska.calabiyau.feature.wiki.stringer.StringerPushCardScreen
import com.nekolaska.calabiyau.feature.wiki.stringer.StringerTalentScreen
import com.nekolaska.calabiyau.feature.wiki.submission.SubmissionScreen
import com.nekolaska.calabiyau.feature.wiki.tips.GameTipsScreen
import com.nekolaska.calabiyau.feature.wiki.voting.VotingScreen

/** Binds every callback to its own visit, even while AnimatedContent retains an outgoing page. */
internal data class HubPageScope(
    val navigation: HubNavigation,
    val page: HubVisit,
    val browse: HubBrowseState,
    val hubBackdrop: Backdrop,
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    private val openWiki: (String) -> Unit
) {
    val characterState get() = browse.characters
    val mapState get() = browse.maps
    val factions get() = characterState.factions
    val gameModes get() = mapState.modes

    fun isPageInteractive() = navigation.isActive(page)
    fun openCurrentWiki(url: String) { if (isPageInteractive()) openWiki(url) }
    fun popBackStack() = navigation.pop(page)
    fun navigateTo(route: WikiRoute) = navigation.push(page, route)

    fun navigateToMapDetail(name: String, imageUrl: String?, source: String = "list") {
        if (!isPageInteractive()) return
        val resolvedImageUrl = imageUrl?.takeIf(String::isNotBlank) ?: gameModes
            .asSequence()
            .flatMap { it.maps.asSequence() }
            .firstOrNull { it.name == name && it.imageUrl.isNotBlank() }
            ?.imageUrl
        navigateTo(WikiRoute.MapDetail(name, resolvedImageUrl, source))
    }

    fun openMobileBattleArticle(url: String) {
        val target = mobileBattleRoute(url)
        if (target == null) openCurrentWiki(url) else navigateTo(target)
    }
}

/** The single exhaustive destination index. Stateful pages live with their domain callbacks. */
@Composable
internal fun HubPageScope.Render(onOpenDrawer: () -> Unit, showDrawerButton: Boolean, resetKey: Int) {
    when (val route = page.route) {
        is WikiRoute.Home -> HomePage(onOpenDrawer, showDrawerButton, resetKey)
        is WikiRoute.Characters -> CharactersPage()
        is WikiRoute.CharDetail -> CharacterPage(route)
        WikiRoute.WeaponRanking -> WeaponStatsScreen(
            onBack = ::popBackStack,
            initialWeapon = initialHubSearchSelection(route)?.key
        )
        is WikiRoute.Weapons -> WeaponsPage()
        is WikiRoute.WeaponDetail -> WeaponPage(route)
        WikiRoute.Maps, is WikiRoute.ModeMaps -> MapsPage(route)
        is WikiRoute.MapDetail -> MapPage(route)

        is WikiRoute.Costumes -> CompositionLocalProvider(LocalCharacterIndex provides characterState.index) {
            CostumeFilterScreen(initialCharacter = route.character, onBack = ::popBackStack)
        }
        is WikiRoute.Items -> ItemCatalogScreen(platform = ItemCatalogPlatform.PC, onBack = ::popBackStack)
        is WikiRoute.MobileItems -> ItemCatalogScreen(platform = ItemCatalogPlatform.MOBILE, onBack = ::popBackStack)
        is WikiRoute.WeaponSkins -> WeaponSkinFilterScreen(initialWeapon = route.weapon, onBack = ::popBackStack)

        is WikiRoute.Activities -> ActivityScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki, isActive = ::isPageInteractive)
        is WikiRoute.Announcements -> AnnouncementScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)

        WikiRoute.GameModes, WikiRoute.ExtractionMode, WikiRoute.QiuqiuBattle, WikiRoute.SoloBattle -> GameModesPage(route)
        WikiRoute.MobileGameModes -> MobileGameModesScreen(
            onBack = ::popBackStack,
            onOpenWikiUrl = ::openCurrentWiki,
            onOpenLink = ::openMobileBattleArticle,
            isActive = ::isPageInteractive
        )
        WikiRoute.ExtractionHub -> ExtractionHubScreen(
            onBack = ::popBackStack,
            onNavigateTo = ::navigateTo,
            onOpenWikiUrl = ::openCurrentWiki,
            backdrop = hubBackdrop
        )
        WikiRoute.ExtractionGuns, WikiRoute.ExtractionArmor -> ExtractionEquipmentScreen(
            kind = if (route == WikiRoute.ExtractionGuns) EquipmentKind.GUNS else EquipmentKind.ARMOR,
            onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki, isActive = ::isPageInteractive
        )
        WikiRoute.ExtractionWorkshop -> ExtractionWorkshopScreen(
            onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki, isActive = ::isPageInteractive
        )
        WikiRoute.QuickEntryEditor -> QuickEntryEditorScreen(isActive = ::isPageInteractive, onBack = ::popBackStack)
        WikiRoute.ExtractionSources -> ExtractionDropsScreen(
            initialTask = DropTask.SOURCES, onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki,
            isActive = ::isPageInteractive
        )
        is WikiRoute.ExtractionCatalog -> ExtractionCatalogScreen(
            kind = route.kind, onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki,
            isActive = ::isPageInteractive, difficulty = route.difficulty
        )

        is WikiRoute.Voting -> VotingScreen(onBack = ::popBackStack)
        is WikiRoute.BioCards -> BioCardScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki, initialTab = 0)
        is WikiRoute.BioMobileCards -> BioCardScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki, initialTab = 1)

        is WikiRoute.Story -> StoryScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.GameHistory -> GameHistoryScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.Submissions -> SubmissionScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.Memes -> MemeScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.Collaborations -> CollaborationScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.Bgm -> BgmScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.Navigation -> NavigationPage()
        is WikiRoute.Wallpapers -> GalleryScreen(title = stringResource(R.string.quick_wallpapers), pageName = "壁纸", onBack = ::popBackStack)
        is WikiRoute.Stickers -> GalleryScreen(title = stringResource(R.string.hub_stickers), pageName = "表情包", onBack = ::popBackStack)
        is WikiRoute.Comics -> GalleryScreen(title = stringResource(R.string.hub_comics), pageName = "官方四格漫画", onBack = ::popBackStack)
        is WikiRoute.MeowLanguage -> MeowLanguageScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.GameTips -> GameTipsScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.PcGameSettings -> PcGameSettingsScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.BeginnerGuide -> BeginnerGuideScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.Mechanics -> MechanicsPage(route)
        WikiRoute.BalanceData, is WikiRoute.BalanceTrend -> BalanceDataScreen(
            onBack = ::popBackStack,
            initialTrendCharacter = (route as? WikiRoute.BalanceTrend)?.character,
            initialTrend = route is WikiRoute.BalanceTrend,
            isActive = ::isPageInteractive
        )

        is WikiRoute.Baseplates -> Decoration(stringResource(R.string.hub_baseplates), "基板")
        is WikiRoute.PersonalCards -> Decoration(stringResource(R.string.hub_personal_cards), "个性名片")
        is WikiRoute.Encasings -> Decoration(stringResource(R.string.hub_encasings), "封装")
        is WikiRoute.ChatBubbles -> Decoration(stringResource(R.string.hub_chat_bubbles), "聊天气泡")
        is WikiRoute.MobileChatBubbles -> Decoration(stringResource(R.string.hub_mobile_chat_bubbles), "聊天气泡移动端")
        is WikiRoute.Headgear -> Decoration(stringResource(R.string.hub_headgear), "头套")
        is WikiRoute.StringerActions -> Decoration(stringResource(R.string.hub_stringer_actions), "超弦体动作")
        is WikiRoute.StringerTalents -> StringerTalentScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.StringerPushCards -> CompositionLocalProvider(LocalCharacterIndex provides characterState.index) {
            StringerPushCardScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        }
        is WikiRoute.Medals -> Decoration(stringResource(R.string.hub_medals), "勋章")
        is WikiRoute.MobileMedals -> Decoration(stringResource(R.string.hub_mobile_medals), "勋章移动端")
        is WikiRoute.Sprays -> Decoration(stringResource(R.string.hub_sprays), "喷漆")
        is WikiRoute.AvatarFrames -> Decoration(stringResource(R.string.hub_avatar_frames), "头像框")
        is WikiRoute.RoomAppearances -> Decoration(stringResource(R.string.hub_room_appearances), "房间外观")
        is WikiRoute.LoungeFigures -> Decoration(stringResource(R.string.hub_lounge_figures), "休息室手办")
        is WikiRoute.VehicleSkins -> Decoration(stringResource(R.string.hub_vehicle_skins_hint), "极限推进模式载具外观")

        is WikiRoute.Oath -> OathScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.Imprints -> ImprintScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.Achievements -> AchievementScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.PlayerLevels -> PlayerLevelScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)
        is WikiRoute.InteractionItems -> InteractionItemScreen(onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki)

        is WikiRoute.GameplayHub -> WikiGameplayHubScreen(onBack = ::popBackStack, onNavigateTo = ::navigateTo,
            onOpenWikiUrl = ::openCurrentWiki, backdrop = hubBackdrop)
        is WikiRoute.DecorationHub -> WikiDecorationHubScreen(onBack = ::popBackStack, onNavigateTo = ::navigateTo,
            onOpenWikiUrl = ::openCurrentWiki, backdrop = hubBackdrop)
        is WikiRoute.CatalogHub -> WikiCatalogHubScreen(onBack = ::popBackStack, onNavigateTo = ::navigateTo, backdrop = hubBackdrop)
        is WikiRoute.ExtensionHub -> WikiExtensionHubScreen(onBack = ::popBackStack, onNavigateTo = ::navigateTo,
            onOpenWikiUrl = ::openCurrentWiki, backdrop = hubBackdrop)
    }
}

@Composable
private fun HubPageScope.Decoration(title: String, page: String) {
    PlayerDecorationScreen(title, page, onBack = ::popBackStack, isActive = ::isPageInteractive)
}
