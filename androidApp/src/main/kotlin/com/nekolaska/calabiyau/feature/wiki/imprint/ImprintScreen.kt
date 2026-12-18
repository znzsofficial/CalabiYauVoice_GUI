package com.nekolaska.calabiyau.feature.wiki.imprint

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.Person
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.HorizontalFilterChips
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.WikiIconBox
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.imprint.api.ImprintApi
import com.nekolaska.calabiyau.feature.wiki.imprint.model.ImprintItem
import com.nekolaska.calabiyau.feature.wiki.imprint.model.ImprintPage

private const val ALL_CHARACTERS = "全部角色"
private const val ALL_LEVELS = "全部等级"

@Composable
fun ImprintScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val state = rememberLoadState(
        initial = ImprintPage(
            title = "印迹",
            notice = "",
            wikiUrl = "",
            sections = emptyList()
        ),
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { ImprintApi.fetch(cacheOnly = true) }
    ) { force ->
        ImprintApi.fetch(forceRefresh = force)
    }
    var keyword by remember { mutableStateOf("") }
    var selectedCharacter by remember { mutableStateOf(ALL_CHARACTERS) }
    var selectedLevel by remember { mutableStateOf(ALL_LEVELS) }
    var previewImage by remember { mutableStateOf<PreviewImage?>(null) }

    val page = state.data
    val allCharacters = stringResource(R.string.catalog_ui_characters)
    val allLevels = stringResource(R.string.catalog_ui_levels)
    val tierFormat = stringResource(R.string.catalog_ui_tier)
    val characters = remember(page.sections) {
        listOf(ALL_CHARACTERS) + page.sections.map { it.character }
    }
    val levels = remember(page.sections) {
        listOf(ALL_LEVELS) + page.sections
            .asSequence()
            .flatMap { it.imprints }
            .mapNotNull { it.level }
            .distinct()
            .sorted()
            .map { "等级$it" }
            .toList()
    }
    val sections = remember(page.sections) {
        page.sections.map { section ->
            section.character to catalogKeys(section.imprints) { "${it.name}:${it.level}" }.zip(section.imprints)
        }
    }
    val filteredSections = remember(sections, keyword, selectedCharacter, selectedLevel) {
        sections.mapNotNull { [character, entries] ->
            if (selectedCharacter != ALL_CHARACTERS && character != selectedCharacter) return@mapNotNull null
            val imprints = entries.filter { [_, item] ->
                val levelMatches = selectedLevel == ALL_LEVELS || item.level?.let { "等级$it" } == selectedLevel
                val keywordMatches = keyword.isBlank() || item.name.contains(keyword, true) ||
                    item.quote.contains(keyword, true) || item.obtainMethod.contains(keyword, true) ||
                    character.contains(keyword, true)
                levelMatches && keywordMatches
            }
            if (imprints.isEmpty()) null else character to imprints
        }
    }

    Scaffold(
        topBar = {
            WikiPageTopBar(
                title = stringResource(R.string.catalog_ui_imprints), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = page.wikiUrl, onOpenWikiUrl = onOpenWikiUrl
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            isDataEmpty = { it.sections.isEmpty() },
            enablePullToRefresh = false,
            loading = { mod -> ImprintSkeleton(modifier = mod) }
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
                        placeholder = stringResource(R.string.catalog_ui_imprint_hint)
                    )
                }
                item {
                    HorizontalFilterChips(
                        items = characters,
                        selected = selectedCharacter,
                        label = { if (it == ALL_CHARACTERS) allCharacters else it },
                        onSelected = { selectedCharacter = it }
                    )
                }
                item {
                    HorizontalFilterChips(
                        items = levels,
                        selected = selectedLevel,
                        label = { if (it == ALL_LEVELS) allLevels else tierFormat.format(it.removePrefix("等级")) },
                        onSelected = { selectedLevel = it }
                    )
                }
                if (filteredSections.isEmpty()) {
                    item {
                        CatalogEmptyResults(message = stringResource(R.string.catalog_ui_no_imprints), onClear = {
                            keyword = ""
                            selectedCharacter = ALL_CHARACTERS
                            selectedLevel = ALL_LEVELS
                        })
                    }
                }
                filteredSections.forEach { [character, imprints] ->
                    item(key = "heading:$character", contentType = "heading") { ImprintHeader(character, imprints.size) }
                    items(imprints, key = { "imprint:$character:${it.first}" }, contentType = { "imprint" }) { [_, imprint] ->
                        ImprintItemCard(imprint) { url, title -> previewImage = PreviewImage(url, title) }
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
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
private fun ImprintSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val loadingLabel = stringResource(R.string.catalog_ui_loading_imprints)
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics { contentDescription = loadingLabel },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false
    ) {
        item { ShimmerBox(Modifier.fillMaxWidth().height(AppSizes.searchMinHeight), shape = AppShapes.sheet) }
        item { ImprintSkeletonChipRow(widths = listOf(88.dp, 72.dp, 76.dp, 64.dp)) }
        item { ImprintSkeletonChipRow(widths = listOf(72.dp, 64.dp, 64.dp, 64.dp)) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShimmerBox(Modifier.size(36.dp), shape = AppShapes.sectionIcon)
                Spacer(Modifier.width(12.dp))
                ShimmerBox(Modifier.weight(1f).height(with(density) { typography.titleMedium.lineHeight.toDp() }))
                Spacer(Modifier.width(12.dp))
                ShimmerBox(Modifier.width(46.dp).height(with(density) { typography.labelMedium.lineHeight.toDp() } + 8.dp), shape = AppShapes.chip)
            }
        }
        items(4) { ImprintItemSkeleton() }
    }
}

