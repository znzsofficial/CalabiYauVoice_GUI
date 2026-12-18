package com.nekolaska.calabiyau.feature.wiki.meme

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.HorizontalFilterChips
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.meme.api.MemeApi
import com.nekolaska.calabiyau.feature.wiki.meme.model.MEME_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.meme.model.MemeEntry
import com.nekolaska.calabiyau.feature.wiki.meme.model.MemeOfficialIssue
import com.nekolaska.calabiyau.feature.wiki.meme.model.MemePage

private const val FILTER_ALL = "全部"
private const val FILTER_OFFICIAL = "官方编写"
private const val FILTER_EDITOR = "编辑编写"

@Composable
fun MemeScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    val state = rememberLoadState(
        initial = MemePage(
            officialIssues = emptyList(),
            editorEntries = emptyList()
        ),
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { MemeApi.fetch(cacheOnly = true) },
        fetch = { force -> MemeApi.fetch(forceRefresh = force) }
    )
    var keyword by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(FILTER_ALL) }
    var previewIssue by remember { mutableStateOf<MemeOfficialIssue?>(null) }

    val page = state.data
    val filteredIssues = remember(page.officialIssues, keyword, selectedFilter) {
        if (selectedFilter == FILTER_EDITOR) emptyList() else page.officialIssues.filter { issue ->
            keyword.isBlank() || issue.title.contains(keyword, true)
        }
    }
    val filteredEntries = remember(page.editorEntries, keyword, selectedFilter) {
        if (selectedFilter == FILTER_OFFICIAL) emptyList() else page.editorEntries.filter { entry ->
            keyword.isBlank() || entry.title.contains(keyword, true) || entry.description.contains(keyword, true)
        }
    }

    Scaffold(
        topBar = {
            WikiPageTopBar(
                title = strings.getString(R.string.quick_memes), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = MEME_PAGE_URL, onOpenWikiUrl = onOpenWikiUrl
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            isDataEmpty = { it.officialIssues.isEmpty() && it.editorEntries.isEmpty() },
            enablePullToRefresh = false,
            loading = { mod -> MemeSkeleton(mod) }
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SearchBar(
                        keyword = keyword,
                        onKeywordChange = { keyword = it },
                        onClear = { keyword = "" },
                        isSearching = false,
                        placeholder = strings.getString(R.string.extras_search_memes)
                    )
                }
                item {
                    HorizontalFilterChips(
                        items = listOf(FILTER_ALL, FILTER_OFFICIAL, FILTER_EDITOR),
                        selected = selectedFilter,
                        label = {
                            when (it) {
                                FILTER_OFFICIAL -> strings.getString(R.string.extras_official)
                                FILTER_EDITOR -> strings.getString(R.string.extras_editors)
                                else -> strings.getString(R.string.page_all)
                            }
                        },
                        onSelected = { selectedFilter = it }
                    )
                }
                if (filteredIssues.isEmpty() && filteredEntries.isEmpty()) {
                    item {
                        CatalogEmptyResults(message = strings.getString(R.string.extras_no_memes), onClear = {
                            keyword = ""
                            selectedFilter = FILTER_ALL
                        })
                    }
                }
                if (filteredIssues.isNotEmpty()) {
                    item { SectionHeader(strings.getString(R.string.extras_official), filteredIssues.size, Icons.Outlined.CollectionsBookmark) }
                    items(filteredIssues, key = { "issue:${it.title}" }) { issue ->
                        OfficialIssueCard(issue = issue, onClick = { previewIssue = issue })
                    }
                }
                if (filteredEntries.isNotEmpty()) {
                    item { SectionHeader(strings.getString(R.string.extras_editors), filteredEntries.size, Icons.AutoMirrored.Outlined.MenuBook) }
                    items(filteredEntries, key = { "entry:${it.title}" }) { entry ->
                        MemeEntryCard(entry)
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }

    previewIssue?.imageUrl?.let { imageUrl ->
        ImagePreviewDialog(
            model = imageUrl,
            contentDescription = previewIssue?.title.orEmpty(),
            onDismiss = { previewIssue = null }
        )
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val strings = LocalResources.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Surface(
            shape = smoothCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.padding(8.dp).size(20.dp)
            )
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Surface(shape = smoothCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(strings.getString(R.string.extras_items, count), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OfficialIssueCard(issue: MemeOfficialIssue, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        enabled = !issue.imageUrl.isNullOrBlank(),
        shape = AppShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!issue.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = issue.imageUrl,
                    contentDescription = issue.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                )
            } else {
                Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                issue.title,
                modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 16.dp),
                style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MemeEntryCard(entry: MemeEntry) {
    Card(
        shape = AppShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = smoothCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Icon(
                        Icons.Outlined.ChatBubbleOutline,
                        contentDescription = null,
                        modifier = Modifier.padding(6.dp).size(18.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            
            Surface(
                shape = smoothCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Text(
                    entry.description,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
