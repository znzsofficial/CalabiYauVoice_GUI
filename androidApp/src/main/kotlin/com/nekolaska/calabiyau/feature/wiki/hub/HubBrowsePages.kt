package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.nekolaska.calabiyau.feature.weapon.stats.WeaponStatsRepository
import kotlinx.coroutines.CancellationException
import com.nekolaska.calabiyau.core.i18n.gameTerms
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailScreen
import com.nekolaska.calabiyau.feature.character.list.CharacterListScreen
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailScreen
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListScreen
import com.nekolaska.calabiyau.feature.wiki.game.GameModeScreen
import com.nekolaska.calabiyau.feature.wiki.game.api.GameModeApi
import com.nekolaska.calabiyau.feature.wiki.map.MapDetailScreen
import com.nekolaska.calabiyau.feature.wiki.mechanics.MechanicsScreen
import com.nekolaska.calabiyau.feature.wiki.navigation.NavigationMenuScreen

@Composable
internal fun HubPageScope.HomePage(onOpenDrawer: () -> Unit, showDrawerButton: Boolean, resetKey: Int) {
    val homeListState = rememberSaveable(resetKey, saver = LazyListState.Saver) { LazyListState() }
    val homeCharacterRowState = rememberSaveable(resetKey, saver = LazyListState.Saver) { LazyListState() }
    val homeMapRowState = rememberSaveable(resetKey, saver = LazyListState.Saver) { LazyListState() }
    val homeTopAppBarState = rememberSaveable(resetKey, saver = TopAppBarState.Saver) {
        TopAppBarState(initialHeightOffsetLimit = -Float.MAX_VALUE, initialHeightOffset = 0f, initialContentOffset = 0f)
    }
    WikiHomePage(
        onOpenDrawer = { if (isPageInteractive()) onOpenDrawer() },
        showDrawerButton = showDrawerButton,
        listState = homeListState,
        characterRowState = homeCharacterRowState,
        mapRowState = homeMapRowState,
        topAppBarState = homeTopAppBarState,
        resetKey = resetKey,
        onNavigateTo = ::navigateTo,
        onOpenLibraryEntry = { item ->
            when (val target = item.route) {
                null -> item.articleUrl?.let(::openCurrentWiki)
                is WikiRoute.MapDetail -> navigateToMapDetail(target.name, null)
                is WikiRoute.CharDetail -> {
                    val portrait = factions.asSequence().flatMap { it.characters.asSequence() }
                        .firstOrNull { it.name == target.name }?.portraitUrl
                    navigateTo(target.copy(portrait = portrait))
                }
                else -> navigateTo(target)
            }
        },
        onOpenCharacterDetail = { name, portrait ->
            navigateTo(WikiRoute.CharDetail(name, portrait, source = "home"))
        },
        onOpenMapDetail = { name, imageUrl ->
            navigateToMapDetail(name, imageUrl, source = "home")
        },
        characterState = characterState,
        onRetryCharacters = { if (isPageInteractive()) characterState.retry() },
        mapState = mapState,
        selectedHomeFaction = browse.tabs.homeFaction,
        onHomeFactionChanged = { if (isPageInteractive()) browse.tabs.homeFaction = it },
        selectedHomeMapMode = browse.tabs.homeMode,
        onHomeMapModeChanged = { if (isPageInteractive()) browse.tabs.homeMode = it },
        isPageActive = isPageInteractive(),
        backdrop = hubBackdrop,
        sharedTransitionScope = shared,
        animatedVisibilityScope = visibility
    )
}

@Composable
internal fun HubPageScope.CharactersPage() {
    CharacterListScreen(
        onBack = ::popBackStack,
        onOpenCharacterDetail = { name, portrait ->
            navigateTo(WikiRoute.CharDetail(name, portrait))
        },
        initialTab = browse.tabs.characters,
        onTabChanged = { if (isPageInteractive()) browse.tabs.characters = it },
        gridState = browse.characterGrid,
        state = characterState,
        isPageActive = isPageInteractive(),
        sharedTransitionScope = shared,
        animatedVisibilityScope = visibility
    )
}

