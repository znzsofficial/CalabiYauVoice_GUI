package com.nekolaska.calabiyau.feature.wiki.game

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl
import com.nekolaska.calabiyau.feature.wiki.game.api.GameModeApi
import com.nekolaska.calabiyau.feature.wiki.game.model.GameModeDetail
import com.nekolaska.calabiyau.feature.wiki.game.model.ModeEntry
import com.nekolaska.calabiyau.feature.wiki.hub.WikiReadingScaffold
import com.nekolaska.calabiyau.feature.wiki.hub.wikiReadingTopBarColors
import util.wikiPathEncode

// ════════════════════════════════════════════════════════
//  战斗模式页 —— 原生客户端版 (MD3 Expressive)
// ════════════════════════════════════════════════════════

@Composable
fun GameModeScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onOpenMapDetail: ((name: String, imageUrl: String?) -> Unit)? = null,
    focusedMode: ModeEntry? = null,
    onOpenExtractionMode: (() -> Unit)? = null,
    onOpenMobileModes: (() -> Unit)? = null,
    onOpenModeArticle: (String) -> Unit = onOpenWikiUrl
) {
    val state = rememberLoadState(
        initial = emptyList<GameModeDetail>(),
        key = focusedMode,
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { GameModeApi.fetchModes(focusedMode, cacheOnly = true) },
        fetch = { force -> GameModeApi.fetchModes(focusedMode, forceRefresh = force, allowMemoryCache = false) }
    )
    var expandedMode by rememberSaveable { mutableStateOf<String?>(null) }
    val openMap: (String) -> Unit = { name ->
        if (onOpenMapDetail != null) onOpenMapDetail(name, null)
        else onOpenWikiUrl(modeMapUrl(name))
    }

    WikiReadingScaffold(
        topBar = {
            WikiPageTopBar(
                title = if (focusedMode == null) stringResource(R.string.catalog_ui_modes) else stringResource(R.string.catalog_ui_overview), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) },
                refreshEnabled = !state.isLoading && !state.isShowingCachedPrefetch,
                wikiUrl = focusedMode?.articleUrl ?: extractionArticleUrl("战斗模式"),
                onOpenWikiUrl = onOpenWikiUrl,
                colors = wikiReadingTopBarColors()
            )
        }
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
            if (focusedMode == null && onOpenMobileModes != null) {
                MobileModesDirectoryEntry(onOpenMobileModes)
            }
            ApiResourceContent(
                state = state,
                modifier = Modifier.weight(1f),
                loading = { mod ->
                    if (focusedMode != null) ModeReaderSkeleton(mod, focusedMode)
                    else ModeDirectorySkeleton(mod)
                }
            ) { modes ->
                if (focusedMode != null) {
                    val mode = modes.firstOrNull { it.name == focusedMode.displayName }
                    if (mode != null) {
                        ModeReader(mode, onMap = openMap, onOpenLink = { url ->
                            val map = mode.maps.firstOrNull { extractionArticleUrl(it) == url }
                            if (map != null && onOpenMapDetail != null) onOpenMapDetail(map, null)
                            else onOpenWikiUrl(url)
                        })
                    } else {
                        CatalogEmptyResults(message = stringResource(R.string.catalog_ui_no_overview))
                    }
                    return@ApiResourceContent
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = modeDirectoryPadding,
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
                ) {
                    if (modes.isEmpty()) item("empty") { CatalogEmptyResults(message = stringResource(R.string.catalog_ui_no_modes)) }
                    items(modes, key = { it.name }) { mode ->
                        val openDetail = if (mode.name == GameModeApi.EXTRACTION_MODE.displayName) onOpenExtractionMode else null
                        GameModeCard(
                            mode = mode,
                            isExpanded = expandedMode == mode.name,
                            onToggle = { expandedMode = if (expandedMode == mode.name) null else mode.name },
                            onOpenMap = openMap,
                            onReadMode = openDetail ?: { onOpenModeArticle(mode.wikiUrl) }
                        )
                    }
                }
            }
        }
    }
}

private fun modeMapUrl(name: String) = "https://wiki.biligame.com/klbq/${name.wikiPathEncode()}"

private val modeDirectoryPadding = PaddingValues(start = AppSpacing.screen, end = AppSpacing.screen, top = 10.dp, bottom = 26.dp)

