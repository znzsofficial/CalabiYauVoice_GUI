package com.nekolaska.calabiyau.feature.wiki.bgm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*

@Composable
internal fun BgmSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val density = LocalDensity.current
    val titleLargeHeight = with(density) { MaterialTheme.typography.titleLarge.lineHeight.toDp() }
    val titleMediumHeight = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    val bodySmallHeight = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics { contentDescription = "正在加载 BGM" },
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = AppSpacing.screen, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                ShimmerBox(Modifier.weight(1f).height(AppSizes.searchMinHeight), AppShapes.sheet)
                ShimmerBox(Modifier.size(48.dp), AppShapes.capsule)
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = AppSpacing.xSmall, vertical = AppSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
            ) {
                ShimmerBox(Modifier.size(36.dp), AppShapes.sectionIcon)
                SkeletonTextLine(Modifier.weight(1f), widthFraction = 0.6f, height = titleLargeHeight)
                ShimmerBox(Modifier.fillMaxWidth(0.25f).height(titleLargeHeight), AppShapes.chip)
            }
        }
        item { ShimmerBox(Modifier.fillMaxWidth().height(40.dp), AppShapes.compactCard) }
        items(3) {
            Card(
                shape = AppShapes.card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(AppSpacing.cardContent),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ShimmerBox(Modifier.size(76.dp), smoothCornerShape(18.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                        SkeletonTextLine(widthFraction = 0.9f, height = titleMediumHeight)
                        SkeletonTextLine(widthFraction = 0.75f, height = bodySmallHeight + 8.dp)
                        SkeletonTextLine(widthFraction = 0.65f, height = bodySmallHeight)
                    }
                    ShimmerBox(Modifier.size(48.dp), AppShapes.capsule)
                }
            }
        }
    }
}
