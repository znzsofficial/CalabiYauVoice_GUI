package com.nekolaska.calabiyau.feature.download

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.EmptyState
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.ZoomableImage
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import kotlinx.coroutines.launch
import portrait.CharacterPortraitCatalog
import portrait.PortraitCostume

private val PortraitFrameRadius = 18.dp
private val CostumeStageRadius = 22.dp
private const val PortraitArtworkScrimAlpha = 0.76f

@Composable
fun PortraitGrid(
    characters: List<String>,
    characterAvatars: Map<String, String>,
    hasSearched: Boolean,
    bottomContentPadding: Dp = AppSpacing.screen,
    favorites: Set<String> = emptySet(),
    onToggleFavorite: (String) -> Unit = {},
    onSelectCharacter: (String) -> Unit
) {
    val strings = LocalResources.current
    if (characters.isEmpty()) {
        Box(Modifier.padding(bottom = bottomContentPadding)) {
            EmptyState(
                icon = Icons.Outlined.Image,
                message = if (hasSearched) strings.getString(R.string.ui_no_matching_agents) else strings.getString(R.string.ui_search_for_agent_artwork)
            )
        }
        return
    }

    val sorted = remember(characters, favorites) {
        characters.sortedByDescending { it in favorites }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minTileWidth = 112.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val horizontalCards = maxWidth < AppSpacing.screen * 2 + minTileWidth * 2 + AppSpacing.large
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minTileWidth),
            contentPadding = PaddingValues(
                start = AppSpacing.screen, end = AppSpacing.screen,
                top = AppSpacing.itemGap, bottom = bottomContentPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            items(sorted, key = { it }) { name ->
                PortraitTile(
                    name = name,
                    avatarUrl = characterAvatars[name],
                    favorite = name in favorites,
                    horizontal = horizontalCards,
                    onToggleFavorite = { onToggleFavorite(name) },
                    onOpen = { onSelectCharacter(name) }
                )
            }
        }
    }
}

@Composable
private fun PortraitTile(
    name: String,
    avatarUrl: String?,
    favorite: Boolean,
    horizontal: Boolean,
    onToggleFavorite: () -> Unit,
    onOpen: () -> Unit
) {
    val strings = LocalResources.current
    val shape = smoothCornerShape(PortraitFrameRadius)
    val titleStyle = MaterialTheme.typography.titleSmall
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = strings.getString(R.string.ui_view_artwork), onClick = onOpen),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        if (horizontal) {
            Row(
                Modifier.fillMaxWidth().padding(AppSpacing.itemGap),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PortraitAvatar(
                    avatarUrl,
                    smoothCornerShape(PortraitFrameRadius - AppSpacing.itemGap),
                    Modifier.fillMaxWidth(0.31f).aspectRatio(1f)
                )
                Text(gameName(name), modifier = Modifier.weight(1f), style = titleStyle)
                PortraitFavorite(name, favorite, onToggleFavorite)
            }
        } else {
            val captionHeight = with(LocalDensity.current) { titleStyle.lineHeight.toDp() * 2 }
            Column(Modifier.fillMaxWidth().padding(AppSpacing.small)) {
                Box {
                    PortraitAvatar(avatarUrl, AppShapes.chip, Modifier.fillMaxWidth().aspectRatio(1f))
                    PortraitFavorite(name, favorite, onToggleFavorite, Modifier.align(Alignment.TopEnd), overArtwork = true)
                }
                Box(
                    Modifier.fillMaxWidth().padding(AppSpacing.xSmall).heightIn(min = captionHeight),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        gameName(name),
                        style = titleStyle,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PortraitAvatar(avatarUrl: String?, shape: Shape, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.clip(shape).background(colors.surfaceContainer), contentAlignment = Alignment.Center) {
        val url = avatarUrl?.takeIf { it.isNotBlank() }
        var loaded by remember(url) { mutableStateOf(false) }
        if (!loaded) {
            Icon(Icons.Outlined.Image, contentDescription = null, tint = colors.onSurfaceVariant)
        }
        if (url != null) {
            val context = LocalContext.current
            val request = remember(context, url) { ImageRequest.Builder(context).data(url).crossfade(true).build() }
            AsyncImage(
                model = request,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { loaded = false }
            )
        }
    }
}

@Composable
private fun PortraitFavorite(
    name: String,
    favorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    overArtwork: Boolean = false
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Icon(
            if (favorite) Icons.Default.Star else Icons.Outlined.StarBorder,
            contentDescription = if (favorite) strings.getString(R.string.ui_unfavorite, name) else strings.getString(R.string.ui_favorite, name),
            tint = when {
                overArtwork -> Color.White
                favorite -> colors.primary
                else -> colors.onSurfaceVariant
            },
            modifier = Modifier
                .background(
                    if (overArtwork) colors.scrim.copy(alpha = PortraitArtworkScrimAlpha) else Color.Transparent,
                    AppShapes.capsule
                )
                .padding(AppSpacing.medium)
                .size(20.dp)
        )
    }
}

@Composable
fun PortraitDetailContent(
    characterName: String,
    catalog: CharacterPortraitCatalog?,
    isLoading: Boolean,
    selectedCostume: PortraitCostume?,
    isDownloading: Boolean,
    onSelectCostume: (PortraitCostume) -> Unit,
    onDownload: (PortraitCostume) -> Unit
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.9f),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
    ) {
        Text(
            text = characterName,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall)
        )

        if (isLoading) {
            ShimmerGroup {
                ShimmerBox(
                    Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap)
                        .size(width = 112.dp, height = 32.dp)
                        .semantics { contentDescription = strings.getString(R.string.ui_loading_artwork) },
                    shape = AppShapes.chip
                )
                ShimmerBox(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = AppSpacing.screen),
                    shape = smoothCornerShape(CostumeStageRadius)
                )
                PortraitDownloadAction(enabled = false, onClick = {})
            }
            return
        }

        val costumes = catalog?.takeIf { it.characterName == characterName }?.costumes.orEmpty()
        if (costumes.isEmpty()) {
            EmptyState(icon = Icons.Outlined.HideImage, message = strings.getString(R.string.ui_no_artwork_available))
            return
        }

        key(characterName, costumes) {
            val coroutineScope = rememberCoroutineScope()
            val initialPage = remember(costumes) {
                costumes.indexOfFirst { it.key == selectedCostume?.key }.coerceAtLeast(0)
            }
            val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { costumes.size })
            val selectCostume by rememberUpdatedState(onSelectCostume)
            // Mid-swipe pages are previews. Only commit selection once a page has settled.
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }.collect { index ->
                    costumes.getOrNull(index)?.let(selectCostume)
                }
            }

            val currentPage = pagerState.currentPage.coerceIn(costumes.indices)
            SecondaryScrollableTabRow(
                selectedTabIndex = currentPage,
                edgePadding = AppSpacing.screen,
                divider = {},
                containerColor = Color.Transparent,
                indicator = {
                    TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(currentPage), color = colors.primary)
                }
            ) {
                costumes.forEachIndexed { index, costume ->
                    Tab(
                        selected = currentPage == index,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(index) } },
                        text = { Text(costume.name) },
                        selectedContentColor = colors.primary,
                        unselectedContentColor = colors.onSurfaceVariant
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                key = { costumes[it].key },
                overscrollEffect = null,
                modifier = Modifier.weight(1f)
            ) { page ->
                Box(Modifier.fillMaxSize().padding(horizontal = AppSpacing.screen)) {
                    CostumeCard(costume = costumes[page])
                }
            }

            val downloadCostume = costumes.getOrNull(pagerState.settledPage)?.takeIf {
                it === selectedCostume && it.hasPortraitAssets()
            }
            PortraitDownloadAction(
                enabled = downloadCostume != null && !isDownloading && !pagerState.isScrollInProgress,
                onClick = {
                    if (downloadCostume != null && !pagerState.isScrollInProgress &&
                        costumes.getOrNull(pagerState.settledPage) === downloadCostume
                    ) onDownload(downloadCostume)
                }
            )
        }
    }
}

