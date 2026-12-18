package com.nekolaska.calabiyau.feature.wiki.game

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SelectionOptionRow
import com.nekolaska.calabiyau.core.ui.WikiRichText
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock.Kind
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideChapter
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideSection
import com.nekolaska.calabiyau.feature.wiki.game.model.sectionAt
import com.nekolaska.calabiyau.feature.wiki.game.model.sections
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun FieldGuideChapterPage(chapter: FieldGuideChapter, onOpenLink: (String) -> Unit) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val sections = remember(chapter) { chapter.sections() }
    // A short last section (or a whole short chapter) may fit without its title reaching the top.
    var endTarget by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(state, endTarget) {
        if (endTarget >= 0) {
            snapshotFlow { state.layoutInfo.totalItemsCount > 0 && state.canScrollForward }.first { it }
            endTarget = -1
        }
    }
    val current by remember(sections, state) {
        derivedStateOf {
            val top = state.firstVisibleItemIndex
            val block = if (state.canScrollForward) top else endReadingBlock(
                visible = top..(state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: top),
                atStart = !state.canScrollBackward, selected = endTarget
            )
            sections.sectionAt(block)
        }
    }
    var showContents by remember(chapter.title) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        val titleStyle = MaterialTheme.typography.titleLarge.tacticalTabular()
        val titleLineHeight = with(LocalDensity.current) { titleStyle.lineHeight.toDp() }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                Box(Modifier.height(titleLineHeight), contentAlignment = Alignment.Center) {
                    Spacer(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                }
                Text(
                    current?.label ?: chapter.title,
                    Modifier.semantics { heading() },
                    style = titleStyle,
                    fontWeight = FontWeight.Bold
                )
            }
            if (sections.isNotEmpty()) TextButton(
                onClick = { showContents = true },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.List, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.catalog_ui_chapter_contents))
            }
        }
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(AppSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) { fieldGuideContent(chapter, onOpenLink) }
    }
    if (showContents) FieldGuideContents(sections, current, onDismiss = { showContents = false }) { section ->
        showContents = false
        scope.launch {
            val target = section.blocks.first
            state.scrollToItem(target)
            endTarget = if (state.canScrollForward) -1 else target
        }
    }
}

/** At the scroll limit several section titles can share one physical scroll position. */
internal fun endReadingBlock(visible: IntRange, atStart: Boolean, selected: Int): Int = when {
    selected in visible -> selected
    atStart -> visible.first
    else -> visible.last
}

@Composable
private fun FieldGuideContents(
    sections: List<FieldGuideSection>, current: FieldGuideSection?,
    onDismiss: () -> Unit, onSelect: (FieldGuideSection) -> Unit
) {
    val activeIndex = sections.indexOf(current).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (activeIndex - 1).coerceAtLeast(0))
    WikiSheetFrame(onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
            Text(stringResource(R.string.catalog_ui_chapter_contents), Modifier.padding(horizontal = AppSpacing.screen).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                state = listState,
                contentPadding = PaddingValues(AppSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                sections.forEachIndexed { index, section ->
                    val isParent = (sections.getOrNull(index + 1)?.depth ?: -1) > section.depth
                    val row: @Composable () -> Unit = {
                        SelectionOptionRow(
                            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(start = (section.depth * 14).dp,
                                    top = if (section.depth == 0 && index > 0) AppSpacing.medium else 0.dp)
                                .then(if (isParent) Modifier.semantics { heading() } else Modifier),
                            label = section.label, selected = section == current, onClick = { onSelect(section) }
                        )
                    }
                    if (section.depth == 0) stickyHeader(key = section.blocks.first) { row() }
                    else item(key = section.blocks.first) { row() }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppSpacing.screen, vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(onClick = onDismiss, shape = AppShapes.capsule) {
                    Text(stringResource(R.string.catalog_ui_close))
                }
            }
        }
    }
}

internal fun LazyListScope.fieldGuideContent(chapter: FieldGuideChapter, openLink: (String) -> Unit) {
    items(chapter.blocks.size, contentType = { chapter.blocks[it].kind }) { index ->
        val block = chapter.blocks[index]
        when (block.kind) {
            Kind.HEADING -> {
                val headingStyle = MaterialTheme.typography.titleMedium.tacticalTabular()
                val lineHeight = with(LocalDensity.current) { headingStyle.lineHeight.toDp() }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                ) {
                    Box(Modifier.height(lineHeight), contentAlignment = Alignment.Center) {
                        Spacer(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                    }
                    WikiRichText(
                        block.content,
                        openLink,
                        Modifier.weight(1f).semantics { heading() },
                        heading = true,
                        style = headingStyle
                    )
                }
            }
            Kind.TEXT -> WikiRichText(
                block.content,
                openLink,
                style = MaterialTheme.typography.bodyLarge.tacticalTabular()
            )
            Kind.LINK -> TextButton(
                onClick = { block.content.spans.single().url?.let(openLink) },
                modifier = Modifier.heightIn(min = 48.dp),
                shape = AppShapes.compactCard
            ) {
                Text(block.content.text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge.tacticalTabular())
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
            Kind.RECORD -> Surface(shape = AppShapes.compactCard, color = MaterialTheme.colorScheme.surfaceContainer) {
                WikiRichText(
                    block.content,
                    openLink,
                    Modifier.fillMaxWidth().padding(14.dp),
                    style = MaterialTheme.typography.bodyLarge.tacticalTabular()
                )
            }
        }
    }
}
