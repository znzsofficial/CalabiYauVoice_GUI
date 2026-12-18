package com.nekolaska.calabiyau.feature.wiki.beginner

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.core.wiki.reading.GuideField
import com.nekolaska.calabiyau.feature.wiki.beginner.api.BeginnerGuideApi
import com.nekolaska.calabiyau.feature.wiki.beginner.model.*
import com.nekolaska.calabiyau.feature.wiki.hub.WikiReadingScaffold
import com.nekolaska.calabiyau.feature.wiki.hub.wikiReadingTopBarColors
import java.net.URI

@Composable
fun BeginnerGuideScreen(onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit) {
    val state = rememberLoadState(
        initial = BeginnerGuidePage(),
        cachedFetch = { BeginnerGuideApi.fetch(cacheOnly = true) },
        fetch = { force -> BeginnerGuideApi.fetch(forceRefresh = force, allowMemoryCache = false) }
    )
    RetryWikiReadOnReconnect(state)
    BeginnerGuidePageLayout(state, onBack, onOpenWikiUrl)
}

@Composable
internal fun BeginnerGuidePageLayout(
    state: LoadState<BeginnerGuidePage>,
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val settled = state.settledReadingData
    val selection = rememberReadingSelection(BEGINNER_GUIDE_PAGE, settled?.sections.orEmpty().map { it.id })
    val scrollStates = rememberSaveableStateHolder()
    val uriHandler = LocalUriHandler.current
    val linkError = stringResource(R.string.catalog_ui_open_failed)
    val showSnack = rememberSnackbarLauncher()
    val openLink: (String) -> Unit = { url ->
        if (runCatching { URI(url).host == "wiki.biligame.com" }.getOrDefault(false)) onOpenWikiUrl(url)
        else runCatching { uriHandler.openUri(url) }.onFailure { showSnack(linkError) }
    }
    WikiReadingScaffold(topBar = {
        WikiPageTopBar(
            title = stringResource(R.string.catalog_ui_guide), onBack = onBack,
            onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
            wikiUrl = BEGINNER_GUIDE_URL, onOpenWikiUrl = onOpenWikiUrl,
            colors = wikiReadingTopBarColors()
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            val current = state.data.sections.firstOrNull { it.id == selection.selectedKey } ?: state.data.sections.firstOrNull()
            if (current != null) HorizontalFilterChips(items = state.data.sections, selected = current,
                label = { it.title }, onSelected = { selection.select(it.id) }, modifier = Modifier.padding(horizontal = 16.dp))
            ApiResourceContent(
                state = state, modifier = Modifier.weight(1f), isDataEmpty = BeginnerGuidePage::isEmpty,
                retainedErrorMessage = ::retainedWikiPageError,
                loading = { BeginnerGuideSkeleton(it) }
            ) {
                val count = current?.let { it.blocks.size + if (it.title == "常见问题") 1 else 0 } ?: 0
                if (current != null) scrollStates.SaveableStateProvider(readingStateKey(current.id, count)) {
                    val saved = rememberReadingPosition(BEGINNER_GUIDE_PAGE, current.id, count)
                    val list = rememberLazyListState(saved.index, saved.offset)
                    if (settled != null && selection.selectedKey == current.id) {
                        SaveReadingPosition(BEGINNER_GUIDE_PAGE, current.id, count) {
                            if (list.isScrollInProgress || list.layoutInfo.totalItemsCount != count) null
                            else ReadingPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
                        }
                    }
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (current.title == "常见问题") {
                            item("source") {
                                Text(
                                    stringResource(R.string.catalog_ui_authors),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(current.blocks, key = { it.id }) { block -> GuideBlockContent(block, openLink) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideBlockContent(block: GuideBlock, onOpenLink: (String) -> Unit) {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    when (block) {
        is GuideBlock.Heading -> {
            val headingStyle = typography.titleMedium.tacticalTabular()
            val lineHeight = with(density) { headingStyle.lineHeight.toDp() }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                Box(Modifier.height(lineHeight), contentAlignment = Alignment.Center) {
                    Spacer(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                }
                Text(
                    block.title,
                    Modifier.weight(1f).semantics { heading() },
                    style = headingStyle,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        is GuideBlock.Term -> WikiRichText(
            block.content,
            onOpenLink,
            Modifier.padding(top = 8.dp).semantics { heading() },
            heading = true,
            style = typography.titleMedium.tacticalTabular()
        )
        is GuideBlock.Paragraph -> {
            val bodyStyle = typography.bodyLarge.tacticalTabular()
            val lineHeight = with(density) { bodyStyle.lineHeight.toDp() }
            val content: @Composable () -> Unit = {
                Row(
                    Modifier.fillMaxWidth().padding(start = ((block.depth - 1).coerceIn(0, 4) * 16).dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    block.marker?.let { marker ->
                        Box(
                            Modifier.widthIn(min = 12.dp).heightIn(min = lineHeight),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (marker == "•") {
                                Spacer(Modifier.size(5.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                            } else {
                                Text(marker, style = bodyStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    WikiRichText(block.content, onOpenLink, Modifier.weight(1f), style = bodyStyle)
                }
            }
            if (block.notice) Surface(
                shape = AppShapes.compactCard,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                Box(Modifier.padding(16.dp)) { content() }
            } else content()
        }
        is GuideBlock.Record -> GuideRecordCard(block, onOpenLink)
    }
}

@Composable
private fun GuideRecordCard(block: GuideBlock.Record, onOpenLink: (String) -> Unit) {
    val typography = MaterialTheme.typography
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = smoothCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(AppSpacing.large)) {
            val readingWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = if (
                readingWidth >= 268.dp &&
                block.fields.size == 2 &&
                block.fields.all { it.value.text.length <= 28 }
            ) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                WikiRichText(
                    content = block.title,
                    onOpenLink = onOpenLink,
                    modifier = Modifier.semantics { heading() },
                    heading = true,
                    style = typography.titleMedium.tacticalTabular()
                )
                block.fields.chunked(columns).forEach { rowFields ->
                    val equalHeight = rowFields.size > 1
                    Row(
                        Modifier.fillMaxWidth().then(if (equalHeight) Modifier.height(IntrinsicSize.Min) else Modifier),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                    ) {
                        val tileModifier = if (equalHeight) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f)
                        rowFields.forEach { field ->
                            GuideRecordFieldTile(field, tileModifier, onOpenLink)
                        }
                        if (rowFields.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideRecordFieldTile(field: GuideField, modifier: Modifier, onOpenLink: (String) -> Unit) {
    val typography = MaterialTheme.typography
    val plainValue = field.value.spans.none { it.url != null || it.bold }
    if (plainValue) {
        SelectionContainer(modifier) {
            TacticalSpecTile(
                label = field.label,
                value = field.value.text,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        TacticalSpecTileFrame(modifier, highlighted = false) {
            Text(field.label, style = typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            WikiRichText(
                content = field.value,
                onOpenLink = onOpenLink,
                style = typography.titleSmall.tacticalTabular().copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

@Composable
private fun BeginnerGuideSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val sourceHeight = with(density) { typography.labelMedium.lineHeight.toDp() }
    val headingHeight = with(density) { typography.titleMedium.lineHeight.toDp() }
    val paragraphHeight = with(density) { typography.bodyLarge.lineHeight.toDp() }
    val loadingLabel = stringResource(R.string.catalog_ui_loading_guide)
    LazyColumn(
        modifier = modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = loadingLabel
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        userScrollEnabled = false,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                repeat(3) { ShimmerBox(Modifier.weight(1f).height(maxOf(32.dp, sourceHeight + 12.dp)), AppShapes.chip) }
            }
        }
        items(3) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonTextLine(widthFraction = 0.45f, height = headingHeight)
                repeat(3) { line -> SkeletonTextLine(widthFraction = if (line == 2) 0.7f else 1f, height = paragraphHeight) }
            }
        }
    }
}
