package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.WikiGroupedListContent
import com.nekolaska.calabiyau.core.ui.WikiListGroupFeedback
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.wikiListIssue
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData
import com.nekolaska.calabiyau.feature.wiki.map.model.MapInfo
import data.ApiResult

@Composable
internal fun MapListFullScreen(
    onBack: () -> Unit,
    onOpenMapDetail: (name: String, imageUrl: String?) -> Unit,
    gameModes: List<GameModeData>,
    isLoading: Boolean,
    error: ApiResult.Error? = null,
    onRetry: () -> Unit = {},
    selectedTab: Int,
    onTabChanged: (Int) -> Unit,
    isPageActive: Boolean = true,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val selectedMode = selectedTab.coerceIn(0, gameModes.lastIndex.coerceAtLeast(0))
    val currentMode = gameModes.getOrNull(selectedMode)
    val maps = currentMode?.maps.orEmpty()
    val hasWallpaper = LocalHasWallpaper.current
    val colors = MaterialTheme.colorScheme
    val barSurface = remember(colors, hasWallpaper) {
        if (hasWallpaper) hubReadableTint(colors.surface, colors.onSurface, 0.86f, colors.onSurfaceVariant) else colors.surface
    }

    Scaffold(
        containerColor = if (hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hub_all_maps), fontWeight = FontWeight.Bold) },
                actions = { RefreshActionButton(onClick = onRetry, enabled = isPageActive && !isLoading) },
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = barSurface,
                    scrolledContainerColor = barSurface
                )
            )
        }
    ) { innerPadding ->
        WikiGroupedListContent(
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
            hasContent = gameModes.any { it.maps.isNotEmpty() },
            isPending = isLoading,
            // A failed template does not disable the other modes in the picker.
            pageError = error.takeIf { gameModes.isEmpty() },
            onRetry = onRetry,
            pullToRefresh = false
        ) {
            if (currentMode == null && isLoading) {
                ShimmerGroup {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        MapDirectoryPickerFrame { MapModePickerSkeleton() }
                        MapDirectorySkeleton()
                    }
                }
                return@WikiGroupedListContent
            }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (currentMode != null) {
                    MapDirectoryPickerFrame {
                        MapModePicker(gameModes, selectedMode, isPageActive, onTabChanged)
                    }
                }
                val issue = wikiListIssue(
                    label = currentMode?.let { stringResource(R.string.hub_mode_maps, hubModeName(it.displayName)) } ?: stringResource(R.string.page_map_info),
                    hasContent = maps.isNotEmpty(),
                    isPending = isLoading,
                    groupKind = currentMode?.loadError, retryAfterSeconds = currentMode?.retryAfterSeconds,
                    pageError = error
                )
                WikiListGroupFeedback(
                    issue = issue,
                    offlineAgeMs = currentMode?.offlineAgeMs?.takeUnless { isLoading },
                    onRetry = onRetry,
                    modifier = Modifier.widthIn(max = MapDirectoryMaxWidth)
                        .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small)
                )
                when {
                    maps.isNotEmpty() -> MapDirectoryGrid { useRows ->
                        items(maps, key = { it.name }) { map ->
                            MapDirectoryCard(
                                map, useRows, { onOpenMapDetail(map.name, map.imageUrl) },
                                sharedTransitionScope, animatedVisibilityScope
                            )
                        }
                    }
                    isLoading -> MapDirectorySkeleton()
                    issue == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (currentMode == null) stringResource(R.string.hub_no_map_data_available) else stringResource(R.string.hub_no_maps_for_this_mode),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private val MapDirectoryMaxWidth = 880.dp

@Composable
private fun MapDirectoryPickerFrame(content: @Composable () -> Unit) {
    Box(
        Modifier.widthIn(max = MapDirectoryMaxWidth)
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.medium)
    ) { content() }
}

@Composable
private fun MapDirectorySkeleton() = ShimmerGroup {
    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.titleSmall.lineHeight.toDp() }
    MapDirectoryGrid(userScrollEnabled = false) { useRows ->
        items(6) {
            if (useRows) {
                Surface(shape = smoothCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ShimmerBox(Modifier.width(76.dp).aspectRatio(16f / 9f), shape = AppShapes.chip)
                        ShimmerBox(Modifier.fillMaxWidth(0.62f).height(labelHeight))
                    }
                }
            } else {
                ShimmerBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = smoothCornerShape(PreviewCardRadius))
            }
        }
    }
}

@Composable
private fun MapDirectoryGrid(
    userScrollEnabled: Boolean = true,
    content: LazyGridScope.(useRows: Boolean) -> Unit
) {
    BoxWithConstraints(
        Modifier
            .widthIn(max = MapDirectoryMaxWidth)
            .fillMaxSize()
            .padding(horizontal = AppSpacing.screen)
    ) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val minTileWidth = 144.dp * fontScale
        val gap = AppSpacing.medium
        val useRows = fontScale >= 1.5f || maxWidth < minTileWidth * 2 + gap
        LazyVerticalGrid(
            columns = if (useRows) GridCells.Fixed(1) else GridCells.Adaptive(minSize = minTileWidth),
            contentPadding = PaddingValues(top = AppSpacing.xSmall, bottom = AppSpacing.xLarge),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            userScrollEnabled = userScrollEnabled
        ) { content(this, useRows) }
    }
}

@Composable
private fun MapDirectoryCard(
    map: MapInfo,
    useRow: Boolean,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val cardShape = smoothCornerShape(if (useRow) 20.dp else PreviewCardRadius)
    val thumbShape = smoothCornerShape(12.dp)
    val containerColor = remember(colors.surfaceContainerLow, colors.onSurface, hasWallpaper) {
        if (hasWallpaper) hubReadableTint(colors.surfaceContainerLow, colors.onSurface, 0.86f)
        else colors.surfaceContainerLow
    }
    Surface(
        onClick = onClick,
        shape = cardShape,
        color = containerColor,
        contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (useRow) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier
                        .width(76.dp)
                        .clip(thumbShape)
                ) {
                    MapSharedArtwork(
                        map,
                        "list-map-image-${map.name}",
                        sharedTransitionScope,
                        animatedVisibilityScope,
                        clipShape = thumbShape
                    )
                }
                Text(
                    gameName(map.name),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant.copy(alpha = 0.55f)
                )
            }
        } else {
            Box {
                MapSharedArtwork(
                    map,
                    "list-map-image-${map.name}",
                    sharedTransitionScope,
                    animatedVisibilityScope,
                    clipShape = cardShape
                )
                MapCaption(gameName(map.name), Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}
