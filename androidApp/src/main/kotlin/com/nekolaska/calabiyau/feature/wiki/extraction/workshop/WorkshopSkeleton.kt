package com.nekolaska.calabiyau.feature.wiki.extraction.workshop

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionLabel
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldDefaults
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
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionArtworkFrame
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionSkeletonLineHeight

@Composable
internal fun WorkshopSkeleton(
    tab: WorkshopTab,
    modifier: Modifier = Modifier,
    staffGroup: String = WORKSHOP_STAFF_ROSTER,
    decorGroup: String = WORKSHOP_DECOR_FURNITURE
) = ShimmerGroup {
    val texts = LocalResources.current
    val recipeTab = tab == WorkshopTab.RECIPES
    Column(modifier.fillMaxSize().clearAndSetSemantics {
        contentDescription = texts.getString(R.string.combat_loading_alt, texts.extractionLabel(tab.title))
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }) {
        when (tab) {
            WorkshopTab.RECIPES -> {
                val searchHeight = extractionSkeletonLineHeight(MaterialTheme.typography.bodyLarge) + 32.dp
                ShimmerBox(WorkshopSearchModifier.height(maxOf(TextFieldDefaults.MinHeight, searchHeight)), AppShapes.sheet)
            }
            WorkshopTab.STAFF -> WorkshopChoiceSkeleton(WorkshopStaffGroups)
            WorkshopTab.DECOR -> WorkshopChoiceSkeleton(WorkshopDecorationGroups)
            WorkshopTab.ROOMS -> Unit
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = if (recipeTab) WorkshopRecipeListPadding else WorkshopListPadding,
            verticalArrangement = WorkshopListSpacing,
            userScrollEnabled = false
        ) {
            item("header") {
                when (tab) {
                    WorkshopTab.RECIPES -> WorkshopHeaderSkeleton(WORKSHOP_RECIPE_NOTES_LABEL)
                    WorkshopTab.ROOMS -> WorkshopHeaderSkeleton(WORKSHOP_ROOM_NOTES_LABEL)
                    WorkshopTab.STAFF, WorkshopTab.DECOR -> WorkshopNoteSkeleton(tab, decorGroup)
                }
            }
            items(7, key = { "loading:$it" }) { index ->
                TacticalCard(compact = true) {
                    when (tab) {
                        WorkshopTab.RECIPES, WorkshopTab.ROOMS -> WorkshopLinkedCardSkeleton(tab, index)
                        WorkshopTab.STAFF -> WorkshopStaffCardSkeleton(staffGroup, index)
                        WorkshopTab.DECOR -> WorkshopDecorCardSkeleton(decorGroup, index)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkshopHeaderSkeleton(action: String) {
    val typography = MaterialTheme.typography
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val actionWidth = maxOf(ButtonDefaults.MinWidth, skeletonLabelWidth(action, typography.labelLarge) + 24.dp)
    val actionHeight = maxOf(48.dp, extractionSkeletonLineHeight(typography.labelLarge) + 12.dp)
    WorkshopListHeaderLayout(
        count = { WorkshopLineSkeleton(typography.bodySmall, widthFraction = 1f, modifier = Modifier.width(60.dp * fontScale)) },
        action = { ShimmerBox(Modifier.size(actionWidth, actionHeight), TacticalStyle.tileShape) }
    )
}

@Composable
private fun WorkshopChoiceSkeleton(options: List<String>) {
    val labelStyle = MaterialTheme.typography.labelMedium.tacticalTabular()
    val chipHeight = maxOf(FilterChipDefaults.Height, extractionSkeletonLineHeight(labelStyle))
    WorkshopChoiceRow(WorkshopChoiceBarModifier) {
        options.forEach { label ->
            // The filter chip adds padding and spacing at each edge of the label.
            val chipWidth = skeletonLabelWidth(label, labelStyle) + 32.dp
            Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), contentAlignment = Alignment.Center) {
                ShimmerBox(Modifier.size(chipWidth, chipHeight), TacticalStyle.badgeShape)
            }
        }
    }
}

@Composable
private fun WorkshopLinkedCardSkeleton(tab: WorkshopTab, index: Int) {
    val typography = MaterialTheme.typography
    WorkshopLinkedCardContent(
        leading = {
            if (tab == WorkshopTab.RECIPES) {
                ExtractionArtworkFrame(WorkshopRecipeArtworkSize) {
                    ShimmerBox(Modifier.fillMaxSize().padding(4.dp), TacticalStyle.pillShape)
                }
            } else {
                ShimmerBox(Modifier.size(WorkshopRoomIconSize), TacticalStyle.iconFrameShape)
            }
        },
        trailing = {
            Box(Modifier.size(AppSizes.iconSmall), contentAlignment = Alignment.Center) {
                ShimmerBox(Modifier.size(8.dp, 12.dp), TacticalStyle.pillShape)
            }
        }
    ) {
        if (tab == WorkshopTab.RECIPES) {
            WorkshopLineSkeleton(typography.titleMedium, widthFraction = if (index % 3 == 0) 0.42f else 0.67f)
            WorkshopLabels {
                WorkshopBadgeSkeleton("武器制造舱")
                WorkshopBadgeSkeleton("突击步枪")
            }
            WorkshopLineSkeleton(typography.bodySmall, widthFraction = 0.48f)
        } else {
            WorkshopLabels {
                WorkshopLineSkeleton(typography.titleMedium, 1f, Modifier.width(skeletonLabelWidth("武器制造舱", typography.titleMedium)))
                WorkshopBadgeSkeleton(if (index == 0) "默认开放" else "需解锁")
            }
            WorkshopLineSkeleton(typography.bodySmall, widthFraction = if (index == 1) 0.95f else 0.74f)
            if (index == 1) WorkshopLineSkeleton(typography.bodySmall, widthFraction = 0.66f)
        }
    }
}

@Composable
private fun WorkshopNoteSkeleton(tab: WorkshopTab, decorGroup: String) {
    val bodyStyle = MaterialTheme.typography.bodySmall
    val density = LocalDensity.current
    val glyphWidth = with(density) { bodyStyle.fontSize.toDp() }
    WorkshopNoteCard {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Approximate the length of the roster note and the room-name glossary in Chinese glyphs.
            val noteLength = when {
                tab == WorkshopTab.STAFF -> 59
                decorGroup == WORKSHOP_DECOR_SETS -> 85
                else -> 15
            }
            val glyphsPerLine = (maxWidth / glyphWidth).toInt().coerceAtLeast(8)
            val lineCount = (noteLength + glyphsPerLine - 1) / glyphsPerLine
            Column {
                repeat(lineCount - 1) { WorkshopLineSkeleton(bodyStyle, widthFraction = 0.97f) }
                WorkshopLineSkeleton(bodyStyle, widthFraction = (noteLength - glyphsPerLine * (lineCount - 1)) / glyphsPerLine.toFloat())
                if (tab == WorkshopTab.DECOR && decorGroup == WORKSHOP_DECOR_COLLECTIBLES) {
                    Spacer(Modifier.height(extractionSkeletonLineHeight(bodyStyle)))
                    WorkshopLineSkeleton(bodyStyle, widthFraction = 0.9f)
                }
            }
        }
    }
}

@Composable
private fun WorkshopStaffCardSkeleton(group: String, index: Int) = WorkshopInfoCardContent {
    val typography = MaterialTheme.typography
    if (group == WORKSHOP_STAFF_ROSTER) {
        WorkshopLabels {
            WorkshopLineSkeleton(
                typography.titleMedium,
                widthFraction = 1f,
                modifier = Modifier.width(skeletonLabelWidth("米雪儿·李", typography.titleMedium))
            )
            WorkshopBadgeSkeleton("能源 100")
        }
        WorkshopLineSkeleton(typography.bodySmall, widthFraction = 0.44f)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) < 210.dp
            val lines = if (index % 3 == 0) 2 else if (narrow) 4 else 3
            Column {
                repeat(lines - 1) { WorkshopLineSkeleton(typography.bodyMedium, widthFraction = 0.95f) }
                WorkshopLineSkeleton(typography.bodyMedium, widthFraction = 0.76f)
            }
        }
    } else {
        WorkshopLineSkeleton(typography.titleMedium, widthFraction = 0.36f)
        WorkshopLineSkeleton(typography.bodyMedium, widthFraction = 0.86f)
        WorkshopLineSkeleton(typography.bodySmall, widthFraction = 0.54f)
    }
}

@Composable
private fun WorkshopDecorCardSkeleton(group: String, index: Int) = WorkshopInfoCardContent {
    val typography = MaterialTheme.typography
    if (group == WORKSHOP_DECOR_SETS) {
        WorkshopLabels {
            WorkshopLineSkeleton(
                typography.titleMedium,
                widthFraction = 1f,
                modifier = Modifier.width(skeletonLabelWidth("研发工坊初始房间", typography.titleMedium))
            )
            WorkshopBadgeSkeleton("精致")
        }
    } else {
        WorkshopLineSkeleton(typography.titleMedium, widthFraction = if (index % 3 == 1) 0.56f else 0.38f)
    }
}

@Composable
private fun WorkshopBadgeSkeleton(label: String) {
    val labelStyle = MaterialTheme.typography.labelSmall.tacticalTabular()
    val height = extractionSkeletonLineHeight(labelStyle) + 6.dp
    ShimmerBox(Modifier.size(skeletonLabelWidth(label, labelStyle) + 16.dp, height), TacticalStyle.badgeShape)
}

@Composable
private fun WorkshopLineSkeleton(style: TextStyle, widthFraction: Float, modifier: Modifier = Modifier) {
    val lineHeight = extractionSkeletonLineHeight(style)
    Box(modifier.fillMaxWidth().height(lineHeight), contentAlignment = Alignment.CenterStart) {
        SkeletonTextLine(widthFraction = widthFraction, height = lineHeight * 0.62f)
    }
}

@Composable
private fun skeletonLabelWidth(text: String, style: TextStyle) = with(LocalDensity.current) {
    rememberTextMeasurer().measure(text, style, softWrap = false, maxLines = 1).size.width.toDp()
}
