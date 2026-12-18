package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextColors
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.FrostedOverlayPill
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.InfoChip
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonChipRow
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.TacticalSpecTileFrame
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataSection
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDiagram
import util.wikiPathEncode

// ════════════════════════════════════════════════════════
//  武器详情页 —— 原生客户端版 (MD3 Expressive)
// ════════════════════════════════════════════════════════

private val WeaponCardRadius = 22.dp
private val WeaponMediaRadius = 18.dp
private val WeaponMediaHeight = 176.dp
private val WeaponMediaInset = 16.dp
private val WeaponHeaderInset = 20.dp
private val WeaponDetailSidePadding = 16.dp
private val WeaponDetailTopPadding = 14.dp

@Composable
internal fun weaponCardShape() = smoothCornerShape(WeaponCardRadius)

@Composable
private fun weaponMediaShape() = smoothCornerShape(WeaponMediaRadius)

@Composable
internal fun weaponCardColors() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
)

@Composable
private fun Modifier.weaponArtworkStage(): Modifier = fillMaxWidth().height(WeaponMediaHeight).clip(weaponMediaShape())
    .background(
        Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f)
            )
        )
    )

@Composable
fun WeaponDetailScreen(
    weaponName: String,
    imageUrl: String? = null,
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onOpenWeaponSkins: ((String) -> Unit)? = null,
    onOpenCharacter: ((String) -> Unit)? = null,
    canOpenCharacter: (String) -> Boolean = { false },
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val texts = LocalResources.current
    val listImageUrl = remember(imageUrl) { weaponImageUrl(imageUrl) }
    val loadedArtwork = remember(weaponName) { mutableStateOf<Painter?>(null) }
    val imageRetry = remember(weaponName) { mutableIntStateOf(0) }
    val state = key(weaponName) {
        rememberLoadState<WeaponDetail?>(null) { force ->
            if (force) imageRetry.intValue++
            WeaponDetailApi.fetchWeaponDetail(weaponName, force)
        }
    }
    val detailForImage = state.data
    val imageFiles = detailForImage?.mainImageFiles
    val directImageUrl = detailForImage?.imageUrl
    val imageThumbnailUrl = detailForImage?.imageThumbnailUrl
    var resolvedMainImage by remember(weaponName, imageFiles, directImageUrl, imageThumbnailUrl) { mutableStateOf<String?>(null) }
    val detailLoading = state.isLoading
    val retry = imageRetry.intValue
    LaunchedEffect(weaponName, imageFiles, directImageUrl, imageThumbnailUrl, retry, detailLoading) {
        if (detailLoading || detailForImage == null) return@LaunchedEffect
        WeaponDetailApi.fetchMainImage(detailForImage, forceRefresh = retry != 0) { url ->
            if (!state.isLoading && retry == imageRetry.intValue && state.data === detailForImage) resolvedMainImage = url
        }
    }
    val wikiUrl = remember(weaponName) {
        "https://wiki.biligame.com/klbq/${weaponName.wikiPathEncode()}"
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            WikiPageTopBar(
                title = weaponName,
                originalDescription = texts.getString(R.string.page_browser),
                onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) },
                refreshEnabled = !state.isLoading,
                wikiUrl = wikiUrl,
                onOpenWikiUrl = onOpenWikiUrl,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)) {
            ApiResourceContent(
                state = state,
                modifier = Modifier.fillMaxSize(),
                isDataEmpty = { it == null },
                enablePullToRefresh = false,
                loading = { mod ->
                    WeaponDetailSkeleton(
                        modifier = mod,
                        imageUrl = listImageUrl,
                        weaponName = weaponName,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        loadedArtwork = loadedArtwork
                    )
                }
            ) { detail ->
                WeaponDetailContent(
                    detail = detail ?: return@ApiResourceContent,
                    onOpenWikiUrl = onOpenWikiUrl,
                    onOpenSkins = onOpenWeaponSkins,
                    onOpenCharacter = onOpenCharacter,
                    canOpenCharacter = canOpenCharacter,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    listImageUrl = listImageUrl,
                    imageRetry = retry,
                    resolvedMainImage = resolvedMainImage,
                    loadedArtwork = loadedArtwork,
                    detailRefreshing = state.isLoading,
                    onRetryDetail = if (state.error == null) ({ state.reload(forceRefresh = true) }) else null
                )
            }
        }
    }
}

internal enum class WeaponSection(val label: Int) { OVERVIEW(R.string.combat_overview_tab), DATA(R.string.combat_data_tab), UPGRADES(R.string.combat_upgrades_tab), EXTRACTION(R.string.combat_extraction_tab) }

