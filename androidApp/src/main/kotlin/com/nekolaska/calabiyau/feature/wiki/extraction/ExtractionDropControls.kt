package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalSelectionRow
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular

/** One predictable action row below search, shared by both tasks and pool details. */
@Composable
internal fun DropFilterBar(
    summary: String,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    conditions: List<ExtractionFilterCondition> = emptyList()
) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val selected = conditions.isNotEmpty()
    val ink = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        selected -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            summary,
            Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
            color = colors.onSurfaceVariant
        )
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .minimumInteractiveComponentSize()
                .semantics {
                    role = Role.Button
                    this.onClick(label = texts.getString(R.string.combat_view_filter_options), action = null)
                },
            shape = TacticalStyle.badgeShape,
            color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
            contentColor = ink,
            border = TacticalStyle.cardBorder(highlighted = selected && enabled)
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.Tune, null, Modifier.size(16.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                )
                if (selected) {
                    Surface(
                        shape = TacticalStyle.pillShape,
                        color = colors.primary,
                        contentColor = colors.onPrimary
                    ) {
                        Text(
                            conditions.size.toString(),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
    if (conditions.isNotEmpty()) FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        conditions.forEach { ExtractionActiveFilter(it.label, it.onRemove) }
    }
}

@Composable
internal fun DropFilterSheetBody(
    title: String,
    allLabel: String,
    options: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
    qualityDot: @Composable (String, Boolean) -> Color? = { _, _ -> null },
    includeZero: Boolean? = null,
    onIncludeZero: (Boolean) -> Unit = {}
) {
    val texts = LocalResources.current
    val hasFilters = selected != null || includeZero == true
    ExtractionSheetBody(footer = {
        ExtractionSheetFooter(label = texts.getString(R.string.page_done), onClick = onDismiss, secondary = {
            TextButton(
                onClick = { onSelect(null); if (includeZero == true) onIncludeZero(false) },
                modifier = Modifier.heightIn(min = 48.dp),
                enabled = hasFilters,
                shape = TacticalStyle.tileShape
            ) { Text(texts.getString(R.string.combat_reset)) }
        })
    }) {
        item("title") {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
        }
        if (includeZero != null) item("zero-count") {
            TacticalSelectionRow(
                title = texts.getString(R.string.combat_show_zero_drop_sources),
                selected = includeZero,
                multiple = true,
                onClick = { onIncludeZero(!includeZero) }
            )
        }
        item("all") {
            TacticalSelectionRow(title = allLabel, selected = selected == null, onClick = { onSelect(null) })
        }
        items(options, key = { "option:$it" }) { option ->
            TacticalSelectionRow(
                title = texts.extractionLabel(option).ifBlank { texts.getString(R.string.combat_unknown_rarity) },
                selected = option == selected,
                colorDot = qualityDot(option, option == selected),
                onClick = { onSelect(option) }
            )
        }
    }
}

internal object DropMotion {
    const val page = 360
    const val move = 340
    const val reveal = 300
    const val exit = 200
}

/** Finite native Compose animations respect the system animator duration scale, including zero. */
internal fun Modifier.dropItemMotion(scope: LazyItemScope): Modifier = with(scope) {
    this@dropItemMotion.animateItem(
        fadeInSpec = tween(DropMotion.reveal),
        placementSpec = tween(DropMotion.move, easing = FastOutSlowInEasing),
        fadeOutSpec = tween(DropMotion.exit)
    )
}

internal val dropResultGap = 8.dp

/** The search and task controls stay live while only the results use a shared skeleton clock. */
@Composable
internal fun DropLoadingRows(label: String, count: Int = 4, row: @Composable () -> Unit) = ShimmerGroup {
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = label
            liveRegion = LiveRegionMode.Polite
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        verticalArrangement = Arrangement.spacedBy(dropResultGap)
    ) {
        repeat(count) { row() }
    }
}

/** Mirrors the artwork, title and metadata line(s) of an item or source result. */
@Composable
internal fun DropLookupRowSkeleton(source: Boolean = false) {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val titleHeight = with(density) { typography.titleMedium.lineHeight.toDp() }
    val bodyHeight = with(density) { typography.bodySmall.lineHeight.toDp() }
    val badgeHeight = with(density) { typography.labelSmall.lineHeight.toDp() } + 6.dp
    TacticalCard(compact = true) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShimmerBox(
                Modifier.size(if (source) 40.dp else 56.dp),
                shape = TacticalStyle.iconFrameShape
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (source) 4.dp else 5.dp)) {
                SkeletonTextLine(widthFraction = 0.65f, height = titleHeight)
                if (source) {
                    SkeletonTextLine(widthFraction = 0.8f, height = bodyHeight)
                    SkeletonTextLine(
                        widthFraction = 0.65f,
                        height = badgeHeight
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ShimmerBox(Modifier.width(58.dp * fontScale).height(badgeHeight), shape = TacticalStyle.badgeShape)
                        ShimmerBox(Modifier.width(96.dp * fontScale).height(bodyHeight).align(Alignment.CenterVertically))
                    }
                }
            }
            Spacer(Modifier.size(18.dp))
        }
    }
}

/** Source heading, metadata and a single candidate preview; the tab and search remain live. */
@Composable
internal fun DropSourceCardSkeleton(withCandidateArt: Boolean = true) {
    val typography = MaterialTheme.typography
    val titleHeight = with(LocalDensity.current) { typography.titleMedium.lineHeight.toDp() }
    val bodyHeight = with(LocalDensity.current) { typography.bodySmall.lineHeight.toDp() }
    TacticalCard(compact = true) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShimmerBox(Modifier.size(40.dp), shape = TacticalStyle.iconFrameShape)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    SkeletonTextLine(widthFraction = 0.65f, height = titleHeight)
                    SkeletonTextLine(widthFraction = 0.4f, height = bodyHeight)
                }
                Spacer(Modifier.size(18.dp))
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = TacticalStyle.badgeShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                border = TacticalStyle.tileBorder()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (withCandidateArt) ShimmerBox(Modifier.size(36.dp), shape = TacticalStyle.iconFrameShape)
                    SkeletonTextLine(widthFraction = 0.6f, height = bodyHeight)
                }
            }
        }
    }
}
