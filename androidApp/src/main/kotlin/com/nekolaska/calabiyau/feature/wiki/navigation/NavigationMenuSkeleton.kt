package com.nekolaska.calabiyau.feature.wiki.navigation

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*

@Composable
internal fun NavigationMenuSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val strings = LocalResources.current
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val titleHeight = with(density) { typography.titleMedium.lineHeight.toDp() }
    val subtitleHeight = with(density) { typography.bodySmall.lineHeight.toDp() }
    LazyColumn(
        modifier = modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = strings.getString(R.string.extras_load_nav)
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = AppSpacing.screen, vertical = AppSpacing.large),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
    ) {
        // All sections start collapsed, including the embedded navigation page.
        items(6) {
            Card(
                shape = AppShapes.card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.cardContent, vertical = AppSpacing.xLarge),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ShimmerBox(Modifier.size(40.dp), AppShapes.sectionIcon)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                        SkeletonTextLine(widthFraction = 0.55f, height = titleHeight)
                        SkeletonTextLine(widthFraction = 0.3f, height = subtitleHeight)
                    }
                    ShimmerBox(Modifier.size(24.dp), AppShapes.chip)
                }
            }
        }
    }
}
