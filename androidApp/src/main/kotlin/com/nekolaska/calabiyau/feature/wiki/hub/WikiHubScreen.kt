package com.nekolaska.calabiyau.feature.wiki.hub

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import com.nekolaska.calabiyau.core.wiki.LocalSharedArtwork
import com.nekolaska.calabiyau.core.wiki.SharedArtwork
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.LocalLiquidGlassEnabled
import com.nekolaska.calabiyau.core.ui.LocalWikiFavoriteAction
import com.nekolaska.calabiyau.core.ui.LocalWikiReadActive
import com.nekolaska.calabiyau.feature.wiki.gallery.WallpaperApi

// ════════════════════════════════════════════════════════
//  Wiki 主页 —— 原生客户端版 (MD3 Expressive)
// ════════════════════════════════════════════════════════

private object WikiHubWallpaperState {
    private var displayedImageCacheKey: String? = null

    @Synchronized
    fun imageCacheKey(imageUrl: String): String = "wiki-hub-wallpaper:${imageUrl.hashCode()}"

    @Synchronized
    fun placeholderCacheKey(nextImageCacheKey: String): String? {
        return displayedImageCacheKey?.takeIf { it != nextImageCacheKey }
    }

    @Synchronized
    fun markImageDisplayed(imageCacheKey: String) {
        displayedImageCacheKey = imageCacheKey
    }

}

/**
 * Hub 列表数据快照已移至独立文件 [HubListDataSnapshot]（internal，搜索索引共用）。
 */

@Composable
private fun WikiHubWallpaperBackground(
    wallpaperUrl: String?,
    liquidGlassEnabled: Boolean,
    backdrop: LayerBackdrop?,
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val context = LocalContext.current
    val wallpaperRequest = remember(context, wallpaperUrl) {
        wallpaperUrl?.takeIf { it.isNotBlank() }?.let { url ->
            val cacheKey = WikiHubWallpaperState.imageCacheKey(url)
            ImageRequest.Builder(context)
                .data(url)
                .crossfade(true)
                .memoryCacheKey(cacheKey)
                .apply {
                    WikiHubWallpaperState.placeholderCacheKey(cacheKey)?.let { placeholderMemoryCacheKey(it) }
                }
                .build()
        }
    }
    val wallpaperOverlayBrush = remember(liquidGlassEnabled, surfaceColor) {
        if (liquidGlassEnabled) {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to surfaceColor.copy(alpha = 0.18f),
                    0.42f to surfaceColor.copy(alpha = 0.18f),
                    0.72f to surfaceColor.copy(alpha = 0.6f),
                    1f to surfaceColor.copy(alpha = 0.86f)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    surfaceColor.copy(alpha = 0.15f),
                    surfaceColor.copy(alpha = 0.5f),
                    surfaceColor.copy(alpha = 0.8f)
                )
            )
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .then(
                if (backdrop != null) Modifier.layerBackdrop(backdrop)
                else Modifier
            )
            // Record an opaque theme base even while Coil is loading, or if the wallpaper fails.
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (wallpaperRequest != null) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = wallpaperRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = {
                        wallpaperUrl?.takeIf { it.isNotBlank() }?.let { url ->
                            WikiHubWallpaperState.markImageDisplayed(WikiHubWallpaperState.imageCacheKey(url))
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(wallpaperOverlayBrush)
                )
            }
        }
    }
}

