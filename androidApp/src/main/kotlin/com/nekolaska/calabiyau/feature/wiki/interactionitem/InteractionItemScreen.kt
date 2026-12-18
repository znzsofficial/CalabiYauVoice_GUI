package com.nekolaska.calabiyau.feature.wiki.interactionitem

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Inventory2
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.CatalogQualityBadge
import com.nekolaska.calabiyau.core.ui.HorizontalFilterChips
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.catalogQualityColor
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.feature.wiki.interactionitem.api.InteractionItemApi
import com.nekolaska.calabiyau.feature.wiki.interactionitem.model.INTERACTION_ITEM_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.interactionitem.model.InteractionItemInfo

private const val FILTER_ALL = "全部"

@Composable
fun InteractionItemScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val state = rememberLoadState(
        initial = emptyList<InteractionItemInfo>(),
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { InteractionItemApi.fetch(cacheOnly = true) },
        fetch = { force -> InteractionItemApi.fetch(forceRefresh = force) }
    )
    var keyword by remember { mutableStateOf("") }
    var selectedQuality by remember { mutableStateOf(FILTER_ALL) }

    val items = state.data
    val allLabel = stringResource(R.string.catalog_ui_all)
    val otherLabel = stringResource(R.string.catalog_ui_other)
    val qualityFilters = remember(items) {
        listOf(FILTER_ALL) + items.map { it.qualityName.ifBlank { "其他" } }.distinct()
    }
    val filteredItems = remember(items, keyword, selectedQuality) {
        items.filter { item ->
            val qualityName = item.qualityName.ifBlank { "其他" }
            val matchesQuality = selectedQuality == FILTER_ALL || qualityName == selectedQuality
            val matchesKeyword = keyword.isBlank() ||
                item.name.contains(keyword, ignoreCase = true) ||
                item.description.contains(keyword, ignoreCase = true) ||
                item.obtainMethod.contains(keyword, ignoreCase = true) ||
                qualityName.contains(keyword, ignoreCase = true)
            matchesQuality && matchesKeyword
        }.sortedWith(
            compareByDescending<InteractionItemInfo> { it.quality?.level ?: 0 }
                .thenBy { it.name }
        )
    }

    Scaffold(
        topBar = {
            WikiPageTopBar(
                title = stringResource(R.string.catalog_ui_interact), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = INTERACTION_ITEM_PAGE_URL, onOpenWikiUrl = onOpenWikiUrl
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            loading = { mod -> InteractionItemSkeleton(mod) }
        ) {
            LazyVerticalGrid(
                columns = interactionItemColumns(),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SearchBar(
                            keyword = keyword,
                            onKeywordChange = { keyword = it },
                            onClear = { keyword = "" },
                            isSearching = false,
                            placeholder = stringResource(R.string.catalog_ui_interact_hint)
                        )
                        HorizontalFilterChips(
                            items = qualityFilters,
                            selected = selectedQuality,
                            label = { when (it) { FILTER_ALL -> allLabel; "其他" -> otherLabel; else -> it } },
                            onSelected = { selectedQuality = it }
                        )
                    }
                }
                if (filteredItems.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        CatalogEmptyResults(message = stringResource(R.string.catalog_ui_no_interact), onClear = {
                            keyword = ""
                            selectedQuality = FILTER_ALL
                        })
                    }
                }
                items(filteredItems, key = { it.name }) { item ->
                    InteractionItemCard(item)
                }
                item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
private fun interactionItemColumns() = GridCells.Adaptive(220.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))

@Composable
private fun InteractionItemSkeleton(modifier: Modifier) = ShimmerGroup {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val bodyHeight = with(density) { typography.bodySmall.lineHeight.toDp() }
    val loadingLabel = stringResource(R.string.catalog_ui_loading_interact)
    LazyVerticalGrid(
        columns = interactionItemColumns(),
        modifier = modifier.fillMaxSize().semantics { contentDescription = loadingLabel },
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ShimmerBox(Modifier.fillMaxWidth().height(AppSizes.searchMinHeight), AppShapes.sheet)
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) { ShimmerBox(Modifier.weight(1f).height(32.dp), AppShapes.chip) }
                }
            }
        }
        items(6) {
            InteractionItemFrame {
                ShimmerBox(Modifier.fillMaxWidth().aspectRatio(1.35f), smoothCornerShape(18.dp))
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkeletonTextLine(widthFraction = 0.6f, height = with(density) { typography.titleSmall.lineHeight.toDp() })
                    SkeletonTextLine(height = bodyHeight * 2)
                    ShimmerBox(Modifier.fillMaxWidth().height(bodyHeight * 2 + 26.dp), AppShapes.chip)
                }
            }
        }
    }
}

@Composable
private fun InteractionItemFrame(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = smoothCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) { content() }
}

@Composable
private fun InteractionItemCard(item: InteractionItemInfo) {
    val tint = item.quality?.let { catalogQualityColor(it.level).copy(alpha = 0.14f) } ?: Color.Transparent
    var loaded by remember(item.iconUrl) { mutableStateOf(false) }
    var failed by remember(item.iconUrl) { mutableStateOf(item.iconUrl.isNullOrBlank()) }
    InteractionItemFrame {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.35f)
                    .clip(smoothCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .background(Brush.verticalGradient(listOf(tint, Color.Transparent))),
                contentAlignment = Alignment.Center
            ) {
                if (!loaded) {
                    Icon(
                        Icons.Outlined.CardGiftcard,
                        contentDescription = if (failed) stringResource(R.string.catalog_ui_image_missing) else stringResource(R.string.catalog_ui_image_loading),
                        modifier = Modifier.size(42.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!failed) {
                    AsyncImage(
                        model = item.iconUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(18.dp),
                        onSuccess = { loaded = true },
                        onError = { failed = true }
                    )
                }
                CatalogQualityBadge(label = item.quality?.displayName, level = item.quality?.level, padding = 6.dp)
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    item.description.ifBlank { stringResource(R.string.catalog_ui_no_description) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.catalog_ui_obtain_method),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            item.obtainMethod.ifBlank { stringResource(R.string.catalog_ui_unknown) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
