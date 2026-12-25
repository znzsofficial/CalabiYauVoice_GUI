package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.WikiListIssue
import com.nekolaska.calabiyau.core.ui.expressivePressScale
import com.nekolaska.calabiyau.core.ui.wikiListIssue

internal val PreviewCardRadius = AppShapes.showcaseCardRadius
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomePreviewCard(
    showMaps: Boolean,
    onShowMapsChanged: (Boolean) -> Unit,
    backdrop: Backdrop,
    onOpenAll: () -> Unit,
    content: @Composable (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val actionColor = remember(
        hasWallpaper,
        colors.surfaceContainerLow,
        colors.primary,
        colors.onSurfaceVariant,
        colors.onSurface
    ) {
        if (!hasWallpaper) {
            colors.primary
        } else {
            val primaryNeed = wallpaperInkProtection(colors.surfaceContainerLow, colors.primary)
            val supportingNeed = wallpaperInkProtection(colors.surfaceContainerLow, colors.onSurfaceVariant)
            if (primaryNeed <= supportingNeed) colors.primary else colors.onSurface
        }
    }
    HomeReadingSurface(backdrop) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PreviewModeToggle(
                    showMaps = showMaps,
                    onShowMapsChanged = onShowMapsChanged,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .minimumInteractiveComponentSize()
                        .clip(AppShapes.capsule)
                        .clickable(role = Role.Button, onClick = onOpenAll),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            if (showMaps) stringResource(R.string.all_maps) else stringResource(R.string.all_agents),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = actionColor,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = actionColor
                        )
                    }
                }
            }
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = showMaps,
                transitionSpec = {
                    val direction = if (targetState) 1 else -1
                    (fadeIn(motion.fastEffectsSpec()) + slideInHorizontally(motion.fastSpatialSpec()) { direction * it / 14 })
                        .togetherWith(fadeOut(motion.fastEffectsSpec()))
                },
                label = "HomePreviewModeSwitch"
            ) { mapsMode ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    content(mapsMode)
                }
            }
        }
    }
}

@Composable
private fun PreviewModeToggle(
    showMaps: Boolean,
    onShowMapsChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = AppShapes.capsule,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .selectableGroup()
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            PreviewTogglePill(
                label = stringResource(R.string.characters),
                selected = !showMaps,
                onClick = { onShowMapsChanged(false) }
            )
            PreviewTogglePill(
                label = stringResource(R.string.maps),
                selected = showMaps,
                onClick = { onShowMapsChanged(true) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PreviewTogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    val containerColor by animateColorAsState(
        targetValue = if (selected) colors.primary else Color.Transparent,
        animationSpec = effectsSpec,
        label = "PreviewToggleBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        animationSpec = effectsSpec,
        label = "PreviewToggleFg"
    )
    Box(
        modifier = Modifier
            .heightIn(min = 42.dp)
            .clip(AppShapes.capsule)
            .background(containerColor)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 15.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

internal val homeCaptionShadow = Shadow(color = Color.Black.copy(alpha = 0.85f), blurRadius = 3f)

@Composable
private fun HomeReadingSurface(backdrop: Backdrop, content: @Composable ColumnScope.() -> Unit) {
    val shape = AppShapes.card
    val material = rememberHubPanelMaterial(glassAlpha = 0.30f)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, shape, material),
        shape = shape,
        color = material.containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(content = content)
    }
}

// ────────────────────────────────────────────
//  地图预览区（按模式分类 + 横向滚动地图卡片）
// ────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun MapPreviewSection(
    state: HubMapState,
    selectedMode: Int,
    onSelectedModeChanged: (Int) -> Unit,
    rowState: LazyListState,
    isPageActive: Boolean,
    onOpenMapDetail: (name: String, imageUrl: String?) -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?
) {
    val gameModes = state.modes
    if (gameModes.isEmpty()) {
        PreviewMessage(stringResource(R.string.hub_no_map_data_available))
        return
    }
    val currentIndex = selectedMode.coerceIn(gameModes.indices)
    // Keep the request scoped to the mounted map preview, never the whole home page.
    val selection = state.rememberSelection(currentIndex, isPageActive)
    val isLoading = selection.isLoading
    val error = selection.error
    val onRetry: () -> Unit = {
        if (isPageActive && !selection.isLoading) selection.reload(forceRefresh = true)
    }
    val mode = gameModes[currentIndex]
    val issue = wikiListIssue(
        label = stringResource(R.string.hub_mode_maps, hubModeName(mode.displayName)),
        hasContent = mode.maps.isNotEmpty(),
        isPending = isLoading,
        groupKind = mode.loadError, retryAfterSeconds = mode.retryAfterSeconds,
        pageError = error
    )
    MapModePicker(gameModes, currentIndex, isPageActive, onSelectedModeChanged)
    issue?.let { PreviewLoadIssue(it, onRetry) }
    if (mode.maps.isEmpty()) {
        if (isLoading) ShimmerGroup {
            PreviewArtworkSkeleton(count = 2, width = 226.dp, ratio = 16f / 9f)
        } else if (issue == null) {
            PreviewMessage(stringResource(R.string.hub_no_maps_for_this_mode))
        }
        return
    }
    val carouselHeight = if (LocalDensity.current.fontScale > 1.25f) 158.dp else 146.dp
    key(mode.displayName, mode.maps.size) {
        val carouselState = rememberCarouselState { mode.maps.size }
        HorizontalMultiBrowseCarousel(
            state = carouselState,
            preferredItemWidth = 240.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(carouselHeight),
            itemSpacing = 10.dp,
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) { index ->
            val map = mode.maps[index]
            val interactionSource = remember { MutableInteractionSource() }
            MapCarouselCard(
                map = map,
                onClick = { onOpenMapDetail(map.name, map.imageUrl) },
                interactionSource = interactionSource,
                captionAlpha = {
                    val maxSize = carouselItemDrawInfo.maxSize
                    if (maxSize <= 0f) 1f
                    else ((carouselItemDrawInfo.size / maxSize - 0.55f) / 0.35f).coerceIn(0f, 1f)
                },
                modifier = Modifier
                    .fillMaxHeight()
                    .expressivePressScale(interactionSource)
                    .maskClip(AppShapes.showcaseCard),
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope
            )
        }
    }
}

@Composable
internal fun PreviewMessage(message: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun PreviewLoadIssue(issue: WikiListIssue, onRetry: () -> Unit) {
    val retryNotice = issue.retryAfterSeconds?.let { stringResource(R.string.wiki_retry_seconds, it) }
    WikiListGroupError(
        message = issue.details,
        loading = false,
        title = issue.title,
        supportingText = retryNotice,
        modifier = Modifier,
        onRetry = onRetry
    )
}

@Composable
internal fun PreviewArtworkSkeleton(count: Int, width: Dp, ratio: Float) {
    LazyRow(
        userScrollEnabled = false,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        items(count) {
            ShimmerBox(Modifier.width(width).aspectRatio(ratio), shape = AppShapes.showcaseCard)
        }
    }
}
