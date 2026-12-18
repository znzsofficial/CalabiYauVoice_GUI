package com.nekolaska.calabiyau.feature.wiki.game

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Coronavirus
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.retainedWikiPageError
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.feature.wiki.game.api.MobileGameModesApi
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideChapter
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModesPage
import com.nekolaska.calabiyau.feature.wiki.game.model.mobileRankedSections
import com.nekolaska.calabiyau.feature.wiki.hub.WikiReadingScaffold
import com.nekolaska.calabiyau.feature.wiki.hub.wikiReadingTopBarColors

private val rankedTitles = listOf("弦能排位", "晶源排位")

@Composable
internal fun MobileGameModesScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    isActive: () -> Boolean
) {
    val state = rememberLoadState(
        initial = MobileGameModesPage(),
        cachedFetch = { MobileGameModesApi.fetch(cacheOnly = true) },
        fetch = { force -> MobileGameModesApi.fetch(forceRefresh = force, allowMemoryCache = false) }
    )
    MobileGameModesPageLayout(state, onBack, onOpenWikiUrl, onOpenLink, isActive)
}

@Composable
internal fun MobileGameModesPageLayout(
    state: LoadState<MobileGameModesPage>,
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    isActive: () -> Boolean = { true },
    initialChapter: String? = null
) {
    val page = state.data
    val authoritative = !state.isLoading && !state.isOffline && !state.isShowingCachedPrefetch && state.error == null
    var chapterTitle by rememberSaveable { mutableStateOf(initialChapter) }
    val chapter = page.chapters.firstOrNull { it.title == chapterTitle }
    val readingChapter = chapter != null || (chapterTitle != null && page.chapters.isEmpty())
    val readingStates = rememberSaveableStateHolder()
    LaunchedEffect(chapterTitle, chapter, authoritative) {
        if (authoritative && page.chapters.isNotEmpty() && chapter == null) chapterTitle = null
    }
    val back: () -> Unit = {
        if (isActive()) {
            if (chapterTitle != null) chapterTitle = null else onBack()
        }
    }
    if (!LocalInspectionMode.current) BackHandler(enabled = readingChapter && isActive(), onBack = back)
    WikiReadingScaffold(topBar = {
        WikiPageTopBar(
            title = chapter?.title ?: stringResource(R.string.catalog_ui_mobile_modes), onBack = back,
            backDescription = if (readingChapter) stringResource(R.string.catalog_ui_back_modes) else stringResource(R.string.catalog_ui_back),
            onRefresh = { if (isActive()) state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
            wikiUrl = MobileGameModes.overviewUrl, onOpenWikiUrl = onOpenWikiUrl,
            colors = wikiReadingTopBarColors()
        )
    }) { padding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            isDataEmpty = { it.chapters.isEmpty() },
            retainedErrorMessage = ::retainedWikiPageError,
            loading = { MobileModesSkeleton(it) }
        ) {
            val key = chapter?.let { "chapter:${it.title}" } ?: "directory"
            readingStates.SaveableStateProvider(key) {
                if (chapter == null) MobileModesDirectory(page, onOpenLink) { title ->
                    if (isActive()) chapterTitle = title
                } else MobileModeChapter(chapter, onOpenLink)
            }
        }
    }
}

@Composable
private fun MobileModesDirectory(page: MobileGameModesPage, onOpenLink: (String) -> Unit, onOpenChapter: (String) -> Unit) {
    val ranked = remember(page) { rankedTitles.mapNotNull { title -> page.chapters.firstOrNull { it.title == title } } }
    val otherModes = remember(page, ranked) {
        page.chapters.filterNot { it in ranked }.sortedBy { if (it.title == MobileGameModes.QIUQIU.displayName) 0 else 1 }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
    ) {
        if (ranked.isNotEmpty()) item("ranking-heading") { MobileModesHeading(stringResource(R.string.catalog_ui_ranked)) }
        if (ranked.isNotEmpty()) item("ranking-links") { MobileRankDirectory(ranked, onOpenChapter) }
        items(otherModes, key = { it.title }) { entry ->
            MobileModeGroup(entry, onOpenLink, onOpenChapter)
        }
    }
}

