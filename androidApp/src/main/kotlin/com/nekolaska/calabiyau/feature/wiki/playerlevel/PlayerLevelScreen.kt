package com.nekolaska.calabiyau.feature.wiki.playerlevel

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Grade
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.WikiIconBox
import com.nekolaska.calabiyau.core.ui.WikiListSkeleton
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.hub.WikiReadingScaffold
import com.nekolaska.calabiyau.feature.wiki.hub.wikiReadingTopBarColors
import com.nekolaska.calabiyau.feature.wiki.playerlevel.api.PlayerLevelApi
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PLAYER_LEVEL_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PLAYER_LEVEL_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelEntry
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelPage
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelReward
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelRewardItem

@Composable
fun PlayerLevelScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    val state = rememberLoadState(
        initial = PlayerLevelPage(
            title = PLAYER_LEVEL_PAGE_NAME,
            wikiUrl = PLAYER_LEVEL_PAGE_URL,
            intro = "",
            levels = emptyList(),
            rewards = emptyList(),
            note = null
        ),
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { PlayerLevelApi.fetch(cacheOnly = true) },
        fetch = { force -> PlayerLevelApi.fetch(forceRefresh = force) }
    )
    var keyword by rememberSaveable { mutableStateOf("") }
    var selectedSegment by remember { mutableStateOf<PlayerLevelSegment?>(null) }
    var previewImage by remember { mutableStateOf<PreviewImage?>(null) }
    val focusManager = LocalFocusManager.current
    val page = state.data
    val query = keyword.trim()
    val levelSegments = remember(page.levels, query) {
        page.levels.filter { level ->
            query.isEmpty() || level.level.toString().contains(query) ||
                level.requiredExp?.toString()?.contains(query) == true
        }.toPlayerLevelSegments()
    }
    val keyedRewards = remember(page.rewards) { catalogKeys(page.rewards) { it.level.toString() }.zip(page.rewards) }
    val filteredRewards = remember(keyedRewards, query) {
        keyedRewards.filter { [_, reward] ->
            query.isEmpty() || reward.level.toString().contains(query) ||
                reward.items.any { it.name.contains(query, ignoreCase = true) } ||
                reward.weapons.any { it.name.contains(query, ignoreCase = true) }
        }
    }

    WikiReadingScaffold(
        reference = true,
        topBar = {
            WikiPageTopBar(
                title = strings.getString(R.string.extras_levels), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) },
                refreshEnabled = !state.isLoading && !state.isShowingCachedPrefetch,
                wikiUrl = page.wikiUrl, onOpenWikiUrl = onOpenWikiUrl,
                colors = wikiReadingTopBarColors()
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding).imePadding(),
            isDataEmpty = { it.levels.isEmpty() && it.rewards.isEmpty() },
            enablePullToRefresh = false,
            loading = { mod -> WikiListSkeleton(modifier = mod, chipRows = 0) }
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = AppSpacing.screen, end = AppSpacing.screen, top = 10.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
            ) {
                item("search") {
                    SearchBar(
                        modifier = Modifier.semantics { contentDescription = strings.getString(R.string.extras_level_search) },
                        keyword = keyword,
                        onKeywordChange = { keyword = it },
                        onClear = { keyword = "" },
                        isSearching = false,
                        placeholder = strings.getString(R.string.extras_search_xp)
                    )
                }
                if (filteredRewards.isEmpty() && levelSegments.isEmpty()) {
                    item("empty") {
                        CatalogEmptyResults(
                            message = if (query.isEmpty()) strings.getString(R.string.extras_no_levels) else strings.getString(R.string.extras_miss_levels),
                            actionLabel = strings.getString(R.string.ui_clear_search),
                            onClear = if (query.isNotEmpty()) { { keyword = "" } } else null
                        )
                    }
                }
                if (filteredRewards.isNotEmpty()) item("rewards-heading") {
                    PlayerLevelHeading(strings.getString(R.string.extras_rewards), strings.getString(R.string.extras_items, filteredRewards.size))
                }
                if (query.isEmpty() || filteredRewards.isNotEmpty()) {
                    if (page.intro.isNotBlank()) item("intro") { PlayerLevelNote(page.intro) }
                    items(filteredRewards, key = { [key, _] -> "reward-$key" }) { [_, reward] ->
                        RewardCard(
                            reward = reward,
                            onPreviewImage = { url, title -> previewImage = PreviewImage(url, title) }
                        )
                    }
                    page.note?.takeIf { it.isNotBlank() }?.let { note -> item("note") { PlayerLevelNote(note) } }
                }
                if (levelSegments.isNotEmpty()) {
                    item("levels-heading") { PlayerLevelHeading(strings.getString(R.string.extras_frames), strings.getString(R.string.extras_groups, levelSegments.size)) }
                    items(levelSegments, key = { "level-segment-${it.startLevel}" }) { segment ->
                        LevelSegmentCard(
                            segment = segment,
                            onClick = {
                                focusManager.clearFocus()
                                selectedSegment = segment
                            },
                            onPreviewImage = { url, title -> previewImage = PreviewImage(url, title) }
                        )
                    }
                }
            }
        }
    }

    selectedSegment?.let { segment ->
        val onDismiss = { selectedSegment = null }
        WikiSheetFrame(onDismiss = onDismiss) {
            PlayerLevelExperienceSheetContent(entries = segment.entries, onDismiss = onDismiss)
        }
    }
    previewImage?.let { image ->
        ImagePreviewDialog(
            model = image.url,
            contentDescription = image.title,
            onDismiss = { previewImage = null }
        )
    }
}

