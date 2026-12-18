package com.nekolaska.calabiyau.feature.wiki.collaboration

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
internal fun CollaborationSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val bodyHeight = with(density) { typography.bodyMedium.lineHeight.toDp() }
    val labelHeight = with(density) { typography.labelMedium.lineHeight.toDp() }
    val loadingLabel = stringResource(R.string.catalog_ui_loading_collab)
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics { contentDescription = loadingLabel },
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = AppSpacing.screen, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
    ) {
        item { ShimmerBox(Modifier.fillMaxWidth().height(AppSizes.searchMinHeight), AppShapes.sheet) }
        item {
            Row(
                Modifier.fillMaxWidth().padding(vertical = AppSpacing.medium),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                repeat(3) { ShimmerBox(Modifier.weight(1f).height(32.dp), AppShapes.chip) }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = AppSpacing.xSmall, vertical = AppSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
            ) {
                ShimmerBox(Modifier.size(36.dp), AppShapes.sectionIcon)
                SkeletonTextLine(Modifier.weight(1f), widthFraction = 0.6f, height = with(density) { typography.titleLarge.lineHeight.toDp() })
                ShimmerBox(Modifier.fillMaxWidth(0.18f).height(labelHeight + 8.dp), AppShapes.chip)
            }
        }
        // The default "all" view starts with year cards before illustrated event details.
        items(3) {
            Card(
                shape = AppShapes.card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.fillMaxWidth().padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                        ShimmerBox(Modifier.size(36.dp), AppShapes.sectionIcon)
                        SkeletonTextLine(Modifier.weight(1f), widthFraction = 0.45f, height = with(density) { typography.titleMedium.lineHeight.toDp() })
                        ShimmerBox(Modifier.fillMaxWidth(0.18f).height(with(density) { typography.labelSmall.lineHeight.toDp() } + 8.dp), AppShapes.chip)
                    }
                    repeat(3) { index ->
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ShimmerBox(Modifier.fillMaxWidth(0.25f).height(labelHeight + 14.dp), AppShapes.chip)
                            SkeletonTextLine(Modifier.align(Alignment.CenterVertically), widthFraction = 0.65f, height = bodyHeight)
                        }
                        if (index < 2) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                }
            }
        }
    }
}
