package com.nekolaska.calabiyau.feature.weapon.skin

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.i18n.gameTerms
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
import androidx.compose.material.icons.outlined.Palette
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.catalogQualityColor
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.weapon.components.WeaponSelector
import com.nekolaska.calabiyau.feature.weapon.components.WeaponSelectorOption
import com.nekolaska.calabiyau.feature.weapon.components.buildWeaponSelectorOptions
import com.nekolaska.calabiyau.feature.weapon.skin.WeaponSkinFilterApi.Quality
import com.nekolaska.calabiyau.feature.weapon.skin.WeaponSkinFilterApi.WeaponSkinInfo

// ════════════════════════════════════════════════════════
//  武器外观筛选页 —— 原生客户端版 (MD3 Expressive)
// ════════════════════════════════════════════════════════

private const val CRYSTAL_ICON_URL = "https://wiki.biligame.com/klbq/Special:Redirect/file/%E9%81%93%E5%85%B7%E5%9B%BE%E6%A0%87_3.png"
private const val CRYSTAL_ICON_FALLBACK_URL = "https://wiki.biligame.com/klbq/Special:Redirect/file/%E5%9B%BE%E6%A0%87-%E5%B0%8F%E5%B7%B4%E5%B8%83%E6%B4%9B%E6%99%B6%E6%A0%B8.png"
private const val BASE_ICON_URL = "https://wiki.biligame.com/klbq/Special:Redirect/file/%E9%81%93%E5%85%B7%E5%9B%BE%E6%A0%87_6.png"
private const val BASE_ICON_FALLBACK_URL = "https://wiki.biligame.com/klbq/Special:Redirect/file/%E5%9B%BE%E6%A0%87-%E5%B0%8F%E5%9F%BA%E5%BC%A6.png"
private val WeaponFilterMaxWidth = 124.dp
private val WeaponFilterInlineMinWidth = 240.dp
@Composable
private fun weaponQualityLevels() = Quality.entries.sortedByDescending { it.level }.map { it.level to catalogQualityLabel(it.level) }

private data class KeyedWeaponSkin(val key: String, val skin: WeaponSkinInfo)

