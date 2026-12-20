package com.nekolaska.calabiyau.feature.character.costume

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.i18n.gameTerms
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.CatalogDetailRow
import com.nekolaska.calabiyau.core.ui.CatalogDetailSheet
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.CatalogGridCard
import com.nekolaska.calabiyau.core.ui.CatalogPreviewImage
import com.nekolaska.calabiyau.core.ui.QualityFilterChips
import com.nekolaska.calabiyau.core.ui.catalogQualityLabel
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.catalogQualityColor
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.character.components.CharacterSelector
import com.nekolaska.calabiyau.feature.character.components.CharacterSelectorOption
import com.nekolaska.calabiyau.feature.character.components.rememberCharacterSelectorOptions
import com.nekolaska.calabiyau.feature.character.costume.CostumeFilterApi.CostumeInfo
import com.nekolaska.calabiyau.feature.character.costume.CostumeFilterApi.Quality

// ════════════════════════════════════════════════════════
//  角色时装筛选页 —— 原生客户端版 (MD3 Expressive)
// ════════════════════════════════════════════════════════

private const val CRYSTAL_ICON_URL = "https://wiki.biligame.com/klbq/Special:Redirect/file/%E9%81%93%E5%85%B7%E5%9B%BE%E6%A0%87_3.png"
private const val CRYSTAL_ICON_FALLBACK_URL = "https://wiki.biligame.com/klbq/Special:Redirect/file/%E5%9B%BE%E6%A0%87-%E5%B0%8F%E5%B7%B4%E5%B8%83%E6%B4%9B%E6%99%B6%E6%A0%B8.png"
private const val BASE_ICON_URL = "https://wiki.biligame.com/klbq/Special:Redirect/file/%E9%81%93%E5%85%B7%E5%9B%BE%E6%A0%87_6.png"
private const val BASE_ICON_FALLBACK_URL = "https://wiki.biligame.com/klbq/Special:Redirect/file/%E5%9B%BE%E6%A0%87-%E5%B0%8F%E5%9F%BA%E5%BC%A6.png"
private val CostumeFilterMaxWidth = 124.dp
private val CostumeFilterInlineMinWidth = 240.dp
@Composable
private fun costumeQualityLevels() = Quality.entries
    .filter { it != Quality.INITIAL }
    .sortedByDescending { it.level }
    .map { it.level to catalogQualityLabel(it.level) }

