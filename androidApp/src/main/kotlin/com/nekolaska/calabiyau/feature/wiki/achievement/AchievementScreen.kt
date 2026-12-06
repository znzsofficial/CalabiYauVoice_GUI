package com.nekolaska.calabiyau.feature.wiki.achievement

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.font.FontWeight
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.OpenWikiActionButton
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.rememberSectionSelection
import com.nekolaska.calabiyau.feature.wiki.achievement.api.AchievementApi
import com.nekolaska.calabiyau.feature.wiki.achievement.model.ACHIEVEMENT_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.achievement.model.ACHIEVEMENT_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementItem
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementPage
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementSection
import com.nekolaska.calabiyau.feature.wiki.hub.LocalHasWallpaper
import com.nekolaska.calabiyau.feature.wiki.hub.hubReadableTint

private data class AchievementEntry(val key: String, val item: AchievementItem)
private data class AchievementGroup(val key: String, val category: String, val entries: List<AchievementEntry>)

@Composable
fun AchievementScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val state = rememberLoadState(
        initial = AchievementPage(title = ACHIEVEMENT_PAGE_NAME, wikiUrl = ACHIEVEMENT_PAGE_URL, sections = emptyList()),
        cachedPrefetchDelayMs = 500L,
        cachedFetch = { AchievementApi.fetch(cacheOnly = true) }
    ) { force ->
        AchievementApi.fetch(forceRefresh = force)
    }
    AchievementPageLayout(state, onBack, onOpenWikiUrl)
}

