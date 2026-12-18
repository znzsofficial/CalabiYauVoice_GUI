package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.HowToVote
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.LocalLiquidGlassEnabled
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind

private val AggregateContentMaxWidth = 720.dp

@Composable
private fun AggregateHubList(
    innerPadding: PaddingValues,
    content: LazyListScope.() -> Unit
) {
    val layoutDirection = LocalLayoutDirection.current
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = AggregateContentMaxWidth)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = innerPadding.calculateStartPadding(layoutDirection) + AppSpacing.screen,
                top = innerPadding.calculateTopPadding() + AppSpacing.large,
                end = innerPadding.calculateEndPadding(layoutDirection) + AppSpacing.screen,
                bottom = innerPadding.calculateBottomPadding() + AppSpacing.xxLarge
            ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.large),
            content = content
        )
    }
}

@Composable
internal fun WikiGameplayHubScreen(
    onBack: () -> Unit,
    onNavigateTo: (WikiRoute) -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    backdrop: Backdrop
) {
    AggregatePageScaffold(title = stringResource(R.string.ui_group_gameplay), onBack = onBack, backdrop = backdrop) { innerPadding, pageBackdrop ->
        AggregateHubList(innerPadding) {
            item {
                ActionCard(
                    title = stringResource(R.string.hub_game_modes),
                    subtitle = stringResource(R.string.hub_game_modes_hint),
                    icon = Icons.Outlined.SportsEsports,
                    onClick = { onNavigateTo(WikiRoute.GameModes) },
                    backdrop = pageBackdrop
                )
            }
            item {
                ActionCard(
                    title = stringResource(R.string.hub_achievements),
                    subtitle = stringResource(R.string.hub_browse_battle_medals_honors_and_feats),
                    icon = Icons.Outlined.EmojiEvents,
                    onClick = { onNavigateTo(WikiRoute.Achievements) },
                    backdrop = pageBackdrop
                )
            }
            item {
                ContentBlockCard(
                    title = stringResource(R.string.hub_agent_progression),
                    icon = Icons.Outlined.FavoriteBorder,
                    items = listOf(
                        stringResource(R.string.quick_oath) to "誓约",
                        stringResource(R.string.quick_imprints) to "印迹"
                    ),
                    onOpenWikiUrl = onOpenWikiUrl,
                    nativePages = mapOf(
                        stringResource(R.string.quick_oath) to { onNavigateTo(WikiRoute.Oath) },
                        stringResource(R.string.quick_imprints) to { onNavigateTo(WikiRoute.Imprints) }
                    ),
                    backdrop = pageBackdrop
                )
            }
            item {
                ContentBlockCard(
                    title = stringResource(R.string.hub_game_systems),
                    icon = Icons.Outlined.SportsEsports,
                    items = listOf(
                        stringResource(R.string.ui_offline_stringify) to "弦化",
                        stringResource(R.string.page_network) to "弦能增幅网络",
                        stringResource(R.string.hub_special_operations) to "特别行动",
                        stringResource(R.string.hub_hermes) to "赫尔墨斯",
                        stringResource(R.string.hub_player_levels) to "玩家等级",
                        stringResource(R.string.hub_interaction_items) to "好友",
                        stringResource(R.string.ui_offline_roles) to "超弦体定位",
                        stringResource(R.string.hub_tournaments) to "赛事系统"
                    ),
                    onOpenWikiUrl = onOpenWikiUrl,
                    nativePages = mapOf(
                        stringResource(R.string.hub_player_levels) to { onNavigateTo(WikiRoute.PlayerLevels) },
                        stringResource(R.string.ui_offline_stringify) to { onNavigateTo(WikiRoute.Mechanics(MechanicsKind.STRINGIFY)) },
                        stringResource(R.string.ui_offline_roles) to { onNavigateTo(WikiRoute.Mechanics(MechanicsKind.ROLES)) },
                        stringResource(R.string.page_network) to { onNavigateTo(WikiRoute.Mechanics(MechanicsKind.AUGMENTATION)) },
                        stringResource(R.string.hub_interaction_items) to { onNavigateTo(WikiRoute.InteractionItems) }
                    ),
                    backdrop = pageBackdrop
                )
            }
            item {
                ContentBlockCard(
                    title = stringResource(R.string.hub_mobile_content),
                    icon = Icons.Outlined.PhoneAndroid,
                    items = listOf(
                        stringResource(R.string.hub_game_modes) to MobileGameModes.PAGE_NAME,
                        stringResource(R.string.hub_stringer_talents) to "超弦体天赋",
                        stringResource(R.string.hub_stringer_push_cards) to "战斗模式/超弦推进",
                        stringResource(R.string.hub_outbreak_cards) to "战斗模式/晶源感染/移动端卡牌筛选",
                        stringResource(R.string.hub_vehicle_skins) to "极限推进模式载具外观",
                        stringResource(R.string.hub_avatar_frames) to "头像框"
                    ),
                    onOpenWikiUrl = onOpenWikiUrl,
                    nativePages = mapOf(
                        stringResource(R.string.hub_game_modes) to { onNavigateTo(WikiRoute.MobileGameModes) },
                        stringResource(R.string.hub_stringer_talents) to { onNavigateTo(WikiRoute.StringerTalents) },
                        stringResource(R.string.hub_stringer_push_cards) to { onNavigateTo(WikiRoute.StringerPushCards) },
                        stringResource(R.string.hub_outbreak_cards) to { onNavigateTo(WikiRoute.BioMobileCards) },
                        stringResource(R.string.hub_vehicle_skins) to { onNavigateTo(WikiRoute.VehicleSkins) },
                        stringResource(R.string.hub_avatar_frames) to { onNavigateTo(WikiRoute.AvatarFrames) }
                    ),
                    backdrop = pageBackdrop
                )
            }
        }
    }
}