@Composable
internal fun HubPageScope.CharacterPage(route: WikiRoute.CharDetail) {
    val skill = initialHubSearchSelection(route)?.key
    val initialSkill by rememberSaveable(route) { mutableStateOf(skill) }
    CharacterDetailScreen(
        characterName = route.name,
        initialSkill = initialSkill,
        portraitUrl = route.portrait?.takeIf(String::isNotBlank),
        source = route.source,
        onBack = ::popBackStack,
        onOpenWikiUrl = ::openCurrentWiki,
        onOpenCostumes = { charName ->
            navigateTo(WikiRoute.Costumes(charName))
        },
        onOpenWeaponSkins = { weaponName ->
            navigateTo(WikiRoute.WeaponSkins(weaponName))
        },
        onOpenWeaponDetail = { weaponName ->
            navigateTo(WikiRoute.WeaponDetail(weaponName))
        },
        onOpenBalanceTrend = { name -> navigateTo(WikiRoute.BalanceTrend(name)) },
        sharedTransitionScope = shared,
        animatedVisibilityScope = visibility
    )
}

@Composable
internal fun HubPageScope.WeaponsPage() {
    WeaponListScreen(
        onOpenRanking = { navigateTo(WikiRoute.WeaponRanking) },
        onBack = ::popBackStack,
        onOpenWeaponDetail = { name, imageUrl ->
            navigateTo(WikiRoute.WeaponDetail(name, imageUrl))
        },
        initialTab = browse.tabs.weapons,
        onTabChanged = { if (isPageInteractive()) browse.tabs.weapons = it },
        gridState = browse.weaponGrid,
        loadState = browse.weapons,
        isPageActive = isPageInteractive(),
        sharedTransitionScope = shared,
        animatedVisibilityScope = visibility
    )
}

