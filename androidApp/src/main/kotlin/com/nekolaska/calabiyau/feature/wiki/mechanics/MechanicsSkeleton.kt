package com.nekolaska.calabiyau.feature.wiki.mechanics

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind
import com.nekolaska.calabiyau.core.ui.AppShapes

// Used only to size the cold-load silhouettes before any source sections are available.
private val roleChipLabels = listOf("概览", "突击", "决斗", "守护", "支援", "先锋", "控场", "更新改动历史")
private val stringifyChipLabels = listOf("概览", "纸片人", "爬墙", "飘飞", "官方教学视频", "历史更新改动")
private val augmentationChipLabels = listOf("系统简介", "升级项目", "能量点获得详情", "更新改动历史")

@Composable
internal fun MechanicsSkeleton(modifier: Modifier, kind: MechanicsKind, selectedKey: String?) = ShimmerGroup {
    val strings = LocalResources.current
    val showRoleShortcuts = kind == MechanicsKind.ROLES &&
        (selectedKey == null || selectedKey == "概览" || selectedKey !in roleChipLabels)
    val chapterChips = when (kind) {
        MechanicsKind.ROLES -> if (showRoleShortcuts) listOf(roleChipLabels.first(), roleChipLabels.last()) else roleChipLabels
        MechanicsKind.STRINGIFY -> stringifyChipLabels
        MechanicsKind.AUGMENTATION -> augmentationChipLabels
    }
    val chapter = selectedKey?.takeIf { it in chapterChips } ?: chapterChips.first()
    val typography = MaterialTheme.typography
    Column(
        modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = strings.getString(R.string.extras_load_mechanics, kind.title(strings))
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        }
    ) {
        MechanicsSectionBar(
            state = rememberLazyListState(initialFirstVisibleItemIndex = chapterChips.indexOf(chapter)),
            userScrollEnabled = false
        ) { maxChipWidth ->
            items(chapterChips, key = { it }) { label ->
                val density = LocalDensity.current
                val labelWidth = rememberTextMeasurer().measure(label, typography.labelLarge, maxLines = 1, softWrap = false).size.width
                val chipWidth = with(density) { labelWidth.toDp() } + 16.dp
                val chipHeight = with(density) { typography.labelLarge.lineHeight.toDp() } + 12.dp
                Box(Modifier.width(chipWidth.coerceAtMost(maxChipWidth)).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    ShimmerBox(Modifier.fillMaxWidth().height(chipHeight.coerceAtLeast(32.dp)), shape = AppShapes.chip)
                }
            }
        }
        if (kind == MechanicsKind.AUGMENTATION && chapter in listOf("能量点获得详情", "更新改动历史")) {
            val density = LocalDensity.current
            val labelLineHeight = with(density) { typography.labelLarge.lineHeight.toDp() }
            MechanicsContentsControl {
                ShimmerBox(Modifier.size(AppSizes.iconSmall))
                Box(Modifier.height(labelLineHeight), contentAlignment = Alignment.Center) {
                    ShimmerBox(Modifier.width(64.dp * density.fontScale).height(labelLineHeight * 0.55f))
                }
            }
        }
        MechanicsChapterGrid(Modifier.weight(1f), userScrollEnabled = false) { horizontalCards ->
            when (kind) {
                MechanicsKind.ROLES -> when {
                    showRoleShortcuts -> {
                        paragraphSkeleton(lines = listOf(1f, 0.84f))
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            MechanicsShortcutGrid(6) { _, cell ->
                                MechanicsShortcutCard(cell) {
                                    Box(Modifier.weight(1f)) {
                                        MechanicsSkeletonLine(0.7f, typography.labelLarge)
                                    }
                                    ShimmerBox(Modifier.size(AppSizes.iconSmall))
                                }
                            }
                        }
                    }
                    chapter == roleChipLabels.last() -> {
                        headingSkeleton()
                        paragraphSkeleton(depth = 1, lines = listOf(1f, 0.86f))
                        mediaSkeleton(illustration = true)
                    }
                    else -> {
                        paragraphSkeleton(depth = 1, lines = listOf(1f, 0.75f))
                        paragraphSkeleton(depth = 1, lines = listOf(0.25f))
                        items(4) {
                            MechanicsCharacterLayout(
                                horizontal = horizontalCards,
                                artwork = { ShimmerBox(it, smoothCornerShape(if (horizontalCards) 12.dp else 14.dp)) },
                                title = {
                                    MechanicsSkeletonLine(
                                        0.42f, typography.titleMedium,
                                        alignment = if (horizontalCards) Alignment.CenterStart else Alignment.Center
                                    )
                                },
                                trailing = { ShimmerBox(Modifier.size(AppSizes.iconSmall)) }
                            )
                        }
                    }
                }
                MechanicsKind.STRINGIFY -> when (chapter) {
                    "概览" -> {
                        paragraphSkeleton(lines = listOf(1f, 0.86f, 0.48f))
                        paragraphSkeleton(depth = 1, lines = listOf(1f, 0.92f, 0.6f))
                        paragraphSkeleton(depth = 2, lines = listOf(1f, 0.91f, 0.66f))
                        paragraphSkeleton(depth = 2, lines = listOf(1f, 0.84f, 0.68f))
                        paragraphSkeleton(depth = 1, lines = listOf(0.56f))
                    }
                    "历史更新改动" -> {
                        repeat(2) {
                            headingSkeleton()
                            paragraphSkeleton(depth = 1, lines = listOf(1f, 0.74f))
                        }
                    }
                    else -> {
                        if (chapter != "官方教学视频") paragraphSkeleton(lines = listOf(1f, 0.94f, 0.57f))
                        mediaSkeleton(illustration = false)
                    }
                }
                MechanicsKind.AUGMENTATION -> when (chapter) {
                    "能量点获得详情" -> {
                        headingSkeleton()
                        repeat(4) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                MechanicsRecordLayout(
                                    fieldCount = 2,
                                    title = { MechanicsSkeletonLine(0.38f, typography.titleMedium) }
                                ) { _, cell ->
                                    TacticalSpecTileFrame(cell, highlighted = false) {
                                        MechanicsSkeletonLine(0.68f, typography.labelSmall)
                                        MechanicsSkeletonLine(0.29f, typography.titleSmall)
                                    }
                                }
                            }
                        }
                    }
                    "更新改动历史" -> {
                        headingSkeleton()
                        paragraphSkeleton(depth = 1, lines = listOf(1f, 0.64f))
                        paragraphSkeleton(depth = 1, lines = listOf(1f, 0.88f))
                        headingSkeleton()
                    }
                    "升级项目" -> {
                        paragraphSkeleton(depth = 1, lines = listOf(1f, 0.62f))
                        paragraphSkeleton(depth = 1, lines = listOf(1f, 0.8f))
                        repeat(4) { paragraphSkeleton(depth = 2, lines = listOf(1f, 0.74f, 0.58f)) }
                    }
                    else -> {
                        paragraphSkeleton(lines = listOf(0.97f, 0.54f))
                        paragraphSkeleton(depth = 1, lines = listOf(1f, 1f, 0.96f, 0.69f))
                        paragraphSkeleton(depth = 1, lines = listOf(1f, 0.9f, 0.55f))
                        mediaSkeleton(illustration = true)
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.paragraphSkeleton(depth: Int = 0, lines: List<Float>) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        MechanicsParagraphLine(depth, "•".takeIf { depth > 0 }, skeleton = true) { modifier ->
            Column(modifier) {
                lines.forEach { MechanicsSkeletonLine(it, MaterialTheme.typography.bodyLarge) }
            }
        }
    }
}

private fun LazyGridScope.headingSkeleton() {
    item(span = { GridItemSpan(maxLineSpan) }) {
        MechanicsHeadingLine(skeleton = true) { MechanicsSkeletonLine(0.33f, MaterialTheme.typography.titleMedium) }
    }
}

private fun LazyGridScope.mediaSkeleton(illustration: Boolean) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        MechanicsMediaLayout(
            stage = if (!illustration) null else { modifier -> ShimmerBox(modifier, AppShapes.sectionIcon) },
            leading = { ShimmerBox(Modifier.size(40.dp), AppShapes.sectionIcon) },
            trailing = { ShimmerBox(Modifier.size(AppSizes.iconSmall)) }
        ) {
            MechanicsSkeletonLine(0.64f, MaterialTheme.typography.titleMedium)
            MechanicsSkeletonLine(0.48f, MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MechanicsSkeletonLine(widthFraction: Float, style: TextStyle, alignment: Alignment = Alignment.CenterStart) {
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    Box(Modifier.fillMaxWidth().height(lineHeight), contentAlignment = alignment) {
        SkeletonTextLine(widthFraction = widthFraction, height = lineHeight * 0.55f)
    }
}
