package com.nekolaska.calabiyau.feature.wiki.story

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.RetryWikiReadOnReconnect
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.feature.wiki.WikiArticleImageCard
import com.nekolaska.calabiyau.feature.wiki.hasWikiArticleImage
import com.nekolaska.calabiyau.feature.wiki.story.api.StoryApi
import com.nekolaska.calabiyau.feature.wiki.story.api.StoryIndexApi
import com.nekolaska.calabiyau.feature.wiki.story.model.STORY_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.story.model.StoryEntry
import com.nekolaska.calabiyau.feature.wiki.story.model.StorySection

@Composable
fun StoryScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    StoryIndexScreen(
        api = StoryApi,
        wikiUrl = STORY_PAGE_URL,
        history = false,
        onBack = onBack,
        onOpenWikiUrl = onOpenWikiUrl,
        loading = { StorySkeleton(it) }
    )
}

@Composable
internal fun StoryIndexScreen(
    api: StoryIndexApi,
    wikiUrl: String,
    history: Boolean,
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    loading: @Composable (Modifier) -> Unit
) = key(api) {
    val strings = LocalResources.current
    val imageRetry = remember { mutableIntStateOf(0) }
    val state = rememberLoadState(
        initial = emptyList<StorySection>(),
        cachedFetch = { api.fetch(cacheOnly = true) },
        fetch = { force ->
            if (force) imageRetry.intValue++
            api.fetch(forceRefresh = force, allowMemoryCache = false)
        }
    )
    RetryWikiReadOnReconnect(state)

    Scaffold(
        topBar = {
            WikiPageTopBar(
                title = if (history) strings.getString(R.string.extras_history) else strings.getString(R.string.extras_story), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = wikiUrl, onOpenWikiUrl = onOpenWikiUrl
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            loading = loading
        ) { sections ->
            StoryIndexList(
                sections, history = history, articleFromCache = state.isOffline, loading = state.isLoading,
                imageRetry = imageRetry.intValue, onOpenWikiUrl = onOpenWikiUrl
            )
        }
    }
}

internal data class StoryIndexGroup(val key: String, val section: StorySection, val rows: List<List<StoryEntry>>) {
    // Parsers deduplicate URLs within each section. Keep keys independent of changing cover URLs.
    fun rowKey(row: List<StoryEntry>) = "row:$key:${row.first().url}"
}

internal fun storyIndexGroups(
    sections: List<StorySection>,
    history: Boolean,
    articleFromCache: Boolean,
    columns: Int = 2
): List<StoryIndexGroup> {
    val keys = catalogKeys(sections) { it.title }
    return sections.mapIndexed { index, section ->
        val rows = if (history) {
            val [covers, links] = section.entries.partition {
                hasWikiArticleImage(it.imageUrl, it.imageFileName, articleFromCache)
            }
            covers.chunked(columns) + links.chunked(columns)
        } else section.entries.chunked(columns)
        StoryIndexGroup(keys[index], section, rows)
    }
}

@Composable
internal fun StoryIndexLayout(
    modifier: Modifier = Modifier,
    loadingDescription: String? = null,
    content: LazyListScope.(columns: Int) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val available = maxWidth - AppSpacing.screen * 2 - AppSpacing.large
        val columns = if (available / LocalDensity.current.fontScale.coerceAtLeast(1f) >= 304.dp) 2 else 1
        LazyColumn(
            modifier = Modifier.fillMaxSize().semantics {
                if (loadingDescription != null) contentDescription = loadingDescription
            },
            contentPadding = PaddingValues(start = AppSpacing.screen, top = 10.dp, end = AppSpacing.screen, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(if (columns == 1) AppSpacing.large else AppSpacing.sectionGap),
            userScrollEnabled = loadingDescription == null
        ) { content(columns) }
    }
}

@Composable
private fun StoryIndexList(
    sections: List<StorySection>,
    history: Boolean,
    articleFromCache: Boolean,
    loading: Boolean,
    imageRetry: Int,
    onOpenWikiUrl: (String) -> Unit
) {
    StoryIndexLayout { columns ->
        val groups = storyIndexGroups(sections, history, articleFromCache, columns)
        groups.forEach { group ->
            item(key = "header:${group.key}") { StorySectionCard(group.section, history) }
            items(group.rows, key = group::rowKey) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                    row.forEach { entry ->
                        key(entry.url) {
                            if (hasWikiArticleImage(entry.imageUrl, entry.imageFileName, articleFromCache)) {
                                WikiArticleImageCard(
                                    title = entry.title,
                                    imageUrl = entry.imageUrl,
                                    imageFileName = entry.imageFileName,
                                    allowImageLookup = !articleFromCache && !loading,
                                    imageRetry = imageRetry,
                                    horizontal = columns == 1,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpenWikiUrl(entry.url) }
                                )
                            } else {
                                Surface(
                                    onClick = { onOpenWikiUrl(entry.url) },
                                    modifier = Modifier.weight(1f),
                                    shape = smoothCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(entry.title, Modifier.padding(16.dp), style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun StorySectionCard(section: StorySection?, history: Boolean) {
    Card(
        shape = AppShapes.card,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(Modifier.padding(AppSpacing.xLarge)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (section == null) {
                    ShimmerBox(Modifier.size(44.dp), AppShapes.compactCard)
                    Spacer(Modifier.width(16.dp))
                    SkeletonTextLine(widthFraction = 0.65f, height = with(LocalDensity.current) {
                        MaterialTheme.typography.titleLarge.lineHeight.toDp()
                    })
                    return@Row
                }
                Surface(
                    shape = smoothCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(
                        when {
                            history && ("编年史" in section.title || "体验服" in section.title || "移动端" in section.title) -> Icons.Outlined.Timeline
                            history -> Icons.Outlined.History
                            "角色" in section.title || "故事" in section.title -> Icons.AutoMirrored.Outlined.Article
                            else -> Icons.Outlined.AutoAwesome
                        },
                        contentDescription = null,
                        modifier = Modifier.padding(10.dp).size(24.dp)
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    section.description?.takeIf { it.isNotBlank() }?.let { description ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
