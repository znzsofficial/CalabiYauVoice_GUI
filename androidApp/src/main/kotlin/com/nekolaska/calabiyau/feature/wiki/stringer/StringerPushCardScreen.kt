package com.nekolaska.calabiyau.feature.wiki.stringer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SimpleDropdownSelector
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.WikiScrollableSheet
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.usage.CardVisit
import com.nekolaska.calabiyau.feature.character.components.CharacterSelector
import com.nekolaska.calabiyau.feature.character.components.rememberCharacterSelectorOptions
import com.nekolaska.calabiyau.feature.wiki.stringer.api.StringerPushCardApi
import com.nekolaska.calabiyau.feature.wiki.stringer.model.CardPage
import com.nekolaska.calabiyau.feature.wiki.stringer.model.ModeCard
import java.text.Collator
import java.util.Locale
import androidx.compose.foundation.lazy.grid.items as gridItems

private enum class PushCardSortOption(val label: Int) {
    RARITY_DESC(R.string.extras_high),
    RARITY_ASC(R.string.extras_low),
    NAME_ASC(R.string.extras_name)
}

private val zhNameCollator: Collator = Collator.getInstance(Locale.CHINA)

@Composable
fun StringerPushCardScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    val visit = remember { CardVisit() }
    val state = rememberLoadState(
        initial = CardPage(
            title = "超弦推进卡牌",
            summary = "",
            wikiUrl = "",
            cards = emptyList()
        ),
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { StringerPushCardApi.fetch(cacheOnly = true) }
    ) { force ->
        visit.load(force) { StringerPushCardApi.fetch(forceRefresh = force, allowMemoryCache = false) }
    }

    var keyword by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("全部分类") }
    var role by rememberSaveable { mutableStateOf("全部角色") }
    var rarity by rememberSaveable { mutableIntStateOf(0) }
    var sortOption by rememberSaveable { mutableStateOf(PushCardSortOption.RARITY_DESC) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var selectedCard by remember { mutableStateOf<ModeCard?>(null) }

    val page = state.data
    val cardKeys = remember(page.cards) {
        val cards = page.cards.distinct()
        cards.zip(catalogKeys(cards) { "${it.category}:${it.name}:${it.rarity}" }).toMap()
    }
    val categories = remember(page.cards) {
        listOf("全部分类") + page.cards.map { it.category }.filter { it.isNotBlank() }.distinct()
    }
    val roles = remember(page.cards) {
        page.cards.flatMap { it.roles }.filter { it.isNotBlank() }.distinct()
    }
    val roleOptions = rememberCharacterSelectorOptions(roles)
    val filteredCards = remember(page.cards, keyword, category, role, rarity, sortOption) {
        val filtered = page.cards.distinct().filter {
            (keyword.isBlank() || it.name.contains(keyword, true) || it.effect.contains(keyword, true) || it.roles.any { role -> role.contains(keyword, true) }) &&
                (category == "全部分类" || it.category == category) &&
                (role == "全部角色" || it.roles.contains(role)) &&
                (rarity == 0 || it.rarity == rarity)
        }
        when (sortOption) {
            PushCardSortOption.RARITY_DESC -> filtered.sortedWith(compareByDescending<ModeCard> { it.rarity }.thenBy { it.name })
            PushCardSortOption.RARITY_ASC -> filtered.sortedWith(compareBy<ModeCard> { it.rarity }.thenBy { it.name })
            PushCardSortOption.NAME_ASC -> filtered.sortedWith { left, right ->
                zhNameCollator.compare(left.name, right.name)
            }
        }
    }

    val conditions = listOfNotNull(
        category.takeUnless { it == "全部分类" }, role.takeUnless { it == "全部角色" },
        rarityLabel(strings, rarity).takeIf { rarity != 0 }, strings.getString(sortOption.label).takeUnless { sortOption == PushCardSortOption.RARITY_DESC }
    )
    fun resetFilters() {
        category = "全部分类"
        role = "全部角色"
        rarity = 0
        sortOption = PushCardSortOption.RARITY_DESC
    }
    val minimumCardWidth = 168.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Scaffold(
        topBar = {
            WikiPageTopBar(
                title = strings.getString(R.string.extras_cards), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = page.wikiUrl, onOpenWikiUrl = onOpenWikiUrl
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            isDataEmpty = { it.cards.isEmpty() },
            enablePullToRefresh = false,
            loading = { mod -> StringerPushCardSkeleton(minimumCardWidth, mod) }
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minimumCardWidth),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (page.summary.isNotBlank()) {
                    item(key = "summary", span = { GridItemSpan(maxLineSpan) }) {
                        TacticalCard(compact = true) {
                            Text(
                                page.summary,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchBar(
                            modifier = Modifier.weight(1f), keyword = keyword,
                            onKeywordChange = { keyword = it }, onClear = { keyword = "" },
                            isSearching = false, placeholder = strings.getString(R.string.extras_search_cards)
                        )
                        FilledTonalIconButton(
                            onClick = { showFilters = true }, modifier = Modifier.size(48.dp), shape = TacticalStyle.iconFrameShape
                        ) {
                            BadgedBox(badge = { if (conditions.isNotEmpty()) Badge() }) {
                                Icon(Icons.Outlined.FilterAlt, contentDescription = strings.getString(R.string.extras_filters))
                            }
                        }
                    }
                }

                item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
                    PushCardFilterSummary(filteredCards.size, conditions, ::resetFilters)
                }

                if (filteredCards.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        TacticalEmptyResults(
                            message = strings.getString(R.string.extras_no_cards),
                            actionLabel = strings.getString(R.string.extras_clear),
                            onClear = if (keyword.isNotEmpty() || conditions.isNotEmpty()) {
                                {
                                    keyword = ""
                                    resetFilters()
                                }
                            } else null
                        )
                    }
                } else {
                    gridItems(filteredCards, key = { checkNotNull(cardKeys[it]) }, contentType = { "push-card" }) { card ->
                        ModeCardGridItem(card = card, onClick = { selectedCard = card })
                    }
                }

                item(key = "bottom", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    if (showFilters) WikiSheetFrame(onDismiss = { showFilters = false }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TacticalSectionHeader(strings.getString(R.string.extras_filters))
                SimpleDropdownSelector(label = strings.getString(R.string.ui_category_tab), options = categories.map { if (it == "全部分类") strings.getString(R.string.extras_all_categories) else it },
                    selected = if (category == "全部分类") strings.getString(R.string.extras_all_categories) else category,
                    onSelected = { category = if (it == strings.getString(R.string.extras_all_categories)) "全部分类" else it })
                CharacterSelector(
                    label = strings.getString(R.string.extras_eligible), options = roleOptions,
                    selectedName = role.takeUnless { it == "全部角色" },
                    onSelectedNameChange = { role = it ?: "全部角色" }, allLabel = strings.getString(R.string.all_agents)
                )
                RarityChips(selectedRarity = rarity, onRarityChange = { rarity = it })
                EnumDropdownSelector(strings.getString(R.string.extras_sort), PushCardSortOption.entries, sortOption) { sortOption = it }
            }
            HorizontalDivider(color = TacticalStyle.dividerColor())
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = ::resetFilters,
                    enabled = conditions.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = TacticalStyle.tileShape
                ) { Text(strings.getString(R.string.page_reset)) }
                FilledTonalButton(
                    onClick = { showFilters = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = TacticalStyle.tileShape
                ) { Text(strings.getString(R.string.page_done)) }
            }
        }
    }

    selectedCard?.let { card ->
        WikiScrollableSheet(onDismiss = { selectedCard = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(card.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PushCardRarityBadge(card.rarity)
                    if (card.category.isNotBlank()) TacticalBadge(card.category)
                }
                if (card.effect.isNotBlank()) TacticalCard(compact = true) {
                    Text(card.effect, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyLarge.tacticalTabular())
                }
                if (card.roles.isNotEmpty()) {
                    HorizontalDivider(color = TacticalStyle.dividerColor())
                    Text(strings.getString(R.string.extras_eligible), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(card.roles.joinToString("、"), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
internal fun PushCardFilterSummary(count: Int, conditions: List<String>, onReset: () -> Unit) {
    val strings = LocalResources.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TacticalBadge(strings.getString(R.string.extras_card_count, count), tabular = true)
            conditions.forEach { TacticalBadge(it) }
        }
        if (conditions.isNotEmpty()) TextButton(onClick = onReset) { Text(strings.getString(R.string.extras_reset)) }
    }
}

@Composable
private fun StringerPushCardSkeleton(minimumCardWidth: Dp, modifier: Modifier = Modifier) = ShimmerGroup {
    val strings = LocalResources.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minimumCardWidth),
        modifier = modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = strings.getString(R.string.extras_load_cards)
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            TacticalCard(compact = true) {
                ShimmerBox(Modifier.padding(12.dp).fillMaxWidth(0.8f).height(16.dp))
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ShimmerBox(Modifier.weight(1f).height(AppSizes.searchMinHeight), shape = AppShapes.sheet)
                ShimmerBox(Modifier.size(48.dp), shape = TacticalStyle.iconFrameShape)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            ShimmerBox(Modifier.width(76.dp).height(24.dp), shape = TacticalStyle.badgeShape)
        }
        items(8) { StringerPushCardSkeletonItem() }
    }
}

@Composable
private fun StringerPushCardSkeletonItem() {
    TacticalCard(compact = true, accentColor = MaterialTheme.colorScheme.outlineVariant) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShimmerBox(Modifier.size(56.dp), shape = TacticalStyle.iconFrameShape)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShimmerBox(Modifier.fillMaxWidth(0.7f).height(18.dp))
                    ShimmerBox(Modifier.fillMaxWidth(0.9f).height(14.dp))
                }
            }
            ShimmerBox(Modifier.fillMaxWidth().height(14.dp))
            ShimmerBox(Modifier.fillMaxWidth(0.85f).height(14.dp))
            ShimmerBox(Modifier.width(96.dp).height(24.dp), shape = smoothCornerShape(8.dp))
        }
    }
}

