package com.nekolaska.calabiyau.feature.wiki.map

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.R
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nekolaska.calabiyau.core.wiki.ARTWORK_TRANSITION_MS
import com.nekolaska.calabiyau.core.wiki.LocalSharedArtwork
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.FrostedOverlayPill
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonChipRow
import com.nekolaska.calabiyau.core.ui.SkeletonSectionTitle
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.ui.WikiContentSheet
import com.nekolaska.calabiyau.feature.wiki.game.fieldGuideContent
import com.nekolaska.calabiyau.feature.wiki.map.api.MapDetailApi
import com.nekolaska.calabiyau.feature.wiki.map.model.MapDetail
import com.nekolaska.calabiyau.feature.wiki.map.model.RIFT_MAP
import com.nekolaska.calabiyau.feature.wiki.map.model.RIFT_WIDGET_URL
import com.nekolaska.calabiyau.feature.wiki.map.model.UpdateEntry
import util.wikiPathEncode

// ════════════════════════════════════════════════════════
//  地图详情页 —— 原生客户端版 (MD3 Expressive)
// ════════════════════════════════════════════════════════

private val HeaderCardPadding = 16.dp
private val HeaderCardVerticalPadding = 10.dp
private val MapCardRadius = 22.dp
private val MapMediaRadius = 18.dp

@Composable
private fun mapCardShape() = smoothCornerShape(MapCardRadius)

@Composable
private fun mapMediaShape() = smoothCornerShape(MapMediaRadius)

@Composable
private fun mapCardColors() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
)

@Composable
fun MapDetailScreen(
    mapName: String,
    mapImageUrl: String? = null,
    source: String = "list",
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    isActive: () -> Boolean = { true }
) {
    val strings = LocalResources.current
    val sharedElementKey = remember(source, mapName) {
        if (source == "home") "home-map-image-$mapName" else "list-map-image-$mapName"
    }
    val state = rememberLoadState<MapDetail?>(
        null,
        key = mapName
    ) { force ->
        MapDetailApi.fetchMapDetail(mapName, force)
    }
    val wikiUrl = remember(mapName) {
        "https://wiki.biligame.com/klbq/${mapName.wikiPathEncode()}"
    }

    Scaffold(
        topBar = {
            WikiPageTopBar(
                title = gameName(mapName),
                originalDescription = strings.getString(R.string.page_browser),
                onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) },
                wikiUrl = wikiUrl,
                onOpenWikiUrl = onOpenWikiUrl
            )
        }
    ) { innerPadding ->
        var previewImage by remember { mutableStateOf<PreviewImage?>(null) }
        var chapterName by rememberSaveable(mapName) { mutableStateOf<String?>(null) }
        val chapterStates = rememberSaveableStateHolder()
        val cardShape = mapCardShape()
        Column(
            Modifier
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            // 图片 sharedElement 提到 ApiResourceContent 外，loading/content 切换不影响过渡
            val imageUrl = mapImageUrl ?: state.data?.overviewImageUrl ?: state.data?.terrainMapUrl
            val sharedImageModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                with(sharedTransitionScope) {
                    Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(key = sharedElementKey),
                        animatedVisibilityScope = animatedVisibilityScope,
                        boundsTransform = { _, _ -> tween(ARTWORK_TRANSITION_MS) },
                        clipInOverlayDuringTransition = remember(sharedTransitionScope, cardShape) {
                            OverlayClip(cardShape)
                        }
                    )
                }
            } else Modifier
            Card(
                onClick = {
                    if (imageUrl != null) previewImage = PreviewImage(imageUrl, mapName)
                },
                shape = cardShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HeaderCardPadding, vertical = HeaderCardVerticalPadding),
                colors = mapCardColors()
            ) {
                if (imageUrl != null) {
                    val context = LocalContext.current
                    val artwork = LocalSharedArtwork.current
                    val request = remember(context, artwork, imageUrl) {
                        ImageRequest.Builder(context).data(imageUrl).apply {
                            artwork?.get(imageUrl)?.let { placeholderMemoryCacheKey(it).crossfade(false) }
                        }.build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = gameName(mapName),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .then(sharedImageModifier)
                            .clip(cardShape)
                    )
                } else if (state.isLoading) {
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f),
                        shape = cardShape
                    )
                } else {
                    Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
                        Text(
                            strings.getString(R.string.page_map_image),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (mapName == RIFT_MAP) {
                FilledTonalButton(onClick = { onOpenWikiUrl(RIFT_WIDGET_URL) },
                    modifier = Modifier.padding(horizontal = HeaderCardPadding).heightIn(min = 48.dp), shape = AppShapes.compactCard) {
                    Icon(Icons.Outlined.Map, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.getString(R.string.extract_widget), Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                }
            }

            // 文字/数据部分由 ApiResourceContent 控制
            ApiResourceContent(
                state = state,
                modifier = Modifier.fillMaxWidth(),
                isDataEmpty = { it == null },
                loading = { mod ->
                    MapDetailBodySkeleton(modifier = mod)
                }
            ) { detail ->
                MapDetailBody(
                    detail = detail ?: return@ApiResourceContent,
                    onChapter = { if (isActive()) chapterName = it },
                    onPreviewImage = { url, title -> previewImage = PreviewImage(url, title) }
                )
            }
        }

        if (isActive()) state.data?.chapters?.firstOrNull { it.title == chapterName }?.let { chapter ->
            chapterStates.SaveableStateProvider(chapter.title) {
                WikiContentSheet(onDismiss = { if (isActive() && chapterName == chapter.title) chapterName = null }) {
                    item("title") { Text(chapter.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall) }
                    fieldGuideContent(chapter, onOpenWikiUrl)
                }
            }
        }

        previewImage?.let { image ->
            ImagePreviewDialog(
                model = image.url,
                contentDescription = image.title,
                onDismiss = { previewImage = null }
            )
        }
    }
}

