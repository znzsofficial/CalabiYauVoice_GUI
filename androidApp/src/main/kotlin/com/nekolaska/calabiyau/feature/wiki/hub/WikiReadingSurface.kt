package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp

private const val READING_CONTRAST = 4.5f

internal data class WikiReadingPalette(val headerTint: Color, val surface: Color, val colors: ColorScheme)

internal fun wikiReadingPalette(theme: ColorScheme, hasWallpaper: Boolean, reference: Boolean): WikiReadingPalette {
    val surface = theme.surface.copy(alpha = 1f)
    val background = surface.luminance()
    fun contrast(ink: Color): Float {
        val foreground = ink.luminance()
        return (maxOf(foreground, background) + 0.05f) / (minOf(foreground, background) + 0.05f)
    }

    val body = theme.onSurface.copy(alpha = 1f).takeIf { contrast(it) >= READING_CONTRAST }
        ?: if (contrast(Color.Black) >= contrast(Color.White)) Color.Black else Color.White
    fun readable(ink: Color): Color = ink.copy(alpha = 1f).takeIf { contrast(it) >= READING_CONTRAST } ?: body

    val colors = theme.copy(
        onSurface = body,
        onSurfaceVariant = readable(theme.onSurfaceVariant),
        primary = readable(theme.primary),
        secondary = readable(theme.secondary),
        tertiary = readable(theme.tertiary),
        error = readable(theme.error)
    )
    if (!hasWallpaper) return WikiReadingPalette(surface, surface, colors)

    // Evaluate against the worst wallpaper pixel for each ink. Use one tint for all content;
    // themes with a weak accent fall back to readable ink before calculating the tint.
    val inks = setOf(body, colors.onSurfaceVariant, colors.primary, colors.secondary, colors.tertiary, colors.error)
    val minAlpha = if (reference) 0.68f else 0.58f
    val alpha = maxOf(minAlpha, inks.maxOf { wallpaperInkProtection(surface, it) })
    return WikiReadingPalette(surface.copy(alpha = alpha), surface, colors)
}

/** Wallpaper shows through the full-width header and fades out as the reading area begins. */
@Composable
internal fun WikiReadingScaffold(
    topBar: @Composable () -> Unit,
    reference: Boolean = false,
    content: @Composable (PaddingValues) -> Unit
) {
    val wallpaper = LocalHasWallpaper.current
    val theme = MaterialTheme.colorScheme
    val palette = remember(theme, wallpaper, reference) { wikiReadingPalette(theme, wallpaper, reference) }
    val toolbarHeight = remember { mutableIntStateOf(0) }
    val background = if (wallpaper) Modifier.drawWithCache {
        val height = toolbarHeight.intValue
        val fade = if (height == 0 || size.height <= 0f) null else Brush.verticalGradient(
            0f to palette.headerTint,
            0.28f to palette.headerTint,
            0.72f to palette.headerTint.copy(alpha = maxOf(0.92f, palette.headerTint.alpha)),
            1f to palette.surface,
            endY = (height + 40.dp.toPx()).coerceAtMost(size.height)
        )
        onDrawBehind {
            if (fade == null) drawRect(palette.surface) else drawRect(fade)
        }
    } else Modifier.background(palette.surface)

    Box(
        Modifier.fillMaxSize().then(background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter
    ) {
        MaterialTheme(colorScheme = palette.colors) {
            Scaffold(
                modifier = Modifier.widthIn(max = if (reference) 780.dp else 720.dp).fillMaxSize(),
                containerColor = Color.Transparent,
                contentColor = palette.colors.onSurface,
                topBar = {
                    Box(Modifier.fillMaxWidth().onSizeChanged { toolbarHeight.intValue = it.height }) { topBar() }
                },
                content = content
            )
        }
    }
}

@Composable
internal fun wikiReadingTopBarColors() = TopAppBarDefaults.topAppBarColors(
    containerColor = Color.Transparent,
    scrolledContainerColor = Color.Transparent,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
)