@Composable
internal fun WikiCatalogHubScreen(
    onBack: () -> Unit,
    onNavigateTo: (WikiRoute) -> Unit,
    backdrop: Backdrop
) {
    AggregatePageScaffold(title = stringResource(R.string.home_cosmetics), onBack = onBack, backdrop = backdrop) { innerPadding, pageBackdrop ->
        AggregateHubList(innerPadding) {
            item {
                ActionCard(
                    title = stringResource(R.string.hub_items),
                    subtitle = stringResource(R.string.hub_pc_and_cross_platform_items_currencies_and),
                    icon = Icons.Outlined.Inventory2,
                    onClick = { onNavigateTo(WikiRoute.Items) },
                    backdrop = pageBackdrop
                )
            }
            item {
                ActionCard(
                    title = stringResource(R.string.hub_mobile_items),
                    subtitle = stringResource(R.string.hub_browse_mobile_only_items_currencies_and_pa),
                    icon = Icons.Outlined.Inventory2,
                    onClick = { onNavigateTo(WikiRoute.MobileItems) },
                    backdrop = pageBackdrop
                )
            }
            item {
                ActionCard(
                    title = stringResource(R.string.hub_outfit_finder),
                    subtitle = stringResource(R.string.hub_costumes_hint),
                    icon = Icons.Outlined.Checkroom,
                    onClick = { onNavigateTo(WikiRoute.Costumes()) },
                    backdrop = pageBackdrop
                )
            }
            item {
                ActionCard(
                    title = stringResource(R.string.page_skins),
                    subtitle = stringResource(R.string.hub_weapon_skins_hint),
                    icon = Icons.Outlined.Palette,
                    onClick = { onNavigateTo(WikiRoute.WeaponSkins()) },
                    backdrop = pageBackdrop
                )
            }
            item(key = "extraction_hub") {
                ActionCard(
                    title = stringResource(R.string.quick_extraction_hub),
                    subtitle = stringResource(R.string.extraction_hint),
                    icon = Icons.Outlined.Explore,
                    onClick = { onNavigateTo(WikiRoute.ExtractionHub) },
                    backdrop = pageBackdrop
                )
            }
        }
    }
}

