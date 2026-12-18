package com.nekolaska.calabiyau.feature.wiki.bgm

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.media.AudioPlayButton
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.RetryWikiReadOnReconnect
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.bgm.api.BgmApi
import com.nekolaska.calabiyau.feature.wiki.bgm.model.BGM_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.bgm.model.BgmAlbum
import com.nekolaska.calabiyau.feature.wiki.bgm.model.BgmPage
import com.nekolaska.calabiyau.feature.wiki.bgm.model.BgmTrack

private const val FILTER_ALL = "全部"
private const val GROUP_CATEGORY = "分类"
private const val GROUP_CHARACTER = "角色"
private const val GROUP_ALBUM = "专辑"

@Composable
fun BgmScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val state = rememberLoadState(
        initial = BgmPage(tracks = emptyList(), albums = emptyList(), lyricSections = emptyList()),
        cachedFetch = { BgmApi.fetch(cacheOnly = true) },
        fetch = { force -> BgmApi.fetch(forceRefresh = force, allowMemoryCache = false) }
    )
    RetryWikiReadOnReconnect(state)
    var keyword by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(FILTER_ALL) }
    var groupMode by remember { mutableStateOf(GROUP_CATEGORY) }
    var showFilterSheet by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { AudioPlayerManager.stop() }
    }

    val page = state.data
    val categories = remember(page.tracks) {
        listOf(FILTER_ALL) + page.tracks.map { it.category }.distinct()
    }
    val filteredTracks = remember(page.tracks, keyword, selectedCategory) {
        page.tracks.filter { track ->
            (selectedCategory == FILTER_ALL || track.category == selectedCategory) &&
                (keyword.isBlank() || track.title.contains(keyword, true) ||
                    track.category.contains(keyword, true) ||
                    track.group.orEmpty().contains(keyword, true) ||
                    track.section.orEmpty().contains(keyword, true) ||
                    track.album.orEmpty().contains(keyword, true) ||
                    track.character.orEmpty().contains(keyword, true) ||
                    track.scene.orEmpty().contains(keyword, true))
        }
    }
    val noAlbum = stringResource(R.string.catalog_ui_no_album)
    val noCharacter = stringResource(R.string.catalog_ui_no_character)
    val groupedTracks = remember(filteredTracks, groupMode, noCharacter, noAlbum) {
        filteredTracks.groupBy { track ->
            when (groupMode) {
                GROUP_CHARACTER -> track.character ?: noCharacter
                GROUP_ALBUM -> track.album ?: noAlbum
                else -> track.category
            }
        }
    }

    Scaffold(
        topBar = {
            WikiPageTopBar(
                title = "BGM", onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = BGM_PAGE_URL, onOpenWikiUrl = onOpenWikiUrl
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            isDataEmpty = { it.tracks.isEmpty() },
            enablePullToRefresh = false,
            loading = { mod -> BgmSkeleton(mod) }
        ) {
            BgmList { compact ->
                item {
                    val hasActiveFilter = selectedCategory != FILTER_ALL || groupMode != GROUP_CATEGORY
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                    ) {
                        SearchBar(
                            keyword = keyword,
                            onKeywordChange = { keyword = it },
                            onClear = { keyword = "" },
                            isSearching = false,
                            placeholder = if (compact) stringResource(R.string.catalog_ui_search_music) else stringResource(R.string.catalog_ui_music_hint),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalIconButton(
                            onClick = { showFilterSheet = true },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (hasActiveFilter) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                contentColor = if (hasActiveFilter) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = stringResource(R.string.catalog_ui_music_filter))
                        }
                    }
                }
                item { SectionHeader(stringResource(R.string.catalog_ui_music), stringResource(R.string.catalog_ui_music_total, filteredTracks.size, page.albums.size), Icons.Outlined.Album) }
                if (filteredTracks.isEmpty()) {
                    item(key = "bgm-empty") {
                        CatalogEmptyResults(
                            message = stringResource(R.string.catalog_ui_no_music),
                            onClear = if (keyword.isNotBlank() || selectedCategory != FILTER_ALL) {
                                {
                                    keyword = ""
                                    selectedCategory = FILTER_ALL
                                }
                            } else null
                        )
                    }
                } else {
                    groupedTracks.forEach { [groupName, tracks] ->
                        item(key = "group_$groupMode$groupName") {
                            GroupHeader(groupName, tracks.size)
                        }
                        items(tracks, key = { "track:${it.audioUrl}" }) { track ->
                            BgmTrackCard(track, compact)
                        }
                    }
                }
                if (page.albums.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.catalog_ui_albums), stringResource(R.string.catalog_ui_items, page.albums.size.toString()), Icons.Outlined.LibraryMusic) }
                    items(page.albums, key = { "album:${it.title}" }) { album ->
                        BgmAlbumCard(album, compact)
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }

    if (showFilterSheet) {
        BgmFilterSheet(
            categories = categories,
            selectedCategory = selectedCategory,
            onSelectCategory = { selectedCategory = it },
            groupMode = groupMode,
            onSelectGroupMode = { groupMode = it },
            onReset = {
                selectedCategory = FILTER_ALL
                groupMode = GROUP_CATEGORY
            },
            onDismiss = { showFilterSheet = false }
        )
    }
}