@Composable
private fun MobileModesDirectoryEntry(onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = AppShapes.card,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.PhoneAndroid, contentDescription = null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.catalog_ui_mobile_modes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.catalog_ui_mobile_summary), style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun GameModeCard(
    mode: GameModeDetail,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onOpenMap: (String) -> Unit,
    onReadMode: () -> Unit
) {
    ModeCardFrame {
        ModeCardHeader(
            modifier = Modifier.clickable(
                role = Role.Button,
                onClickLabel = if (isExpanded) stringResource(R.string.catalog_ui_collapse) else stringResource(R.string.catalog_ui_expand),
                onClick = onToggle
            ),
            icon = {
                Surface(
                    shape = AppShapes.sectionIcon,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Box(Modifier.size(modeIconSlotSize), contentAlignment = Alignment.Center) {
                        Icon(gameModeIcon(mode.name), contentDescription = null, modifier = Modifier.size(22.dp))
                    }
                }
            },
            trailing = {
                Icon(
                    if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(modeExpandIconSize),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        ) {
            Text(mode.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (mode.mobileOnly) MobileOnlyBadge()
            if (mode.summary.isNotBlank()) {
                Text(
                    mode.summary,
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isExpanded) {
            Column(
                Modifier.padding(start = AppSpacing.screen, end = AppSpacing.screen, bottom = AppSpacing.large),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap)
            ) {
                if (mode.winCondition.isNotBlank()) ModeRuleSummary(stringResource(R.string.catalog_ui_win), mode.winCondition)
                if (mode.settings.isNotBlank()) ModeRuleSummary(stringResource(R.string.catalog_ui_rules), mode.settings)
                if (mode.maps.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                        ModeSectionHeading(stringResource(R.string.catalog_ui_maps))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                        ) {
                            mode.maps.forEach { name ->
                                FilledTonalButton(
                                    onClick = { onOpenMap(name) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    shape = AppShapes.capsule,
                                    contentPadding = PaddingValues(horizontal = AppSpacing.large, vertical = AppSpacing.small)
                                ) { Text(name, style = MaterialTheme.typography.labelMedium) }
                            }
                        }
                    }
                }
                FilledTonalButton(
                    onClick = onReadMode,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = AppShapes.capsule
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Article, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(AppSpacing.medium))
                    Text(stringResource(R.string.catalog_ui_read_more))
                }
            }
        }
    }
}

private val modeIconSlotSize = 40.dp
private val modeExpandIconSize = 22.dp

@Composable
private fun ModeCardFrame(content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = AppShapes.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(content = content)
    }
}

@Composable
private fun ModeCardHeader(
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.large),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
    ) {
        icon()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall), content = content)
        trailing()
    }
}

@Composable
private fun ModeDirectorySkeleton(modifier: Modifier) = ShimmerGroup {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val titleHeight = with(density) { typography.titleMedium.lineHeight.toDp() }
    val summaryHeight = with(density) { typography.bodySmall.lineHeight.toDp() }
    val badgeHeight = with(density) { typography.labelSmall.lineHeight.toDp() } + AppSpacing.xSmall * 2
    val loadingLabel = stringResource(R.string.catalog_ui_loading_modes)
    LazyColumn(
        modifier = modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = loadingLabel
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        userScrollEnabled = false,
        contentPadding = modeDirectoryPadding,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
    ) {
        items(GameModeApi.MODES.take(5), key = { it.pageName }) { mode ->
            ModeCardFrame {
                ModeCardHeader(
                    icon = { ShimmerBox(Modifier.size(modeIconSlotSize), AppShapes.sectionIcon) },
                    trailing = { ShimmerBox(Modifier.size(modeExpandIconSize), AppShapes.chip) }
                ) {
                    SkeletonTextLine(widthFraction = 0.45f, height = titleHeight)
                    if (mode.mobileOnly) ShimmerBox(Modifier.fillMaxWidth(0.55f).height(badgeHeight), AppShapes.capsule)
                    Column {
                        SkeletonTextLine(widthFraction = 0.90f, height = summaryHeight)
                        SkeletonTextLine(widthFraction = 0.64f, height = summaryHeight)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ModeSectionHeading(title: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, AppShapes.capsule))
        Text(title, Modifier.semantics { heading() }, style = AppTextStyles.sectionTitle)
    }
}

@Composable
private fun ModeRuleSummary(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
        ModeSectionHeading(title)
        ModeRuleText(text)
    }
}

/** 根据模式名返回对应图标 */
internal fun gameModeIcon(name: String): ImageVector {
    return when (name) {
        "一般爆破" -> Icons.Outlined.LocalFireDepartment
        "团队乱斗" -> Icons.Outlined.Groups
        "排位爆破" -> Icons.Outlined.EmojiEvents
        "个人乱斗" -> Icons.Outlined.Person
        "无限团竞" -> Icons.Outlined.AllInclusive
        "极限推进" -> Icons.Outlined.RocketLaunch
        "超弦推进" -> Icons.Outlined.PhoneAndroid
        "晶源感染" -> Icons.Outlined.Coronavirus
        "极限刀战" -> Icons.Outlined.ContentCut
        "枪王乱斗" -> Icons.Outlined.GpsFixed
        "晶能冲突" -> Icons.Outlined.Bolt
        "弦区争夺" -> Icons.Outlined.Flag
        "大头乱斗" -> Icons.Outlined.Face
        "炸弹派对" -> Icons.Outlined.Whatshot
        "弦溯战线" -> Icons.Outlined.Explore
        else -> Icons.Outlined.SportsEsports
    }
}