@Composable
private fun WeaponSectionTabs(
    sections: List<WeaponSection>, current: WeaponSection, onSelect: ((WeaponSection) -> Unit)? = null
) {
    val loading = onSelect == null
    val selectedIndex = sections.indexOf(current)
    PrimaryTabRow(
        selectedTabIndex = selectedIndex,
        modifier = if (loading) Modifier.clearAndSetSemantics {} else Modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        indicator = {
            if (!loading) {
                TabRowDefaults.PrimaryIndicator(
                    Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = true), width = Dp.Unspecified
                )
            }
        }
    ) {
        sections.forEach { tab ->
            Tab(
                selected = !loading && current == tab,
                enabled = !loading,
                onClick = { onSelect?.invoke(tab) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = {
                    if (loading) {
                        // Only 概览 is guaranteed; reserve the tab strip without implying a final tab count.
                        Box {
                            Text(stringResource(tab.label), Modifier.alpha(0f))
                            ShimmerBox(Modifier.matchParentSize(), AppShapes.capsule)
                        }
                    } else {
                        Text(stringResource(tab.label))
                    }
                }
            )
        }
    }
}

@Composable
internal fun Modifier.weaponSharedImage(
    name: String,
    sharedScope: SharedTransitionScope?,
    visibilityScope: AnimatedVisibilityScope?
): Modifier {
    return if (sharedScope != null && visibilityScope != null) with(sharedScope) {
        this@weaponSharedImage.sharedElement(
            rememberSharedContentState(key = "weapon-image-$name"), visibilityScope,
            boundsTransform = { _, _ -> tween(500) }
        )
    } else this
}

@Composable
private fun WeaponArtworkImage(
    painter: Painter,
    name: String,
    sharedScope: SharedTransitionScope?,
    visibilityScope: AnimatedVisibilityScope?
) {
    Image(
        painter = painter,
        contentDescription = name,
        modifier = Modifier.fillMaxSize().padding(WeaponMediaInset).weaponSharedImage(name, sharedScope, visibilityScope),
        contentScale = ContentScale.Fit
    )
}

@Composable
private fun LoadWeaponArtwork(url: String, onError: () -> Unit = {}, onLoaded: (Painter) -> Unit) {
    val context = LocalContext.current
    val request = remember(context, url) { ImageRequest.Builder(context).data(url).crossfade(false).build() }
    // Keep decoding at the same size as the visible image; only the decoded painter is shared.
    AsyncImage(
        model = request,
        modifier = Modifier.fillMaxSize().padding(WeaponMediaInset),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        alpha = 0f,
        onSuccess = { onLoaded(it.painter) },
        onError = { onError() }
    )
}

