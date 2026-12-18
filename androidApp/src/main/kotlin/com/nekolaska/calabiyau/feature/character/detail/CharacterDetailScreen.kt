package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import util.wikiPathEncode

@Composable
fun CharacterDetailScreen(
    characterName: String,
    initialSkill: String? = null,
    portraitUrl: String? = null,   // 从列表页传入的立绘 URL（可选）
    source: String = "list",       // 来源：home 或 list
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onOpenCostumes: ((String) -> Unit)? = null,
    onOpenWeaponSkins: ((String) -> Unit)? = null,
    onOpenWeaponDetail: ((String) -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onOpenBalanceTrend: ((String) -> Unit)? = null
) {
    val strings = LocalResources.current
    // 根据来源选择 sharedElement key
    val sharedElementKey = remember(source, characterName) {
        if (source == "home") "home-char-image-$characterName" else "list-char-image-$characterName"
    }
    val screen = rememberCharacterDetailState(characterName)
    val state = screen.article
    val refresh = { if (!state.isLoading) state.reload(forceRefresh = true) }
    val wikiUrl = remember(characterName) {
        "https://wiki.biligame.com/klbq/${characterName.wikiPathEncode()}"
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            WikiPageTopBar(
                title = gameName(characterName),
                originalDescription = strings.getString(R.string.page_browser),
                onBack = onBack,
                onRefresh = refresh,
                refreshEnabled = !state.isLoading,
                wikiUrl = wikiUrl,
                onOpenWikiUrl = onOpenWikiUrl,
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding)) {
            ApiResourceContent(
                state = state,
                modifier = Modifier.fillMaxSize(),
                isDataEmpty = { it == null },
                enablePullToRefresh = false,
                loading = { mod ->
                    CharacterDetailSkeleton(
                        modifier = mod,
                        portraitUrl = portraitUrl,
                        characterName = characterName,
                        sharedElementKey = sharedElementKey,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                }
            ) { body ->
                val article = body ?: return@ApiResourceContent
                key(characterName) {
                    val presentation = screen.rememberPresentation(article)
                    CharacterDetailContent(
                        presentation = presentation,
                        initialSkill = initialSkill,
                        refreshId = screen.refreshId,
                        portraitUrl = portraitUrl,
                        sharedElementKey = sharedElementKey,
                        onOpenWikiUrl = onOpenWikiUrl,
                        onOpenCostumes = onOpenCostumes,
                        onOpenWeaponSkins = onOpenWeaponSkins,
                        onOpenWeaponDetail = onOpenWeaponDetail,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        onOpenBalanceTrend = onOpenBalanceTrend
                    )
                }
            }
        }
    }
}

@Composable
private fun CharacterDetailContent(
    presentation: CharacterPresentation,
    initialSkill: String?,
    refreshId: Int,
    portraitUrl: String?,
    sharedElementKey: String,
    onOpenWikiUrl: (String) -> Unit,
    onOpenCostumes: ((String) -> Unit)? = null,
    onOpenWeaponSkins: ((String) -> Unit)? = null,
    onOpenWeaponDetail: ((String) -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onOpenBalanceTrend: ((String) -> Unit)? = null
) {
    val strings = LocalResources.current
    val images = remember { CharacterImageDemand() }
    val detail = images.rememberIllustratedDetail(presentation.detail, portraitUrl, refreshId)
    val start = remember(detail.name, initialSkill) { skillStart(detail.skills, initialSkill, detail.quote.isNotBlank()) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = start.firstItem)
    val loreHeight = rememberSaveable(detail.name) { mutableIntStateOf(0) }
    var expandedSkills by rememberSaveable(detail.name) { mutableStateOf(start.expanded) }
    var previewImage by remember { mutableStateOf<PreviewImage?>(null) }
    val showSnack = rememberSnackbarLauncher()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── 头部：立绘 + 基本信息 ──
        item(key = "header") {
            CharacterHeader(
                detail = detail,
                refreshId = refreshId,
                portraitUrl = portraitUrl,
                sharedElementKey = sharedElementKey,
                onPreviewImage = { previewImage = it },
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope
            )
        }

        // ── 个性语录 ──
        if (detail.quote.isNotBlank()) {
            item(key = "quote") {
                Box(Modifier.padding(horizontal = 16.dp)) { QuoteCard(quote = detail.quote) }
            }
        }

        characterSkills(
            skills = detail.skills,
            expandedSkills = expandedSkills,
            onToggle = { expandedSkills = expandedSkills.toggleSkill(it) },
            onNeedIcons = images::requestIcons,
            onOpenVideoError = { showSnack(strings.getString(R.string.page_video_error)) }
        )
        characterProfile(detail, images::requestIcons, onOpenWikiUrl)
        characterSettings(detail, presentation, loreHeight)
        characterEquipment(
            detail = detail,
            refreshId = refreshId,
            onPreviewImage = { previewImage = it },
            onOpenWeaponDetail = onOpenWeaponDetail,
            onOpenCostumes = onOpenCostumes,
            onOpenWeaponSkins = onOpenWeaponSkins
        )
        characterPersonalInfo(detail, strings)
        characterStories(detail, images::requestStories, onOpenWikiUrl)

        // ── 弦能增幅网络 ──
        if (detail.augmentationModes.isNotEmpty()) {
            item(key = "augmentation_network") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    AugmentationNetworkCard(modes = detail.augmentationModes)
                }
            }
        }

        characterReferences(detail, onOpenBalanceTrend, onOpenWikiUrl)

        item(key = "bottom_nav_spacer") {
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    previewImage?.let { preview ->
        ImagePreviewDialog(
            model = preview.url,
            contentDescription = preview.title,
            onDismiss = { previewImage = null }
        )
    }
}