@Composable
internal fun ModeCardGridItem(
    card: ModeCard,
    onClick: () -> Unit
) {
    val accent = rarityColor(card.rarity)
    TacticalCard(
        onClick = onClick,
        compact = true,
        accentColor = accent
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = TacticalStyle.iconFrameShape,
                    color = accent.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                    modifier = Modifier.size(56.dp)
                ) {
                    val imageUrl = card.imageUrl?.takeIf(String::isNotBlank)
                    var imageFailed by remember(imageUrl) { mutableStateOf(false) }
                    Box(contentAlignment = Alignment.Center) {
                        if (imageUrl != null && !imageFailed) {
                            AsyncImage(
                                model = imageUrl,
                                contentDescription = card.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                onError = { imageFailed = true }
                            )
                        } else {
                            Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        card.name, 
                        style = MaterialTheme.typography.titleMedium, 
                        fontWeight = FontWeight.Bold, 
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    PushCardRarityBadge(card.rarity)
                    if (card.category.isNotBlank()) {
                        Text(card.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(
                card.effect,
                style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                lineHeight = TextUnit(1.4f, TextUnitType.Em)
            )
            if (card.roles.isNotEmpty()) Surface(
                shape = TacticalStyle.badgeShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                border = TacticalStyle.tileBorder()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        card.roles.joinToString("、"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PushCardRarityBadge(rarity: Int) {
    val strings = LocalResources.current
    val color = rarityColor(rarity)
    TacticalBadge(
        text = rarityLabel(strings, rarity),
        dotColor = color,
        containerColor = color.copy(alpha = 0.14f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        borderColor = color.copy(alpha = 0.32f)
    )
}

@Composable
private fun EnumDropdownSelector(
    label: String,
    options: List<PushCardSortOption>,
    selected: PushCardSortOption,
    onSelected: (PushCardSortOption) -> Unit
) {
    val strings = LocalResources.current
    SimpleDropdownSelector(
        label = label,
        options = options.map { strings.getString(it.label) },
        selected = strings.getString(selected.label),
        onSelected = { value ->
            options.firstOrNull { strings.getString(it.label) == value }?.let(onSelected)
        }
    )
}

@Composable
private fun RarityChips(selectedRarity: Int, onRarityChange: (Int) -> Unit) {
    val strings = LocalResources.current
    val levels = listOf(0 to strings.getString(R.string.ui_rarity), 2 to strings.getString(R.string.quality_refined), 3 to strings.getString(R.string.quality_rare), 4 to strings.getString(R.string.quality_epic))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(strings.getString(R.string.extras_rarity), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            levels.forEach { [level, label] ->
                TacticalFilterChip(
                    label = label,
                    selected = selectedRarity == level,
                    onClick = { onRarityChange(if (level != 0 && selectedRarity == level) 0 else level) },
                    colorDot = if (level == 0) null else rarityColor(level)
                )
            }
        }
    }
}

private fun rarityLabel(strings: android.content.res.Resources, rarity: Int): String = when (rarity) {
    2 -> strings.getString(R.string.quality_refined)
    3 -> strings.getString(R.string.quality_rare)
    4 -> strings.getString(R.string.quality_epic)
    else -> strings.getString(R.string.extras_unknown)
}

@Composable
private fun rarityColor(rarity: Int): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (rarity) {
        2 -> if (dark) Color(0xFF64B5F6) else Color(0xFF1565C0)
        3 -> if (dark) Color(0xFFCE93D8) else Color(0xFF7B1FA2)
        4 -> if (dark) Color(0xFFFBBF24) else Color(0xFF9E5600)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