@Composable
internal fun WikiExtensionHubScreen(
    onBack: () -> Unit,
    onNavigateTo: (WikiRoute) -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    backdrop: Backdrop
) {
    AggregatePageScaffold(title = stringResource(R.string.home_more), onBack = onBack, backdrop = backdrop) { innerPadding, pageBackdrop ->
        AggregateHubList(innerPadding) {
            item {
                ActionCard(
                    title = stringResource(R.string.quick_voting),
                    subtitle = stringResource(R.string.hub_voting_hint),
                    icon = Icons.Outlined.HowToVote,
                    onClick = { onNavigateTo(WikiRoute.Voting) },
                    backdrop = pageBackdrop
                )
            }
            item("practical-guides") {
                ContentBlockCard(
                    title = stringResource(R.string.hub_guides),
                    icon = Icons.Outlined.Tune,
                    items = listOf(
                        stringResource(R.string.hub_pc_game_settings) to "游戏设置PC端",
                        stringResource(R.string.ui_offline_guide) to "新人入坑指南",
                        stringResource(R.string.hub_tips) to "游戏Tips",
                        stringResource(R.string.hub_wiki_app) to "WIKI APP"
                    ),
                    onOpenWikiUrl = onOpenWikiUrl,
                    nativePages = mapOf(
                        stringResource(R.string.hub_pc_game_settings) to { onNavigateTo(WikiRoute.PcGameSettings) },
                        stringResource(R.string.ui_offline_guide) to { onNavigateTo(WikiRoute.BeginnerGuide) },
                        stringResource(R.string.hub_tips) to { onNavigateTo(WikiRoute.GameTips) }
                    ),
                    backdrop = pageBackdrop
                )
            }
            item {
                ContentBlockCard(
                    title = stringResource(R.string.hub_lore_and_history),
                    icon = Icons.Outlined.MoreHoriz,
                    items = listOf(
                        stringResource(R.string.hub_story) to "剧情故事",
                        stringResource(R.string.hub_history) to "游戏历史",
                        stringResource(R.string.hub_comics) to "官方四格漫画",
                        stringResource(R.string.quick_collaborations) to "联动",
                        stringResource(R.string.quick_memes) to "梗百科"
                    ),
                    onOpenWikiUrl = onOpenWikiUrl,
                    nativePages = mapOf(
                        stringResource(R.string.hub_story) to { onNavigateTo(WikiRoute.Story) },
                        stringResource(R.string.hub_history) to { onNavigateTo(WikiRoute.GameHistory) },
                        stringResource(R.string.hub_comics) to { onNavigateTo(WikiRoute.Comics) },
                        stringResource(R.string.quick_collaborations) to { onNavigateTo(WikiRoute.Collaborations) },
                        stringResource(R.string.quick_memes) to { onNavigateTo(WikiRoute.Memes) }
                    ),
                    backdrop = pageBackdrop
                )
            }
            item {
                ActionCard(
                    title = stringResource(R.string.hub_submissions),
                    subtitle = stringResource(R.string.hub_browse_community_videos_articles_and_games),
                    icon = Icons.Outlined.UploadFile,
                    onClick = { onNavigateTo(WikiRoute.Submissions) },
                    backdrop = pageBackdrop
                )
            }
            item {
                ActionCard(
                    title = stringResource(R.string.quick_wallpapers),
                    subtitle = stringResource(R.string.hub_browse_official_wallpapers_and_artwork),
                    icon = Icons.Outlined.Wallpaper,
                    onClick = { onNavigateTo(WikiRoute.Wallpapers) },
                    backdrop = pageBackdrop
                )
            }
            item {
                ActionCard(
                    title = stringResource(R.string.hub_stickers),
                    subtitle = stringResource(R.string.hub_browse_official_stickers),
                    icon = Icons.Outlined.EmojiEmotions,
                    onClick = { onNavigateTo(WikiRoute.Stickers) },
                    backdrop = pageBackdrop
                )
            }
            item {
                ActionCard(
                    title = stringResource(R.string.hub_meow_language),
                    subtitle = stringResource(R.string.hub_browse_the_cat_language_glossary),
                    icon = Icons.Outlined.Pets,
                    onClick = { onNavigateTo(WikiRoute.MeowLanguage) },
                    backdrop = pageBackdrop
                )
            }
            item {
                ActionCard(
                    title = stringResource(R.string.quick_bgm),
                    subtitle = stringResource(R.string.hub_browse_soundtracks_albums_and_scene_music),
                    icon = Icons.Outlined.MusicNote,
                    onClick = { onNavigateTo(WikiRoute.Bgm) },
                    backdrop = pageBackdrop
                )
            }
        }
    }
}