@Composable
private fun PlayerLevelHeading(title: String, count: String) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.xSmall),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
    ) {
        Row(
            Modifier.align(Alignment.CenterVertically),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, AppShapes.capsule))
            Text(title, modifier = Modifier.semantics { heading() }, style = AppTextStyles.sectionTitle)
        }
        Text(
            count,
            modifier = Modifier.align(Alignment.CenterVertically),
            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RewardCard(
    reward: PlayerLevelReward,
    onPreviewImage: (String, String) -> Unit
) {
    val strings = LocalResources.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(AppSpacing.screen), verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                Text(
                    strings.getString(R.string.extras_lv, reward.level),
                    modifier = Modifier.align(Alignment.CenterVertically),
                    style = AppTextStyles.cardTitle.tacticalTabular()
                )
                Text(
                    strings.getString(R.string.extras_rewards_count, reward.items.size + reward.weapons.size),
                    modifier = Modifier.align(Alignment.CenterVertically),
                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                reward.items.forEach { item -> RewardItemPill(item, onPreviewImage) }
                reward.weapons.forEach { weapon -> TextPill(strings.getString(R.string.extras_unlock, weapon.name)) }
            }
        }
    }
}

@Composable
private fun RewardItemPill(item: PlayerLevelRewardItem, onPreviewImage: (String, String) -> Unit) {
    val strings = LocalResources.current
    val shape = AppShapes.compactCard
    val imageUrl = item.iconUrl?.takeIf { it.isNotBlank() }
    val preview = if (imageUrl == null) Modifier else Modifier.clip(shape)
        .clickable(role = Role.Button, onClickLabel = strings.getString(R.string.page_view)) { onPreviewImage(imageUrl, item.name) }
    Surface(
        modifier = preview,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(start = AppSpacing.small, end = AppSpacing.large, top = AppSpacing.small, bottom = AppSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            WikiIconBox(
                imageUrl = imageUrl,
                fallbackIcon = Icons.Outlined.MilitaryTech,
                size = 36.dp,
                shape = AppShapes.chip
            )
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                Text(item.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                item.count?.let { count ->
                    Text("×$count", style = MaterialTheme.typography.labelSmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LevelSegmentCard(
    segment: PlayerLevelSegment,
    onClick: () -> Unit,
    onPreviewImage: (String, String) -> Unit
) {
    val strings = LocalResources.current
    val label = levelRangeLabel(strings, segment.startLevel, segment.endLevel)
    val frameUrl = segment.frameImageUrl?.takeIf { it.isNotBlank() }
    val preview = if (frameUrl == null) Modifier else Modifier.clip(AppShapes.compactCard)
        .clickable(role = Role.Button, onClickLabel = strings.getString(R.string.extras_view_frame)) { onPreviewImage(frameUrl, strings.getString(R.string.extras_frame, label)) }
    Surface(
        onClick = onClick,
        shape = AppShapes.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            Modifier.fillMaxWidth().padding(AppSpacing.screen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            WikiIconBox(
                imageUrl = frameUrl,
                fallbackIcon = Icons.Outlined.Grade,
                size = 52.dp,
                modifier = preview,
                contentDescription = if (frameUrl == null) null else strings.getString(R.string.extras_frame, label)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                Text(label, style = AppTextStyles.cardTitle.tacticalTabular())
                Text(strings.getString(R.string.extras_view_xp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun PlayerLevelExperienceSheetContent(entries: List<PlayerLevelEntry>, onDismiss: () -> Unit) {
    val strings = LocalResources.current
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
        val rowWidth = maxWidth - AppSpacing.screen * 2
        val readableWidth = rowWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = if (readableWidth >= 224.dp) 2 else 1
        Column {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = AppSpacing.screen, vertical = AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                item("title") {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                        Text(
                            strings.getString(R.string.extras_xp),
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        entries.firstOrNull()?.let { first ->
                            Text(
                                levelRangeLabel(strings, first.level, entries.last().level),
                                style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (entries.isEmpty()) item("empty") { CatalogEmptyResults(message = strings.getString(R.string.extras_no_xp)) }
                items(entries, key = { it.level }) { entry -> LevelExperienceRow(entry, columns) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Box(
                Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
                contentAlignment = Alignment.CenterEnd
            ) {
                FilledTonalButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp), shape = AppShapes.capsule) {
                    Text(strings.getString(R.string.core_ui_close))
                }
            }
        }
    }
}

@Composable
private fun LevelExperienceRow(entry: PlayerLevelEntry, columns: Int) {
    val strings = LocalResources.current
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.small),
        maxItemsInEachRow = columns
    ) {
        TacticalSpecTile(label = strings.getString(R.string.extras_level), value = entry.level.toString(), modifier = Modifier.weight(1f))
        TacticalSpecTile(label = strings.getString(R.string.extras_required_xp), value = entry.requiredExp?.toString() ?: "—", modifier = Modifier.weight(1f))
    }
}

private fun levelRangeLabel(strings: android.content.res.Resources, start: Int, end: Int) = if (start == end) strings.getString(R.string.extras_lv, start) else strings.getString(R.string.extras_range, start, end)

private data class PlayerLevelSegment(
    val startLevel: Int,
    val endLevel: Int,
    val frameImageUrl: String?,
    val entries: List<PlayerLevelEntry>
)


private fun List<PlayerLevelEntry>.toPlayerLevelSegments(): List<PlayerLevelSegment> {
    val sorted = distinctBy { it.level }.sortedBy { it.level }
    if (sorted.isEmpty()) return emptyList()
    val segments = mutableListOf<PlayerLevelSegment>()
    var current = mutableListOf<PlayerLevelEntry>()
    var currentFrameUrl: String? = null
    sorted.forEach { entry ->
        val startsNewSegment = current.isNotEmpty() && entry.frameImageUrl != currentFrameUrl
        if (startsNewSegment) {
            segments += current.toPlayerLevelSegment(currentFrameUrl)
            current = mutableListOf()
        }
        currentFrameUrl = entry.frameImageUrl
        current += entry
    }
    if (current.isNotEmpty()) segments += current.toPlayerLevelSegment(currentFrameUrl)
    return segments
}

private fun List<PlayerLevelEntry>.toPlayerLevelSegment(frameImageUrl: String?): PlayerLevelSegment {
    return PlayerLevelSegment(
        startLevel = first().level,
        endLevel = last().level,
        frameImageUrl = frameImageUrl,
        entries = this
    )
}

@Composable
private fun TextPill(text: String) {
    Surface(
        shape = AppShapes.compactCard,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Text(text, modifier = Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PlayerLevelNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
}
