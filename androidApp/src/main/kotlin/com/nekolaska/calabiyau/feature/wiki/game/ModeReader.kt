package com.nekolaska.calabiyau.feature.wiki.game

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SelectionOptionRow
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.core.ui.rememberSectionSelection
import com.nekolaska.calabiyau.core.ui.shimmerEffect
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.model.EXTRACTION_MODE_PAGE
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideChapter
import com.nekolaska.calabiyau.feature.wiki.game.model.GameModeDetail
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.game.model.ModeEntry

private const val OVERVIEW_TITLE = "模式介绍"

/** A single-mode destination is a reading page rather than a one-row collapsible directory. */
@Composable
internal fun ModeReader(mode: GameModeDetail, onMap: (String) -> Unit, onOpenLink: (String) -> Unit) {
    ModeChapterReader(mode.name, mode.chapters, onOpenLink) { ModeOverview(mode, onMap) }
}

@Composable
internal fun ModeChapterReader(
    pageKey: String,
    chapters: List<FieldGuideChapter>,
    onOpenLink: (String) -> Unit,
    selectorLabel: String = stringResource(R.string.catalog_ui_chapter),
    overview: (@Composable () -> Unit)? = null
) {
    val hasOverview = overview != null
    val titles = remember(chapters, hasOverview) {
        if (chapters.isEmpty()) emptyList()
        else listOfNotNull(OVERVIEW_TITLE.takeIf { hasOverview }) + chapters.map { it.title }
    }
    // A legacy offline prefetch contains only the overview; it must not reset a restored chapter.
    val selection = rememberSectionSelection(pageKey, titles)
    val current = selection.selectedKey?.takeIf { it in titles } ?: titles.firstOrNull() ?: OVERVIEW_TITLE
    val chapter = chapters.firstOrNull { it.title == current }
    val scrollStates = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (titles.size > 1) {
            var showChapters by remember { mutableStateOf(false) }
            val overviewLabel = stringResource(R.string.catalog_ui_overview)
            ModeChapterSelector(stringResource(R.string.catalog_ui_chapter_label, selectorLabel, if (hasOverview && current == OVERVIEW_TITLE) overviewLabel else current), onClick = { showChapters = true })
            if (showChapters) WikiSelectionSheet(stringResource(R.string.catalog_ui_select, selectorLabel), onDismiss = { showChapters = false }) {
                items(titles, key = { it }) { title ->
                    SelectionOptionRow(label = if (hasOverview && title == OVERVIEW_TITLE) overviewLabel else title, selected = title == current, onClick = {
                        selection.select(title); showChapters = false
                    })
                }
            }
        }
        scrollStates.SaveableStateProvider(current) {
            if (chapter == null) overview?.invoke()
            else FieldGuideChapterPage(chapter, onOpenLink)
        }
    }
}

@Composable
private fun ModeChapterSelector(label: String, onClick: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen)) {
        val shape = AppShapes.compactCard
        val modifier = Modifier.heightIn(min = 48.dp)
        FilledTonalButton(
            onClick = { onClick?.invoke() },
            enabled = onClick != null,
            modifier = if (onClick == null) modifier.clip(shape).shimmerEffect() else modifier,
            shape = shape,
            colors = ButtonDefaults.filledTonalButtonColors(
                disabledContainerColor = Color.Transparent,
                disabledContentColor = Color.Transparent
            )
        ) {
            Text(label, Modifier.weight(1f, fill = false))
            Icon(Icons.Outlined.ExpandMore, contentDescription = null)
        }
    }
}

@Composable
private fun ModeOverviewList(
    userScrollEnabled: Boolean = true,
    content: LazyListScope.() -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.large),
        userScrollEnabled = userScrollEnabled,
        content = content
    )
}

