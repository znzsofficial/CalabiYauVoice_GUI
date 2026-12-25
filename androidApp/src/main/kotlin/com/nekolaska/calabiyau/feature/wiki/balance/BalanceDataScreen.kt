package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppTabRow
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.ErrorState
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.usage.BalanceTrendLoadOutcome
import com.nekolaska.calabiyau.core.usage.UsageStats
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData
import data.BalanceSeasons
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric as SortField

// ════════════════════════════════════════════════════════
//  平衡数据页面 —— 官网角色胜率/选取率/KD/伤害/评分
// ════════════════════════════════════════════════════════

private val BalanceFilterStateSaver = listSaver<BalanceFilterState, String>(
    save = { it.savedValues() },
    restore = { BalanceFilterState.restore(it) }
)

internal val BalancePageGutter = 12.dp

private enum class TrendVisit { NOT_OPEN, OPEN, REPORTED }

@Composable
fun BalanceDataScreen(
    onBack: () -> Unit,
    initialTrendCharacter: String? = null,
    initialTrend: Boolean = initialTrendCharacter != null,
    isActive: () -> Boolean = { true }
) {
    val strings = LocalResources.current

    val savedTab = rememberSaveable(initialTrendCharacter, initialTrend) { mutableStateOf(initialTrend) }
    val savedFilters = rememberSaveable(stateSaver = BalanceFilterStateSaver) { mutableStateOf(BalanceFilterState()) }
    val requests = remember(savedTab, savedFilters) {
        BalanceScreenState(savedFilters = savedFilters, savedTab = savedTab)
    }
    val settingsRequest = requests.settingsRequest
    val rankingRequest = requests.rankingRequest
    val trendRequest = requests.trendRequest
    LaunchedEffect(requests, settingsRequest) { settingsRequest?.let { requests.runSettings(it) } }
    LaunchedEffect(requests, rankingRequest) { rankingRequest?.let { requests.runRanking(it) } }
    LaunchedEffect(requests, trendRequest) { trendRequest?.let { requests.runTrend(it) } }

    val showTrend = requests.showTrend
    val filterState = requests.filters
    val selection = requests.selection
    val settings = requests.settings
    val isLoadingSettings = requests.isLoadingSettings
    val settingsError = requests.settingsError
    var trendVisit by rememberSaveable(initialTrendCharacter, initialTrend) { mutableStateOf(TrendVisit.NOT_OPEN) }
    val tabState = rememberSaveableStateHolder()
    val selectedMode = selection.mode
    val selectedMap = selection.map
    val selectedSeason = selection.season
    val selectedSeason2 = selection.comparison
    val selectedRanks = selection.ranks
    val showAttackers = filterState.showAttackers

    // 角色元信息映射 (id → CharacterMeta)
    val characterMap = remember(settings) {
        settings?.characters?.associateBy { it.code.toIntOrNull() ?: 0 } ?: emptyMap()
    }
    val initialHeroId = remember(settings?.characters, initialTrendCharacter) {
        initialTrendCharacter?.let { resolveBalanceTrendHeroId(it, settings?.characters.orEmpty()) }
    }

    val query = selection.query
    val trendScope = query?.trendScope()
    val trackTrend = showTrend && isActive()
    val settingsOutcome = when {
        isLoadingSettings -> null
        settings == null && settingsError != null -> BalanceTrendLoadOutcome.FAILED
        settings?.modes?.isEmpty() == true -> BalanceTrendLoadOutcome.EMPTY
        else -> null
    }
    fun recordTrendVisit(outcome: BalanceTrendLoadOutcome?) {
        if (!requests.showTrend || !isActive()) return
        if (trendVisit == TrendVisit.NOT_OPEN) {
            UsageStats.balanceTrendOpened()
            trendVisit = TrendVisit.OPEN
        }
        if (outcome != null && trendVisit == TrendVisit.OPEN) {
            UsageStats.balanceTrendLoaded(outcome)
            trendVisit = TrendVisit.REPORTED
        }
    }
    LaunchedEffect(trackTrend, settingsOutcome) {
        if (trackTrend) recordTrendVisit(settingsOutcome)
    }

    val trendSeasonOptions = requests.trendSeasonOptions
    val trendSeasons = requests.trendSeasons
    val trend = requests.trend
    val isRefreshing = requests.isRefreshing
    val balanceResult = requests.resultFor(query)
    val dataError = requests.dataErrorFor(query)
    val compareLabel = selectedSeason2?.name ?: filterState.applied.compareSeason
        ?.takeIf { settings == null }?.let { "S$it" }

    val sortedList = remember(selection, balanceResult) { selection.ranking(balanceResult) }
    var trendMetric by rememberSaveable { mutableStateOf(SortField.WIN_RATE) }
    var trendSelection by rememberSaveable(initialTrendCharacter, stateSaver = BalanceTrendSelectionSaver) {
        mutableStateOf(BalanceTrendSelection())
    }
    val chart = if (showTrend) {
        val results = trend.seasonsFor(trendScope)
        val unmatched = initialTrendCharacter.takeIf { settings != null && initialHeroId == null }
        remember(trendScope, trendSeasons, results, showAttackers, characterMap,
            trendMetric, trendSelection, initialHeroId, unmatched) {
            BalanceTrendProjection(
                if (trendScope == null) emptyList() else trendSeasons,
                results, showAttackers, characterMap, trendMetric, trendSelection, initialHeroId, unmatched
            )
        }.also { projected ->
            // Keep the first available hero when later seasons arrive. Route heroes follow metadata until edited.
            LaunchedEffect(projected.selection, initialHeroId) {
                if (initialHeroId == null && trendSelection.slots.isEmpty() && projected.heroes.isNotEmpty()) {
                    trendSelection = projected.selection
                }
            }
        }
    } else null

    val openExport = balanceExportAction(when {
        isRefreshing || settings == null -> null
        chart != null -> selection.trendExport(chart)
        dataError != null -> null
        else -> selection.rankingExport(balanceResult, sortedList)
    })

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            BalanceDataTopBar(
                onBack = onBack,
                onRefresh = requests::refreshCurrentTab,
                refreshEnabled = !isRefreshing,
                onExport = openExport ?: {},
                exportEnabled = openExport != null
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            BalanceDataTabs(showTrend) { nextTrend ->
                if (requests.showTrend != nextTrend) {
                    requests.selectTab(nextTrend)
                    trendVisit = TrendVisit.NOT_OPEN
                }
            }
            if (settingsError != null && settings == null && !isLoadingSettings) {
                ErrorState(
                    message = settingsError.message,
                    kind = settingsError.kind,
                    onRetry = requests::refreshCurrentTab,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                PullToRefreshBox(
                    // The trend board shows its own progress, and the ranking skeleton covers a cold load.
                    isRefreshing = !showTrend && balanceResult != null && isRefreshing,
                    onRefresh = requests::refreshCurrentTab,
                    state = rememberPullToRefreshState(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(Modifier.fillMaxSize()) {
                        // 模式 / 赛季 / 地图 / 段位收进弹层，避免短屏上把角色列表挤没。
                        val openFilters: (() -> Unit)? = if (settings == null) null else requests::openFilters
                        if (!showTrend) {
                            FilterSummaryBar(
                                mode = selectedMode?.let { gameName(it.name) },
                                season = selectedSeason?.name,
                                map = selectedMap?.let { gameName(it.name) },
                                rankNames = selectedRanks.map { gameName(it.name) },
                                compareSeason = compareLabel,
                                onOpen = openFilters
                            )
                        }
                        if (settings != null) filterState.draft?.let { draft ->
                            BalanceFilterSheet(
                                settings = settings,
                                draft = draft,
                                showSeasonFilters = !showTrend,
                                trendSeasonOptions = trendSeasonOptions,
                                onDraftChange = requests::changeDraft,
                                onReset = requests::resetDraft,
                                onApply = requests::applyDraft,
                                onDismiss = requests::cancelDraft
                            )
                        }

                        if (chart != null) {
                            val trendSummary = balanceFilterSummary(
                                labels = ScopeLabels(strings),
                                mode = selectedMode?.let { gameName(it.name) },
                                season = null,
                                map = selectedMap?.let { gameName(it.name) },
                                rankNames = selectedRanks.map { gameName(it.name) },
                                compareSeason = null
                            )
                            tabState.SaveableStateProvider("trend") {
                                BalanceTrendPanel(
                                    projection = chart,
                                    onMetricChange = { trendMetric = it },
                                    onSelectionChange = { trendSelection = it },
                                    isLoading = isRefreshing,
                                    scopeLabels = trendSummary.scopeLabels,
                                    onOpenScope = openFilters,
                                    onSideToggle = requests::selectSide,
                                    onRetry = requests::retryTrendFailures,
                                    onLoadOutcome = if (trackTrend && trendVisit != TrendVisit.REPORTED) ::recordTrendVisit else null,
                                    settingsError = settingsError
                                )
                            }
                            return@Column
                        }

                        BalanceRankingPanel(requests, characterMap, sortedList, compareLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun BalanceRankingPanel(
    requests: BalanceScreenState,
    characterMap: Map<Int, CharacterMeta>,
    sortedList: List<HeroBalanceData>,
    compareLabel: String?
) {
    val settings = requests.settings
    val settingsError = requests.settingsError
    val isRefreshing = requests.isRefreshing
    val selection = requests.selection
    val filterState = requests.filters
    val query = selection.query
    val balanceResult = requests.resultFor(query)
    val dataError = requests.dataErrorFor(query)
    val selectedSeason = selection.season
    val selectedSeason2 = selection.comparison
    val seasonCode = filterState.applied.season.orEmpty()
    val showAttackers = filterState.showAttackers
    val sortField = filterState.sortField
    val sortOrder = filterState.sortOrder
    val positionMap = remember(settings) {
        settings?.positions?.associateBy { it.code } ?: emptyMap()
    }
    val scoreAvailable = BalanceSeasons.supportsScore(seasonCode)
    val showScoreNote = (selectedSeason != null && !scoreAvailable) ||
        (selectedSeason2 != null && !BalanceSeasons.supportsScore(selectedSeason2.code))

    // ── 进攻/防守切换 + 排序 ──
    SideAndSortBar(
        showAttackers = showAttackers,
        sortField = sortField,
        sortOrder = sortOrder,
        scoreAvailable = scoreAvailable,
        enabled = settings != null,
        onSideToggle = requests::selectSide,
        onSortChange = requests::sortBy
    )

    val loadError = dataError ?: settingsError
    when {
        balanceResult == null && (isRefreshing || (query != null && dataError == null)) ->
            BalanceHeroListSkeleton(compareLabel != null, showScoreNote, sortField)
        loadError != null && balanceResult == null -> ErrorState(
            message = loadError.message,
            kind = loadError.kind,
            onRetry = requests::retryRanking,
            modifier = Modifier.fillMaxSize()
        )
        else -> {
            val comparison = balanceResult?.compareData
            val compareCode = selectedSeason2?.code
            HeroBalanceList(
                list = sortedList,
                listKey = "$showAttackers-${sortField.name}-${sortOrder.name}-$seasonCode-${compareCode.orEmpty()}",
                characterMap = characterMap,
                positionMap = positionMap,
                sortField = sortField,
                compareMap = if (showAttackers) comparison?.attackers else comparison?.defenders,
                seasonCode = seasonCode,
                compareSeasonCode = compareCode,
                comparisonMalformed = balanceResult?.comparisonMalformed == true,
                showScoreNote = showScoreNote,
                settingsError = settingsError,
                dataError = dataError,
                isRefreshing = isRefreshing,
                onRetry = requests::retryRanking
            )
        }
    }
}

@Composable
internal fun BalanceDataTopBar(
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    refreshEnabled: Boolean,
    onExport: () -> Unit = {},
    exportEnabled: Boolean = false
) {
    val strings = LocalResources.current
    val background = MaterialTheme.colorScheme.background
    TopAppBar(
        title = { Text(strings.getString(R.string.page_balance), fontWeight = FontWeight.Bold) },
        navigationIcon = { BackNavButton(onClick = onBack) },
        actions = {
            IconButton(onClick = onExport, enabled = exportEnabled) {
                Icon(Icons.Outlined.Download, contentDescription = strings.getString(R.string.export_csv))
            }
            RefreshActionButton(onClick = onRefresh, enabled = refreshEnabled)
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = background, scrolledContainerColor = background)
    )
}

@Composable
internal fun BalanceDataTabs(showTrend: Boolean, onShowTrend: (Boolean) -> Unit) {
    val strings = LocalResources.current
    val selectedIndex = if (showTrend) 1 else 0
    val colors = MaterialTheme.colorScheme
    AppTabRow(
        selectedTabIndex = selectedIndex,
        modifier = Modifier.padding(horizontal = BalancePageGutter),
        containerColor = colors.background,
        dividerColor = TacticalStyle.dividerColor()
    ) {
        Tab(selected = !showTrend, onClick = { onShowTrend(false) }, text = { Text(strings.getString(R.string.page_ranking), fontWeight = if (!showTrend) FontWeight.Bold else FontWeight.Medium) },
            selectedContentColor = colors.primary, unselectedContentColor = colors.onSurfaceVariant)
        Tab(selected = showTrend, onClick = { onShowTrend(true) }, text = { Text(strings.getString(R.string.page_trend), fontWeight = if (showTrend) FontWeight.Bold else FontWeight.Medium) },
            selectedContentColor = colors.primary, unselectedContentColor = colors.onSurfaceVariant)
    }
}

// ────────────────────────────────────────────
//  筛选摘要 + 底部弹层
// ────────────────────────────────────────────

@Composable
internal fun FilterSummaryBar(
    mode: String?,
    season: String?,
    map: String?,
    rankNames: List<String>,
    compareSeason: String?,
    onOpen: (() -> Unit)?
) {
    val strings = LocalResources.current
    val summary = balanceFilterSummary(mode, season, map, rankNames, compareSeason, ScopeLabels(strings))
    BalanceScopePanel(
        summary = summary.scopeLabels,
        onOpen = onOpen,
        modifier = Modifier.padding(start = BalancePageGutter, end = BalancePageGutter, top = 8.dp),
        compareLabel = summary.compareLabel
    )
}

@Composable
internal fun BalanceScopePanel(
    summary: List<String>,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
    compareLabel: String? = null
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scopeSemantics = if (onOpen == null) {
        Modifier.clearAndSetSemantics {
            contentDescription = strings.getString(R.string.page_loading_scope)
            liveRegion = LiveRegionMode.Polite
        }
    } else Modifier.semantics { role = Role.Button }
    TacticalCard(
        onClick = onOpen,
        modifier = modifier.then(scopeSemantics),
        highlighted = compareLabel != null,
        accentColor = colors.primary
    ) {
        val body: @Composable () -> Unit = {
            Column(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TacticalFramedIcon(
                        icon = Icons.Outlined.Tune,
                        size = TacticalStyle.compactIconFrameSize,
                        highlighted = compareLabel != null
                    )
                    FlowRow(
                        Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            strings.getString(R.string.page_scope),
                            modifier = Modifier.align(Alignment.CenterVertically),
                            style = type.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (compareLabel != null) {
                            if (onOpen == null) {
                                BalanceSkeletonLabel(64.dp, type.labelSmall, Modifier.align(Alignment.CenterVertically))
                            } else {
                                TacticalBadge(
                                    text = compareLabel,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    highlighted = true,
                                    tabular = true
                                )
                            }
                        }
                    }
                    Icon(Icons.Outlined.ExpandMore, contentDescription = null, tint = colors.onSurfaceVariant)
                }
                if (onOpen == null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(44.dp, 52.dp, 40.dp, 40.dp).forEach { width ->
                            BalanceSkeletonLabel(width, type.bodyMedium)
                        }
                    }
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        summary.forEach { label ->
                            Text(label, style = type.bodyMedium.tacticalTabular(), color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (onOpen == null) ShimmerGroup(body) else body()
    }
}
