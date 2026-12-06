package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiReadingPaletteTest {
    @Test fun allReadingInkStaysLegibleOverOppositeToneAndColoredWallpaper() {
        for (theme in listOf(lightColorScheme(), darkColorScheme())) {
            val article = wikiReadingPalette(theme, hasWallpaper = true, reference = false)
            val reference = wikiReadingPalette(theme, hasWallpaper = true, reference = true)
            assertTrue(article.headerTint.alpha < 1f)
            assertTrue(reference.headerTint.alpha >= article.headerTint.alpha)
            for (palette in listOf(article, reference)) {
                assertEquals(1f, palette.surface.alpha)
                for (wallpaper in listOf(Color.Black, Color.White, Color.Blue, Color.Yellow)) {
                    for (fraction in listOf(0f, 0.5f, 1f)) {
                        val background = lerp(palette.headerTint, palette.surface, fraction).compositeOver(wallpaper)
                        val colors = palette.colors
                        for (ink in listOf(colors.onSurface, colors.onSurfaceVariant, colors.primary,
                            colors.secondary, colors.tertiary, colors.error)) {
                            assertTrue(contrast(ink, background) >= 4.5f, "$ink on $background")
                        }
                    }
                }
            }
        }
    }

    @Test fun closeContrastIncreasesTheFillWithoutChangingAnAlreadyReadableInk() {
        val ink = Color(0xFF767676)
        val theme = lightColorScheme(surface = Color.White, primary = ink)
        assertTrue(contrast(ink, Color.White.copy(alpha = 0.88f).compositeOver(Color.Black)) < 4.5f)
        val palette = wikiReadingPalette(theme, hasWallpaper = true, reference = false)
        assertEquals(ink, palette.colors.primary)
        assertTrue(contrast(ink, palette.headerTint.compositeOver(Color.Black)) >= 4.5f)
    }

    @Test fun anUnreadableThemeAccentFallsBackToLegibleInkEvenWithoutWallpaper() {
        val theme = darkColorScheme(surface = Color.Black, onSurface = Color.Black, primary = Color.DarkGray,
            onSurfaceVariant = Color.DarkGray)
        val plain = wikiReadingPalette(theme, hasWallpaper = false, reference = false)
        assertEquals(Color.Black, plain.surface)
        assertEquals(plain.surface, plain.headerTint)
        assertEquals(Color.White, plain.colors.onSurface)
        assertEquals(Color.White, plain.colors.primary)
        assertEquals(Color.White, plain.colors.onSurfaceVariant)
        val painted = wikiReadingPalette(theme, hasWallpaper = true, reference = true)
        assertTrue(contrast(painted.colors.primary, painted.headerTint.compositeOver(Color.White)) >= 4.5f)
    }

    private fun contrast(ink: Color, surface: Color): Float {
        val foreground = ink.luminance()
        val background = surface.luminance()
        return (maxOf(foreground, background) + 0.05f) / (minOf(foreground, background) + 0.05f)
    }
}