@Composable
internal fun HubPageScope.WeaponPage(route: WikiRoute.WeaponDetail) {
    val selection = LocalHubSearchNavigation.current
    val context = LocalContext.current.applicationContext
    val active = isPageInteractive()
    var ranked by remember(route.name) { mutableStateOf(false) }
    LaunchedEffect(route.name, active) {
        if (active) ranked = try {
            gameTerms.isRankedWeapon(WeaponStatsRepository.local(context), route.name)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
    val characterByName = remember(factions) {
        factions.asSequence()
            .flatMap { it.characters.asSequence() }
            .associateBy { it.name }
    }
    val listedWeapons = browse.weapons.data
    val detailImage = remember(route, listedWeapons) {
        route.imageUrl?.takeIf(String::isNotBlank) ?: listedWeapons.asSequence()
            .flatMap { it.weapons.asSequence() }
            .filter { it.name == route.name }
            .mapNotNull { it.imageUrl?.takeIf(String::isNotBlank) }
            .distinct()
            .take(2)
            .toList()
            .singleOrNull()
    }
    WeaponDetailScreen(
        weaponName = route.name,
        imageUrl = detailImage,
        onOpenRanking = if (ranked) ({
            if (isPageInteractive()) {
                selection?.prepare(HubSearchSelection(WikiRoute.WeaponRanking, route.name))
                navigateTo(WikiRoute.WeaponRanking)
            }
        }) else null,
        onBack = ::popBackStack,
        onOpenWikiUrl = ::openCurrentWiki,
        onOpenWeaponSkins = { weaponName ->
            navigateTo(WikiRoute.WeaponSkins(weaponName))
        },
        canOpenCharacter = { userName ->
            userName in characterByName || navigation.routes.any { it is WikiRoute.CharDetail && it.name == userName }
        },
        onOpenCharacter = { userName ->
            navigation.openWeaponUser(page, userName) {
                characterByName[userName]?.let { WikiRoute.CharDetail(it.name, it.portraitUrl ?: it.imageUrl) }
            }
        },
        sharedTransitionScope = shared,
        animatedVisibilityScope = visibility
    )
}

@Composable
internal fun HubPageScope.MapsPage(route: WikiRoute) {
    var template by rememberSaveable { mutableStateOf((route as? WikiRoute.ModeMaps)?.templateName) }
    val index = if (route is WikiRoute.ModeMaps) gameModes.indexOfFirst { it.templateName == template } else browse.tabs.maps
    val selected = index.coerceIn(gameModes.indices)
    val selection = mapState.rememberSelection(selected, isPageInteractive())
    MapListFullScreen(
        onBack = ::popBackStack,
        onOpenMapDetail = { name, imageUrl ->
            navigateToMapDetail(name, imageUrl)
        },
        gameModes = gameModes,
        isLoading = selection.isLoading,
        error = selection.error,
        isPageActive = isPageInteractive(),
        onRetry = { if (isPageInteractive() && !selection.isLoading) selection.reload(forceRefresh = true) },
        selectedTab = selected,
        onTabChanged = { index ->
            if (isPageInteractive()) {
                if (route is WikiRoute.ModeMaps) {
                    gameModes.getOrNull(index)?.let { template = it.templateName }
                } else {
                    browse.tabs.maps = index
                }
            }
        },
        sharedTransitionScope = shared,
        animatedVisibilityScope = visibility
    )
}

@Composable
internal fun HubPageScope.MapPage(route: WikiRoute.MapDetail) {
    MapDetailScreen(
        mapName = route.name,
        mapImageUrl = route.imageUrl,
        source = route.source,
        onBack = ::popBackStack,
        onOpenWikiUrl = ::openCurrentWiki,
        isActive = ::isPageInteractive,
        sharedTransitionScope = shared,
        animatedVisibilityScope = visibility
    )
}

@Composable
internal fun HubPageScope.GameModesPage(route: WikiRoute) {
    val focusedMode = if (route == WikiRoute.ExtractionMode) GameModeApi.EXTRACTION_MODE else mobileBattleMode(route)
    GameModeScreen(
        focusedMode = focusedMode,
        onBack = ::popBackStack,
        onOpenWikiUrl = ::openCurrentWiki,
        onOpenMapDetail = { name, imageUrl -> navigateToMapDetail(name, imageUrl) },
        onOpenExtractionMode = { navigateTo(WikiRoute.ExtractionMode) },
        onOpenMobileModes = { navigateTo(WikiRoute.MobileGameModes) },
        onOpenModeArticle = ::openMobileBattleArticle
    )
}

@Composable
internal fun HubPageScope.NavigationPage() {
    val active = isPageInteractive()
    LaunchedEffect(mapState, active) {
        if (active) {
            mapState.restoreDisk()
            mapState.loadNames(cacheOnly = false)
        }
    }
    NavigationMenuScreen(
        onBack = ::popBackStack,
        onOpenWikiUrl = { url ->
            if (isPageInteractive()) {
                val target = nativeWikiRoute(url,
                    characters = factions.flatMap { it.characters }.map { it.name }.toSet(),
                    maps = gameModes.flatMap { it.maps }.map { it.name }.toSet() +
                        missingFallbackMaps(gameModes, mapState.supplementalNames),
                    weapons = HubListDataSnapshot.weaponCategories.orEmpty().flatMap { it.weapons }.map { it.name }.toSet())
                when (target) {
                    null -> openCurrentWiki(url)
                    is WikiRoute.MapDetail -> navigateToMapDetail(target.name, target.imageUrl)
                    else -> navigateTo(target)
                }
            }
        }
    )
}

@Composable
internal fun HubPageScope.MechanicsPage(route: WikiRoute.Mechanics) {
    val portraitByName = remember(factions) {
        factions.asSequence()
            .flatMap { it.characters.asSequence() }
            .associate { it.name to it.portraitUrl?.takeIf(String::isNotBlank) }
    }
    MechanicsScreen(kind = route.kind, onBack = ::popBackStack, onOpenWikiUrl = ::openCurrentWiki,
        onOpenCharacter = { name, _ ->
            navigateTo(WikiRoute.CharDetail(name, portraitByName[name]))
        })
}
