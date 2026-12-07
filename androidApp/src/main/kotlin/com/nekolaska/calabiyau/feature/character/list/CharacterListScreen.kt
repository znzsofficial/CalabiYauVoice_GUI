package com.nekolaska.calabiyau.feature.character.list

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.WikiGroupedListContent
import com.nekolaska.calabiyau.core.ui.WikiListGroupFeedback
import com.nekolaska.calabiyau.core.ui.WikiListTabs
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.core.ui.rememberGroupedWikiListState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.ui.wikiListIssue
import com.nekolaska.calabiyau.core.wiki.portraitPrefetchIndices
import com.nekolaska.calabiyau.core.wiki.wikiPortraitRequest
import com.nekolaska.calabiyau.core.wiki.wikiPortraitUrl
import com.nekolaska.calabiyau.feature.wiki.hub.HubPortraitPrefetch
import com.nekolaska.calabiyau.feature.wiki.hub.LocalHasWallpaper
import com.nekolaska.calabiyau.feature.wiki.hub.hubReadableTint
import java.util.Calendar

// ════════════════════════════════════════════════════════
//  角色列表页 —— 按阵营 Tab 展示角色卡片网格 (MD3 Expressive)
// ════════════════════════════════════════════════════════

private val CharacterCardRadius = 18.dp
private val CharacterGridMaxWidth = 960.dp
private const val CHARACTER_ARTWORK_RATIO = 5f / 8f

