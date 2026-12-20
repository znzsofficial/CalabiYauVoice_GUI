package com.nekolaska.calabiyau.feature.weapon.list

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.core.i18n.gameName
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.WikiGroupedListContent
import com.nekolaska.calabiyau.core.ui.WikiListGroupFeedback
import com.nekolaska.calabiyau.core.ui.WikiListIssue
import com.nekolaska.calabiyau.core.ui.WikiListTabs
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.core.ui.rememberGroupedWikiListState
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.ui.wikiListIssue
import com.nekolaska.calabiyau.feature.weapon.detail.weaponSharedImage
import com.nekolaska.calabiyau.feature.wiki.hub.LocalHasWallpaper
import com.nekolaska.calabiyau.feature.wiki.hub.hubReadableTint
import data.ApiResult

// ════════════════════════════════════════════════════════
//  武器列表页 —— 按分类展示武器卡片网格 (MD3 Expressive)
// ════════════════════════════════════════════════════════

internal val WeaponListApi.WeaponCategory.labelRes: Int
    get() = when (this) {
        WeaponListApi.WeaponCategory.PRIMARY -> R.string.combat_primary
        WeaponListApi.WeaponCategory.SECONDARY -> R.string.combat_secondary
        WeaponListApi.WeaponCategory.MELEE -> R.string.combat_melee
        WeaponListApi.WeaponCategory.TACTICAL -> R.string.combat_tactical
    }
private val WeaponCardRadius = 18.dp
private const val WEAPON_ARTWORK_RATIO = 16f / 10f