@Composable
fun CostumeFilterScreen(
    initialCharacter: String? = null,
    onBack: () -> Unit
) {
    val texts = LocalResources.current
    val state = rememberLoadState(
        initial = emptyList<CostumeInfo>(),
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { CostumeFilterApi.fetchAllCostumes(cacheOnly = true) },
        fetch = { force -> CostumeFilterApi.fetchAllCostumes(forceRefresh = force) }
    )
    val allCostumes = state.data

    // 筛选状态
    var selectedCharacter by rememberSaveable(initialCharacter) { mutableStateOf(initialCharacter) }
    var selectedQualityLevel by rememberSaveable { mutableStateOf<Int?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val selectedQuality = selectedQualityLevel?.let(Quality::fromLevel)

    // 筛选后的列表
    val filteredCostumes = remember(allCostumes, selectedCharacter, selectedQuality, searchQuery) {
        allCostumes.filter { costume ->
            (selectedCharacter == null || costume.character == selectedCharacter) &&
                    (selectedQuality == null || costume.quality == selectedQuality) &&
                    (searchQuery.isBlank() || costume.name.contains(searchQuery, ignoreCase = true)
                            || gameTerms.matches(costume.character, searchQuery))
        }.let { filtered ->
            if (selectedQuality == null) {
                filtered.sortedWith(
                    compareByDescending<CostumeInfo> { it.quality?.level ?: 0 }
                        .thenBy { it.character }
                        .thenBy { it.name }
                )
            } else {
                filtered
            }
        }
    }

    // 角色列表（去重）
    val characters = remember(allCostumes) {
        allCostumes.map { it.character }.distinct().sorted()
    }
    val characterOptions = rememberCharacterSelectorOptions(characters)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(texts.getString(R.string.page_outfits), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                actions = {
                    if (allCostumes.isNotEmpty()) {
                        Surface(
                            shape = AppShapes.capsule,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.padding(end = 16.dp)
                        ) {
                            Text(
                                text = filteredCostumes.size.toString(),
                                style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            loading = { mod -> CostumeFilterSkeleton(mod) }
        ) {
            var selectedCostume by remember { mutableStateOf<CostumeInfo?>(null) }

            CostumeGrid {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    CostumeFilterBar(
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        characterOptions = characterOptions,
                        selectedCharacter = selectedCharacter,
                        onCharacterSelected = { selectedCharacter = it },
                        selectedQuality = selectedQuality,
                        onQualitySelected = { selectedQualityLevel = it?.level }
                    )
                }

                // ── 时装网格 ──
                if (filteredCostumes.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        CatalogEmptyResults(
                            message = texts.getString(R.string.combat_no_matching_outfits),
                            onClear = if (searchQuery.isNotBlank() || selectedCharacter != null || selectedQualityLevel != null) {
                                {
                                    searchQuery = ""
                                    selectedCharacter = null
                                    selectedQualityLevel = null
                                }
                            } else {
                                null
                            }
                        )
                    }
                } else {
                    items(filteredCostumes, key = { "${it.character}|${it.name}|${it.thumbnailUrl.orEmpty()}" }) { costume ->
                        CostumeCard(
                            costume = costume,
                            onClick = { selectedCostume = costume }
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }

            // ── 时装详情底部弹窗 ──
            if (selectedCostume != null) {
                CostumeDetailSheet(
                    costume = selectedCostume!!,
                    onDismiss = { selectedCostume = null }
                )
            }
        }
    }
}

@Composable
private fun CostumeGrid(
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
    content: LazyGridScope.() -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 110.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxSize(),
        userScrollEnabled = userScrollEnabled,
        content = content
    )
}

@Composable
private fun CostumeFilterSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val texts = LocalResources.current
    val shape = smoothCornerShape(18.dp)
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val searchHeight = with(density) { typography.bodyLarge.lineHeight.toDp() } + 32.dp
    val labelHeight = with(density) { typography.labelMedium.lineHeight.toDp() }
    CostumeGrid(
        modifier.clearAndSetSemantics { contentDescription = texts.getString(R.string.combat_loading_outfits) },
        userScrollEnabled = false
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = AppSpacing.xSmall), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stackControls = maxWidth / density.fontScale.coerceAtLeast(1f) < CostumeFilterInlineMinWidth
                    if (stackControls) {
                        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                            ShimmerBox(Modifier.fillMaxWidth().height(searchHeight), AppShapes.sheet)
                            ShimmerBox(Modifier.width(100.dp).height(48.dp), AppShapes.capsule)
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                        ) {
                            ShimmerBox(Modifier.weight(1f).height(searchHeight), AppShapes.sheet)
                            ShimmerBox(Modifier.width(100.dp).height(48.dp), AppShapes.capsule)
                        }
                    }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState(), enabled = false),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                ) {
                    (listOf(texts.getString(R.string.ui_rarity)) + costumeQualityLevels().map { it.second }).forEach { label ->
                        FilterChip(
                            selected = false, enabled = false, onClick = {}, shape = AppShapes.chip,
                            label = {
                                Box {
                                    Text(label, style = typography.labelLarge, color = Color.Transparent, maxLines = 1)
                                    ShimmerBox(Modifier.matchParentSize())
                                }
                            }
                        )
                    }
                }
            }
        }
        items(12) {
            Surface(Modifier.fillMaxWidth(), shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column {
                    ShimmerBox(Modifier.fillMaxWidth().aspectRatio(1f), shape)
                    Column(
                        Modifier.fillMaxWidth().padding(10.dp).heightIn(min = labelHeight * 2),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall, Alignment.CenterVertically)
                    ) {
                        ShimmerBox(Modifier.fillMaxWidth(0.72f).height(labelHeight * 0.7f))
                        ShimmerBox(Modifier.fillMaxWidth(0.48f).height(labelHeight * 0.7f))
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────
//  筛选栏
// ────────────────────────────────────────────

@Composable
private fun CostumeFilterBar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    characterOptions: List<CharacterSelectorOption>,
    selectedCharacter: String?,
    onCharacterSelected: (String?) -> Unit,
    selectedQuality: Quality?,
    onQualitySelected: (Quality?) -> Unit
) {
    val texts = LocalResources.current
    Column(Modifier.padding(bottom = AppSpacing.xSmall), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stackControls = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) < CostumeFilterInlineMinWidth
            if (stackControls) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                    SearchBar(
                        modifier = Modifier.fillMaxWidth(),
                        keyword = searchQuery,
                        onKeywordChange = onSearchQueryChange,
                        onClear = { onSearchQueryChange("") },
                        isSearching = false,
                        placeholder = texts.getString(R.string.combat_search_outfits_or_characters)
                    )
                    CharacterSelector(
                        options = characterOptions,
                        selectedName = selectedCharacter,
                        onSelectedNameChange = onCharacterSelected,
                        label = texts.getString(R.string.quick_characters),
                        allLabel = texts.getString(R.string.all_agents),
                        compact = true
                    )
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                ) {
                    SearchBar(
                        modifier = Modifier.weight(1f),
                        keyword = searchQuery,
                        onKeywordChange = onSearchQueryChange,
                        onClear = { onSearchQueryChange("") },
                        isSearching = false,
                        placeholder = texts.getString(R.string.combat_search_outfits_or_characters)
                    )
                    CharacterSelector(
                        options = characterOptions,
                        selectedName = selectedCharacter,
                        onSelectedNameChange = onCharacterSelected,
                        modifier = Modifier.widthIn(max = CostumeFilterMaxWidth),
                        label = texts.getString(R.string.quick_characters),
                        allLabel = texts.getString(R.string.all_agents),
                        compact = true
                    )
                }
            }
        }

        // 品质筛选（跳过“初始”品质）
        QualityFilterChips(
            selectedLevel = selectedQuality?.level,
            levels = costumeQualityLevels(),
            onSelectedLevelChange = { level -> onQualitySelected(level?.let(Quality::fromLevel)) },
            colorForLevel = { catalogQualityColor(it) }
        )
    }
}


