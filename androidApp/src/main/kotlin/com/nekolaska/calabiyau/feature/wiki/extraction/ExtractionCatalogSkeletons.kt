package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind

/** Mirror the catalog header and cards; category/rarity filters remain in their sheet. */
@Composable
internal fun ExtractionCatalogSkeleton(kind: ExtractionCatalogKind, modifier: Modifier = Modifier) = ShimmerGroup {
    val texts = LocalResources.current
    val loading = modifier.clearAndSetSemantics {
        contentDescription = texts.getString(R.string.combat_loading, texts.extractionLabel(kind.title))
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }
    LazyVerticalGrid(
        columns = extractionItemGridCells(),
        modifier = loading.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        userScrollEnabled = false
    ) {
        item(key = "controls", span = { GridItemSpan(maxLineSpan) }) { ExtractionControlsSkeleton() }
        items(12, key = { "extraction-grid-skeleton-$it" }) {
            val typ = MaterialTheme.typography
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val badgeHeight = extractionSkeletonLineHeight(typ.labelSmall) + 6.dp
            ExtractionItemCardFrame(
                accent = MaterialTheme.colorScheme.outlineVariant,
                artwork = { ShimmerBox(Modifier.fillMaxSize().padding(8.dp), shape = TacticalStyle.badgeShape) },
                badge = { ShimmerBox(Modifier.width(44.dp * fontScale).height(badgeHeight), shape = TacticalStyle.badgeShape) }
            ) {
                SkeletonTextLine(widthFraction = 0.8f, height = extractionSkeletonLineHeight(typ.titleSmall))
                if (kind == ExtractionCatalogKind.ATTACHMENTS) {
                    ShimmerBox(Modifier.width(60.dp * fontScale).height(badgeHeight), shape = TacticalStyle.badgeShape)
                } else {
                    SkeletonTextLine(widthFraction = 0.55f, height = extractionSkeletonLineHeight(typ.labelMedium))
                }
            }
        }
    }
}

@Composable
internal fun ExtractionControlsSkeleton() {
    val buttonHeight = maxOf(48.dp, extractionSkeletonLineHeight(MaterialTheme.typography.labelLarge) + 16.dp)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ShimmerBox(
            Modifier.fillMaxWidth().height(maxOf(AppSizes.searchMinHeight, extractionSkeletonLineHeight(MaterialTheme.typography.bodyLarge) + 32.dp)),
            shape = AppShapes.sheet
        )
        FlowRow(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            ShimmerBox(Modifier.align(Alignment.CenterVertically).padding(end = 8.dp).width(56.dp * fontScale)
                .height(extractionSkeletonLineHeight(MaterialTheme.typography.bodySmall)))
            ShimmerBox(Modifier.align(Alignment.CenterVertically).width(46.dp + 66.dp * fontScale).height(buttonHeight), shape = TacticalStyle.badgeShape)
        }
    }
}

@Composable
internal fun extractionSkeletonLineHeight(style: TextStyle): Dp = with(LocalDensity.current) { style.lineHeight.toDp() }