@Composable
fun WeaponListScreen(
    onOpenRanking: () -> Unit,
    onBack: () -> Unit,
    onOpenWeaponDetail: (weaponName: String, imageUrl: String?) -> Unit,
    initialTab: Int = 0,
    onTabChanged: ((Int) -> Unit)? = null,
    gridState: LazyGridState? = null,
    loadState: LoadState<List<WeaponListApi.WeaponCategoryData>>? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    isPageActive: Boolean = true
) {
    val texts = LocalResources.current
    val state = loadState ?: rememberGroupedWikiListState(
        initial = emptyList<WeaponListApi.WeaponCategoryData>(),
        isGroupIncomplete = { !it.isComplete },
        mergeData = WeaponListApi::retainFailedCategories,
        cachedFetch = { WeaponListApi.fetchAllCategories(cacheOnly = true) },
        fetch = { force -> WeaponListApi.fetchAllCategories(forceRefresh = force, allowMemoryCache = false) }
    )
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    val selectedIndex = selectedTab.coerceIn(0, WeaponListApi.WeaponCategory.entries.lastIndex)
    val category = WeaponListApi.WeaponCategory.entries[selectedIndex]
    val categories = state.data
    val currentCategory = categories.firstOrNull { it.category == category }
    val weapons = currentCategory?.weapons.orEmpty()
    val isPending = state.isWikiListPending
    val pageError = state.error
    val hasContent = categories.any { it.weapons.isNotEmpty() }
    val retry = { if (isPageActive && !state.isWikiListPending) state.reload(forceRefresh = true) }
    val hasWallpaper = LocalHasWallpaper.current
    val colors = MaterialTheme.colorScheme
    val barSurface = remember(colors, hasWallpaper) {
        if (hasWallpaper) hubReadableTint(colors.surface, colors.onSurface, 0.86f, colors.primary) else colors.surface
    }

    Scaffold(
        containerColor = if (hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_weapons), fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(enabled = isPageActive, onClick = onOpenRanking) {
                        Icon(Icons.Outlined.Speed, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.ranking_link))
                    }
                },
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = barSurface,
                    scrolledContainerColor = barSurface
                )
            )
        }
    ) { innerPadding ->
        WikiGroupedListContent(
            modifier = Modifier.padding(innerPadding),
            hasContent = hasContent,
            isPending = isPending,
            pageError = pageError,
            onRetry = retry
        ) {
            Column(Modifier.fillMaxSize()) {
                WikiListTabs(
                    labels = WeaponListApi.WeaponCategory.entries.map { texts.getString(it.labelRes) },
                    selected = selectedIndex,
                    containerColor = barSurface
                ) { index ->
                    if (isPageActive) {
                        selectedTab = index
                        onTabChanged?.invoke(index)
                    }
                }
                val issue = weaponListIssue(category, currentCategory, isPending, pageError)
                WikiListGroupFeedback(
                    issue = issue,
                    offlineAgeMs = currentCategory?.offlineAgeMs?.takeUnless { isPending },
                    onRetry = retry,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = AppSpacing.small)
                )
                when {
                    weapons.isNotEmpty() -> WeaponGrid(
                        weapons = weapons,
                        onOpenWeaponDetail = onOpenWeaponDetail,
                        gridState = gridState,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                    isPending -> WeaponGridSkeleton(category)
                    issue == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(texts.getString(R.string.combat_no_weapons_in_this_category), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

internal fun weaponListIssue(
    category: WeaponListApi.WeaponCategory,
    data: WeaponListApi.WeaponCategoryData?,
    isPending: Boolean,
    pageError: ApiResult.Error? = null
): WikiListIssue? {
    if (isPending) return null
    val weapons = data?.weapons.orEmpty()
    val issue = wikiListIssue(category.displayName, weapons.isNotEmpty(), false, data?.loadError, pageError)
    val imageError = data?.imageLoadError?.takeIf { weapons.isNotEmpty() && pageError == null }
    if (issue != null) {
        return issue.copy(
            labelRes = issue.label?.let { category.labelRes },
            diagnostic = listOfNotNull(issue.diagnostic, imageError).joinToString("\n")
        )
    }
    if (imageError == null) return null
    val title = if (weapons.any { it.imageUrl == null }) {
        R.string.wiki_weapon_image_failed
    } else {
        R.string.wiki_weapon_image_retained
    }
    return WikiListIssue(title, imageError)
}

@Composable
private fun WeaponGrid(
    weapons: List<WeaponListApi.WeaponInfo>,
    onOpenWeaponDetail: (weaponName: String, imageUrl: String?) -> Unit,
    gridState: LazyGridState? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    LazyVerticalGrid(
        state = gridState ?: rememberLazyGridState(),
        columns = GridCells.Adaptive(minSize = 140.dp * fontScale),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(weapons, key = { it.name }) { weapon ->
            WeaponCard(
                weapon = weapon,
                onClick = { onOpenWeaponDetail(weapon.name, weapon.imageUrl) },
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope
            )
        }

        // 底部留白
        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(Modifier.navigationBarsPadding().height(16.dp))
        }
    }
}

@Composable
private fun WeaponCard(
    weapon: WeaponListApi.WeaponInfo,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null
) {
    val context = LocalContext.current
    val imageUrl = weapon.imageUrl?.takeIf(String::isNotBlank)
    var artworkReady by remember(imageUrl) { mutableStateOf<Boolean?>(null) }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = smoothCornerShape(WeaponCardRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column {
            // 武器图片
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(WEAPON_ARTWORK_RATIO)
                    .clip(smoothCornerShape(WeaponCardRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                if (imageUrl != null) {
                    val artworkBounds = Modifier.fillMaxSize().padding(8.dp)
                    AsyncImage(
                        model = remember(context, imageUrl) {
                            ImageRequest.Builder(context)
                                .data(imageUrl)
                                .crossfade(false)
                                .build()
                        },
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        onSuccess = { artworkReady = true },
                        onError = { artworkReady = false },
                        modifier = if (artworkReady == true) {
                            artworkBounds.weaponSharedImage(weapon.name, sharedTransitionScope, animatedVisibilityScope)
                        } else artworkBounds
                    )
                }
                if (imageUrl == null || artworkReady == false) {
                    Icon(
                        Icons.Outlined.GpsFixed,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 武器信息
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = gameName(weapon.name),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // 使用者（主武器）；通用武器显示"甲 等 N 名角色"
                if (weapon.users.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (weapon.users.size <= 2) {
                            weapon.users.map { gameName(it) }.joinToString(stringResource(R.string.page_separator))
                        } else {
                            stringResource(R.string.weapon_user_summary, gameName(weapon.users.first()), weapon.users.size)
                        },
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // 武器类型标签（主武器）
                if (weapon.type.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Surface(
                        shape = smoothCapsuleShape(),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = gameName(weapon.type),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                // 武器介绍（近战/副武器/战术道具，没有使用者时显示）
                if (weapon.users.isEmpty() && weapon.description.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = weapon.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun WeaponGridSkeleton(category: WeaponListApi.WeaponCategory) = ShimmerGroup {
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val type = MaterialTheme.typography
    val titleHeight = with(density) { type.titleSmall.lineHeight.toDp() }
    val bodyHeight = with(density) { type.bodySmall.lineHeight.toDp() }
    val badgeHeight = with(density) { type.labelSmall.lineHeight.toDp() } + 4.dp
    LazyVerticalGrid(
        modifier = Modifier.fillMaxSize(),
        columns = GridCells.Adaptive(minSize = 140.dp * fontScale),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false
    ) {
        items(6) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = smoothCornerShape(WeaponCardRadius),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                ShimmerBox(Modifier.fillMaxWidth().aspectRatio(WEAPON_ARTWORK_RATIO), shape = smoothCornerShape(WeaponCardRadius))
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    ShimmerBox(Modifier.fillMaxWidth(0.68f).height(titleHeight))
                    Spacer(Modifier.height(2.dp))
                    if (category == WeaponListApi.WeaponCategory.PRIMARY) {
                        ShimmerBox(Modifier.fillMaxWidth(0.48f).height(bodyHeight))
                        Spacer(Modifier.height(2.dp))
                        ShimmerBox(
                            Modifier.width(56.dp * density.fontScale.coerceAtLeast(1f)).height(badgeHeight),
                            shape = smoothCapsuleShape()
                        )
                    } else {
                        ShimmerBox(Modifier.fillMaxWidth(0.92f).height(bodyHeight * 2))
                    }
                }
            }
        }
    }
}
