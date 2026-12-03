package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

internal data class BalanceTrendPalette(
    val page: Color,
    val board: Color,
    val outline: Color,
    val grid: Color,
    val series: List<Color>
)

@Composable
internal fun rememberBalanceTrendPalette(): BalanceTrendPalette {
    val colors = MaterialTheme.colorScheme
    return remember(colors) {
        val dark = colors.surface.luminance() < 0.5f
        val board = if (dark) colors.surfaceContainerLow else colors.surfaceContainerLowest
        // Only the plotted series keeps its own colors. Light and dark share the same slot hues.
        val series = if (dark) {
            listOf(Color(0xFF7DD8FF), Color(0xFFFFBE71), Color(0xFF8DE3B4), Color(0xFFF0A9EE))
        } else {
            listOf(Color(0xFF006699), Color(0xFFB45309), Color(0xFF0F766E), Color(0xFF883C85))
        }
        BalanceTrendPalette(
            page = colors.background,
            board = board,
            outline = colors.outlineVariant.copy(alpha = 0.65f),
            grid = colors.onSurfaceVariant.copy(alpha = 0.14f),
            series = series
        )
    }
}