@Composable
private fun MobileRankDirectory(chapters: List<FieldGuideChapter>, onOpenChapter: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
        for (chapter in chapters) {
            val isStringRanked = chapter.title == rankedTitles.first()
            Surface(
                onClick = { onOpenChapter(chapter.title) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = AppShapes.card,
                color = if (isStringRanked) colors.primaryContainer else colors.secondaryContainer,
                contentColor = if (isStringRanked) colors.onPrimaryContainer else colors.onSecondaryContainer
            ) {
                Column(Modifier.heightIn(min = 76.dp).padding(AppSpacing.large),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (isStringRanked) Icons.Outlined.EmojiEvents else Icons.Outlined.Coronavirus, null, Modifier.size(21.dp))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(19.dp))
                    }
                    Text(chapter.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun MobileModeGroup(chapter: FieldGuideChapter, onOpenLink: (String) -> Unit, onOpenChapter: (String) -> Unit) {
    val links = chapter.blocks.filter(FieldGuideBlock::isModeButton)
    val hasOtherContent = chapter.blocks.any {
        !it.isModeButton && !(it.kind == FieldGuideBlock.Kind.HEADING && it.content.text == "支持模式")
    }
    val standalone = links.singleOrNull()?.takeIf { it.content.text == chapter.title && !hasOtherContent }
    if (standalone != null) {
        MobileModeLink(standalone, onOpenLink, modifier = Modifier.padding(top = AppSpacing.small))
        return
    }
    Column(Modifier.padding(top = AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
        MobileModesHeading(chapter.title)
        if (links.isNotEmpty()) {
            Surface(shape = AppShapes.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column {
                    links.forEachIndexed { index, link ->
                        if (index != 0) HorizontalDivider(Modifier.padding(horizontal = AppSpacing.screen))
                        MobileModeLink(link, onOpenLink, grouped = true)
                    }
                }
            }
        }
        if (hasOtherContent || links.isEmpty()) {
            TextButton(onClick = { onOpenChapter(chapter.title) }) { Text(stringResource(R.string.catalog_ui_read_mode)) }
        }
    }
}

@Composable
private fun MobileModeLink(block: FieldGuideBlock, onOpenLink: (String) -> Unit, modifier: Modifier = Modifier, grouped: Boolean = false) {
    val link = block.content.spans.singleOrNull() ?: return
    val url = link.url ?: return
    ModeDirectoryRow(
        title = link.text,
        icon = gameModeIcon(link.text),
        modifier = modifier,
        mobileOnly = link.text == MobileGameModes.SOLO.displayName || link.text == MobileGameModes.QIUQIU.displayName,
        grouped = grouped,
        onClick = { onOpenLink(url) }
    )
}

@Composable
private fun ModeDirectoryRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    mobileOnly: Boolean = false,
    grouped: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = if (grouped) smoothCornerShape(6.dp) else AppShapes.card,
        color = colors.surfaceContainerLow,
        contentColor = colors.onSurface
    ) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(horizontal = AppSpacing.screen, vertical = AppSpacing.medium),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium), verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = AppShapes.compactCard,
                color = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer
            ) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(20.dp)) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (mobileOnly) Text(stringResource(R.string.catalog_ui_mobile_only), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun MobileModeChapter(chapter: FieldGuideChapter, onOpenLink: (String) -> Unit) {
    val ranked = remember(chapter) { chapter.mobileRankedSections() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (ranked == null) FieldGuideChapterPage(chapter, onOpenLink)
        else MobileRankedModeReader(ranked, onOpenLink)
    }
}

@Composable
internal fun MobileModesHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun ModeWikiLink(label: String, url: String, onOpenLink: (String) -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = { onOpenLink(url) }, modifier = modifier.heightIn(min = 48.dp), shape = AppShapes.compactCard) {
        Text(label, Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(AppSpacing.small))
        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
    }
}

@Composable
private fun MobileModesSkeleton(modifier: Modifier) {
    val loadingLabel = stringResource(R.string.catalog_ui_loading_mobile)
    Box(modifier.fillMaxSize().clearAndSetSemantics {
        contentDescription = loadingLabel
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }, contentAlignment = Alignment.TopCenter) {
        ShimmerGroup {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = false,
                contentPadding = PaddingValues(AppSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                item { SkeletonTextLine(widthFraction = .36f, height = 24.dp) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                    ) {
                        ShimmerBox(Modifier.weight(1f).height(76.dp), AppShapes.card)
                        ShimmerBox(Modifier.weight(1f).height(76.dp), AppShapes.card)
                    }
                }
                item {
                    Spacer(Modifier.height(AppSpacing.small))
                    ShimmerBox(Modifier.fillMaxWidth().height(68.dp), AppShapes.card)
                }
                item { SkeletonTextLine(widthFraction = .32f, height = 24.dp) }
                items(2) {
                    ShimmerBox(Modifier.fillMaxWidth().height(52.dp), AppShapes.card)
                }
            }
        }
    }
}
