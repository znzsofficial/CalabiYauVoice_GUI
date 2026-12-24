package com.nekolaska.calabiyau.feature.wiki.oath

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Stars
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.oath.api.OathApi
import com.nekolaska.calabiyau.feature.wiki.oath.model.*
import com.nekolaska.calabiyau.core.ui.AppShapes

private enum class OathTab(val label: Int) {
    OVERVIEW(R.string.extras_overview), LEVELS(R.string.extras_level), GIFTS(R.string.extras_gifts), BONDS(R.string.extras_bonds)
}

private const val ALL_GIFT_SOURCES = "全部礼物"
private const val BIRTHDAY_GIFT_SOURCE = "生日专属礼物"

@Composable
fun OathScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    val state = rememberLoadState(
        initial = OathPage(
            title = "誓约",
            summary = "",
            wikiUrl = "",
            levels = emptyList(),
            birthdayGifts = emptyList(),
            favorGifts = emptyList(),
            bondSections = emptyList()
        ),
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { OathApi.fetch(cacheOnly = true) }
    ) { force ->
        OathApi.fetch(forceRefresh = force)
    }
    var selectedTab by remember { mutableStateOf(OathTab.GIFTS) }
    var keyword by remember { mutableStateOf("") }
    var selectedCharacter by remember { mutableStateOf("全部角色") }
    var selectedGiftSource by remember { mutableStateOf(ALL_GIFT_SOURCES) }
    var previewImage by remember { mutableStateOf<PreviewImage?>(null) }

    val page = state.data
    val characters = remember(page) {
        listOf("全部角色") + (page.birthdayGifts.map { it.character } +
            page.favorGifts.flatMap { it.favorByCharacter.keys } +
            page.bondSections.map { it.character })
            .filter { it.isNotBlank() }
            .distinct()
    }
    val giftSources = remember(page.favorGifts) {
        listOf(ALL_GIFT_SOURCES, BIRTHDAY_GIFT_SOURCE) + page.favorGifts.map { it.source }.distinct()
    }
    val filteredBirthdayGifts = remember(page.birthdayGifts, keyword, selectedCharacter, selectedGiftSource) {
        page.birthdayGifts.filter { gift ->
            (selectedGiftSource == ALL_GIFT_SOURCES || selectedGiftSource == BIRTHDAY_GIFT_SOURCE) &&
                (selectedCharacter == "全部角色" || gift.character == selectedCharacter) &&
                (keyword.isBlank() || gift.name.contains(keyword, true) || gift.character.contains(keyword, true) || gift.description.contains(keyword, true))
        }
    }
    val filteredFavorGifts = remember(page.favorGifts, keyword, selectedCharacter, selectedGiftSource) {
        page.favorGifts.filter { gift ->
            (selectedGiftSource == ALL_GIFT_SOURCES || gift.source == selectedGiftSource) &&
                (selectedCharacter == "全部角色" || gift.favorByCharacter.containsKey(selectedCharacter)) &&
                (keyword.isBlank() || gift.name.contains(keyword, true) || gift.description.contains(keyword, true) || gift.favorByCharacter.keys.any { it.contains(keyword, true) })
        }
    }
    val filteredBondSections = remember(page.bondSections, keyword, selectedCharacter) {
        page.bondSections.mapNotNull { section ->
            if (selectedCharacter != "全部角色" && section.character != selectedCharacter) return@mapNotNull null
            val items = section.items.filter { item ->
                keyword.isBlank() || item.name.contains(keyword, true) || item.description.contains(keyword, true) || section.character.contains(keyword, true)
            }
            if (items.isEmpty()) null else section.copy(items = items)
        }
    }

    Scaffold(
        topBar = {
            WikiPageTopBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface
                ),
                title = strings.getString(R.string.quick_oath), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = page.wikiUrl, onOpenWikiUrl = onOpenWikiUrl
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            isDataEmpty = { it.levels.isEmpty() && it.birthdayGifts.isEmpty() && it.favorGifts.isEmpty() && it.bondSections.isEmpty() },
            enablePullToRefresh = false,
            loading = { mod -> OathSkeleton(mod) }
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    WikiListTabs(OathTab.entries.map { strings.getString(it.label) }, selectedTab.ordinal, MaterialTheme.colorScheme.surface) {
                        selectedTab = OathTab.entries[it]
                    }
                }
                if (selectedTab != OathTab.OVERVIEW && selectedTab != OathTab.LEVELS) {
                    item {
                        SearchBar(
                            keyword = keyword,
                            onKeywordChange = { keyword = it },
                            onClear = { keyword = "" },
                            isSearching = false,
                            placeholder = when (selectedTab) {
                                OathTab.GIFTS -> strings.getString(R.string.extras_gift_search)
                                OathTab.BONDS -> strings.getString(R.string.extras_bond_search)
                                else -> strings.getString(R.string.extras_search)
                            }
                        )
                    }
                    item {
                        CharacterChips(
                            characters = characters,
                            selectedCharacter = selectedCharacter,
                            onSelectedCharacterChange = { selectedCharacter = it }
                        )
                    }
                }
                when (selectedTab) {
                    OathTab.OVERVIEW -> item { OathOverview(page = page) }
                    OathTab.LEVELS -> items(page.levels, key = { it.level }) { level -> OathLevelCard(level) }
                    OathTab.GIFTS -> {
                        item {
                            GiftSourceChips(
                                sources = giftSources,
                                selectedSource = selectedGiftSource,
                                onSelectedSourceChange = { selectedGiftSource = it }
                            )
                        }
                        if (page.birthdayGifts.isEmpty() && page.favorGifts.isEmpty()) {
                            item { CatalogEmptyResults(message = strings.getString(R.string.extras_no_gift)) }
                        } else if (filteredBirthdayGifts.isEmpty() && filteredFavorGifts.isEmpty()) {
                            item {
                                CatalogEmptyResults(message = strings.getString(R.string.extras_miss_gift), onClear = {
                                    keyword = ""
                                    selectedCharacter = "全部角色"
                                    selectedGiftSource = ALL_GIFT_SOURCES
                                })
                            }
                        }
                        if (filteredBirthdayGifts.isNotEmpty()) {
                            item { SectionTitle(strings.getString(R.string.extras_birthday_agents), filteredBirthdayGifts.size) }
                            items(filteredBirthdayGifts, key = { "birthday-${it.character}-${it.name}" }) { gift ->
                                BirthdayGiftCard(
                                    gift = gift,
                                    onPreviewImage = { url, title -> previewImage = PreviewImage(url, title) }
                                )
                            }
                        }
                        if (filteredFavorGifts.isNotEmpty()) {
                            item { SectionTitle(strings.getString(R.string.extras_favor), filteredFavorGifts.size) }
                            items(filteredFavorGifts, key = { "favor-${it.source}-${it.name}" }) { gift ->
                                FavorGiftCard(
                                    gift = gift,
                                    selectedCharacter = selectedCharacter,
                                    onPreviewImage = { url, title -> previewImage = PreviewImage(url, title) }
                                )
                            }
                        }
                    }
                    OathTab.BONDS -> {
                        if (page.bondSections.isEmpty()) {
                            item { CatalogEmptyResults(message = strings.getString(R.string.extras_no_bond)) }
                        } else if (filteredBondSections.isEmpty()) {
                            item {
                                CatalogEmptyResults(message = strings.getString(R.string.extras_miss_bond), onClear = {
                                    keyword = ""
                                    selectedCharacter = "全部角色"
                                })
                            }
                        }
                        items(filteredBondSections, key = { it.character }) { section ->
                            BondSectionCard(
                                section = section,
                                onPreviewImage = { url, title -> previewImage = PreviewImage(url, title) }
                            )
                        }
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
private fun OathSkeleton(modifier: Modifier) = ShimmerGroup {
    val strings = LocalResources.current
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val titleHeight = with(density) { typography.titleMedium.lineHeight.toDp() }
    val bodyHeight = with(density) { typography.bodyMedium.lineHeight.toDp() }
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics { contentDescription = strings.getString(R.string.extras_load_oath) },
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceAround) {
                repeat(OathTab.entries.size) { ShimmerBox(Modifier.width(40.dp).height(with(density) { typography.labelLarge.lineHeight.toDp() })) }
            }
        }
        item { ShimmerBox(Modifier.fillMaxWidth().height(AppSizes.searchMinHeight), AppShapes.sheet) }
        repeat(2) {
            item {
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) { ShimmerBox(Modifier.weight(1f).height(32.dp), AppShapes.chip) }
                }
            }
        }
        item { SkeletonTextLine(widthFraction = .7f, height = titleHeight) }
        items(4) {
            Surface(shape = AppShapes.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ShimmerBox(Modifier.size(60.dp), AppShapes.showcaseCard)
                        Column(Modifier.weight(1f)) {
                            SkeletonTextLine(widthFraction = .8f, height = titleHeight)
                            SkeletonTextLine(widthFraction = .45f, height = with(density) { typography.labelMedium.lineHeight.toDp() })
                        }
                    }
                    SkeletonTextLine(height = bodyHeight * 2)
                    SkeletonTextLine(widthFraction = .6f, height = bodyHeight)
                }
            }
        }
    }
}

