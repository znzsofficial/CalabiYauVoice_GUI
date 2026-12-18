package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.R
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.wikiPortraitRequest
import com.nekolaska.calabiyau.feature.character.rememberCharacterPortrait
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.InfoChip
import com.nekolaska.calabiyau.core.ui.OfflineBanner
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonChipRow
import com.nekolaska.calabiyau.core.ui.SkeletonSectionTitle
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import kotlinx.coroutines.CancellationException
import util.wikiPathEncode

private val CharacterHeaderPortraitHeight = 440.dp
private val CharacterHeaderAvatarHeight = 240.dp
private val CharacterCardRadius = 22.dp
private val CharacterMediaRadius = 18.dp

@Composable
private fun characterCardShape() = smoothCornerShape(CharacterCardRadius)

@Composable
private fun characterCardColors() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
)

// ════════════════════════════════════════════════════════
//  角色详情页 —— 原生客户端版 (MD3 Expressive)
// ════════════════════════════════════════════════════════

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
                        base = presentation.detail,
                        initialSkill = initialSkill,
                        refreshId = screen.refreshId,
                        settingAge = presentation.settingAge,
                        portraitUrl = portraitUrl,
                        sharedElementKey = sharedElementKey,
                        onOpenWikiUrl = onOpenWikiUrl,
                        isRefreshing = presentation.settingsPending,
                        showSettingLoadError = presentation.showSettingLoadError,
                        onRefresh = presentation.retrySettings,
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

// ────────────────────────────────────────────
//  详情内容
// ────────────────────────────────────────────