@Composable
private fun ImprintItemSkeleton() {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val bodyHeight = with(density) { typography.bodyMedium.lineHeight.toDp() }
    Surface(shape = AppShapes.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                ShimmerBox(Modifier.size(62.dp), shape = smoothCornerShape(18.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShimmerBox(Modifier.fillMaxWidth(0.7f).height(with(density) { typography.titleSmall.lineHeight.toDp() }))
                    ShimmerBox(Modifier.width(52.dp).height(with(density) { typography.labelMedium.lineHeight.toDp() } + 12.dp), shape = AppShapes.chip)
                }
            }
            ShimmerBox(Modifier.fillMaxWidth().height(bodyHeight * 2 + 20.dp), shape = AppShapes.compactCard)
            ShimmerBox(Modifier.fillMaxWidth(0.82f).height(bodyHeight))
        }
    }
}

@Composable
private fun ImprintSkeletonChipRow(widths: List<androidx.compose.ui.unit.Dp>) {
    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        widths.forEach { width ->
            ShimmerBox(Modifier.width(width).height(32.dp), shape = smoothCornerShape(16.dp))
        }
    }
}

@Composable
private fun ImprintHeader(character: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = AppShapes.sectionIcon, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(Icons.Outlined.Person, contentDescription = null, modifier = Modifier.padding(8.dp).size(20.dp))
        }
        Text(character, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(stringResource(R.string.catalog_ui_items, count.toString()), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ImprintItemCard(item: ImprintItem, onPreviewImage: (String, String) -> Unit) {
    Surface(shape = AppShapes.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                WikiIconBox(
                    imageUrl = item.imageUrl,
                    fallbackIcon = Icons.Outlined.MilitaryTech,
                    size = 62.dp,
                    shape = smoothCornerShape(18.dp),
                    contentDescription = item.name,
                    modifier = item.imageUrl?.let { Modifier.clickable { onPreviewImage(it, item.name) } } ?: Modifier
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    item.level?.let { LevelPill(it) }
                }
            }
            if (item.quote.isNotBlank()) {
                Surface(shape = AppShapes.compactCard, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Text(
                        "“${item.quote}”",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (item.obtainMethod.isNotBlank()) {
                Text(stringResource(R.string.catalog_ui_imprint_method, item.obtainMethod), style = MaterialTheme.typography.bodyMedium.tacticalTabular())
            }
        }
    }
}


@Composable
private fun LevelPill(level: Int) {
    Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(
            "Lv.$level",
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onTertiaryContainer
        )
    }
}