@Composable
fun WikiHubScreen(
    onOpenDrawer: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    showDrawerButton: Boolean = true,
    isOverlaid: Boolean = false,
    initialPage: WikiRoute = WikiRoute.Home,
    resetKey: Int = 0
) {
    val routeStates = key(resetKey) { rememberSaveableStateHolder() }
    val navigation = key(resetKey) { rememberHubNavigation(initialPage, isOverlaid, routeStates) }
    val currentRoute = navigation.current.route
    val transitionState = navigation.rememberPageTransition()
    val browse = rememberHubBrowseState(navigation.routes, resetKey)
    val library = rememberWikiLibrary()

    val liquidGlassEnabled = LocalLiquidGlassEnabled.current.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val effectiveGlass = remember(liquidGlassEnabled) { mutableStateOf(liquidGlassEnabled) }
    val wallpaperUrl by AppPrefs.wallpaperUrlState.collectAsState()
    LaunchedEffect(Unit) {
        WallpaperApi.refresh(rotate = AppPrefs.wallpaperAutoRefresh)
    }
    val hasWallpaper = !wallpaperUrl.isNullOrBlank()

    // Include the incoming page before its first draw, including an uncommitted back preview.
    // Count retained readers rather than assuming an interrupted AnimatedContent holds only two pages.
    val retainedGlassReaders = remember { mutableIntStateOf(0) }
    val needsBackdrop = liquidGlassEnabled && (currentRoute.readsHubBackdrop ||
        transitionState.state.targetState.route.readsHubBackdrop || retainedGlassReaders.intValue != 0)
    val glassLayer = if (needsBackdrop && hasWallpaper) rememberLayerBackdrop() else null
    val hubBackdrop = when {
        glassLayer != null -> glassLayer
        needsBackdrop -> {
            val background by rememberUpdatedState(MaterialTheme.colorScheme.background)
            // Fill the sample including its blur padding, without recording a flat window-sized layer.
            rememberCanvasBackdrop { drawContext.canvas.nativeCanvas.drawColor(background.toArgb()) }
        }
        else -> remember { emptyBackdrop() }
    }

    // 采用 MD3 约定的 Shared Axis (X轴) 过渡：轻量位移配合快速淡入淡出，比大范围拉扯更具现代感
    Box(Modifier.fillMaxSize()) {
        WikiHubWallpaperBackground(
            wallpaperUrl = wallpaperUrl,
            liquidGlassEnabled = liquidGlassEnabled,
            backdrop = glassLayer
        )

        androidx.compose.runtime.CompositionLocalProvider(
            LocalSharedArtwork provides remember(resetKey) { SharedArtwork() },
            LocalHubSearchNavigation provides rememberHubSearchNavigation(resetKey, currentRoute),
            LocalHasWallpaper provides hasWallpaper,
            LocalLiquidGlassEnabled provides effectiveGlass
        ) {
            SharedTransitionLayout {
                val transition = rememberTransition(transitionState.state, label = "WikiHubPageTransition")
                transition.AnimatedContent(
                    modifier = Modifier.fillMaxSize(),
                    contentKey = { it.id },
                    transitionSpec = {
                        val isDetailTransition = targetState.route.isDetailRoute || initialState.route.isDetailRoute
                        val duration = if (isDetailTransition) 400 else 220
                        if (isDetailTransition) {
                            fadeIn(tween(duration)) togetherWith fadeOut(tween(duration / 2))
                        } else if (targetState.isPopFrom(initialState)) {
                            (slideInHorizontally(tween(duration, easing = LinearOutSlowInEasing)) { -it / 8 } +
                                    fadeIn(tween(duration, easing = LinearOutSlowInEasing)))
                                .togetherWith(
                                    slideOutHorizontally(tween(duration / 2, easing = FastOutLinearInEasing)) { it / 8 } +
                                            fadeOut(tween(duration / 2, easing = FastOutLinearInEasing))
                                )
                        } else {
                            (slideInHorizontally(tween(duration, easing = LinearOutSlowInEasing)) { it / 8 } +
                                    fadeIn(tween(duration, easing = LinearOutSlowInEasing)))
                                .togetherWith(
                                    slideOutHorizontally(tween(duration / 2, easing = FastOutLinearInEasing)) { -it / 8 } +
                                            fadeOut(tween(duration / 2, easing = FastOutLinearInEasing))
                                )
                        }
                    }
                ) { page ->
                    val route = page.route
                    if (route.readsHubBackdrop) {
                        DisposableEffect(retainedGlassReaders) {
                            retainedGlassReaders.intValue++
                            onDispose { retainedGlassReaders.intValue-- }
                        }
                    }
                    routeStates.SaveableStateProvider(page.id) {
                        val pageData = browse.forVisit(navigation, page)
                        val shared = this@SharedTransitionLayout
                        val visibility = this@AnimatedContent
                        val scope = remember(navigation, page, pageData, hubBackdrop, shared, visibility, onOpenWikiUrl) {
                            HubPageScope(navigation, page, pageData, hubBackdrop, shared, visibility, onOpenWikiUrl)
                        }
                        val entry = remember(route) { route.libraryEntry() }
                        val active = scope.isPageInteractive()
                        LaunchedEffect(page, active) {
                            if (entry != null && scope.isPageInteractive()) library.visit(entry)
                        }
                        val favoriteAction: @Composable () -> Unit = {
                            if (entry != null) WikiFavoriteButton(library, entry, tonal = true, isActive = scope::isPageInteractive)
                        }
                        androidx.compose.runtime.CompositionLocalProvider(
                            LocalWikiReadActive provides active,
                            LocalWikiFavoriteAction provides favoriteAction
                        ) {
                            scope.Render(onOpenDrawer, showDrawerButton, resetKey)
                        }
                    }
                }
            }
        }
    }
}