@Composable
private fun MapDetailBody(
    detail: MapDetail,
    onChapter: (String) -> Unit,
    onPreviewImage: (url: String, title: String) -> Unit
) {
    val strings = LocalResources.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HeaderCardPadding, vertical = HeaderCardVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val mapTitle = gameName(detail.name)
        // ── 标题 + 简介 ──
        Card(
            shape = mapCardShape(),
            modifier = Modifier.fillMaxWidth(),
            colors = mapCardColors()
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    mapTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                if (detail.description.isNotBlank()) {
                    Text(
                        detail.description,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ── 支持模式 + 平台 ──
        MapInfoCard(detail)

        if (detail.chapters.isNotEmpty()) Card(shape = mapCardShape(), colors = mapCardColors(), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle(Icons.Outlined.Map, strings.getString(R.string.page_map_resources))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    detail.chapters.forEach { chapter ->
                        FilledTonalButton(onClick = { onChapter(chapter.title) }, shape = AppShapes.compactCard) { Text(chapter.title) }
                    }
                }
            }
        }

        // ── 地形图 ──
        if (detail.terrainMapUrl != null) {
            MapTerrainCard(
                terrainMapUrl = detail.terrainMapUrl,
                onPreview = { onPreviewImage(detail.terrainMapUrl, strings.getString(R.string.page_map_preview, mapTitle)) }
            )
        }

        // ── 地图概览（横向滚动图片） ──
        if (detail.galleryUrls.isNotEmpty()) {
            MapGalleryCard(
                galleryUrls = detail.galleryUrls,
                onPreview = { url -> onPreviewImage(url, strings.getString(R.string.page_map_overview, mapTitle)) }
            )
        }

        // ── 更新改动历史 ──
        if (detail.updateHistory.isNotEmpty()) {
            MapUpdateHistoryCard(detail.updateHistory)
        }

        Spacer(Modifier.height(24.dp))
    }
}

// ────────────────────────────────────────────
//  信息卡片（支持模式 + 平台）
// ────────────────────────────────────────────