@Composable
private fun ModeOverview(mode: GameModeDetail, onMap: (String) -> Unit) {
    val paragraphs = remember(mode.settings) { mode.settings.split("\n\n").filter(String::isNotBlank) }
    ModeOverviewList {
        item("summary") {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                Text(mode.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                if (mode.mobileOnly) MobileOnlyBadge()
                if (mode.summary.isNotBlank()) SelectionContainer {
                    Text(mode.summary, style = MaterialTheme.typography.bodyLarge.tacticalTabular())
                }
            }
        }
        if (mode.tutorial.isNotBlank()) item("tutorial") { ModeOverviewSection(stringResource(R.string.catalog_ui_tutorial), mode.tutorial) }
        if (mode.maps.isNotEmpty()) item("maps") {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                ModeSectionHeading(stringResource(R.string.catalog_ui_maps))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                    mode.maps.forEach { name ->
                        FilledTonalButton(onClick = { onMap(name) }, shape = AppShapes.capsule, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Outlined.Map, contentDescription = null, Modifier.size(20.dp))
                            Spacer(Modifier.width(AppSpacing.medium))
                            Text(name)
                        }
                    }
                }
            }
        }
        if (mode.winCondition.isNotBlank()) item("win") { ModeOverviewSection(stringResource(R.string.catalog_ui_win), mode.winCondition) }
        if (paragraphs.isNotEmpty()) item("settings-title") { ModeSectionHeading(stringResource(R.string.catalog_ui_rules)) }
        items(paragraphs.size, key = { "paragraph:$it" }) { index ->
            SelectionContainer { ModeRuleText(paragraphs[index]) }
        }
    }
}

@Composable
private fun ModeOverviewSection(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        ModeSectionHeading(title)
        SelectionContainer { ModeRuleText(text) }
    }
}

@Composable
internal fun ModeRuleText(text: String) {
    val lines = remember(text) { text.lines() }
    val style = MaterialTheme.typography.bodyMedium.tacticalTabular()
    if (lines.none { it.startsWith("• ") }) {
        Text(text, style = style)
        return
    }
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    Column {
        lines.forEach { line ->
            if (line.startsWith("• ")) {
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Box(Modifier.height(lineHeight), contentAlignment = Alignment.Center) {
                        Spacer(Modifier.size(4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, AppShapes.capsule))
                    }
                    Text(line.removePrefix("• "), Modifier.weight(1f), style = style)
                }
            } else Text(line, style = style)
        }
    }
}

@Composable
internal fun MobileOnlyBadge() {
    Surface(shape = AppShapes.capsule, color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Text(stringResource(R.string.catalog_ui_mobile_only), Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.xSmall),
            style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun ModeReaderSkeleton(modifier: Modifier, mode: ModeEntry) = ShimmerGroup {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val titleHeight = with(density) { typography.headlineSmall.lineHeight.toDp() }
    val headingHeight = with(density) { typography.titleMedium.lineHeight.toDp() }
    val bodyHeight = with(density) { typography.bodyMedium.lineHeight.toDp() }
    val summaryHeight = with(density) { typography.bodyLarge.lineHeight.toDp() }
    val badgeHeight = with(density) { typography.labelSmall.lineHeight.toDp() } + AppSpacing.xSmall * 2
    val qiuqiu = mode == MobileGameModes.QIUQIU
    val loadingLabel = stringResource(R.string.catalog_ui_loading_overview)
    Column(modifier.fillMaxSize().clearAndSetSemantics {
        contentDescription = loadingLabel
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }) {
        if (qiuqiu || mode.pageName == EXTRACTION_MODE_PAGE) ModeChapterSelector(label = stringResource(R.string.catalog_ui_chapter_label, stringResource(R.string.catalog_ui_chapter), stringResource(R.string.catalog_ui_overview)))
        ModeOverviewList(userScrollEnabled = false) {
            item("summary") {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    SkeletonTextLine(widthFraction = 0.42f, height = titleHeight)
                    if (mode.mobileOnly) ShimmerBox(Modifier.fillMaxWidth(0.30f).height(badgeHeight), AppShapes.capsule)
                    if (!qiuqiu) {
                        SkeletonTextLine(widthFraction = 0.88f, height = summaryHeight)
                        SkeletonTextLine(widthFraction = 0.64f, height = summaryHeight)
                    }
                }
            }
            if (mode.mobileOnly) item("tutorial") {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    SkeletonTextLine(widthFraction = 0.32f, height = headingHeight)
                    repeat(3) { SkeletonTextLine(widthFraction = 0.96f, height = bodyHeight) }
                }
            }
            if (!qiuqiu) item("maps") {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                    SkeletonTextLine(widthFraction = 0.32f, height = headingHeight)
                    ShimmerBox(Modifier.fillMaxWidth(0.34f).height(48.dp), AppShapes.capsule)
                }
            }
            items(2) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    SkeletonTextLine(widthFraction = 0.32f, height = headingHeight)
                    repeat(2) { SkeletonTextLine(widthFraction = 0.88f, height = bodyHeight) }
                }
            }
        }
    }
}
