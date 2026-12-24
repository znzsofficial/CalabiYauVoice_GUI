package com.nekolaska.calabiyau.feature.wiki.bgm

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.core.ui.AppShapes

@Composable
internal fun BgmSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val density = LocalDensity.current
    val searchHeight = with(density) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() } + 32.dp
    val groupHeight = with(density) { MaterialTheme.typography.titleSmall.lineHeight.toDp() } + 20.dp
    val titleMediumHeight = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    val bodySmallHeight = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    BgmList(modifier, loading = true) { compact ->
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                ShimmerBox(Modifier.weight(1f).height(searchHeight.coerceAtLeast(AppSizes.searchMinHeight)), AppShapes.sheet)
                ShimmerBox(Modifier.padding(4.dp).size(40.dp), AppShapes.capsule)
            }
        }
        item { SectionHeader("", "", null) }
        item { ShimmerBox(Modifier.fillMaxWidth().height(groupHeight), AppShapes.compactCard) }
        items(8) {
            BgmTrackLayout(
                compact = compact,
                cover = { ShimmerBox(Modifier.size(bgmCoverSize(compact)), AppShapes.showcaseCard) },
                title = { SkeletonTextLine(widthFraction = 0.9f, height = titleMediumHeight) },
                details = {
                    SkeletonTextLine(widthFraction = 0.75f, height = bodySmallHeight + 8.dp)
                    SkeletonTextLine(widthFraction = 0.65f, height = bodySmallHeight)
                },
                play = { ShimmerBox(Modifier.size(48.dp), AppShapes.capsule) }
            )
        }
    }
}