@Composable
private fun CharacterDetailContent(
    base: CharacterDetail,
    initialSkill: String?,
    refreshId: Int,
    settingAge: Long?,
    portraitUrl: String?,
    sharedElementKey: String = "char-image-${base.name}",
    onOpenWikiUrl: (String) -> Unit,
    isRefreshing: Boolean,
    showSettingLoadError: Boolean,
    onRefresh: () -> Unit,
    onOpenCostumes: ((String) -> Unit)? = null,
    onOpenWeaponSkins: ((String) -> Unit)? = null,
    onOpenWeaponDetail: ((String) -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onOpenBalanceTrend: ((String) -> Unit)? = null
) {
    val strings = LocalResources.current
    val hasPortrait = base.portraitUrl != null || portraitUrl != null
    var needIcons by remember { mutableStateOf(false) }
    var needStories by remember { mutableStateOf(false) }
    val icons = rememberCharacterImages(if (!hasPortrait || needIcons) base.iconFiles(hasPortrait) else emptyList(), refreshId)
    val covers = rememberCharacterImages(if (needStories) base.storyFiles() else emptyList(), refreshId)
    val detail = remember(base, icons, covers) { base.withImages(icons + covers) }
    val skillIndex = detail.skills.indexOfFirst { "${it.slot}:${it.name}" == initialSkill }
    // Header, optional quote, then the skill section title precede the individual cards.
    val firstItem = if (skillIndex < 0) 0 else skillIndex + if (detail.quote.isBlank()) 2 else 3
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = firstItem)
    var expandedSkills by rememberSaveable(detail.name) {
        mutableStateOf(listOfNotNull(initialSkill.takeIf { skillIndex >= 0 }))
    }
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
            HeaderSection(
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

        // Combat information is reachable before the longer biography; each skill is lazy.
        if (detail.skills.isNotEmpty()) {
            item(key = "skills_heading", contentType = "section-heading") {
                Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    SectionTitle(icon = Icons.Outlined.AutoAwesome, title = strings.getString(R.string.page_skills))
                }
            }
            items(count = detail.skills.size, key = { "skill:$it" }, contentType = { "skill" }) { index ->
                LaunchedEffect(Unit) { needIcons = true }
                val skill = detail.skills[index]
                val skillKey = "${skill.slot}:${skill.name}"
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = characterCardShape(),
                    colors = characterCardColors()
                ) {
                    Box(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                        SkillItem(
                            skill = skill,
                            expanded = skillKey in expandedSkills,
                            onToggle = {
                                expandedSkills = if (skillKey in expandedSkills) {
                                    expandedSkills - skillKey
                                } else {
                                    expandedSkills + skillKey
                                }
                            },
                            onOpenVideoError = { showSnack(strings.getString(R.string.page_video_error)) }
                        )
                    }
                }
            }
        }

        // ── 角色简介 ──
        if (detail.description.isNotBlank() || detail.summary.isNotBlank()) {
            item(key = "description") {
                LaunchedEffect(Unit) { needIcons = true }
                Box(Modifier.padding(horizontal = 16.dp)) {
                    DescriptionCard(
                        avatarUrl = detail.avatarUrl,
                        summary = detail.summary,
                        description = detail.description
                    )
                }
            }
        }

        if (detail.positionDuty.isNotBlank()) {
            item(key = "position_detail") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    PositionInfoCard(
                        positionName = detail.positionName.ifBlank { detail.role },
                        positionDuty = detail.positionDuty
                    )
                }
            }
        }

        // ── 详细属性 ──
        item(key = "attributes") {
            Box(Modifier.padding(horizontal = 16.dp)) {
                AttributesCard(detail = detail, onOpenWikiUrl = onOpenWikiUrl)
            }
        }

        // ── 晶源体数值（独立卡片，局部借用 TacticalSpecTile） ──
        val crystalCombat = detail.crystalDossier?.combatValues.orEmpty()
        if (crystalCombat.isNotEmpty()) {
            item(key = "crystal_stats") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    CrystalStatsCard(values = crystalCombat)
                }
            }
        }

        val hasSettings = detail.settingSummary.isNotBlank() || detail.settingObserverQuote.isNotBlank() ||
            detail.relations.isNotEmpty() || detail.lifeInfo.isNotEmpty()
        detail.settingLoadError?.takeIf { showSettingLoadError }?.let { message ->
            item(key = "setting_error") {
                WikiListGroupError(
                    message = message,
                    loading = isRefreshing,
                    title = if (hasSettings) strings.getString(R.string.page_lore_stale) else strings.getString(R.string.page_lore_error),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    onRetry = onRefresh
                )
            }
        }
        if (hasSettings) {
            item(key = "setting_extra") {
                if (settingAge != null) OfflineBanner(ageMs = settingAge)
                Box(Modifier.padding(horizontal = 16.dp)) { SettingExtraCard(detail = detail) }
            }
        }

        // ── 武器信息 ──
        if (detail.weaponName.isNotBlank()) {
            item(key = "weapon") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    WeaponInfoCard(
                        detail = detail,
                        refreshId = refreshId,
                        onPreviewImage = { previewImage = it },
                        onClick = if (onOpenWeaponDetail != null) {
                            { onOpenWeaponDetail(detail.weaponName) }
                        } else null
                    )
                }
            }
        }

        // ── 外观跳转 ──
        val showCostumes = onOpenCostumes != null
        val showWeaponSkins = onOpenWeaponSkins != null && detail.weaponName.isNotBlank()
        if (showCostumes || showWeaponSkins) {
            item(key = "skin_nav") {
                val bothShown = showCostumes && showWeaponSkins
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                ) {
                    val stackButtons = !bothShown || maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) < 260.dp
                    val costumeButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                        FilledTonalButton(
                            onClick = { onOpenCostumes?.invoke(detail.name) },
                            modifier = buttonModifier.heightIn(min = 50.dp),
                            shape = smoothCornerShape(18.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f),
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        ) {
                            Icon(Icons.Outlined.Checkroom, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.getString(R.string.page_outfits), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    val weaponSkinButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                        FilledTonalButton(
                            onClick = { onOpenWeaponSkins?.invoke(detail.weaponName) },
                            modifier = buttonModifier.heightIn(min = 50.dp),
                            shape = smoothCornerShape(18.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        ) {
                            Icon(Icons.Outlined.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.getString(R.string.page_skins), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (stackButtons) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (showCostumes) costumeButton(Modifier.fillMaxWidth())
                            if (showWeaponSkins) weaponSkinButton(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            costumeButton(Modifier.weight(1f))
                            weaponSkinButton(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // ── 角色特性 / 兴趣爱好 / 饮食习惯 ──
        val personalItems = buildList {
            val traitLabel = if (detail.crystalDossier != null) strings.getString(R.string.page_crystal_traits) else strings.getString(R.string.page_traits)
            if (detail.traits.isNotBlank()) add(traitLabel to detail.traits)
            if (detail.hobbies.isNotBlank()) add(strings.getString(R.string.page_hobbies) to detail.hobbies)
            if (detail.diet.isNotBlank()) add(strings.getString(R.string.page_diet) to detail.diet)
        }
        if (personalItems.isNotEmpty()) {
            item(key = "personal") {
                Box(Modifier.padding(horizontal = 16.dp)) { PersonalInfoCard(items = personalItems) }
            }
        }

        // ── 角色故事 & 相关剧情 ──
        if (detail.stories.isNotEmpty()) {
            item(key = "stories") {
                LaunchedEffect(Unit) { needStories = true }
                Box(Modifier.padding(horizontal = 16.dp)) {
                    StoriesCard(
                        stories = detail.stories,
                        onOpenWikiUrl = onOpenWikiUrl
                    )
                }
            }
        }

        // ── 观测语录 ──
        if (detail.observerQuote.isNotBlank()) {
            item(key = "observer_quote") {
                Box(Modifier.padding(horizontal = 16.dp)) { ObserverQuoteCard(quote = detail.observerQuote) }
            }
        }

        // ── 弦能增幅网络 ──
        if (detail.augmentationModes.isNotEmpty()) {
            item(key = "augmentation_network") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    AugmentationNetworkCard(modes = detail.augmentationModes)
                }
            }
        }

        if (detail.isSuperstring && onOpenBalanceTrend != null) {
            item(key = "balance_trend") {
                BalanceTrendEntry(onClick = { onOpenBalanceTrend(detail.name) })
            }
        }

        // ── 更新改动历史 ──
        if (detail.updateHistory.isNotEmpty()) {
            item(key = "update_history") {
                Box(Modifier.padding(horizontal = 16.dp)) { UpdateHistoryCard(history = detail.updateHistory) }
            }
        }

        // ── 子页面导航 ──
        if (detail.subPages.isNotEmpty()) {
            item(key = "sub_pages") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    SubPagesCard(
                        subPages = detail.subPages,
                        onOpenWikiUrl = onOpenWikiUrl
                    )
                }
            }
        }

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

// ────────────────────────────────────────────
//  头部区域：头像 + 名称 + 阵营/定位标签
// ────────────────────────────────────────────

/** Original full-bleed portrait framing, shared by loaded and loading content. */
@Composable
private fun CharacterPortraitStage(
    preferredUrl: String?,
    name: String,
    hasPortrait: Boolean,
    sharedElementKey: String,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    alternateUrl: String? = null,
    refreshId: Int = 0,
    loading: Boolean = false,
    onPreviewImage: ((PreviewImage) -> Unit)? = null
) {
    val strings = LocalResources.current
    val context = LocalContext.current
    val portrait = rememberCharacterPortrait(preferredUrl, alternateUrl, refreshId)
    val imageUrl = portrait.current
    val request = remember(context, imageUrl, loading) { wikiPortraitRequest(context, imageUrl, crossfade = !loading) }
    val canPreview = !loading && imageUrl != null && onPreviewImage != null
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (hasPortrait) CharacterHeaderPortraitHeight else CharacterHeaderAvatarHeight)
                .let { mod ->
                    if (canPreview) mod.clickable(onClickLabel = strings.getString(R.string.page_view)) { onPreviewImage.invoke(PreviewImage(imageUrl, name)) }
                    else mod
                }
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = request,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    alignment = if (hasPortrait) BiasAlignment(0f, -0.85f) else Alignment.Center,
                    onError = { portrait.failed(imageUrl) },
                    modifier = Modifier.fillMaxSize().then(
                        if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                            with(sharedTransitionScope) {
                                Modifier.sharedElement(
                                    sharedContentState = rememberSharedContentState(key = sharedElementKey),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = { _, _ -> tween(500) }
                                )
                            }
                        } else Modifier
                    )
                )
            } else if (loading) {
                ShimmerBox(Modifier.fillMaxSize(), shape = RectangleShape)
            } else {
                Surface(
                    modifier = Modifier.align(Alignment.Center).size(96.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Person, contentDescription = strings.getString(R.string.page_no_image), modifier = Modifier.size(40.dp))
                    }
                }
            }
            if (!loading) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background)))
            )
            if (canPreview) {
                Surface(
                    shape = smoothCapsuleShape(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ZoomIn,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            strings.getString(R.string.page_view),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderSection(
    detail: CharacterDetail,
    refreshId: Int,
    portraitUrl: String? = null,
    sharedElementKey: String = "char-image-${detail.name}",
    onPreviewImage: ((PreviewImage) -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val headerImage = detail.portraitUrl ?: portraitUrl ?: detail.avatarUrl
    val hasPortrait = detail.portraitUrl != null || portraitUrl != null

    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        if (headerImage != null) CharacterPortraitStage(
            preferredUrl = headerImage, alternateUrl = portraitUrl, name = detail.name, hasPortrait = hasPortrait,
            refreshId = refreshId,
            sharedElementKey = sharedElementKey,
            sharedTransitionScope = sharedTransitionScope, animatedVisibilityScope = animatedVisibilityScope,
            onPreviewImage = onPreviewImage
        )

        Column(
            modifier = Modifier.padding(
                start = 24.dp,
                end = 24.dp,
                top = if (headerImage == null) 24.dp else 8.dp,
                bottom = 8.dp
            )
        ) {
            // 角色名
            val displayName = gameName(detail.name)
            Text(
                displayName,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Black
            )

            // 英文名 / 日文名
            val alternate = if (displayName != detail.name) detail.name else detail.englishName
            if (alternate.isNotBlank() || detail.japaneseName.isNotBlank()) {
                val subName = buildString {
                    if (alternate.isNotBlank()) append(alternate)
                    if (detail.japaneseName.isNotBlank()) {
                        if (isNotEmpty()) append(" / ")
                        append(detail.japaneseName)
                    }
                }
                Text(
                    subName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontStyle = FontStyle.Italic
                )
            }

            Spacer(Modifier.height(16.dp))

            // 标签行
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (detail.faction.isNotBlank()) {
                    InfoChip(
                        label = detail.faction,
                        icon = Icons.Outlined.Shield,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (detail.positionName.isNotBlank()) {
                    InfoChip(
                        label = gameName(detail.positionName),
                        icon = Icons.Outlined.WorkOutline,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                } else if (detail.role.isNotBlank()) {
                    InfoChip(
                        label = gameName(detail.role),
                        icon = Icons.Outlined.WorkOutline,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (detail.identity.isNotBlank()) {
                    InfoChip(
                        label = detail.identity,
                        icon = Icons.Outlined.Badge,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                if (detail.activeArea.isNotBlank()) {
                    InfoChip(
                        label = detail.activeArea,
                        icon = Icons.Outlined.LocationOn,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun PositionInfoCard(
    positionName: String,
    positionDuty: String
) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.Outlined.Explore,
                title = strings.getString(R.string.page_role)
            )
            Spacer(Modifier.height(12.dp))

            if (positionName.isNotBlank()) {
                Surface(
                    shape = smoothCapsuleShape(),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.WorkOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(positionName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Text(
                positionDuty,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

// ────────────────────────────────────────────
//  个性语录卡片
// ────────────────────────────────────────────

@Composable
private fun QuoteCard(quote: String) {
    Card(
        shape = characterCardShape(),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Outlined.FormatQuote, contentDescription = null,
                modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                quote,
                style = MaterialTheme.typography.bodyLarge,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ────────────────────────────────────────────
//  角色简介 / 描述卡片
// ────────────────────────────────────────────

@Composable
private fun DescriptionCard(
    avatarUrl: String? = null,
    summary: String,
    description: String
) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(icon = Icons.Outlined.Person, title = strings.getString(R.string.page_bio))
            Spacer(Modifier.height(12.dp))

            // 头像 + 简介文本
            Row {
                if (avatarUrl != null) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                    )
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (summary.isNotBlank()) {
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (description.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ────────────────────────────────────────────
//  详细属性卡片（网格布局）
// ────────────────────────────────────────────

private data class AttributeField(val label: String, val value: String, val articleUrl: String?)

@Composable
private fun AttributesCard(detail: CharacterDetail, onOpenWikiUrl: (String) -> Unit) {
    val strings = LocalResources.current
    val dossier = detail.crystalDossier
    val attributes = buildList<AttributeField> {
        fun field(label: String, value: String?, articleUrl: String? = null) {
            if (!value.isNullOrBlank()) add(AttributeField(label, value, articleUrl))
        }
        field(strings.getString(R.string.page_id), dossier?.id?.let { "#$it" })
        field(strings.getString(R.string.page_gender), detail.gender)
        field(strings.getString(R.string.page_age), detail.age)
        field(strings.getString(R.string.page_height), detail.height)
        field(strings.getString(R.string.page_weight), detail.weight)
        field(strings.getString(R.string.page_birthday), detail.birthday)
        field(strings.getString(R.string.page_zodiac), dossier?.zodiac)
        field(strings.getString(R.string.page_region), detail.activeArea)
        field(strings.getString(R.string.page_cn_voice), detail.cnVoiceActor, dossier?.cnVoiceActorUrl)
        field(strings.getString(R.string.page_jp_voice), detail.jpVoiceActor, dossier?.jpVoiceActorUrl)
    }
    if (attributes.isEmpty()) return

    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(icon = Icons.Outlined.Info, title = strings.getString(R.string.page_info))
            Spacer(Modifier.height(14.dp))
            CharacterAttributeRows(attributes, onOpenWikiUrl)
        }
    }
}

@Composable
private fun CharacterAttributeRows(fields: List<AttributeField>, onOpenWikiUrl: (String) -> Unit) {
    val strings = LocalResources.current
    val valueStyle = MaterialTheme.typography.bodyMedium.tacticalTabular().copy(fontWeight = FontWeight.Medium)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth / fontScale >= 240.dp) 2 else 1
        Column {
            fields.chunked(columns).forEachIndexed { index, row ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEach { (label, value, articleUrl) ->
                        if (articleUrl == null) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(value, style = valueStyle)
                            }
                        } else {
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(smoothCornerShape(10.dp))
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = strings.getString(R.string.page_open_article, value)
                                    ) { onOpenWikiUrl(articleUrl) }
                                    .heightIn(min = 48.dp)
                                    .padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        value,
                                        modifier = Modifier.weight(1f, fill = false),
                                        style = valueStyle,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CrystalStatsCard(values: List<CharacterDetailApi.InfoPair>) {
    val strings = LocalResources.current
    val [rules, stats] = values.partition { it.label == "每提升1级" }
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            SectionTitle(icon = Icons.Outlined.BarChart, title = strings.getString(R.string.page_crystal_stats))
            if (stats.isNotEmpty()) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth / fontScale >= 240.dp) 2 else 1
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                        stats.chunked(columns).forEach { row ->
                            Row(
                                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                            ) {
                                row.forEach { stat ->
                                    TacticalSpecTile(
                                        label = stat.label,
                                        value = stat.value,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            rules.forEach { rule ->
                Surface(
                    shape = smoothCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.TrendingUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                rule.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                rule.value,
                                style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────
//  武器信息卡片
// ────────────────────────────────────────────

@Composable
private fun WeaponInfoCard(
    detail: CharacterDetail,
    refreshId: Int,
    onPreviewImage: ((PreviewImage) -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val strings = LocalResources.current
    // 主武器立绘：文件名规律 "<武器名>-weapon.png"，旧页面可能用 "<角色名>-weapon.png"。
    // 一次批量 imageinfo 查两个候选，加载失败时回退到占位图标，不阻塞卡片其余内容。
    val primaryWeaponFile = "${detail.weaponName}-weapon.png"
    val legacyWeaponFile = "${detail.name}-weapon.png"
    var weaponImageUrl by remember(detail.weaponName, detail.name) { mutableStateOf<String?>(null) }
    var imageFailed by remember(weaponImageUrl, refreshId) { mutableStateOf(false) }
    LaunchedEffect(detail.weaponName, detail.name, refreshId) {
        if (detail.weaponName.isBlank()) return@LaunchedEffect
        try {
            val result = OfflineCache.fetchWithCache(
                OfflineCache.Type.WEAPON_LIST, "detail_image_${detail.weaponName}_${detail.name}", refreshId != 0
            ) {
                val urls = CharacterDetailApi.loader.imageUrls(listOf(primaryWeaponFile, legacyWeaponFile), refreshId != 0)
                urls[primaryWeaponFile] ?: urls[legacyWeaponFile]
            }
            weaponImageUrl = result?.payload ?: weaponImageUrl
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the previous artwork or its placeholder when the cache is unavailable.
        }
    }

    val cardContent: @Composable () -> Unit = {
        Column(Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    SectionTitle(
                        icon = Icons.Outlined.GpsFixed,
                        title = strings.getString(R.string.page_weapon)
                    )
                }
                if (onClick != null) {
                    Text(
                        text = strings.getString(R.string.page_details),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            // 武器立绘 + 名称 + 类型
            Row(verticalAlignment = Alignment.CenterVertically) {
                val thumbUrl = weaponImageUrl?.takeIf { !imageFailed }
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(smoothCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .let { mod ->
                            if (thumbUrl != null && onPreviewImage != null) {
                                mod.clickable(onClickLabel = strings.getString(R.string.page_view)) {
                                    onPreviewImage(PreviewImage(thumbUrl, detail.weaponName))
                                }
                            } else mod
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbUrl != null) {
                        AsyncImage(
                            model = thumbUrl,
                            contentDescription = gameName(detail.weaponName),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                            onError = { imageFailed = true }
                        )
                        if (onPreviewImage != null) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .size(18.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.ZoomIn,
                                        contentDescription = null,
                                        modifier = Modifier.size(11.dp),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = smoothCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Outlined.GpsFixed,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        gameName(detail.weaponName),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (detail.weaponType.isNotBlank()) {
                        Text(
                            detail.weaponType,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (onClick != null) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                }
            }

            // 武器介绍
            if (detail.weaponIntro.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    detail.weaponIntro,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (onClick != null) {
        Card(
            onClick = onClick,
            shape = characterCardShape(),
            colors = characterCardColors(),
            modifier = Modifier.fillMaxWidth()
        ) { cardContent() }
    } else {
        Card(
            shape = characterCardShape(),
            colors = characterCardColors(),
            modifier = Modifier.fillMaxWidth()
        ) { cardContent() }
    }
}

// ────────────────────────────────────────────
//  个人信息卡片（特性 / 爱好 / 饮食）
// ────────────────────────────────────────────

@Composable
private fun PersonalInfoCard(items: List<Pair<String, String>>) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.Outlined.FavoriteBorder,
                title = strings.getString(R.string.page_personal)
            )
            Spacer(Modifier.height(14.dp))

            items.forEachIndexed { index, [label, value] ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun SettingExtraCard(detail: CharacterDetail) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.AutoMirrored.Outlined.Article,
                title = strings.getString(R.string.page_lore)
            )
            Spacer(Modifier.height(8.dp))
            Text(strings.getString(R.string.page_lore_source), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (detail.settingSummary.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    strings.getString(R.string.page_lore_intro),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    detail.settingSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (detail.settingObserverQuote.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    strings.getString(R.string.page_lore_quotes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    detail.settingObserverQuote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontStyle = FontStyle.Italic
                )
            }

            if (detail.relations.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Spacer(Modifier.height(16.dp))
                KeyValueSection(
                    title = strings.getString(R.string.page_relationships),
                    icon = Icons.Outlined.PeopleAlt,
                    items = detail.relations
                )
            }

            if (detail.lifeInfo.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Spacer(Modifier.height(16.dp))
                KeyValueSection(
                    title = strings.getString(R.string.page_life),
                    icon = Icons.Outlined.Coffee,
                    items = detail.lifeInfo
                )
            }
        }
    }
}

@Composable
private fun KeyValueSection(
    title: String,
    icon: ImageVector,
    items: List<CharacterDetailApi.InfoPair>
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
    Spacer(Modifier.height(10.dp))

    items.forEachIndexed { index, item ->
        if (index > 0) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            )
        }
        Text(
            item.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            item.value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

// ────────────────────────────────────────────
//  观测语录卡片
// ────────────────────────────────────────────

@Composable
private fun ObserverQuoteCard(quote: String) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.38f)
        )
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    strings.getString(R.string.page_quote),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                quote,
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

// ────────────────────────────────────────────
//  子页面导航卡片
// ────────────────────────────────────────────

@Composable
private fun SubPagesCard(
    subPages: List<CharacterDetailApi.SubPage>,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.AutoMirrored.Outlined.Article,
                title = strings.getString(R.string.page_more)
            )
            Spacer(Modifier.height(8.dp))

            subPages.forEachIndexed { index, page ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                    )
                }
                Surface(
                    onClick = { onOpenWikiUrl(page.wikiUrl) },
                    shape = smoothCornerShape(14.dp),
                    color = Color.Transparent
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val icon = when {
                            page.displayName.contains("语音") -> Icons.Outlined.RecordVoiceOver
                            page.displayName.contains("誓约") -> Icons.Outlined.FavoriteBorder
                            page.displayName.contains("画廊") || page.displayName.contains("时装") -> Icons.Outlined.PhotoLibrary
                            page.displayName.contains("档案") -> Icons.Outlined.FolderOpen
                            page.displayName.contains("武器") -> Icons.Outlined.GpsFixed
                            else -> Icons.AutoMirrored.Outlined.Article
                        }
                        Surface(
                            modifier = Modifier.size(34.dp),
                            shape = smoothCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            page.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────
//  角色技能卡片
// ────────────────────────────────────────────

@Composable
private fun SkillItem(
    skill: CharacterDetailApi.SkillInfo,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenVideoError: () -> Unit
) {
    val strings = LocalResources.current
    val uriHandler = LocalUriHandler.current

    Column {
        // 技能标题行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(smoothCornerShape(12.dp))
                .semantics { stateDescription = if (expanded) strings.getString(R.string.page_expanded) else strings.getString(R.string.page_collapsed) }
                .clickable(onClick = onToggle)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 技能图标（有图片则显示图片，否则显示槽位字母）
            if (skill.iconUrl != null) {
                AsyncImage(
                    model = skill.iconUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(smoothCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Surface(
                    shape = smoothCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            skill.slot,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        skill.slot,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (!expanded && skill.valueGroups.isNotEmpty()) {
                        SkillHintTag(strings.getString(R.string.page_has_stats))
                    }
                    if (!expanded && skill.videoUrl != null) {
                        SkillHintTag(strings.getString(R.string.page_has_video))
                    }
                }
                Text(gameName(skill.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        // 技能描述（可展开）
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    skill.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (skill.videoUrl != null) {
                    FilledTonalButton(
                        onClick = {
                            runCatching { uriHandler.openUri(skill.videoUrl) }
                                .onFailure { onOpenVideoError() }
                        },
                        shape = smoothCornerShape(14.dp)
                    ) {
                        Icon(Icons.Outlined.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.getString(R.string.page_video))
                    }
                }
                if (skill.valueGroups.isNotEmpty()) {
                    SkillValuesSection(groups = skill.valueGroups)
                }
            }
        }

        // 折叠时显示预览
        if (!expanded) {
            Text(
                skill.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun SkillHintTag(label: String) {
    Surface(
        shape = AppShapes.capsule,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SkillValuesSection(groups: List<CharacterDetailApi.SkillValueGroup>) {
    val strings = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            strings.getString(R.string.page_skill_stats),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        groups.forEach { group ->
            Surface(
                shape = smoothCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        group.mode,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val stackValues = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) < 240.dp
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            group.values.forEach { item ->
                                if (stackValues) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            item.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            item.value,
                                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            item.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.widthIn(min = 84.dp, max = 132.dp)
                                        )
                                        Text(
                                            item.value,
                                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AugmentationNetworkCard(modes: List<CharacterDetailApi.AugmentationMode>) {
    val strings = LocalResources.current
    var selectedMode by remember(modes) { mutableStateOf(modes.firstOrNull()?.mode.orEmpty()) }
    val selected = modes.firstOrNull { it.mode == selectedMode } ?: modes.first()
    val groupedEntries = selected.entries.groupBy { it.group }
    var expandedGroup by remember(selected.mode) { mutableStateOf(groupedEntries.keys.firstOrNull().orEmpty()) }

    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionTitle(
                icon = Icons.Outlined.Tune,
                title = strings.getString(R.string.page_network)
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(modes, key = { it.mode }) { mode ->
                    FilterChip(
                        selected = mode.mode == selected.mode,
                        onClick = { selectedMode = mode.mode },
                        shape = AppShapes.capsule,
                        label = { Text(mode.mode) }
                    )
                }
            }

            groupedEntries.forEach { [group, entries] ->
                AugmentationGroup(
                    group = group,
                    entries = entries,
                    expanded = expandedGroup == group,
                    onToggle = { expandedGroup = if (expandedGroup == group) "" else group }
                )
            }
        }
    }
}

@Composable
private fun AugmentationGroup(
    group: String,
    entries: List<CharacterDetailApi.AugmentationEntry>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = smoothCornerShape(16.dp),
        color = if (expanded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
        else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(smoothCornerShape(16.dp))
                .clickable(onClick = onToggle)
                .animateContentSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        group,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!expanded) {
                        Text(
                            augmentationPreview(entries),
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (expanded) {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            entry.option,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            entry.value,
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun augmentationPreview(entries: List<CharacterDetailApi.AugmentationEntry>): String {
    return entries.joinToString(" / ") { entry ->
        val firstLine = entry.value.lineSequence().firstOrNull().orEmpty()
        "${entry.option}: $firstLine"
    }
}

// ────────────────────────────────────────────
//  角色故事 & 相关剧情卡片
// ────────────────────────────────────────────

@Composable
private fun StoriesCard(
    stories: List<CharacterDetailApi.StoryEntry>,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    val characterStories = stories.filter { it.section == "角色故事" }
    val relatedStories = stories.filter { it.section == "相关剧情" }

    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            if (characterStories.isNotEmpty()) {
                SectionTitle(
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    title = strings.getString(R.string.page_story)
                )
                Spacer(Modifier.height(10.dp))
                StoryRow(stories = characterStories, onOpenWikiUrl = onOpenWikiUrl)
            }

            if (relatedStories.isNotEmpty()) {
                if (characterStories.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                }
                SectionTitle(
                    icon = Icons.Outlined.AutoStories,
                    title = strings.getString(R.string.page_related)
                )
                Spacer(Modifier.height(10.dp))
                StoryRow(stories = relatedStories, onOpenWikiUrl = onOpenWikiUrl)
            }
        }
    }
}

@Composable
private fun StoryRow(
    stories: List<CharacterDetailApi.StoryEntry>,
    onOpenWikiUrl: (String) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        items(stories, key = { it.pageUrl }) { story ->
            StoryCard(story = story, onClick = { onOpenWikiUrl(story.pageUrl) })
        }
    }
}

@Composable
private fun StoryCard(
    story: CharacterDetailApi.StoryEntry,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = smoothCornerShape(CharacterMediaRadius),
        modifier = Modifier.width(200.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Box {
            // 封面图
            AsyncImage(
                model = story.imageUrl,
                contentDescription = story.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )
            // 底部渐变 + 标题
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.7f)
                            )
                        )
                    ),
                contentAlignment = Alignment.BottomStart
            ) {
                Text(
                    text = story.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}



@Composable
internal fun BalanceTrendEntry(onClick: () -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = characterCardShape(),
        colors = characterCardColors()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(smoothCornerShape(12.dp)).background(colors.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Timeline, contentDescription = null,
                    modifier = Modifier.size(18.dp), tint = colors.onPrimaryContainer
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(strings.getString(R.string.page_agent_trend), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(strings.getString(R.string.page_six_seasons), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

// ────────────────────────────────────────────
//  更新改动历史
// ────────────────────────────────────────────

@Composable
private fun UpdateHistoryCard(history: List<CharacterDetailApi.UpdateEntry>) {
    val strings = LocalResources.current
    var expanded by remember { mutableStateOf(false) }
    // 默认只显示前 3 条
    val visibleHistory = if (expanded) history else history.take(3)
    val bulletTopPadding = with(LocalDensity.current) {
        ((MaterialTheme.typography.bodySmall.lineHeight.toDp() - 5.dp) / 2).coerceAtLeast(0.dp)
    }

    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.Outlined.History,
                title = strings.getString(R.string.page_history)
            )
            Spacer(Modifier.height(12.dp))

            visibleHistory.forEach { entry ->
                // 日期标题
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = AppShapes.capsule,
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Text(
                        entry.date,
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                // 改动条目
                entry.changes.forEach { change ->
                    Row(
                        Modifier.padding(start = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(end = 8.dp, top = bulletTopPadding)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        Text(
                            change,
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
            }

            // 展开/收起按钮
            if (history.size > 3) {
                TextButton(
                    onClick = { expanded = !expanded },
                    shape = AppShapes.capsule,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        if (expanded) strings.getString(R.string.page_collapse) else strings.getString(R.string.page_updates, history.size),
                        style = MaterialTheme.typography.labelLarge.tacticalTabular()
                    )
                }
            }
        }
    }
}

@Composable
private fun CharacterDetailSkeleton(
    modifier: Modifier = Modifier,
    portraitUrl: String? = null,
    characterName: String = "",
    sharedElementKey: String = "char-image-$characterName",
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) = ShimmerGroup {
    val strings = LocalResources.current
    val skeletonListState = rememberLazyListState()
    val cardShape = characterCardShape()
    val cardColors = characterCardColors()
    LazyColumn(
        state = skeletonListState,
        modifier = modifier
            .fillMaxSize()
            .clearAndSetSemantics { contentDescription = strings.getString(R.string.page_loading_agent) },
        userScrollEnabled = false,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 头部骨架：立绘 + 基本信息
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                CharacterPortraitStage(
                    preferredUrl = portraitUrl, name = characterName, hasPortrait = true,
                    sharedElementKey = sharedElementKey,
                    sharedTransitionScope = sharedTransitionScope, animatedVisibilityScope = animatedVisibilityScope,
                    loading = true
                )
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)) {
                    ShimmerBox(Modifier.width(120.dp).height(32.dp))
                    Spacer(Modifier.height(8.dp))
                    SkeletonTextLine(widthFraction = 0.7f)
                    Spacer(Modifier.height(16.dp))
                    SkeletonChipRow(count = 3)
                }
            }
        }
        // 语录卡片骨架
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Card(shape = cardShape, colors = cardColors, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(20.dp)) {
                        ShimmerBox(
                            Modifier.size(28.dp),
                            shape = smoothCornerShape(6.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            SkeletonTextLine()
                            Spacer(Modifier.height(6.dp))
                            SkeletonTextLine(widthFraction = 0.7f)
                        }
                    }
                }
            }
        }
        item {
            Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { SkeletonSectionTitle() }
        }
        items(3) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Card(shape = cardShape, colors = cardColors, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ShimmerBox(Modifier.size(44.dp), shape = smoothCornerShape(12.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                SkeletonTextLine(widthFraction = 0.2f)
                                Spacer(Modifier.height(4.dp))
                                SkeletonTextLine(widthFraction = 0.6f)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        SkeletonTextLine()
                        Spacer(Modifier.height(4.dp))
                        SkeletonTextLine(widthFraction = 0.75f)
                    }
                }
            }
        }
    }
}