@Composable
private fun MapInfoCard(detail: MapDetail) {
    val strings = LocalResources.current
    Card(
        shape = mapCardShape(),
        modifier = Modifier.fillMaxWidth(),
        colors = mapCardColors()
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionTitle(Icons.Outlined.Info, strings.getString(R.string.page_map_info))

            // 支持模式
            if (detail.supportedModes.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        strings.getString(R.string.page_map_modes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        detail.supportedModes.split("、", "，", ",").forEach { mode ->
                            val trimmed = mode.trim()
                            if (trimmed.isNotBlank()) {
                                Surface(
                                    shape = AppShapes.capsule,
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        gameName(trimmed),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 上线平台
            if (detail.platforms.isNotBlank()) {
                if (detail.supportedModes.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        strings.getString(R.string.page_platforms),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        detail.platforms.split("、", "，", ",").forEach { platform ->
                            val trimmed = platform.trim()
                            if (trimmed.isNotBlank()) {
                                Surface(
                                    shape = AppShapes.capsule,
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        gameName(trimmed),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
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

// ────────────────────────────────────────────
//  地形图卡片
// ────────────────────────────────────────────

@Composable
private fun MapTerrainCard(terrainMapUrl: String, onPreview: () -> Unit) {
    val strings = LocalResources.current
    val mediaShape = mapMediaShape()
    Card(
        shape = mapCardShape(),
        modifier = Modifier.fillMaxWidth(),
        colors = mapCardColors()
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionTitle(Icons.Outlined.Layers, strings.getString(R.string.page_terrain))
            Surface(
                onClick = onPreview,
                shape = mediaShape,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Box(Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = terrainMapUrl,
                        contentDescription = strings.getString(R.string.page_terrain),
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(mediaShape)
                    )
                    FrostedOverlayPill(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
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
                                strings.getString(R.string.page_zoom),
                                style = MaterialTheme.typography.labelSmall,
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
//  地图概览（横向滚动图片）
// ────────────────────────────────────────────

@Composable
private fun MapGalleryCard(galleryUrls: List<String>, onPreview: (String) -> Unit) {
    val strings = LocalResources.current
    val mediaShape = mapMediaShape()
    Card(
        shape = mapCardShape(),
        modifier = Modifier.fillMaxWidth(),
        colors = mapCardColors()
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionTitle(Icons.Outlined.PhotoLibrary, strings.getString(R.string.page_map_gallery))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val itemWidth = minOf(280.dp, maxWidth * 0.88f)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(galleryUrls, key = { it }) { url ->
                        Surface(
                            shape = mediaShape,
                            onClick = { onPreview(url) },
                            modifier = Modifier.width(itemWidth),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            AsyncImage(
                                model = url,
                                contentDescription = strings.getString(R.string.page_map_gallery),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                            )
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun MapUpdateHistoryCard(updateHistory: List<UpdateEntry>) {
    val strings = LocalResources.current
    var expanded by remember { mutableStateOf(false) }
    val visibleHistory = if (expanded) updateHistory else updateHistory.take(3)
    val bulletTopPadding = with(LocalDensity.current) {
        ((MaterialTheme.typography.bodySmall.lineHeight.toDp() - 5.dp) / 2).coerceAtLeast(0.dp)
    }

    Card(
        shape = mapCardShape(),
        modifier = Modifier.fillMaxWidth(),
        colors = mapCardColors()
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionTitle(Icons.Outlined.Update, strings.getString(R.string.page_history))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visibleHistory.forEach { entry ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = AppShapes.capsule
                        ) {
                            Text(
                                text = entry.date,
                                style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }

                        entry.changes.forEach { change ->
                            Row(Modifier.padding(start = 4.dp, top = 2.dp), verticalAlignment = Alignment.Top) {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 8.dp, top = bulletTopPadding)
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                                Text(
                                    text = change,
                                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            if (updateHistory.size > 3) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    shape = AppShapes.capsule
                ) {
                    Text(
                        if (expanded) strings.getString(R.string.page_collapse) else strings.getString(R.string.page_updates, updateHistory.size),
                        style = MaterialTheme.typography.labelLarge.tacticalTabular()
                    )
                }
            }
        }
    }
}

@Composable
private fun MapDetailBodySkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val cardShape = mapCardShape()
    val cardColors = mapCardColors()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HeaderCardPadding, vertical = HeaderCardVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 标题 + 简介 shimmer
        Card(shape = cardShape, modifier = Modifier.fillMaxWidth(), colors = cardColors) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ShimmerBox(Modifier.width(160.dp).height(34.dp))
                ShimmerBox(Modifier.fillMaxWidth().height(48.dp), shape = smoothCornerShape(10.dp))
            }
        }

        // 地图信息卡片骨架
        Card(shape = cardShape, modifier = Modifier.fillMaxWidth(), colors = cardColors) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SkeletonSectionTitle()
                SkeletonChipRow(count = 4)
            }
        }

        // 地形图卡片骨架
        Card(shape = cardShape, modifier = Modifier.fillMaxWidth(), colors = cardColors) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SkeletonSectionTitle()
                ShimmerBox(
                    Modifier.fillMaxWidth().height(200.dp),
                    shape = mapMediaShape()
                )
            }
        }
    }
}


