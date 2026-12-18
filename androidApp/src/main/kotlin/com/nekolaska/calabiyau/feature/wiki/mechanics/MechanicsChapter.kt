package com.nekolaska.calabiyau.feature.wiki.mechanics

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsBlock
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsSection
import kotlinx.coroutines.launch

@Composable
internal fun MechanicsChapter(
    chapter: MechanicsSection,
    page: String,
    saveProgress: Boolean,
    roleShortcuts: List<MechanicsSection>,
    onSelectSection: (String) -> Unit,
    open: (String) -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onOpenCharacter: (String, String?) -> Unit
) {
    val strings = LocalResources.current
    val count = chapter.blocks.size + if (roleShortcuts.isEmpty()) 0 else 1
    val saved = rememberReadingPosition(page, chapter.id, count)
    val state = rememberLazyGridState(saved.index, saved.offset)
    if (saveProgress) {
        SaveReadingPosition(page, chapter.id, count) {
            if (state.isScrollInProgress || state.layoutInfo.totalItemsCount != count) null
            else ReadingPosition(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
        }
    }
    val scope = rememberCoroutineScope()
    val headings = remember(chapter.blocks) {
        chapter.blocks.mapIndexedNotNull { index, block ->
            (block as? MechanicsBlock.Heading)?.let { index to it }
        }
    }
    val hasContents = headings.size >= 3
    var showContents by remember(hasContents) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        if (hasContents) {
            MechanicsContentsControl(onClick = { showContents = true }) {
                Icon(Icons.AutoMirrored.Outlined.List, null, Modifier.size(AppSizes.iconSmall))
                Text(strings.getString(R.string.extras_contents))
            }
        }
        MechanicsChapterGrid(state = state, modifier = Modifier.weight(1f)) { horizontalCards ->
            // Only the character items share a row. Every other block starts a full-width row,
            // so chapter jumps and saved positions still address individual source blocks.
            items(
                items = chapter.blocks,
                key = { it.id },
                span = { GridItemSpan(if (it is MechanicsBlock.Character) 1 else maxLineSpan) },
                contentType = { it::class }
            ) { block ->
                when (block) {
                    is MechanicsBlock.Text -> MechanicsParagraph(block, open)
                    is MechanicsBlock.Heading -> MechanicsHeadingLine {
                        Text(
                            block.title,
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    is MechanicsBlock.Character -> MechanicsCharacterCard(block, horizontalCards, onOpenCharacter)
                    is MechanicsBlock.Record -> MechanicsRecordCard(block, open)
                    is MechanicsBlock.Video -> MechanicsVideoCard(block, open)
                    is MechanicsBlock.Image -> MechanicsImageCard(block, onOpenWikiUrl)
                }
            }
            if (roleShortcuts.isNotEmpty()) item(key = "role-shortcuts", span = { GridItemSpan(maxLineSpan) }) {
                MechanicsRoleShortcuts(roleShortcuts, onSelectSection)
            }
        }
    }
    if (hasContents && showContents) {
        val currentHeadingIndex by remember(headings, state) {
            derivedStateOf {
                val firstVisible = state.firstVisibleItemIndex
                headings.lastOrNull { [index, _] -> index <= firstVisible }?.first
            }
        }
        WikiSelectionSheet(title = strings.getString(R.string.extras_contents), onDismiss = { showContents = false }) {
            items(count = headings.size, key = { headings[it].second.id }) { position ->
                val [index, block] = headings[position]
                SelectionOptionRow(
                    label = block.title,
                    selected = index == currentHeadingIndex,
                    onClick = {
                        showContents = false
                        scope.launch { state.scrollToItem(index) }
                    }
                )
            }
        }
    }
}

@Composable
internal fun MechanicsContentsControl(onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    TextButton(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        modifier = Modifier.padding(horizontal = AppSpacing.screen - AppSpacing.medium).heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = AppSpacing.medium)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

@Composable
internal fun MechanicsChapterGrid(
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    userScrollEnabled: Boolean = true,
    content: LazyGridScope.(horizontalCards: Boolean) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val readingWidth = (maxWidth - AppSpacing.screen * 2) / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = when {
            readingWidth >= 520.dp -> 3
            readingWidth >= 288.dp -> 2
            else -> 1
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(
                start = AppSpacing.screen, top = AppSpacing.large, end = AppSpacing.screen, bottom = 24.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            userScrollEnabled = userScrollEnabled,
            content = { content(columns == 1) }
        )
    }
}

@Composable
internal fun MechanicsHeadingLine(skeleton: Boolean = false, content: @Composable () -> Unit) {
    val lineHeight = with(LocalDensity.current) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    Row(
        Modifier.fillMaxWidth().padding(top = AppSpacing.medium),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        Box(Modifier.height(lineHeight), contentAlignment = Alignment.Center) {
            if (skeleton) {
                ShimmerBox(Modifier.size(6.dp), CircleShape)
            } else {
                Spacer(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            }
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun MechanicsParagraph(block: MechanicsBlock.Text, open: (String) -> Unit) {
    MechanicsParagraphLine(block.depth, block.marker) { modifier ->
        WikiRichText(block.content, open, modifier)
    }
}

@Composable
internal fun MechanicsParagraphLine(
    depth: Int,
    marker: String?,
    skeleton: Boolean = false,
    content: @Composable (Modifier) -> Unit
) {
    if (depth <= 0 && marker == null) {
        content(Modifier.fillMaxWidth())
        return
    }
    val style = MaterialTheme.typography.bodyLarge
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    Row(
        Modifier.fillMaxWidth().padding(start = AppSpacing.large * (depth - 1).coerceIn(0, 4)),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)
    ) {
        // Leave the bullet gutter in place for list continuations without a marker.
        Box(Modifier.widthIn(min = 12.dp).heightIn(min = lineHeight), contentAlignment = Alignment.CenterStart) {
            when (marker) {
                "•" -> if (skeleton) {
                    ShimmerBox(Modifier.size(5.dp), CircleShape)
                } else {
                    Spacer(Modifier.size(5.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                }
                null -> Unit
                else -> Text(marker, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        content(Modifier.weight(1f))
    }
}