@Composable
private fun BgmFilterSheet(
    categories: List<String>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    groupMode: String,
    onSelectGroupMode: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    WikiSheetFrame(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
            ) {
                Text(
                    stringResource(R.string.catalog_ui_music_filter),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Text(
                        stringResource(R.string.catalog_ui_category),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                    ) {
                        categories.forEach { category ->
                            FilterChip(
                                selected = selectedCategory == category,
                                onClick = { onSelectCategory(category) },
                                label = { Text(if (category == FILTER_ALL) stringResource(R.string.catalog_ui_all) else category) },
                                shape = AppShapes.chip
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Text(
                        stringResource(R.string.catalog_ui_group),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                    ) {
                        listOf(GROUP_CATEGORY, GROUP_CHARACTER, GROUP_ALBUM).forEach { mode ->
                            FilterChip(
                                selected = groupMode == mode,
                                onClick = { onSelectGroupMode(mode) },
                                label = { Text(stringResource(when (mode) {
                                    GROUP_CHARACTER -> R.string.catalog_ui_by_character
                                    GROUP_ALBUM -> R.string.catalog_ui_by_album
                                    else -> R.string.catalog_ui_by_category
                                })) },
                                shape = AppShapes.chip
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedCategory != FILTER_ALL || groupMode != GROUP_CATEGORY) {
                    TextButton(onClick = onReset, shape = AppShapes.capsule) {
                        Text(stringResource(R.string.catalog_ui_reset))
                    }
                }
                FilledTonalButton(onClick = onDismiss, shape = AppShapes.capsule) {
                    Text(stringResource(R.string.catalog_ui_close))
                }
            }
        }
    }
}

@Composable
internal fun BgmList(
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    content: LazyListScope.(compact: Boolean) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val compact = (maxWidth - AppSpacing.screen * 2) / LocalDensity.current.fontScale.coerceAtLeast(1f) < 320.dp
        val loadingLabel = stringResource(R.string.catalog_ui_loading_music)
        LazyColumn(
            modifier = Modifier.fillMaxSize().semantics { if (loading) contentDescription = loadingLabel },
            contentPadding = PaddingValues(horizontal = AppSpacing.screen, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.large),
            userScrollEnabled = !loading
        ) { content(compact) }
    }
}

@Composable
internal fun SectionHeader(title: String, count: String, icon: ImageVector?) {
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        if (icon == null) ShimmerBox(Modifier.size(36.dp), AppShapes.sectionIcon)
        else Surface(shape = AppShapes.sectionIcon, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(8.dp).size(20.dp))
        }
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (icon == null) {
                with(density) {
                    ShimmerBox(Modifier.width(type.titleLarge.fontSize.toDp() * 3).height(type.titleLarge.lineHeight.toDp()))
                    ShimmerBox(Modifier.width(type.labelMedium.fontSize.toDp() * 8 + 16.dp)
                        .height(type.labelMedium.lineHeight.toDp() + 8.dp), AppShapes.chip)
                }
            } else {
                Text(title, style = type.titleLarge, fontWeight = FontWeight.Bold)
                Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(count, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = type.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(title: String, count: Int) {
    Surface(shape = AppShapes.compactCard, color = MaterialTheme.colorScheme.primaryContainer) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
            Text(stringResource(R.string.catalog_ui_tracks, count), style = MaterialTheme.typography.labelMedium.tacticalTabular())
        }
    }
}

@Composable
internal fun BgmTrackLayout(
    compact: Boolean,
    cover: @Composable () -> Unit,
    title: @Composable () -> Unit,
    details: @Composable () -> Unit,
    play: @Composable () -> Unit
) {
    Card(shape = AppShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(if (compact) 14.dp else AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)
            ) {
                cover()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    title()
                    if (!compact) details()
                }
                play()
            }
            if (compact) details()
        }
    }
}

@Composable
private fun BgmTrackCard(track: BgmTrack, compact: Boolean) {
    BgmTrackLayout(
        compact = compact,
        cover = { CoverImage(track.coverUrl, track.title, compact) },
        title = { Text(track.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
        details = {
            TrackMetaLine(track)
            val info = listOf(track.album, track.duration, track.scene).filterNot { it.isNullOrBlank() }
            if (info.isNotEmpty()) {
                Text(info.joinToString(", "), style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        play = { AudioPlayButton(source = track.audioUrl, size = 48) }
    )
}

internal fun bgmCoverSize(compact: Boolean) = if (compact) 56.dp else 76.dp

@Composable
private fun CoverImage(coverUrl: String?, title: String, compact: Boolean) {
    Box(
        modifier = Modifier
            .size(bgmCoverSize(compact))
            .clip(smoothCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        if (coverUrl != null) {
            AsyncImage(model = coverUrl, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.AutoMirrored.Outlined.QueueMusic, contentDescription = null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TrackMetaLine(track: BgmTrack) {
    Surface(shape = smoothCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.MusicNote, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                listOf(track.category, track.character ?: track.group, track.section).filterNot { it.isNullOrBlank() }.joinToString(", "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun BgmAlbumCard(album: BgmAlbum, compact: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    Card(shape = AppShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CoverImage(album.coverUrl, album.title, compact)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(album.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.catalog_ui_album_tracks, album.tracks.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
                }
            }
            AnimatedVisibility(visible = expanded, enter = fadeIn() + expandVertically(), exit = fadeOut()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    album.tracks.forEachIndexed { index, track ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                            Text("${index + 1}.", style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(track.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                track.scene?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            track.duration?.let { Text(it, style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    }
}