@Composable
private fun OathOverview(page: OathPage) {
    val strings = LocalResources.current
    Card(
        shape = AppShapes.card,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(page.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (page.summary.isNotBlank()) {
                Text(page.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill(strings.getString(R.string.extras_level), page.levels.size.toString())
                StatPill(strings.getString(R.string.extras_gifts), (page.birthdayGifts.size + page.favorGifts.size).toString())
                StatPill(strings.getString(R.string.extras_bonds), page.bondSections.sumOf { it.items.size }.toString())
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Surface(shape = AppShapes.compactCard, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium.tacticalTabular(), fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OathLevelCard(level: OathLevel) {
    val strings = LocalResources.current
    Card(shape = AppShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("Lv.${level.level}", modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge.tacticalTabular(), fontWeight = FontWeight.Bold)
                }
                Text(level.name, modifier = Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    maxItemsInEachRow = if (maxWidth >= 236.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) 2 else 1,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TacticalSpecTile(strings.getString(R.string.extras_required), level.requiredFavor, Modifier.weight(1f))
                    TacticalSpecTile(strings.getString(R.string.extras_total), level.totalFavor, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BirthdayGiftCard(gift: OathBirthdayGift, onPreviewImage: (String, String) -> Unit) {
    val strings = LocalResources.current
    InfoCard(title = gift.name, subtitle = gift.character, icon = Icons.Outlined.CardGiftcard, imageUrl = gift.imageUrl, onPreviewImage = onPreviewImage) {
        Text(gift.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DetailField(label = strings.getString(R.string.extras_effect), value = gift.effect)
    }
}

@Composable
private fun FavorGiftCard(
    gift: OathFavorGift,
    selectedCharacter: String,
    onPreviewImage: (String, String) -> Unit
) {
    val maxFavor = remember(gift.favorByCharacter) {
        gift.favorByCharacter.values.mapNotNull { it.toIntOrNull() }.maxOrNull()
    }
    InfoCard(
        title = gift.name,
        subtitle = listOf(gift.source, gift.rarity).filter { it.isNotBlank() }.joinToString(", "),
        icon = Icons.Outlined.CardGiftcard,
        imageUrl = gift.imageUrl,
        onPreviewImage = onPreviewImage
    ) {
        Text(gift.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            gift.favorByCharacter.forEach { [character, favor] ->
                if (selectedCharacter == "全部角色" || selectedCharacter == character) {
                    AssistPill(
                        text = "$character +$favor",
                        highlighted = favor.toIntOrNull()?.let { it == maxFavor } == true
                    )
                }
            }
        }
    }
}

@Composable
private fun BondSectionCard(section: OathBondSection, onPreviewImage: (String, String) -> Unit) {
    Card(shape = AppShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionTitle(section.character, section.items.size)
            section.items.forEachIndexed { index, item ->
                BondItemView(item, onPreviewImage)
                if (index != section.items.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }
        }
    }
}

@Composable
private fun BondItemView(item: OathBondItem, onPreviewImage: (String, String) -> Unit) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        Surface(shape = AppShapes.compactCard, color = MaterialTheme.colorScheme.surfaceContainer) {
            WikiIconBox(
                imageUrl = item.imageUrl,
                fallbackIcon = Icons.Outlined.Stars,
                size = 56.dp,
                modifier = item.imageUrl?.let { Modifier.clickable { onPreviewImage(it, item.name) } } ?: Modifier
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InfoCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    imageUrl: String?,
    onPreviewImage: (String, String) -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(shape = AppShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = AppShapes.showcaseCard, color = MaterialTheme.colorScheme.surfaceContainer) {
                    WikiIconBox(
                        imageUrl = imageUrl,
                        fallbackIcon = icon,
                        size = 60.dp,
                        modifier = imageUrl?.let { Modifier.clickable { onPreviewImage(it, title) } } ?: Modifier
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            content()
        }
    }
}


@Composable
private fun SectionTitle(title: String, count: Int) {
    val strings = LocalResources.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = AppShapes.chip,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Icon(Icons.Outlined.Person, contentDescription = null, modifier = Modifier.padding(6.dp).size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Surface(shape = AppShapes.tile, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(strings.getString(R.string.extras_items, count), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CharacterChips(characters: List<String>, selectedCharacter: String, onSelectedCharacterChange: (String) -> Unit) {
    val strings = LocalResources.current
    HorizontalFilterChips(
        items = characters,
        selected = selectedCharacter,
        label = { if (it == "全部角色") strings.getString(R.string.all_agents) else it },
        onSelected = onSelectedCharacterChange
    )
}

@Composable
private fun GiftSourceChips(sources: List<String>, selectedSource: String, onSelectedSourceChange: (String) -> Unit) {
    val strings = LocalResources.current
    HorizontalFilterChips(
        items = sources,
        selected = selectedSource,
        label = {
            when (it) {
                ALL_GIFT_SOURCES -> strings.getString(R.string.extras_all_gifts)
                BIRTHDAY_GIFT_SOURCE -> strings.getString(R.string.extras_birthday)
                else -> it
            }
        },
        onSelected = onSelectedSourceChange
    )
}

@Composable
private fun AssistPill(text: String, highlighted: Boolean = false) {
    val containerColor = if (highlighted) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val contentColor = if (highlighted) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = AppShapes.chip,
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal
        )
    }
}