private fun PortraitCostume.hasPortraitAssets(): Boolean =
    illustration != null || frontPreview != null || backPreview != null || extraAssets.isNotEmpty()

@Composable
private fun PortraitDownloadAction(enabled: Boolean, onClick: () -> Unit) {
    val strings = LocalResources.current
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = TacticalStyle.dividerColor())
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            shape = AppShapes.capsule,
            modifier = Modifier
                .align(Alignment.End)
                .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap)
                .heightIn(min = 48.dp)
        ) {
            Icon(Icons.Default.Download, contentDescription = null)
            Spacer(Modifier.width(AppSpacing.itemGap))
            Text(strings.getString(R.string.ui_download_outfit_assets))
        }
    }
}

@Composable
fun CostumeCard(costume: PortraitCostume) {
    val strings = LocalResources.current
    val allImages = remember(costume) {
        buildList {
            costume.illustration?.let { add(strings.getString(R.string.ui_artwork) to it) }
            costume.frontPreview?.let { add(strings.getString(R.string.ui_front) to it) }
            costume.backPreview?.let { add(strings.getString(R.string.ui_back) to it) }
            costume.extraAssets.forEachIndexed { i, asset ->
                add(strings.getString(R.string.ui_extra, i + 1) to asset)
            }
        }
    }

    Surface(
        shape = smoothCornerShape(CostumeStageRadius),
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Box(Modifier.fillMaxSize()) {
            if (allImages.isEmpty()) {
                EmptyState(icon = Icons.Outlined.HideImage, message = strings.getString(R.string.ui_no_preview))
            } else {
                // A vertical image pager leaves horizontal swipes for switching outfits.
                val imagePagerState = rememberPagerState(pageCount = { allImages.size })
                VerticalPager(
                    state = imagePagerState,
                    userScrollEnabled = allImages.size > 1,
                    overscrollEffect = null,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val [label, asset] = allImages[page]
                    ZoomableImage(
                        model = asset.url,
                        contentDescription = label,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                val page = imagePagerState.currentPage.coerceIn(allImages.indices)
                PortraitImageBadge(allImages[page].first, Modifier.align(Alignment.TopStart))
                PortraitImageBadge(
                    text = if (allImages.size > 1) "${page + 1} / ${allImages.size}" else strings.getString(R.string.ui_1_file),
                    modifier = Modifier.align(Alignment.BottomEnd),
                    verticalPager = allImages.size > 1
                )
            }
        }
    }
}

@Composable
private fun PortraitImageBadge(text: String, modifier: Modifier, verticalPager: Boolean = false) {
    val strings = LocalResources.current
    Surface(
        modifier = modifier.padding(AppSpacing.itemGap),
        shape = AppShapes.capsule,
        color = MaterialTheme.colorScheme.scrim.copy(alpha = PortraitArtworkScrimAlpha),
        contentColor = Color.White
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.itemGap, vertical = AppSpacing.xSmall),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (verticalPager) {
                Icon(Icons.Outlined.UnfoldMore, contentDescription = strings.getString(R.string.ui_swipe_vertically_to_browse), modifier = Modifier.size(16.dp))
            }
            Text(text, style = MaterialTheme.typography.labelSmall.tacticalTabular())
        }
    }
}
