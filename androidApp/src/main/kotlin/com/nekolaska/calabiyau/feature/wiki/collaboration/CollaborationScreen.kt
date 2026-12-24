package com.nekolaska.calabiyau.feature.wiki.collaboration

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.collaboration.api.CollaborationApi
import com.nekolaska.calabiyau.feature.wiki.collaboration.model.*
import com.nekolaska.calabiyau.core.ui.AppShapes

private const val FILTER_ALL = "全部"
private const val FILTER_TIMELINE = "时间轴"
private const val FILTER_DETAIL = "联动详情"

@Composable
fun CollaborationScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val state = rememberLoadState(
        initial = CollaborationPage(
            timelineYears = emptyList(),
            events = emptyList()
        ),
        cachedFetch = { CollaborationApi.fetch(cacheOnly = true) },
        fetch = { force -> CollaborationApi.fetch(forceRefresh = force, allowMemoryCache = false) }
    )
    RetryWikiReadOnReconnect(state)
    var keyword by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(FILTER_ALL) }
    var previewImage by remember { mutableStateOf<String?>(null) }

    val labels = mapOf(FILTER_ALL to stringResource(R.string.catalog_ui_all),
        FILTER_TIMELINE to stringResource(R.string.catalog_ui_timeline), FILTER_DETAIL to stringResource(R.string.catalog_ui_collab_details))
    val page = state.data
    val timeline = remember(page.timelineYears) {
        catalogKeys(page.timelineYears, CollaborationTimelineYear::year).zip(page.timelineYears)
    }
    val events = remember(page.events) {
        catalogKeys(page.events) { "${it.title}:${it.sectionTitle}" }.zip(page.events)
    }
    val filteredTimeline = remember(timeline, keyword, selectedFilter) {
        if (selectedFilter == FILTER_DETAIL) emptyList() else timeline.mapNotNull { [key, year] ->
            val items = year.items.filter { item ->
                keyword.isBlank() || year.year.contains(keyword, true) || item.date.contains(keyword, true) || item.title.contains(keyword, true)
            }
            if (items.isEmpty()) null else key to year.copy(items = items)
        }
    }
    val filteredEvents = remember(events, keyword, selectedFilter) {
        if (selectedFilter == FILTER_TIMELINE) emptyList() else events.filter { [_, event] ->
            keyword.isBlank() || event.title.contains(keyword, true) ||
                event.sectionTitle.orEmpty().contains(keyword, true) ||
                event.date.orEmpty().contains(keyword, true) ||
                event.theme.orEmpty().contains(keyword, true) ||
                event.content.contains(keyword, true)
        }
    }

    Scaffold(
        topBar = {
            WikiPageTopBar(
                title = stringResource(R.string.catalog_ui_collab), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = COLLABORATION_PAGE_URL, onOpenWikiUrl = onOpenWikiUrl
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            isDataEmpty = { it.timelineYears.isEmpty() && it.events.isEmpty() },
            enablePullToRefresh = false,
            loading = { mod -> CollaborationSkeleton(mod) }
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
                        placeholder = stringResource(R.string.catalog_ui_collab_hint)
                    )
                }
                item {
                    HorizontalFilterChips(
                        items = listOf(FILTER_ALL, FILTER_TIMELINE, FILTER_DETAIL),
                        selected = selectedFilter,
                        label = { labels.getValue(it) },
                        onSelected = { selectedFilter = it }
                    )
                }
                if (filteredTimeline.isEmpty() && filteredEvents.isEmpty()) {
                    item {
                        CatalogEmptyResults(message = stringResource(R.string.catalog_ui_no_collab), onClear = {
                            keyword = ""
                            selectedFilter = FILTER_ALL
                        })
                    }
                }
                if (filteredTimeline.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.catalog_ui_timeline), filteredTimeline.sumOf { it.second.items.size }, Icons.Outlined.Schedule) }
                    items(filteredTimeline, key = { "year:${it.first}" }) { [_, year] ->
                        TimelineYearCard(year)
                    }
                }
                if (filteredEvents.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.catalog_ui_collab_details), filteredEvents.size, Icons.Outlined.Handshake) }
                    items(filteredEvents, key = { "event:${it.first}" }) { [_, event] ->
                        CollaborationEventCard(event = event, onPreviewImage = { previewImage = it })
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }

    previewImage?.let { imageUrl ->
        ImagePreviewDialog(
            model = imageUrl,
            contentDescription = stringResource(R.string.catalog_ui_collab_image),
            onDismiss = { previewImage = null }
        )
    }
}

@Composable
private fun SectionTitle(title: String, count: Int, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Surface(
            shape = AppShapes.sectionIcon,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(8.dp).size(20.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(stringResource(R.string.catalog_ui_items, count.toString()), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TimelineYearCard(year: CollaborationTimelineYear) {
    Card(shape = AppShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = AppShapes.sectionIcon,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.padding(8.dp).size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(year.year, style = MaterialTheme.typography.titleMedium.tacticalTabular(), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(stringResource(R.string.catalog_ui_items, year.items.size.toString()), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            year.items.forEachIndexed { index, item ->
                TimelineItemRow(item)
                if (index != year.items.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }
        }
    }
}

@Composable
private fun TimelineItemRow(item: CollaborationTimelineItem) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(
                item.date.ifBlank { stringResource(R.string.catalog_ui_date_missing) },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        Text(
            item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically)
        )
    }
}

@Composable
private fun CollaborationEventCard(event: CollaborationEvent, onPreviewImage: (String) -> Unit) {
    Card(shape = AppShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = AppShapes.sectionIcon,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(Icons.Outlined.Handshake, contentDescription = null, modifier = Modifier.padding(8.dp).size(20.dp))
                }
                Text(event.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            event.sectionTitle?.takeIf { it.isNotBlank() }?.let { section ->
                Surface(shape = AppShapes.compactCard, color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text(
                        section,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                event.date?.takeIf { it.isNotBlank() }?.let { InfoPill(Icons.Outlined.Schedule, it) }
                event.theme?.takeIf { it.isNotBlank() }?.let { InfoPill(Icons.Outlined.Title, it) }
            }
            if (event.content.isNotBlank()) {
                Surface(
                    shape = AppShapes.mediaCard,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Text(
                        event.content,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            event.publishInfo?.takeIf { it.isNotBlank() }?.let { publishInfo ->
                Surface(shape = AppShapes.sectionIcon, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(
                        publishInfo,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            event.imageUrls.forEach { imageUrl ->
                EventImage(imageUrl = imageUrl, onClick = { onPreviewImage(imageUrl) })
            }
        }
    }
}

@Composable
private fun InfoPill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(text, style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun EventImage(imageUrl: String, onClick: () -> Unit) {
    Card(onClick = onClick, shape = AppShapes.detailCard, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Box(contentAlignment = Alignment.BottomEnd) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            )
            FrostedOverlayPill(modifier = Modifier.padding(10.dp)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.catalog_ui_view_image), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