@Composable
fun CharacterListScreen(
    onBack: () -> Unit,
    onOpenCharacterDetail: (name: String, portraitUrl: String?) -> Unit,
    initialTab: Int = 0,
    onTabChanged: ((Int) -> Unit)? = null,
    gridState: LazyGridState? = null,
    loadState: LoadState<List<CharacterListApi.FactionData>>? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    isPageActive: Boolean = true
) {
    val state = loadState ?: rememberGroupedWikiListState(
        initial = emptyList<CharacterListApi.FactionData>(),
        isGroupIncomplete = { it.loadError != null },
        mergeData = CharacterListApi::retainFailedFactions,
        cachedFetch = { CharacterListApi.fetchAllFactions(cacheOnly = true) },
        fetch = { force -> CharacterListApi.fetchAllFactions(forceRefresh = force, allowMemoryCache = false) }
    )
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var showBirthdayDialog by remember { mutableStateOf(false) }
    val selectedIndex = selectedTab.coerceIn(0, CharacterListApi.FACTIONS.lastIndex)
    val factionName = CharacterListApi.FACTIONS[selectedIndex]
    val factions = state.data
    val currentFaction = factions.firstOrNull { it.faction == factionName }
    val characters = currentFaction?.characters.orEmpty()
    val isPending = state.isWikiListPending
    val pageError = state.error
    val hasContent = factions.any { it.characters.isNotEmpty() }
    val retry = { if (isPageActive && !state.isWikiListPending) state.reload(forceRefresh = true) }
    val hasWallpaper = LocalHasWallpaper.current
    val colors = MaterialTheme.colorScheme
    val barSurface = remember(colors, hasWallpaper) {
        if (hasWallpaper) hubReadableTint(colors.surface, colors.onSurface, 0.86f, colors.primary) else colors.surface
    }

    Scaffold(
        containerColor = if (hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("超弦体 & 晶源体", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                actions = {
                    IconButton(onClick = { showBirthdayDialog = true }) {
                        Icon(Icons.Outlined.Cake, contentDescription = "角色生日")
                    }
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
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                WikiListTabs(
                    labels = CharacterListApi.FACTIONS,
                    selected = selectedIndex,
                    containerColor = barSurface
                ) { index ->
                    if (isPageActive) {
                        selectedTab = index
                        onTabChanged?.invoke(index)
                    }
                }
                val issue = wikiListIssue("${factionName}角色", characters.isNotEmpty(), isPending, currentFaction?.loadError, pageError)
                WikiListGroupFeedback(
                    issue = issue,
                    offlineAgeMs = currentFaction?.offlineAgeMs?.takeUnless { isPending },
                    onRetry = retry,
                    modifier = Modifier.widthIn(max = CharacterGridMaxWidth)
                        .padding(horizontal = 12.dp, vertical = AppSpacing.small)
                )
                when {
                    characters.isNotEmpty() -> CharacterGrid(
                        characters = characters,
                        onOpenCharacterDetail = onOpenCharacterDetail,
                        gridState = gridState,
                        prefetchEnabled = isPageActive && !showBirthdayDialog,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                    isPending -> CharacterGridSkeleton()
                    issue == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("该阵营暂无角色", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showBirthdayDialog) {
        BirthdayDialog(onDismiss = { showBirthdayDialog = false })
    }
}

@Composable
private fun BirthdayDialog(onDismiss: () -> Unit) {
    val today = remember {
        Calendar.getInstance().let { Today(it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH)) }
    }
    val thisMonthBirthdays = remember(today) {
        CharacterBirthdays.entries.filter { it.month == today.month }
    }
    val nearest = remember(today, thisMonthBirthdays) {
        thisMonthBirthdays
            .map { it to it.day - today.day }
            .filter { it.second >= 0 }
            .minByOrNull { it.second }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
        icon = { Icon(Icons.Outlined.Cake, contentDescription = null) },
        title = { Text("${today.month}月角色生日") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BirthdayAlert(nearest)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                if (thisMonthBirthdays.isEmpty()) {
                    Text("本月没有角色过生日喵", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("本月寿星", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        thisMonthBirthdays.forEach { birthday ->
                            BirthdayRow(birthday, today)
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun BirthdayAlert(nearest: Pair<CharacterBirthday, Int>?) {
    Surface(shape = smoothCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (nearest == null) {
                Text("本月剩下的日子里没有寿星了喵", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            } else if (nearest.second == 0) {
                Text("今天!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("是 ${nearest.first.name} 的生日", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            } else {
                Text("${nearest.second} 天", style = MaterialTheme.typography.headlineSmall.tacticalTabular(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("距离 ${nearest.first.name} (${nearest.first.dateText}) 生日", style = MaterialTheme.typography.bodyMedium.tacticalTabular(), color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun BirthdayRow(birthday: CharacterBirthday, today: Today) {
    val diff = birthday.day - today.day
    val status = when {
        diff < 0 -> "已过"
        diff == 0 -> "今天"
        else -> "${diff}天后"
    }
    val color = when {
        diff < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        diff == 0 -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(birthday.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color, modifier = Modifier.weight(1f))
        Text("${birthday.dateText} ($status)", style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = color)
    }
}

private data class Today(val month: Int, val day: Int)

private data class CharacterBirthday(
    val name: String,
    val month: Int,
    val day: Int
) {
    val dateText: String = month.toString().padStart(2, '0') + "-" + day.toString().padStart(2, '0')
}

private object CharacterBirthdays {
    val entries = listOf(
        CharacterBirthday("令", 1, 5),
        CharacterBirthday("千代", 1, 10),
        CharacterBirthday("香奈美", 1, 27),
        CharacterBirthday("芙拉薇娅", 2, 14),
        CharacterBirthday("加拉蒂亚", 2, 22),
        CharacterBirthday("玛德蕾娜", 3, 7),
        CharacterBirthday("忧雾", 3, 22),
        CharacterBirthday("米雪儿", 3, 25),
        CharacterBirthday("玛拉", 4, 1),
        CharacterBirthday("绯莎", 5, 10),
        CharacterBirthday("伊薇特", 5, 23),
        CharacterBirthday("莉莉丝", 6, 6),
        CharacterBirthday("官博娘", 6, 6),
        CharacterBirthday("汐", 6, 21),
        CharacterBirthday("信", 7, 11),
        CharacterBirthday("奥黛丽", 7, 29),
        CharacterBirthday("明", 8, 15),
        CharacterBirthday("梅瑞狄斯", 8, 28),
        CharacterBirthday("珐格兰丝", 9, 10),
        CharacterBirthday("星绘", 9, 26),
        CharacterBirthday("蕾欧娜", 10, 10),
        CharacterBirthday("诺诺", 10, 24),
        CharacterBirthday("拉薇", 10, 29),
        CharacterBirthday("艾卡", 11, 11),
        CharacterBirthday("心夏", 12, 12),
        CharacterBirthday("宣传车", 12, 18),
        CharacterBirthday("白墨", 12, 20)
    )
}

@Composable
private fun CharacterGrid(
    characters: List<CharacterListApi.CharacterInfo>,
    onOpenCharacterDetail: (name: String, portraitUrl: String?) -> Unit,
    prefetchEnabled: Boolean,
    gridState: LazyGridState? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null
) {
    val resolvedGridState = gridState ?: rememberLazyGridState()
    HubPortraitPrefetch(prefetchEnabled, sharedTransitionScope, animatedVisibilityScope) {
        if (resolvedGridState.isScrollInProgress) return@HubPortraitPrefetch emptyList()
        val layout = resolvedGridState.layoutInfo
        val visible = layout.visibleItemsInfo.mapNotNull { item ->
            // A tab change can briefly retain the previous faction's layout.
            item.index.takeIf { characters.getOrNull(it)?.name == item.key &&
                item.offset.y + item.size.height > layout.viewportStartOffset && item.offset.y < layout.viewportEndOffset }
        }
        portraitPrefetchIndices(characters.size, visible).map { index -> characters[index].let { it.portraitUrl ?: it.imageUrl } }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            state = resolvedGridState,
            modifier = Modifier.widthIn(max = CharacterGridMaxWidth).fillMaxWidth(),
            columns = GridCells.Adaptive(minSize = 100.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(characters, key = { it.name }) { character ->
                CharacterCard(
                    character = character,
                    onClick = { onOpenCharacterDetail(character.name, character.portraitUrl ?: character.imageUrl) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope
                )
            }

            // 底部留白
            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun CharacterCard(
    character: CharacterListApi.CharacterInfo,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = smoothCornerShape(CharacterCardRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // 角色图片
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(CHARACTER_ARTWORK_RATIO)
                    .clip(smoothCornerShape(CharacterCardRadius))
                    .then(
                        if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                            with(sharedTransitionScope) {
                                Modifier.sharedElement(
                                    sharedContentState = rememberSharedContentState(key = "list-char-image-${character.name}"),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = { _, _ -> tween(500) }
                                )
                            }
                        } else Modifier
                    )
            ) {
                CharacterListPortrait(character, Modifier.fillMaxSize())
            }

            // 角色名
            Text(
                text = character.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
internal fun CharacterListPortrait(
    character: CharacterListApi.CharacterInfo,
    modifier: Modifier = Modifier,
    crossfade: Boolean = true
) {
    val context = LocalContext.current
    val urls = remember(character.portraitUrl, character.imageUrl) {
        listOf(character.portraitUrl, character.imageUrl).mapNotNull(::wikiPortraitUrl).distinct()
    }
    var imageIndex by remember(urls) { mutableIntStateOf(0) }
    val url = urls.getOrNull(imageIndex)
    val request = remember(context, url, crossfade) { wikiPortraitRequest(context, url, crossfade) }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
        if (request != null) {
            val attemptedIndex = imageIndex
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, -0.85f),
                onError = { if (imageIndex == attemptedIndex) imageIndex++ },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Outlined.Person,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CharacterGridSkeleton() = ShimmerGroup {
    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    LazyVerticalGrid(
        modifier = Modifier.widthIn(max = CharacterGridMaxWidth).fillMaxSize(),
        columns = GridCells.Adaptive(minSize = 100.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        userScrollEnabled = false
    ) {
        items(9) {
            Card(
                shape = smoothCornerShape(CharacterCardRadius),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(CHARACTER_ARTWORK_RATIO),
                        shape = smoothCornerShape(CharacterCardRadius)
                    )
                    Spacer(Modifier.height(8.dp))
                    ShimmerBox(Modifier.fillMaxWidth(0.6f).height(labelHeight))
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