@Composable
internal fun WeaponDetailContent(
    detail: WeaponDetail,
    onOpenWikiUrl: (String) -> Unit,
    onOpenSkins: ((String) -> Unit)? = null,
    onOpenCharacter: ((String) -> Unit)? = null,
    canOpenCharacter: (String) -> Boolean = { false },
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    listImageUrl: String? = null,
    imageRetry: Int = 0,
    loadedArtwork: MutableState<Painter?> = remember(detail.name) { mutableStateOf(null) },
    initialSection: WeaponSection = WeaponSection.OVERVIEW,
    detailRefreshing: Boolean = false,
    onRetryDetail: (() -> Unit)? = null,
    resolvedMainImage: String? = null
) {
    val texts = LocalResources.current
    var previewImage by remember(detail.name) { mutableStateOf<PreviewImage?>(null) }
    val images = remember(detail.imageUrl, detail.imageThumbnailUrl, listImageUrl, resolvedMainImage) {
        weaponDisplayImages(detail, listImageUrl, resolvedMainImage)
    }
    val imageIndex = remember(detail.name, images, imageRetry) { mutableIntStateOf(0) }
    val activeImageIndex = rememberUpdatedState(imageIndex)
    val loadedOriginalUrl = remember(detail.name) { mutableStateOf<String?>(null) }

    val stats = remember(detail) { weaponStats(detail) }
    val distanceRows = remember(detail) { detail.damageTable.filter { it.distance.contains("米") &&
        (it.upper.isNotBlank() || it.lower.isNotBlank() || it.head.isNotBlank()) } }
    val simpleRows = remember(detail) { detail.damageTable.filter { !it.distance.contains("米") && it.upper.isBlank() && it.lower.isBlank() } }
    val multipliers = remember(detail) {
        mapOf(
            "PC" to WeaponDamageCoefficients(detail.baseDamage, detail.headMultiplier, detail.upperMultiplier, detail.lowerMultiplier),
            "移动端" to detail.mobileDamageCoefficients
        ).mapValues { [_, coefficients] -> coefficients?.displayValues().orEmpty() }
    }
    val hasDamage = distanceRows.isNotEmpty() || multipliers.values.any { it.isNotEmpty() }
    val sections = buildList {
        add(WeaponSection.OVERVIEW)
        if (stats.isNotEmpty() || hasDamage || simpleRows.isNotEmpty() ||
            detail.damageDescription.isNotBlank() || detail.cooldowns.isNotEmpty() || detail.performanceData.isNotEmpty()) add(WeaponSection.DATA)
        if (detail.augmentations.isNotEmpty()) add(WeaponSection.UPGRADES)
        if (detail.extraction != null) add(WeaponSection.EXTRACTION)
    }
    var selected by rememberSaveable(detail.name) { mutableStateOf(initialSection) }
    val current = selected.takeIf { it in sections } ?: WeaponSection.OVERVIEW
    val pages = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        // Even an overview-only weapon keeps the first row so a cold load cannot shift the image.
        WeaponSectionTabs(sections, current) { selected = it }
        pages.SaveableStateProvider("${detail.name}:${current.name}") {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = WeaponDetailSidePadding, end = WeaponDetailSidePadding, top = WeaponDetailTopPadding, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (detail.detailWarning != null && onRetryDetail != null) {
                    item("detail_warning") {
                        WikiErrorCard(
                            message = detail.detailWarning,
                            loading = detailRefreshing,
                            title = if (detail.showingPreviousDetail) texts.getString(R.string.combat_incomplete_update_showing_previous_data) else texts.getString(R.string.combat_some_weapon_data_is_unavailable),
                            onRetry = onRetryDetail
                        )
                    }
                }
                when (current) {
                    WeaponSection.OVERVIEW -> {
                        item("header") {
                            WeaponHeaderCard(
                                detail = detail,
                                onPreviewImage = { previewImage = it },
                                onOpenCharacter = onOpenCharacter,
                                canOpenCharacter = canOpenCharacter,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                images = images,
                                imageIndex = imageIndex,
                                isCurrentImageIndex = { activeImageIndex.value === imageIndex },
                                mainImageUrl = detail.imageUrl ?: resolvedMainImage,
                                fallbackImageUrl = detail.imageThumbnailUrl ?: listImageUrl,
                                loadedArtwork = loadedArtwork,
                                loadedOriginalUrl = loadedOriginalUrl
                            )
                        }
                        if (detail.itemEffect.isNotBlank()) item("item_effect") { WeaponDescriptionCard(detail.itemEffect, texts.getString(R.string.combat_item_effect)) }
                        if (detail.mechanics.isNotEmpty() || detail.diagrams.isNotEmpty()) item("weapon_mechanics") {
                            WeaponSupplementaryCard(if (detail.itemEffect.isNotBlank()) texts.getString(R.string.combat_item_stats) else texts.getString(R.string.combat_weapon_mechanics), detail.mechanics,
                                diagramCount = detail.diagrams.size, useSpecGrid = true, initiallyExpanded = true) {
                                detail.diagrams.forEach { diagram -> WeaponDiagramPreview(diagram) { previewImage = it } }
                            }
                        }
                        detail.artworkGallery?.let { gallery ->
                            item("artwork_gallery") { WeaponArtworkGalleryEntry(gallery, onOpenWikiUrl) }
                        }
                        if (onOpenSkins != null) item("skins") {
                            WeaponDetailAction(Icons.Outlined.Palette, texts.getString(R.string.combat_view_weapon_skins)) { onOpenSkins(detail.name) }
                        }
                        if (detail.subPages.isNotEmpty()) item("sub_pages") { WeaponSubPagesCard(detail.subPages, onOpenWikiUrl) }
                    }
                    WeaponSection.DATA -> {
                        if (hasDamage) item("damage") { WeaponDamageCard(detail.name, distanceRows, multipliers) }
                        if (simpleRows.isNotEmpty()) item("simple_damage") { WeaponSimpleDamageCard(simpleRows) }
                        if (detail.damageDescription.isNotBlank()) item("damage_description") { WeaponDescriptionCard(detail.damageDescription, texts.getString(R.string.combat_damage_notes)) }
                        if (detail.cooldowns.isNotEmpty()) item("cooldowns") { WeaponCooldownCard(detail.cooldowns) }
                        if (stats.isNotEmpty()) item("stats") { WeaponStatsCard(stats) }
                        if (detail.performanceData.isNotEmpty()) {
                            item("reference") {
                                WeaponSupplementaryCard(
                                    title = texts.getString(R.string.combat_detailed_stats_wiki_reference),
                                    sections = detail.performanceData,
                                    useSpecGrid = true
                                )
                            }
                        }
                    }
                    WeaponSection.EXTRACTION -> detail.extraction?.let { weaponExtractionItems(it, onOpenWikiUrl) }
                    WeaponSection.UPGRADES -> detail.augmentations.forEach { network ->
                        item("mode:${network.mode}") {
                            SectionTitle(Icons.Outlined.FlashOn, network.mode)
                        }
                        network.groups.forEachIndexed { index, group ->
                            item("group:${network.mode}:$index") {
                                Card(
                                    shape = weaponCardShape(),
                                    colors = weaponCardColors(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(
                                            group.title,
                                            style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                                            fontWeight = FontWeight.Bold
                                        )
                                        group.options.forEach { option ->
                                            Surface(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = weaponMediaShape(),
                                                color = MaterialTheme.colorScheme.surfaceContainer
                                            ) {
                                                Column(
                                                    Modifier.padding(14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            option.title,
                                                            style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                                                            fontWeight = FontWeight.SemiBold,
                                                            modifier = Modifier.align(Alignment.CenterVertically)
                                                        )
                                                        option.energyCost?.let { cost ->
                                                            Surface(
                                                                shape = AppShapes.capsule,
                                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                modifier = Modifier.align(Alignment.CenterVertically)
                                                            ) {
                                                                Text(
                                                                    texts.getString(R.string.combat_energy, cost),
                                                                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Text(
                                                        option.changes,
                                                        style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                item("bottom_nav_spacer") { Spacer(Modifier.navigationBarsPadding()) }
            }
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

@Composable
internal fun WeaponDetailAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = weaponMediaShape()
    ) {
        Icon(icon, null, Modifier.size(AppSizes.iconSmall))
        Spacer(Modifier.width(AppSpacing.itemGap))
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

// ────────────────────────────────────────────
//  头部卡片
// ────────────────────────────────────────────

@Composable
private fun WeaponHeaderCard(
    detail: WeaponDetail,
    onPreviewImage: (PreviewImage) -> Unit,
    onOpenCharacter: ((String) -> Unit)?,
    canOpenCharacter: (String) -> Boolean,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    images: List<WeaponDisplayImage>,
    imageIndex: MutableIntState,
    isCurrentImageIndex: () -> Boolean,
    mainImageUrl: String?,
    fallbackImageUrl: String?,
    loadedArtwork: MutableState<Painter?>,
    loadedOriginalUrl: MutableState<String?>
) {
    val texts = LocalResources.current
    val index = imageIndex.intValue
    val image = images.getOrNull(index)
    val visibleArtwork = loadedArtwork.value
    val previewUrl = loadedOriginalUrl.value.takeIf { visibleArtwork != null }
    val hasArtwork = images.isNotEmpty() || visibleArtwork != null || detail.mainImageFiles.isNotEmpty()
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(WeaponHeaderInset)) {
            // 武器图片（支持点击放大预览与失败占位；sharedElement 仅附着在图片上，避免拉伸缩放提示徽标）
            if (hasArtwork) {
                Box(
                    modifier = Modifier.weaponArtworkStage()
                        .let { mod ->
                            if (previewUrl != null) {
                                mod.clickable(onClickLabel = texts.getString(R.string.page_view), role = Role.Button) {
                                    onPreviewImage(PreviewImage(previewUrl, detail.name))
                                }
                            } else mod
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (visibleArtwork != null) {
                        WeaponArtworkImage(visibleArtwork, detail.name, sharedTransitionScope, animatedVisibilityScope)
                    } else {
                        Icon(
                            Icons.Outlined.GpsFixed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    if (image != null) {
                        key(imageIndex, index) {
                            LoadWeaponArtwork(image.url, onError = {
                                if (isCurrentImageIndex() && imageIndex.intValue == index) imageIndex.intValue++
                            }) { painter ->
                                if (isCurrentImageIndex() && imageIndex.intValue == index &&
                                    (image.url == mainImageUrl || loadedOriginalUrl.value == null)
                                ) {
                                    loadedArtwork.value = painter
                                    loadedOriginalUrl.value = image.url.takeIf { image.isOriginal }
                                }
                            }
                        }
                    }
                    // Show a thumbnail while the original decodes, including on a body memory hit.
                    if (visibleArtwork == null && fallbackImageUrl != null && image != null && image.url != fallbackImageUrl) {
                        key(imageIndex, fallbackImageUrl) {
                            LoadWeaponArtwork(fallbackImageUrl) { painter ->
                                if (isCurrentImageIndex() && loadedArtwork.value == null) loadedArtwork.value = painter
                            }
                        }
                    }
                    if (previewUrl != null) {
                        FrostedOverlayPill(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .clearAndSetSemantics {}
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.ZoomIn,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    texts.getString(R.string.page_view),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            val hasChips = detail.type.isNotBlank() || detail.fireMode.isNotBlank()
            if (hasChips) {
                if (hasArtwork) Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (detail.type.isNotBlank()) {
                        InfoChip(
                            detail.type, Icons.Outlined.Category,
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (detail.fireMode.isNotBlank()) {
                        InfoChip(
                            detail.fireMode, Icons.Outlined.FlashOn,
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
            if (detail.description.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(detail.description, style = MaterialTheme.typography.bodyLarge)
            }
            if (detail.obtainMethod.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(texts.getString(R.string.combat_how_to_obtain, detail.obtainMethod), style = MaterialTheme.typography.bodyMedium, color = AppTextColors.muted)
            }
            if (detail.users.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(texts.getString(R.string.combat_users), style = AppTextStyles.statLabel, color = AppTextColors.muted)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    detail.users.forEach { name ->
                        if (onOpenCharacter != null && canOpenCharacter(name)) {
                            AssistChip(
                                onClick = { onOpenCharacter(name) },
                                shape = AppShapes.capsule,
                                label = { Text(name) },
                                trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp)) }
                            )
                        } else {
                            Box(Modifier.align(Alignment.CenterVertically).padding(vertical = 2.dp)) {
                                InfoChip(name, Icons.Outlined.Person, MaterialTheme.colorScheme.surfaceContainerHigh,
                                    MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────
//  武器介绍
// ────────────────────────────────────────────

@Composable
private fun WeaponDescriptionCard(description: String, title: String = stringResource(R.string.combat_weapon_overview)) {
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(Icons.Outlined.Description, title)
            Spacer(Modifier.height(10.dp))
            Text(
                description,
                style = MaterialTheme.typography.bodyLarge.tacticalTabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ────────────────────────────────────────────
//  武器数据卡片
// ────────────────────────────────────────────

@Composable
private fun WeaponStatsCard(stats: List<Pair<String, String>>) {
    val texts = LocalResources.current
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            SectionTitle(Icons.Outlined.BarChart, texts.getString(R.string.combat_weapon_stats))
            WeaponSpecGrid(stats.map { [label, value] -> label to statValueWithUnit(label, value) })
        }
    }
}

private val BareStatNumber = Regex("""[0-9]+(?:\.[0-9]+)?""")

private fun statValueWithUnit(label: String, value: String): String {
    // The other base fields can be scores or free text; keep their published notation.
    val unit = when (label) {
        "射速", "移动端射速" -> "发/分"
        "弹匣容量", "移动端弹匣", "最大备弹数" -> "发"
        else -> return value
    }
    return if (BareStatNumber.matches(value)) "$value\u00A0$unit" else value
}

@Composable
internal fun WeaponSpecGrid(specs: List<Pair<String, String>>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Leave room for the longest base label (移动端后坐力控制) plus the tile insets.
        val readableWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = when {
            readableWidth >= 376.dp -> 3
            readableWidth >= 240.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
            specs.chunked(columns).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                ) {
                    row.forEach { [label, value] ->
                        TacticalSpecTile(label, value, Modifier.weight(1f).fillMaxHeight())
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun WeaponSupplementaryCard(
    title: String,
    sections: List<WeaponDataSection>,
    diagramCount: Int = 0,
    initiallyExpanded: Boolean = false,
    useSpecGrid: Boolean = false,
    diagrams: @Composable () -> Unit = {}
) {
    val texts = LocalResources.current
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    val itemCount = sections.sumOf { it.values.size } + diagramCount
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "weaponSuppChevron"
    )
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 整行可点击折叠头 + 条数胶囊，替代孤立文本按钮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(AppShapes.chip)
                    .clickable(role = Role.Button, onClickLabel = if (expanded) texts.getString(R.string.page_collapse) else texts.getString(R.string.combat_expand)) { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) texts.getString(R.string.page_expanded) else texts.getString(R.string.csv_collapsed) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                ) {
                    Box(Modifier.align(Alignment.CenterVertically)) { SectionTitle(Icons.Outlined.Info, title) }
                    Surface(
                        shape = AppShapes.capsule,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Text(
                            text = texts.getString(R.string.combat_items, itemCount),
                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation)
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(if (useSpecGrid) 14.dp else 10.dp)) {
                    diagrams()
                    if (useSpecGrid) {
                        val sharedNotices = sections.mapNotNull { it.notice.takeIf(String::isNotBlank) }.distinct()
                        sharedNotices.forEach { notice ->
                            Surface(
                                shape = smoothCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    notice,
                                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                        sections.forEach { section ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    Text(
                                        section.title,
                                        style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                val isProseBlock = section.title == "参考公式" || section.values.any { it.value.length > 24 }
                                if (isProseBlock) {
                                    section.values.forEach { stat ->
                                        Surface(
                                            shape = smoothCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    stat.label,
                                                    style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    stat.value,
                                                    style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    WeaponSpecGrid(section.values.map { it.label to it.value })
                                }
                            }
                        }
                    } else {
                        sections.forEach { section ->
                            Text(section.title, style = MaterialTheme.typography.titleSmall.tacticalTabular(), fontWeight = FontWeight.SemiBold)
                            if (section.notice.isNotBlank()) {
                                Surface(
                                    shape = smoothCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Text(
                                        section.notice,
                                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            section.values.forEach { stat ->
                                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                    Text(stat.label, style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(stat.value, style = MaterialTheme.typography.bodyMedium.tacticalTabular())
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
private fun WeaponDiagramPreview(diagram: WeaponDiagram, onPreview: (PreviewImage) -> Unit) {
    val texts = LocalResources.current
    var failed by remember(diagram.previewUrl) { mutableStateOf(false) }
    Surface(
        onClick = { onPreview(PreviewImage(diagram.previewUrl, texts.getString(R.string.combat_png_preview, diagram.title))) },
        shape = weaponMediaShape(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(diagram.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (!failed) {
                AsyncImage(
                    model = diagram.previewUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    onError = { failed = true },
                    modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).aspectRatio(diagram.aspectRatio)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Outlined.ZoomIn, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    if (failed) texts.getString(R.string.combat_open_png_preview) else texts.getString(R.string.combat_enlarge_png_preview),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

// ────────────────────────────────────────────
//  伤害表卡片
// ────────────────────────────────────────────

@Composable
private fun WeaponDamageCard(
    weaponName: String,
    distanceRows: List<WeaponDetailApi.DamageRow>,
    multipliers: Map<String, List<Pair<String, String>>>
) {
    val texts = LocalResources.current
    var selectedPlatform by rememberSaveable(weaponName) { mutableStateOf("PC") }
    val groupedTables = remember(distanceRows) {
        distanceRows.groupBy { row ->
            if (row.distance.startsWith("移动端·")) "移动端" else "PC"
        }
    }
    val platforms = multipliers.keys.filter { it in groupedTables || multipliers[it].orEmpty().isNotEmpty() }
    val effectivePlatform = selectedPlatform.takeIf { it in platforms } ?: platforms.first()

    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.large, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                Box(Modifier.align(Alignment.CenterVertically).semantics(mergeDescendants = true) { heading() }) {
                    SectionTitle(Icons.Outlined.GpsFixed, texts.getString(R.string.combat_weapon_damage))
                }
                if (platforms.size > 1) {
                    FlowRow(
                        Modifier.align(Alignment.CenterVertically),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                    ) {
                        platforms.forEach { platform ->
                            FilterChip(
                                selected = effectivePlatform == platform,
                                onClick = { selectedPlatform = platform },
                                label = { Text(platform) },
                                shape = AppShapes.capsule,
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            )
                        }
                    }
                } else if (effectivePlatform == "移动端") {
                    Text(
                        effectivePlatform, modifier = Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val rows = groupedTables[effectivePlatform].orEmpty()
            if (rows.isNotEmpty()) WeaponDistanceTable(rows)

            val specs = multipliers[effectivePlatform].orEmpty()
            if (specs.isNotEmpty()) WeaponSpecGrid(specs)
        }
    }
}

private fun WeaponDamageCoefficients.displayValues(): List<Pair<String, String>> = buildList {
    if (!baseDamage.isMissingDamage()) add("基础伤害" to baseDamage)
    listOf("头部倍率" to head, "上肢倍率" to upper, "下肢倍率" to lower).forEach { [label, value] ->
        if (!value.isMissingDamage()) add(label to if (BareStatNumber.matches(value)) "×$value" else value)
    }
}

@Composable
private fun WeaponDistanceTable(rows: List<WeaponDetailApi.DamageRow>) {
    val texts = LocalResources.current
    val pelletOnly = rows.all { it.upper.isBlank() && it.lower.isBlank() }
    val labels = if (pelletOnly) listOf(texts.getString(R.string.combat_total_pellet_damage)) else listOf(texts.getString(R.string.combat_head), texts.getString(R.string.combat_upper), texts.getString(R.string.combat_lower))
    val [chargedRows, normalRows] = remember(rows) { rows.partition { "蓄力" in it.distance } }
    val hasCharged = chargedRows.isNotEmpty()
    val groupedCharged = normalRows.isNotEmpty() && hasCharged
    val colors = MaterialTheme.colorScheme
    val headingStyle = MaterialTheme.typography.labelMedium

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val readableWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columnThreshold = when {
            pelletOnly -> 190.dp
            hasCharged -> 260.dp
            else -> 240.dp
        }
        val useColumns = readableWidth >= columnThreshold
        TacticalSpecTileFrame(Modifier.fillMaxWidth(), highlighted = false) {
            if (useColumns) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = AppSpacing.xSmall),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                ) {
                    Text(texts.getString(R.string.combat_range), Modifier.weight(1.25f), style = headingStyle, color = colors.onSurfaceVariant)
                    labels.forEach { label ->
                        Text(label, Modifier.weight(1f), style = headingStyle, color = colors.onSurfaceVariant, textAlign = TextAlign.End)
                    }
                }
            }
            if (groupedCharged) {
                normalRows.forEachIndexed { index, row ->
                    if (useColumns || index > 0) HorizontalDivider(color = TacticalStyle.dividerColor())
                    WeaponDistanceRow(row, labels, pelletOnly, useColumns, isCharged = false, stripCharged = false)
                }
                HorizontalDivider(color = TacticalStyle.dividerColor())
                TacticalBadge(texts.getString(R.string.combat_charged), modifier = Modifier.padding(top = AppSpacing.xSmall, bottom = AppSpacing.tiny))
                chargedRows.forEach { row ->
                    WeaponDistanceRow(row, labels, pelletOnly, useColumns, isCharged = true, stripCharged = true)
                }
            } else {
                rows.forEachIndexed { index, row ->
                    val isCharged = "蓄力" in row.distance
                    if ((useColumns && index == 0) || (!isCharged && index > 0)) {
                        HorizontalDivider(color = TacticalStyle.dividerColor())
                    }
                    WeaponDistanceRow(row, labels, pelletOnly, useColumns, isCharged = isCharged, stripCharged = false)
                }
            }
        }
    }
}

@Composable
private fun WeaponDistanceRow(
    row: WeaponDetailApi.DamageRow,
    labels: List<String>,
    pelletOnly: Boolean,
    useColumns: Boolean,
    isCharged: Boolean,
    stripCharged: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val headingStyle = MaterialTheme.typography.labelMedium
    val valueStyle = MaterialTheme.typography.bodyMedium.tacticalTabular()
    val values = if (pelletOnly) listOf(row.head) else listOf(row.head, row.upper, row.lower)
    val distanceLabel = damageDistance(row.distance, stripCharged = stripCharged)
    val rowModifier = if (isCharged) {
        Modifier.fillMaxWidth()
            .background(colors.surfaceContainerHigh, TacticalStyle.tileShape)
            .padding(horizontal = 8.dp, vertical = AppSpacing.small)
    } else {
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = AppSpacing.small)
    }
    if (useColumns) {
        Row(rowModifier, horizontalArrangement = Arrangement.spacedBy(AppSpacing.xSmall), verticalAlignment = Alignment.CenterVertically) {
            Text(distanceLabel, Modifier.weight(1.25f), style = valueStyle, fontWeight = FontWeight.SemiBold)
            values.forEach { value ->
                Text(
                    value.ifDamageMissing(), Modifier.weight(1f), style = valueStyle, textAlign = TextAlign.End,
                    color = if (value.isMissingDamage()) colors.onSurfaceVariant else colors.onSurface
                )
            }
        }
    } else {
        Column(rowModifier, verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
            Text(distanceLabel, style = valueStyle, fontWeight = FontWeight.SemiBold)
            labels.zip(values).forEach { [label, value] ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                    Text(label, Modifier.weight(1f), style = headingStyle, color = colors.onSurfaceVariant)
                    Text(
                        value.ifDamageMissing(), Modifier.weight(1f), style = valueStyle, textAlign = TextAlign.End,
                        color = if (value.isMissingDamage()) colors.onSurfaceVariant else colors.onSurface
                    )
                }
            }
        }
    }
}

private fun damageDistance(distance: String, stripCharged: Boolean = false): String = distance
    .removePrefix("移动端·")
    .let { if (stripCharged) it.removeSuffix("·蓄力") else it.replace("·蓄力", " 蓄力") }
    .replace("米", "\u2060米")

private fun String.isMissingDamage(): Boolean = isBlank() || trim() in listOf("-", "—", "–", "未公布")

private fun String.ifDamageMissing(): String = if (isMissingDamage()) "未公布" else this

private data class SimpleDamageDisplayRow(
    val sectionTitle: String,
    val groupTitle: String?,
    val actionTitle: String,
    val value: String
)

@Composable
private fun WeaponSimpleDamageCard(simpleRows: List<WeaponDetailApi.DamageRow>) {
    val texts = LocalResources.current
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(Icons.Outlined.Info, texts.getString(R.string.combat_other_damage_and_notes))
            Spacer(Modifier.height(12.dp))

            val parsedRows = simpleRows.map { row -> parseSimpleDamageRow(row) }
            var lastSectionTitle: String? = null
            var lastGroupTitle: String? = null

            parsedRows.forEachIndexed { index, row ->
                if (row.sectionTitle != lastSectionTitle) {
                    if (index > 0) Spacer(Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = AppShapes.capsule
                    ) {
                        Text(
                            text = row.sectionTitle,
                            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    lastSectionTitle = row.sectionTitle
                    lastGroupTitle = null
                }

                if (row.groupTitle != null && row.groupTitle != lastGroupTitle) {
                    Text(
                        text = row.groupTitle,
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                    )
                    lastGroupTitle = row.groupTitle
                }

                if (row.actionTitle == "补充" || row.value.length > 20) {
                    Surface(
                        shape = weaponMediaShape(),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(row.actionTitle, style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(AppSpacing.xSmall))
                            Text(row.value, style = MaterialTheme.typography.bodyMedium.tacticalTabular())
                        }
                    }
                } else {
                    TacticalSpecTileFrame(Modifier.fillMaxWidth(), highlighted = false) {
                        Text(row.actionTitle, style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(row.value.ifDamageMissing(), style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                            fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

private fun parseSimpleDamageRow(row: WeaponDetailApi.DamageRow): SimpleDamageDisplayRow {
    val parts = row.distance.split('·').map { it.trim() }.filter { it.isNotBlank() }
    return when {
        parts.size >= 3 -> SimpleDamageDisplayRow(
            sectionTitle = normalizeSimpleSectionTitle(parts[0]),
            groupTitle = parts[1],
            actionTitle = parts.drop(2).joinToString(", "),
            value = row.head
        )

        parts.size == 2 -> SimpleDamageDisplayRow(
            sectionTitle = normalizeSimpleSectionTitle(parts[0]),
            groupTitle = null,
            actionTitle = parts[1],
            value = row.head
        )

        else -> SimpleDamageDisplayRow(
            sectionTitle = "数据",
            groupTitle = null,
            actionTitle = row.distance,
            value = row.head
        )
    }
}

private fun normalizeSimpleSectionTitle(title: String): String {
    return when {
        title == "移动端" -> "移动端"
        title.startsWith("移动端") -> title
        else -> title
    }
}

// ────────────────────────────────────────────
//  子页面导航
// ────────────────────────────────────────────

@Composable
private fun WeaponSubPagesCard(
    subPages: List<WeaponDetailApi.SubPage>,
    onOpenWikiUrl: (String) -> Unit
) {
    val texts = LocalResources.current
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(Icons.AutoMirrored.Outlined.Article, texts.getString(R.string.page_more))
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
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val icon = when {
                            page.displayName.contains("武器") -> Icons.Outlined.GpsFixed
                            page.displayName.contains("语音") -> Icons.Outlined.RecordVoiceOver
                            page.displayName.contains("画廊") -> Icons.Outlined.PhotoLibrary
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
                                    null,
                                    Modifier.size(18.dp)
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
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────
//  冷却时间卡片（战术道具）
// ────────────────────────────────────────────

@Composable
private fun WeaponCooldownCard(cooldowns: Map<String, Int>) {
    val texts = LocalResources.current
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            SectionTitle(Icons.Outlined.Timer, texts.getString(R.string.combat_cooldown))
            TacticalSpecTileFrame(Modifier.fillMaxWidth(), highlighted = false) {
                cooldowns.entries.forEachIndexed { index, [mode, seconds] ->
                    if (index > 0) HorizontalDivider(color = TacticalStyle.dividerColor())
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = AppSpacing.small),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(mode, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.tacticalTabular())
                        Text(texts.getString(R.string.combat_s, seconds), style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                            fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WeaponDetailSkeleton(
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    weaponName: String = "",
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    loadedArtwork: MutableState<Painter?> = remember(weaponName) { mutableStateOf(null) }
) = ShimmerGroup {
    val texts = LocalResources.current
    val cardShape = weaponCardShape()
    val cardColors = weaponCardColors()
    val stageShape = weaponMediaShape()
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val descriptionLine = with(density) { typography.bodyLarge.lineHeight.toDp() }
    val sectionLine = with(density) { typography.titleMedium.lineHeight.toDp() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .clearAndSetSemantics { contentDescription = texts.getString(R.string.combat_loading_weapon_details) }
    ) {
        WeaponSectionTabs(listOf(WeaponSection.OVERVIEW), WeaponSection.OVERVIEW)
        Box(Modifier.padding(start = WeaponDetailSidePadding, end = WeaponDetailSidePadding, top = WeaponDetailTopPadding)) {
            Card(shape = cardShape, colors = cardColors, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(WeaponHeaderInset)) {
                    Box(
                        modifier = Modifier.weaponArtworkStage(),
                        contentAlignment = Alignment.Center
                    ) {
                        val artwork = loadedArtwork.value
                        if (artwork != null) {
                            WeaponArtworkImage(artwork, weaponName, sharedTransitionScope, animatedVisibilityScope)
                        } else {
                            ShimmerBox(
                                modifier = Modifier.fillMaxSize(),
                                shape = stageShape
                            )
                            if (imageUrl != null) {
                                key(imageUrl) {
                                    LoadWeaponArtwork(imageUrl) { painter ->
                                        if (loadedArtwork.value == null) loadedArtwork.value = painter
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    SkeletonChipRow(count = 2)
                    Spacer(Modifier.height(12.dp))
                    SkeletonTextLine(widthFraction = 0.9f, height = descriptionLine)
                    Spacer(Modifier.height(4.dp))
                    SkeletonTextLine(widthFraction = 0.62f, height = descriptionLine)
                }
            }
        }
        // Overview initially shows the published mechanics, not the off-screen data table.
        Box(Modifier.padding(start = WeaponDetailSidePadding, end = WeaponDetailSidePadding, top = 14.dp)) {
            Card(shape = cardShape, colors = cardColors, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)
                    ) {
                        ShimmerBox(Modifier.size(AppSizes.iconMedium + AppSpacing.medium * 2), AppShapes.sectionIcon)
                        SkeletonTextLine(widthFraction = 0.5f, height = sectionLine)
                    }
                    repeat(2) { SkeletonTextLine(widthFraction = 0.8f, height = descriptionLine) }
                }
            }
        }
    }
}