@Composable
internal fun WikiDecorationHubScreen(
    onBack: () -> Unit,
    onNavigateTo: (WikiRoute) -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    backdrop: Backdrop
) {
    AggregatePageScaffold(title = stringResource(R.string.home_profile), onBack = onBack, backdrop = backdrop) { innerPadding, pageBackdrop ->
        AggregateHubList(innerPadding) {
            item {
                ContentBlockCard(
                    title = stringResource(R.string.hub_profile),
                    icon = Icons.Outlined.MilitaryTech,
                    items = listOf(
                        stringResource(R.string.hub_baseplates) to "基板",
                        stringResource(R.string.hub_personal_cards) to "个性名片",
                        stringResource(R.string.hub_encasings) to "封装",
                        stringResource(R.string.hub_medals) to "勋章",
                        stringResource(R.string.hub_mobile_medals) to "勋章移动端",
                        stringResource(R.string.hub_avatar_frames) to "头像框"
                    ),
                    onOpenWikiUrl = onOpenWikiUrl,
                    nativePages = mapOf(
                        stringResource(R.string.hub_baseplates) to { onNavigateTo(WikiRoute.Baseplates) },
                        stringResource(R.string.hub_personal_cards) to { onNavigateTo(WikiRoute.PersonalCards) },
                        stringResource(R.string.hub_encasings) to { onNavigateTo(WikiRoute.Encasings) },
                        stringResource(R.string.hub_medals) to { onNavigateTo(WikiRoute.Medals) },
                        stringResource(R.string.hub_mobile_medals) to { onNavigateTo(WikiRoute.MobileMedals) },
                        stringResource(R.string.hub_avatar_frames) to { onNavigateTo(WikiRoute.AvatarFrames) }
                    ),
                    backdrop = pageBackdrop
                )
            }
            item {
                ContentBlockCard(
                    title = stringResource(R.string.hub_in_game_and_social_cosmetics),
                    icon = Icons.Outlined.Palette,
                    items = listOf(
                        stringResource(R.string.hub_sprays) to "喷漆",
                        stringResource(R.string.hub_chat_bubbles) to "聊天气泡",
                        stringResource(R.string.hub_mobile_chat_bubbles) to "聊天气泡移动端",
                        stringResource(R.string.hub_headgear) to "头套",
                        stringResource(R.string.hub_stringer_actions) to "超弦体动作"
                    ),
                    onOpenWikiUrl = onOpenWikiUrl,
                    nativePages = mapOf(
                        stringResource(R.string.hub_sprays) to { onNavigateTo(WikiRoute.Sprays) },
                        stringResource(R.string.hub_chat_bubbles) to { onNavigateTo(WikiRoute.ChatBubbles) },
                        stringResource(R.string.hub_mobile_chat_bubbles) to { onNavigateTo(WikiRoute.MobileChatBubbles) },
                        stringResource(R.string.hub_headgear) to { onNavigateTo(WikiRoute.Headgear) },
                        stringResource(R.string.hub_stringer_actions) to { onNavigateTo(WikiRoute.StringerActions) }
                    ),
                    backdrop = pageBackdrop
                )
            }
            item {
                ContentBlockCard(
                    title = stringResource(R.string.hub_more_cosmetics),
                    icon = Icons.Outlined.Extension,
                    items = listOf(
                        stringResource(R.string.hub_room_appearances) to "房间外观",
                        stringResource(R.string.hub_lounge_figures) to "休息室手办",
                        stringResource(R.string.hub_vehicle_skins) to "极限推进模式载具外观"
                    ),
                    onOpenWikiUrl = onOpenWikiUrl,
                    nativePages = mapOf(
                        stringResource(R.string.hub_room_appearances) to { onNavigateTo(WikiRoute.RoomAppearances) },
                        stringResource(R.string.hub_lounge_figures) to { onNavigateTo(WikiRoute.LoungeFigures) },
                        stringResource(R.string.hub_vehicle_skins) to { onNavigateTo(WikiRoute.VehicleSkins) }
                    ),
                    backdrop = pageBackdrop
                )
            }
        }
    }
}

@Composable
internal fun AggregatePageScaffold(
    title: String,
    onBack: () -> Unit,
    backdrop: Backdrop,
    content: @Composable (PaddingValues, Backdrop) -> Unit
) {
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current.value
    val hasWallpaper = LocalHasWallpaper.current
    val surfaceColor = MaterialTheme.colorScheme.surface
    var scrimVisible by remember { mutableStateOf(false) }
    LaunchedEffect(hasWallpaper) {
        scrimVisible = hasWallpaper
    }
    val targetScrimAlpha = if (scrimVisible) {
        wikiTopBarScrimAlpha(
            progress = 1f,
            liquidGlassEnabled = liquidGlassEnabled,
            regularMaxAlpha = 0.52f
        )
    } else {
        0f
    }
    val topBarScrimAlpha by animateFloatAsState(
        targetValue = targetScrimAlpha,
        animationSpec = tween(durationMillis = 220, easing = LinearOutSlowInEasing),
        label = "AggregateTopBarScrim"
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = { BackNavButton(onClick = onBack) },
                colors = if (hasWallpaper) {
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent
                    )
                } else {
                    TopAppBarDefaults.topAppBarColors()
                },
                modifier = if (hasWallpaper) {
                    Modifier.aggregateTopBarScrim(surfaceColor) { topBarScrimAlpha }
                } else Modifier
            )
        },
        containerColor = Color.Transparent
    ) { innerPadding ->
        // 与首页一致：关闭二级导航页的 overscroll 拉伸效果
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
            content(innerPadding, backdrop)
        }
    }
}