@Composable
internal fun AchievementPageLayout(
    state: LoadState<AchievementPage>,
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    var previewImage by remember { mutableStateOf<PreviewImage?>(null) }
    val colors = MaterialTheme.colorScheme
    val wallpaper = LocalHasWallpaper.current
    val background = remember(colors, wallpaper) {
        if (wallpaper) hubReadableTint(colors.background, colors.onSurface, 0.86f, colors.onSurfaceVariant)
        else colors.background
    }

    Scaffold(
        containerColor = background,
        contentColor = colors.onSurface,
        topBar = {
            TopAppBar(
                title = { Text(state.data.title, fontWeight = FontWeight.Bold) },
                navigationIcon = { BackNavButton(onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent
                ),
                actions = {
                    RefreshActionButton(onClick = { state.reload(forceRefresh = true) }, enabled = !state.isLoading)
                    OpenWikiActionButton(
                        wikiUrl = state.data.wikiUrl,
                        onOpenWikiUrl = onOpenWikiUrl,
                        contentDescription = "查看 Wiki 原文"
                    )
                }
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding).imePadding(),
            isDataEmpty = { it.sections.isEmpty() },
            enablePullToRefresh = false,
            loading = { mod -> AchievementSkeleton(modifier = mod) }
        ) { page ->
            AchievementResults(
                sections = page.sections,
                filtersAuthoritative = !state.isLoading && !state.isShowingCachedPrefetch &&
                    !state.isOffline && state.error == null,
                onPreviewImage = { url, title -> previewImage = PreviewImage(url, title) }
            )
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
private fun AchievementResults(
    sections: List<AchievementSection>,
    filtersAuthoritative: Boolean,
    onPreviewImage: (String, String) -> Unit
) {
    var keyword by rememberSaveable { mutableStateOf("") }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val focus = LocalFocusManager.current
    val groups = remember(sections) { achievementGroups(sections) }
    val categories = remember(sections) { listOf(ALL_CATEGORIES) + sections.map { it.category }.distinct() }
    val levels = remember(sections) { sections.achievementLevels(ALL_CATEGORIES) }
    // Reconcile against the full, settled catalog only. A cached copy or a narrower category
    // may temporarily omit the saved choice; only the effective filter falls back in that case.
    val filtersReady = sections.isNotEmpty() && filtersAuthoritative
    val category = rememberSectionSelection("achievement-category", categories.takeIf { filtersReady }.orEmpty())
    val level = rememberSectionSelection("achievement-level", levels.takeIf { filtersReady }.orEmpty())
    val selectedCategory = category.selectedKey?.takeIf { it in categories } ?: ALL_CATEGORIES
    val availableLevels = remember(sections, selectedCategory) {
        if (selectedCategory == ALL_CATEGORIES) levels else sections.achievementLevels(selectedCategory)
    }
    val selectedLevel = level.selectedKey?.takeIf { it in availableLevels } ?: ALL_LEVELS
    val hasSavedFilters = (category.selectedKey ?: ALL_CATEGORIES) != ALL_CATEGORIES ||
        (level.selectedKey ?: ALL_LEVELS) != ALL_LEVELS
    val hasUnavailableFilter = (category.selectedKey ?: ALL_CATEGORIES) != selectedCategory ||
        (level.selectedKey ?: ALL_LEVELS) != selectedLevel
    val matchingGroups = remember(groups, keyword, selectedCategory, selectedLevel) {
        groups.mapNotNull { group ->
            if (selectedCategory != ALL_CATEGORIES && group.category != selectedCategory) return@mapNotNull null
            val entries = group.entries.filter { (_, item) ->
                (selectedLevel == ALL_LEVELS || item.level == selectedLevel) && item.matchesKeyword(keyword)
            }
            group.copy(entries = entries).takeIf { entries.isNotEmpty() }
        }
    }

    fun updateKeyword(value: String) {
        keyword = value
        listState.requestScrollToItem(0)
    }
    fun resetFilters() {
        category.select(ALL_CATEGORIES)
        level.select(ALL_LEVELS)
        listState.requestScrollToItem(0)
    }
    fun resetSearchAndFilters() {
        keyword = ""
        resetFilters()
    }

    AchievementList(
        state = listState,
        controls = { compact ->
            AchievementControls(
                resultCount = matchingGroups.sumOf { it.entries.size },
                compact = compact,
                keyword = keyword,
                category = selectedCategory,
                level = selectedLevel,
                hasUnavailableFilter = hasUnavailableFilter,
                onKeywordChange = ::updateKeyword,
                onOpenFilters = {
                    focus.clearFocus()
                    showFilters = true
                },
                onReset = if (keyword.isNotEmpty() || hasSavedFilters) ::resetSearchAndFilters else null
            )
        }
    ) { compact ->
        if (matchingGroups.isEmpty()) item("empty") {
            CatalogEmptyResults(
                message = "没有匹配的成就",
                onClear = if (keyword.isNotEmpty() || hasSavedFilters) ::resetSearchAndFilters else null
            )
        }
        matchingGroups.forEach { group ->
            item(key = "heading:${group.key}", contentType = "heading") {
                AchievementHeading(category = group.category, count = group.entries.size)
            }
            items(group.entries, key = AchievementEntry::key, contentType = { "achievement" }) { entry ->
                AchievementItemCard(entry.item, compact, onPreviewImage)
            }
        }
    }

    if (showFilters) AchievementFilterSheet(
        categories = categories,
        levels = availableLevels,
        category = selectedCategory,
        level = selectedLevel,
        hasUnavailableFilter = hasUnavailableFilter,
        onCategory = { nextCategory ->
            category.select(nextCategory)
            val nextLevels = if (nextCategory == ALL_CATEGORIES) levels else sections.achievementLevels(nextCategory)
            val savedLevel = level.selectedKey
            if (savedLevel != null && savedLevel != ALL_LEVELS && savedLevel !in nextLevels) {
                level.select(ALL_LEVELS)
            }
            listState.requestScrollToItem(0)
        },
        onLevel = {
            level.select(it)
            listState.requestScrollToItem(0)
        },
        onReset = if (hasSavedFilters) ::resetFilters else null,
        onDismiss = { showFilters = false }
    )
}

private fun achievementGroups(sections: List<AchievementSection>): List<AchievementGroup> {
    val sectionKeys = catalogKeys(sections, AchievementSection::category)
    return sections.mapIndexed { index, section ->
        val sectionKey = sectionKeys[index]
        val entryKeys = catalogKeys(section.achievements) { item ->
            listOf(item.name, item.level.orEmpty(), item.fileName.orEmpty()).joinToString("") { "${it.length}:$it" }
        }
        val entries = section.achievements.mapIndexed { entryIndex, item ->
            AchievementEntry("entry:$sectionKey:${entryKeys[entryIndex]}", item)
        }
        AchievementGroup(sectionKey, section.category, entries)
    }
}

private fun List<AchievementSection>.achievementLevels(category: String): List<String> =
    listOf(ALL_LEVELS) + asSequence()
        .filter { category == ALL_CATEGORIES || it.category == category }
        .flatMap { it.achievements.asSequence() }
        .mapNotNull { it.level?.takeIf { label -> label.isNotBlank() && label != ALL_LEVELS } }
        .distinct()
        .toList()

private fun AchievementItem.matchesKeyword(keyword: String): Boolean =
    keyword.isBlank() || name.contains(keyword, true) || flavorText.contains(keyword, true) ||
        condition.contains(keyword, true) || category.contains(keyword, true) || level.orEmpty().contains(keyword, true)

@Composable
private fun AchievementSkeleton(modifier: Modifier) = ShimmerGroup {
    AchievementList(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "正在加载成就"
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        userScrollEnabled = false,
        controls = { compact -> AchievementControls(resultCount = null, compact = compact) }
    ) { compact ->
        item("loading-heading", contentType = "heading") { AchievementHeading() }
        items(4, key = { "loading-achievement:$it" }, contentType = { "achievement" }) {
            AchievementItemCard(item = null, compact = compact)
        }
    }
}