@Composable
fun WeaponSkinFilterScreen(
    initialWeapon: String? = null,
    onBack: () -> Unit
) {
    val texts = LocalResources.current
    val state = rememberLoadState(
        initial = emptyList<WeaponSkinInfo>(),
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { WeaponSkinFilterApi.fetchAllWeaponSkins(cacheOnly = true) },
        fetch = { force -> WeaponSkinFilterApi.fetchAllWeaponSkins(forceRefresh = force) }
    )
    val allSkins = state.data

    // 筛选状态
    var selectedWeapon by rememberSaveable(initialWeapon) { mutableStateOf(initialWeapon) }
    var selectedWeaponCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedQualityLevel by rememberSaveable { mutableStateOf<Int?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val selectedQuality = selectedQualityLevel?.let(Quality::fromLevel)

    val keyedSkins = remember(allSkins) {
        catalogKeys(allSkins) { skin ->
            "${skin.weaponCategory}|${skin.weapon}|${skin.name}|${skin.quality?.level ?: ""}|${skin.thumbnailUrl.orEmpty()}"
        }.zip(allSkins, ::KeyedWeaponSkin)
    }

    // 筛选后的列表
    val filteredSkins = remember(keyedSkins, selectedWeapon, selectedWeaponCategory, selectedQuality, searchQuery) {
        keyedSkins.filter { (_, skin) ->
            (selectedWeapon == null || skin.weapon == selectedWeapon) &&
                    (selectedWeaponCategory == null || skin.weaponCategory == selectedWeaponCategory) &&
                    (selectedQuality == null || skin.quality == selectedQuality) &&
                    (searchQuery.isBlank() || skin.name.contains(searchQuery, ignoreCase = true)
                            || gameTerms.matches(skin.weapon, searchQuery)
                            || gameTerms.matches(skin.weaponCategory, searchQuery)
                            || gameTerms.matches(skin.weaponType, searchQuery))
        }.let { filtered ->
            if (selectedQuality == null) {
                filtered.sortedWith(
                    compareByDescending<KeyedWeaponSkin> { it.skin.quality?.level ?: 0 }
                        .thenBy { it.skin.weaponCategory }
                        .thenBy { it.skin.weaponType }
                        .thenBy { it.skin.weapon }
                        .thenBy { it.skin.name }
                )
            } else {
                filtered
            }
        }
    }

    val weaponOptions = remember(allSkins) { buildWeaponSelectorOptions(allSkins) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(texts.getString(R.string.page_skins), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                actions = {
                    if (allSkins.isNotEmpty()) {
                        Surface(
                            shape = AppShapes.capsule,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.padding(end = 16.dp)
                        ) {
                            Text(
                                text = filteredSkins.size.toString(),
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
            loading = { mod -> WeaponSkinFilterSkeleton(mod) }
        ) {
            var selectedSkin by remember { mutableStateOf<WeaponSkinInfo?>(null) }

            WeaponSkinGrid {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    WeaponSkinFilterBar(
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        weaponOptions = weaponOptions,
                        selectedWeaponCategory = selectedWeaponCategory,
                        selectedWeapon = selectedWeapon,
                        onWeaponSelected = { category, weapon ->
                            selectedWeaponCategory = category
                            selectedWeapon = weapon
                        },
                        selectedQuality = selectedQuality,
                        onQualitySelected = { selectedQualityLevel = it?.level }
                    )
                }

                // ── 外观网格 ──
                if (filteredSkins.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        CatalogEmptyResults(
                            message = texts.getString(R.string.combat_no_matching_weapon_skins),
                            onClear = if (searchQuery.isNotBlank() || selectedWeapon != null || selectedWeaponCategory != null || selectedQualityLevel != null) {
                                {
                                    searchQuery = ""
                                    selectedWeapon = null
                                    selectedWeaponCategory = null
                                    selectedQualityLevel = null
                                }
                            } else {
                                null
                            }
                        )
                    }
                } else {
                    items(filteredSkins, key = { it.key }) { item ->
                        WeaponSkinCard(
                            skin = item.skin,
                            onClick = { selectedSkin = item.skin }
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }

            // ── 外观详情底部弹窗 ──
            if (selectedSkin != null) {
                WeaponSkinDetailSheet(
                    skin = selectedSkin!!,
                    onDismiss = { selectedSkin = null }
                )
            }
        }
    }
}

@Composable
private fun WeaponSkinGrid(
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
private fun WeaponSkinFilterSkeleton(modifier: Modifier) = ShimmerGroup {
    val texts = LocalResources.current
    val shape = smoothCornerShape(18.dp)
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val searchHeight = with(density) { typography.bodyLarge.lineHeight.toDp() } + 32.dp
    val labelHeight = with(density) { typography.labelMedium.lineHeight.toDp() }
    WeaponSkinGrid(
        modifier.clearAndSetSemantics { contentDescription = texts.getString(R.string.combat_loading_weapon_skins) },
        userScrollEnabled = false
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = AppSpacing.xSmall), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stackControls = maxWidth / density.fontScale.coerceAtLeast(1f) < WeaponFilterInlineMinWidth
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
                    (listOf(texts.getString(R.string.ui_rarity)) + weaponQualityLevels().map { it.second }).forEach { label ->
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
            Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
internal fun WeaponSkinFilterBar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    weaponOptions: List<WeaponSelectorOption>,
    selectedWeaponCategory: String?,
    selectedWeapon: String?,
    onWeaponSelected: (category: String?, weapon: String?) -> Unit,
    selectedQuality: Quality?,
    onQualitySelected: (Quality?) -> Unit
) {
    val texts = LocalResources.current
    Column(Modifier.padding(bottom = AppSpacing.xSmall), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stackControls = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) < WeaponFilterInlineMinWidth
            if (stackControls) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                    SearchBar(
                        modifier = Modifier.fillMaxWidth(),
                        keyword = searchQuery,
                        onKeywordChange = onSearchQueryChange,
                        onClear = { onSearchQueryChange("") },
                        isSearching = false,
                        placeholder = texts.getString(R.string.combat_search_skins)
                    )
                    WeaponSelector(
                        weapons = weaponOptions,
                        selectedCategory = selectedWeaponCategory,
                        selectedWeapon = selectedWeapon,
                        onSelected = onWeaponSelected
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
                        placeholder = texts.getString(R.string.combat_search_skins)
                    )
                    WeaponSelector(
                        weapons = weaponOptions,
                        selectedCategory = selectedWeaponCategory,
                        selectedWeapon = selectedWeapon,
                        onSelected = onWeaponSelected,
                        modifier = Modifier.widthIn(max = WeaponFilterMaxWidth)
                    )
                }
            }
        }

        // 品质筛选
        QualityFilterChips(
            selectedLevel = selectedQuality?.level,
            levels = weaponQualityLevels(),
            onSelectedLevelChange = { level -> onQualitySelected(level?.let(Quality::fromLevel)) },
            colorForLevel = { catalogQualityColor(it) }
        )
    }
}


// ────────────────────────────────────────────
//  外观卡片
// ────────────────────────────────────────────

@Composable
private fun WeaponSkinCard(skin: WeaponSkinInfo, onClick: () -> Unit) {
    CatalogGridCard(
        name = skin.name,
        onClick = onClick,
        imageUrl = skin.thumbnailUrl,
        qualityLabel = skin.quality?.let { catalogQualityLabel(it.level) },
        qualityLevel = skin.quality?.level,
        fallbackIcon = Icons.Outlined.Palette
    )
}

// ────────────────────────────────────────────
//  外观详情底部弹窗
// ────────────────────────────────────────────

@Composable
private fun WeaponSkinDetailSheet(
    skin: WeaponSkinInfo,
    onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    val qColor = skin.quality?.let { catalogQualityColor(it.level) } ?: MaterialTheme.colorScheme.outline
    val images = buildList {
        val portrait = skin.fullImageUrl ?: skin.thumbnailUrl
        if (!portrait.isNullOrBlank()) {
            add(CatalogPreviewImage(texts.getString(R.string.ui_artwork), portrait))
        }
        if (!skin.screenshotUrl.isNullOrBlank()) {
            add(CatalogPreviewImage(texts.getString(R.string.combat_in_game_screenshot), skin.screenshotUrl))
        }
    }
    CatalogDetailSheet(
        title = skin.name,
        subtitle = gameName(skin.weapon),
        onDismiss = onDismiss,
        images = images,
        qualityLabel = skin.quality?.let { catalogQualityLabel(it.level) },
        qualityLevel = skin.quality?.level,
        description = skin.description,
        descriptionCollapsedLines = 5
    ) {
        var hasRow = false
        if (skin.sources.isNotEmpty()) {
            CatalogDetailRow(
                icon = Icons.Outlined.ShoppingBag,
                label = texts.getString(R.string.combat_how_to_obtain_alt),
                value = skin.sources.joinToString("、")
            )
            hasRow = true
        }
        if (skin.crystalCost.isNotBlank()) {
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
                value = skin.crystalCost
            )
            hasRow = true
        }
        if (skin.baseCost.isNotBlank()) {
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
                value = skin.baseCost
            )
            hasRow = true
        }
        if (skin.quality != null) {
            if (hasRow) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
            }
            CatalogDetailRow(
                icon = Icons.Outlined.Star,
                label = texts.getString(R.string.combat_rarity),
                value = catalogQualityLabel(skin.quality.level),
                valueColor = qColor
            )
        }
    }
}


