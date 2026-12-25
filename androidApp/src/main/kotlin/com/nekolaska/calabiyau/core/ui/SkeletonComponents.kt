package com.nekolaska.calabiyau.core.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R

// ════════════════════════════════════════════════════════
//  Shared loading skeletons
// ════════════════════════════════════════════════════════

internal val LocalShimmerPhase = staticCompositionLocalOf<State<Float>?> { null }

/** Share one animation while a group of placeholders is on screen, never on the loaded page. */
@Composable
internal fun ShimmerGroup(content: @Composable () -> Unit) {
    if (LocalShimmerPhase.current == null) {
        CompositionLocalProvider(LocalShimmerPhase provides rememberShimmerPhase(), content = content)
    } else content()
}

@Composable
private fun rememberShimmerPhase(): State<Float> = rememberInfiniteTransition(label = "shimmer").animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(durationMillis = 1200, easing = LinearEasing), RepeatMode.Restart),
    label = "shimmerPhase"
)

@Composable
fun Modifier.shimmerEffect(): Modifier {
    val phase = LocalShimmerPhase.current ?: rememberShimmerPhase()
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerHighest
    return drawWithCache {
        val band = 100.dp.toPx().coerceAtMost(size.width).coerceAtLeast(1f)
        val brush = Brush.horizontalGradient(listOf(baseColor, highlightColor, baseColor), endX = band)
        onDrawBehind {
            val x = (size.width + band) * phase.value - band
            // Move the shader but keep the painted rectangle within the original bounds.
            translate(left = x) { drawRect(brush, topLeft = Offset(-x, 0f), size = size) }
        }
    }
}

/**
 * Clipped shimmer placeholder with a configurable shape.
 */
@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = AppShapes.badge
) {
    Box(
        modifier = modifier
            .clip(shape)
            .shimmerEffect()
    )
}

/**
 * Card shell for feature-specific skeleton layouts.
 */
@Composable
fun SkeletonCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = AppShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(content = content)
    }
}

/** Placeholder for a section heading. */
@Composable
fun SkeletonSectionTitle(modifier: Modifier = Modifier) {
    ShimmerBox(modifier.width(100.dp).height(18.dp))
}

/** Two-cell placeholder for compact stat rows. */
@Composable
fun SkeletonStatRow(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        SkeletonStatCell()
        SkeletonStatCell()
    }
}

/** Row of capsule placeholders for filter chips. */
@Composable
fun SkeletonChipRow(
    modifier: Modifier = Modifier,
    count: Int = 3
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
        repeat(count) { index ->
            ShimmerBox(
                Modifier
                    .width(skeletonChipWidth(index))
                    .height(32.dp),
                shape = AppShapes.capsule
            )
        }
    }
}

/** Single text-line placeholder with configurable width and height. */
@Composable
fun SkeletonTextLine(
    modifier: Modifier = Modifier,
    widthFraction: Float = 0.85f,
    height: Dp = 14.dp
) {
    ShimmerBox(modifier.fillMaxWidth(widthFraction).height(height))
}

@Composable
private fun RowScope.SkeletonStatCell() {
    Column(Modifier.weight(1f)) {
        ShimmerBox(Modifier.width(40.dp).height(10.dp))
        Spacer(Modifier.height(AppSpacing.xSmall))
        ShimmerBox(Modifier.width(60.dp).height(14.dp))
    }
}

private fun skeletonChipWidth(index: Int) = if (index == 0) 72.dp else (64 - index * 4).dp

/**
 * Generic skeleton for Wiki list pages: optional search box, filter rows, then repeated list cards.
 */
@Composable
fun WikiListSkeleton(
    modifier: Modifier = Modifier,
    showSearch: Boolean = true,
    chipRows: Int = 1,
    cardCount: Int = 5
) = ShimmerGroup {
    val loading = stringResource(R.string.core_ui_loading)
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics { contentDescription = loading },
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
    ) {
        if (showSearch) {
            item {
                ShimmerBox(
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = AppShapes.capsule
                )
            }
        }
        repeat(chipRows) { row ->
            item(key = "chips-$row") {
                SkeletonChipRow(count = 4)
            }
        }
        items(cardCount, key = { it }) {
            SkeletonListCard()
        }
    }
}

@Composable
private fun SkeletonListCard() {
    Card(
        shape = AppShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            ShimmerBox(
                modifier = Modifier.size(56.dp),
                shape = AppShapes.compactCard
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                SkeletonTextLine(widthFraction = 0.55f, height = 16.dp)
                SkeletonTextLine(widthFraction = 0.9f)
                SkeletonTextLine(widthFraction = 0.72f)
            }
        }
    }
}