// ────────────────────────────────────────────
//  时装卡片
// ────────────────────────────────────────────

@Composable
private fun CostumeCard(costume: CostumeInfo, onClick: () -> Unit) {
    val quality = costume.quality?.takeIf { it != Quality.INITIAL }
    CatalogGridCard(
        name = costume.name,
        onClick = onClick,
        imageUrl = costume.thumbnailUrl,
        qualityLabel = quality?.let { catalogQualityLabel(it.level) },
        qualityLevel = quality?.level,
        fallbackIcon = Icons.Outlined.Checkroom
    )
}

// ────────────────────────────────────────────
//  时装详情底部弹窗
// ────────────────────────────────────────────

@Composable
private fun CostumeDetailSheet(
    costume: CostumeInfo,
    onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    val qColor = costume.quality?.let { catalogQualityColor(it.level) } ?: MaterialTheme.colorScheme.outline
    val quality = costume.quality?.takeIf { it != Quality.INITIAL }
    val screenshotBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    val images = buildList {
        val portrait = costume.fullImageUrl ?: costume.thumbnailUrl
        if (!portrait.isNullOrBlank()) {
            add(CatalogPreviewImage(texts.getString(R.string.ui_artwork), portrait))
        }
        if (!costume.screenshotUrl.isNullOrBlank()) {
            add(
                CatalogPreviewImage(
                    label = texts.getString(R.string.combat_in_game_screenshot),
                    url = costume.screenshotUrl,
                    contentScale = ContentScale.Fit,
                    background = screenshotBackground
                )
            )
        }
    }
    CatalogDetailSheet(
        title = costume.name,
        subtitle = gameName(costume.character),
        onDismiss = onDismiss,
        images = images,
        qualityLabel = quality?.let { catalogQualityLabel(it.level) },
        qualityLevel = quality?.level,
        description = costume.description
    ) {
        var hasRow = false
        if (costume.sources.isNotEmpty()) {
            CatalogDetailRow(
                icon = Icons.Outlined.ShoppingBag,
                label = texts.getString(R.string.combat_how_to_obtain_alt),
                value = costume.sources.joinToString("、")
            )
            hasRow = true
        }
        if (costume.crystalCost.isNotBlank()) {
            if (hasRow) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
            }
            CatalogDetailRow(
                imageUrl = CRYSTAL_ICON_URL,
                fallbackImageUrl = CRYSTAL_ICON_FALLBACK_URL,
                label = texts.getString(R.string.combat_bablos_crystals),
                value = costume.crystalCost
            )
            hasRow = true
        }
        if (costume.baseCost.isNotBlank()) {
            if (hasRow) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
            }
            CatalogDetailRow(
                imageUrl = BASE_ICON_URL,
                fallbackImageUrl = BASE_ICON_FALLBACK_URL,
                label = texts.getString(R.string.combat_base_strings),
                value = costume.baseCost
            )
            hasRow = true
        }
        if (quality != null) {
            if (hasRow) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
            }
            CatalogDetailRow(
                icon = Icons.Outlined.Star,
                label = texts.getString(R.string.combat_rarity),
                value = catalogQualityLabel(quality.level),
                valueColor = qColor
            )
        }
    }
}


