package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.R
import androidx.compose.material.icons.outlined.Download

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.ErrorState
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.usage.BalanceTrendLoadOutcome
import com.nekolaska.calabiyau.core.usage.UsageStats
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceSettings
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData
import com.nekolaska.calabiyau.feature.wiki.balance.model.PositionMeta
import data.ApiResult
import data.BalanceSeasons
import com.nekolaska.calabiyau.feature.wiki.balance.BalanceSortOrder as SortOrder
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

private enum class BalanceSettingsLoad(val forTrend: Boolean? = null) {
    INITIAL, RETRY_RANKING(false), RETRY_TREND(true), REFRESH_TREND(true)
}

private data class BalanceRankingRefresh(
    val query: BalanceDataQuery?,
    val filterVersion: Int,
    val version: Int,
    val revalidateSettings: Boolean
)

private data class BalanceRankingRequest(
    val query: BalanceDataQuery?,
    val filterVersion: Int,
    val refreshVersion: Int,
    val tabVersion: Int
)

@Composable
fun BalanceDataScreen(
    onBack: () -> Unit,
    initialTrendCharacter: String? = null,
    initialTrend: Boolean = initialTrendCharacter != null,
    isActive: () -> Boolean = { true }
) {
    val strings = LocalResources.current

    val requests = remember { BalanceScreenState() }
    val settings = requests.settings
    val isLoadingSettings = requests.isLoadingSettings
    val isLoadingData = requests.isLoadingData
    val settingsError = requests.settingsError
    var settingsRetryTrigger by remember { mutableIntStateOf(0) }
    var settingsLoad by remember { mutableStateOf(BalanceSettingsLoad.INITIAL) }
    var rankingRefresh by remember { mutableStateOf<BalanceRankingRefresh?>(null) }
    var rankingRefreshVersion by remember { mutableIntStateOf(0) }
    var rankingFilterVersion by remember { mutableIntStateOf(0) }
    var trendFilterVersion by remember { mutableIntStateOf(0) }
    var tabVersion by remember { mutableIntStateOf(0) }
    var showTrend by rememberSaveable(initialTrendCharacter, initialTrend) { mutableStateOf(initialTrend) }
    var trendVisit by rememberSaveable(initialTrendCharacter, initialTrend) { mutableStateOf(TrendVisit.NOT_OPEN) }
    val tabState = rememberSaveableStateHolder()

    var filterState by rememberSaveable(stateSaver = BalanceFilterStateSaver) {
        mutableStateOf(BalanceFilterState())
    }
    fun applyFilters(next: BalanceFilterState) {
        val previous = filterState.applied
        val previousQuery = previous.queryOrNull()
        val nextQuery = next.applied.queryOrNull()
        if (previousQuery != nextQuery) rankingFilterVersion++
        if (previousQuery?.trendScope() != nextQuery?.trendScope() || previous.trendSeasonRange != next.applied.trendSeasonRange) {
            trendFilterVersion++
        }
        filterState = next
    }
    val selection = remember(settings, filterState) { BalanceQuerySelection(settings, filterState) }
    val selectedMode = selection.mode
    val selectedMap = selection.map
    val selectedSeason = selection.season
    val selectedSeason2 = selection.comparison
    val seasonCode = filterState.applied.season.orEmpty()
    val selectedRanks = selection.ranks
    val showAttackers = filterState.showAttackers
    val sortField = filterState.sortField
    val sortOrder = filterState.sortOrder

    // 角色元信息映射 (id → CharacterMeta)
    val characterMap = remember(settings) {
        settings?.characters?.associateBy { it.code.toIntOrNull() ?: 0 } ?: emptyMap()
    }
    val initialHeroId = remember(settings?.characters, initialTrendCharacter) {
        initialTrendCharacter?.let { resolveBalanceTrendHeroId(it, settings?.characters.orEmpty()) }
    }
    val positionMap = remember(settings) {
        settings?.positions?.associateBy { it.code } ?: emptyMap()
    }

    // ── 加载设置 ──
    fun reloadSettings(load: BalanceSettingsLoad = BalanceSettingsLoad.INITIAL) {
        settingsLoad = load
        settingsRetryTrigger++
    }

    fun refreshRanking(query: BalanceDataQuery?, revalidateSettings: Boolean = true) {
        if (rankingRefresh != null || requests.isLoadingSettings || requests.isLoadingData) return
        rankingRefresh = BalanceRankingRefresh(query, rankingFilterVersion, ++rankingRefreshVersion, revalidateSettings)
    }

    val settingsRequestVersion = settingsRetryTrigger
    val currentSettingsLoad = settingsLoad
    val settingsTabVersion = tabVersion.takeIf { currentSettingsLoad.forTrend != null }
    LaunchedEffect(settingsRequestVersion, settingsTabVersion) {
        fun isCurrent() = settingsRequestVersion == settingsRetryTrigger &&
            (settingsTabVersion == null || (settingsTabVersion == tabVersion && showTrend == currentSettingsLoad.forTrend))
        val fresh = when (currentSettingsLoad) {
            BalanceSettingsLoad.INITIAL -> if (requests.settings == null) {
                requests.loadSettings(force = settingsRequestVersion != 0, isCurrent = ::isCurrent)
            } else null
            BalanceSettingsLoad.REFRESH_TREND -> requests.refreshTrendSettings(::isCurrent)
            BalanceSettingsLoad.RETRY_TREND, BalanceSettingsLoad.RETRY_RANKING ->
                requests.loadSettings(force = true, isCurrent = ::isCurrent)
        } ?: return@LaunchedEffect
        applyFilters(filterState.reconcile(fresh))
    }

    // Only an applied query or an explicit retry/refresh can trigger a POST, never draft/side/sort edits.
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
        if (!showTrend || !isActive()) return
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
    val trendSeasonRange = filterState.applied.trendSeasonRange
    val trendSeasons = remember(trendSeasonOptions, trendSeasonRange) {
        selectTrendSeasons(trendSeasonOptions, trendSeasonRange)
    }
    val trend = requests.trend
    val rankingRequest = BalanceRankingRequest(query, rankingFilterVersion, rankingRefreshVersion, tabVersion)
    LaunchedEffect(rankingRequest, showTrend) {
        if (showTrend) return@LaunchedEffect
        fun isCurrent(request: BalanceRankingRequest): Boolean = !showTrend &&
            request.refreshVersion == rankingRefreshVersion && request.filterVersion == rankingFilterVersion &&
            request.tabVersion == tabVersion &&
            request.query == filterState.applied.queryOrNull()
        if (!isCurrent(rankingRequest)) return@LaunchedEffect
        val refresh = rankingRefresh?.takeIf { it.version == rankingRequest.refreshVersion }
        val forceRefresh = refresh != null && refresh.query == rankingRequest.query &&
            refresh.filterVersion == rankingRequest.filterVersion
        try {
            if (forceRefresh && refresh.revalidateSettings) {
                val fresh = requests.loadSettings(force = true) { isCurrent(rankingRequest) }
                if (!isCurrent(rankingRequest)) return@LaunchedEffect
                if (fresh != null) applyFilters(filterState.reconcile(fresh))
                if (rankingRequest.filterVersion != rankingFilterVersion) {
                    // The reconciled query's effect owns the explicit POST.
                    rankingRefresh = BalanceRankingRefresh(
                        filterState.applied.queryOrNull(), rankingFilterVersion, rankingRequest.refreshVersion,
                        revalidateSettings = false
                    )
                    return@LaunchedEffect
                }
            }
            if (forceRefresh || rankingRequest.query == null || requests.resultFor(rankingRequest.query) == null) {
                requests.loadData(rankingRequest.query, forceRefresh) { isCurrent(rankingRequest) }
            }
        } finally {
            if (isCurrent(rankingRequest) && rankingRefresh == refresh) rankingRefresh = null
        }
    }
    val trendTrigger = trend.loadTrigger
    val trendScopeVersion = trendFilterVersion
    val trendTabVersion = tabVersion
    LaunchedEffect(trendScope, trendSeasons, showTrend, trendTrigger, trendScopeVersion, trendTabVersion) {
        if (showTrend && trendScope != null) {
            requests.loadTrend(trendScope, trendSeasons) {
                showTrend && trend.loadTrigger == trendTrigger && trendScopeVersion == trendFilterVersion &&
                    trendTabVersion == tabVersion
            }
        }
    }
    fun retryTrendFailures(retrySettings: Boolean, retrySeasons: Boolean) {
        if (requests.isLoadingSettings || trend.isLoading) return
        // Settings revalidation and failed-season retry each keep their own request scope.
        if (retrySettings) reloadSettings(BalanceSettingsLoad.RETRY_TREND)
        if (retrySeasons) trend.requestFailedRetry()
    }
    fun refreshCurrentTab() {
        if (requests.isLoadingSettings || (if (showTrend) trend.isLoading else requests.isLoadingData)) return
        when {
            showTrend -> reloadSettings(BalanceSettingsLoad.REFRESH_TREND)
            settings == null -> reloadSettings()
            else -> refreshRanking(filterState.applied.queryOrNull())
        }
    }
    val isRefreshing = isLoadingSettings || (if (showTrend) trend.isLoading else isLoadingData || rankingRefresh != null)
    val balanceResult = requests.resultFor(query)
    val dataError = requests.dataErrorFor(query)
    val compareLabel = selectedSeason2?.name ?: filterState.applied.compareSeason
        ?.takeIf { settings == null }?.let { "S$it" }
    val scoreAvailable = BalanceSeasons.supportsScore(seasonCode)
    val showScoreNote = (selectedSeason != null && !scoreAvailable) ||
        (selectedSeason2 != null && !BalanceSeasons.supportsScore(selectedSeason2.code))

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
                onRefresh = ::refreshCurrentTab,
                refreshEnabled = !isRefreshing,
                onExport = openExport ?: {},
                exportEnabled = openExport != null
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            BalanceDataTabs(showTrend) { nextTrend ->
                if (showTrend != nextTrend) {
                    tabVersion++
                    if (nextTrend) rankingRefresh = null
                    settingsLoad = BalanceSettingsLoad.INITIAL
                    showTrend = nextTrend
                    trendVisit = TrendVisit.NOT_OPEN
                }
            }
            if (settingsError != null && settings == null && !isLoadingSettings) {
                ErrorState(
                    message = settingsError.message,
                    kind = settingsError.kind,
                    onRetry = ::refreshCurrentTab,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                PullToRefreshBox(
                    // The trend board shows its own progress, and the ranking skeleton covers a cold load.
                    isRefreshing = !showTrend && balanceResult != null && isRefreshing,
                    onRefresh = ::refreshCurrentTab,
                    state = rememberPullToRefreshState(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(Modifier.fillMaxSize()) {
                        // 模式 / 赛季 / 地图 / 段位收进弹层，避免短屏上把角色列表挤没。
                        val openFilters: (() -> Unit)? = settings?.let { current ->
                            { filterState = filterState.beginEditing(current) }
                        }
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
                                onDraftChange = { filterState = filterState.changeDraft(it, settings) },
                                onReset = { filterState = filterState.resetDraft(settings, forTrend = showTrend) },
                                onApply = { applyFilters(filterState.applyDraft(settings)) },
                                onDismiss = { filterState = filterState.cancelDraft() }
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
                                    onSideToggle = { filterState = filterState.copy(showAttackers = it) },
                                    onRetry = ::retryTrendFailures,
                                    onLoadOutcome = if (trackTrend && trendVisit != TrendVisit.REPORTED) ::recordTrendVisit else null,
                                    settingsError = settingsError
                                )
                            }
                            return@Column
                        }

                        // ── 进攻/防守切换 + 排序 ──
                        SideAndSortBar(
                            showAttackers = showAttackers,
                            sortField = sortField,
                            sortOrder = sortOrder,
                            scoreAvailable = scoreAvailable,
                            enabled = settings != null,
                            onSideToggle = { filterState = filterState.copy(showAttackers = it) },
                            onSortChange = { field ->
                                filterState = if (sortField == field) {
                                    filterState.copy(sortOrder = if (sortOrder == SortOrder.DESC) SortOrder.ASC else SortOrder.DESC)
                                } else {
                                    filterState.copy(sortField = field, sortOrder = SortOrder.DESC)
                                }
                            }
                        )

                        val loadError = dataError ?: settingsError
                        val retryRanking = {
                            if (dataError != null || balanceResult?.comparisonMalformed == true) {
                                refreshRanking(query, revalidateSettings = settingsError != null)
                            } else if (!requests.isLoadingSettings && !requests.isLoadingData) {
                                reloadSettings(BalanceSettingsLoad.RETRY_RANKING)
                            }
                        }
                        when {
                            balanceResult == null && (isRefreshing || (query != null && dataError == null)) ->
                                BalanceHeroListSkeleton(compareLabel != null, showScoreNote, sortField)
                            loadError != null && balanceResult == null -> ErrorState(
                                message = loadError.message,
                                kind = loadError.kind,
                                onRetry = retryRanking,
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
                                    onRetry = retryRanking
                                )
                            }
                        }
                    }
                }
            }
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
    PrimaryTabRow(
        selectedTabIndex = selectedIndex,
        modifier = Modifier.padding(horizontal = BalancePageGutter),
        containerColor = colors.background,
        indicator = {
            TabRowDefaults.SecondaryIndicator(
                Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = false),
                height = TacticalStyle.accentBarHeight,
                color = colors.primary
            )
        },
        divider = { HorizontalDivider(color = TacticalStyle.dividerColor()) }
    ) {
        Tab(selected = !showTrend, onClick = { onShowTrend(false) }, text = { Text(strings.getString(R.string.page_ranking)) },
            selectedContentColor = colors.primary, unselectedContentColor = colors.onSurfaceVariant)
        Tab(selected = showTrend, onClick = { onShowTrend(true) }, text = { Text(strings.getString(R.string.page_trend)) },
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

@Composable
private fun BalanceFilterSheet(
    settings: BalanceSettings,
    draft: BalanceFilterCodes,
    showSeasonFilters: Boolean,
    trendSeasonOptions: List<FilterOption>,
    onDraftChange: (BalanceFilterCodes) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalResources.current
    val selectedMode = settings.modes.find { it.code == draft.mode }
    val selectedSeason = settings.seasons.find { it.code == draft.season }
    val selectedSeason2 = settings.seasons.find { it.code == draft.compareSeason }
    WikiSheetFrame(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        strings.getString(R.string.page_filters),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = strings.getString(R.string.page_cancel_filters)) }
                }
                BalanceFilterGroup(label = if (showSeasonFilters) strings.getString(R.string.page_matches) else strings.getString(R.string.page_match_scope)) {
                    FilterDropdown(
                        label = strings.getString(R.string.page_mode),
                        options = settings.modes,
                        selected = selectedMode,
                        onSelect = { onDraftChange(draft.copy(mode = it.code)) }
                    )
                    if (showSeasonFilters) {
                        FilterDropdown(
                            label = strings.getString(R.string.page_season),
                            options = settings.seasons,
                            selected = selectedSeason,
                            onSelect = { onDraftChange(draft.copy(season = it.code)) }
                        )
                        FilterDropdown(
                            label = strings.getString(R.string.page_vs_season),
                            options = settings.seasons.filter { it.code != selectedSeason?.code },
                            selected = selectedSeason2,
                            onSelect = { onDraftChange(draft.copy(compareSeason = it.code)) },
                            onClearSelection = { onDraftChange(draft.copy(compareSeason = null)) },
                            clearLabel = strings.getString(R.string.page_no_vs)
                        )
                    }
                }
                if (!showSeasonFilters && trendSeasonOptions.isNotEmpty()) {
                    TrendSeasonRangeFields(trendSeasonOptions, draft.trendSeasonRange) { range ->
                        onDraftChange(draft.copy(trendSeasonRange = range))
                    }
                }
                FilterChipGroup(
                    label = strings.getString(R.string.page_map),
                    options = settings.maps,
                    isSelected = { draft.map == it.code },
                    onClick = { onDraftChange(draft.copy(map = if (draft.map == it.code) null else it.code)) },
                    allSelected = draft.map == null,
                    onSelectAll = { onDraftChange(draft.copy(map = null)) }
                )
                FilterChipGroup(
                    label = strings.getString(R.string.page_rank),
                    hint = strings.getString(R.string.page_multiple),
                    options = settings.ranks,
                    isSelected = { it.code in draft.ranks },
                    onClick = { rank ->
                        onDraftChange(
                            draft.copy(ranks = if (rank.code in draft.ranks) draft.ranks - rank.code else draft.ranks + rank.code)
                        )
                    },
                    allSelected = draft.ranks.isEmpty(),
                    onSelectAll = { onDraftChange(draft.copy(ranks = emptyList())) }
                )
            }
            HorizontalDivider(color = TacticalStyle.dividerColor())
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = TacticalStyle.tileShape,
                    border = TacticalStyle.tileBorder()
                ) { Text(strings.getString(R.string.page_reset)) }
                FilledTonalButton(
                    onClick = onApply,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    enabled = draft.mode != null && draft.season != null,
                    shape = TacticalStyle.tileShape
                ) { Text(strings.getString(R.string.page_apply)) }
            }
        }
    }
}

@Composable
private fun TrendSeasonRangeFields(
    options: List<FilterOption>,
    range: IntRange?,
    onRangeChange: (IntRange?) -> Unit
) {
    val strings = LocalResources.current
    val seasons = selectTrendSeasons(options, range)
    val first = seasons.firstOrNull()
    val last = seasons.lastOrNull()
    BalanceFilterGroup(
        label = strings.getString(R.string.page_period),
        action = {
            TextButton(
                onClick = { onRangeChange(null) },
                enabled = range != null,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = TacticalStyle.tileShape
            ) { Text(strings.getString(R.string.page_recent)) }
        }
    ) {
        FilterDropdown(
            label = strings.getString(R.string.page_from),
            options = options,
            selected = first,
            optionLabel = FilterOption::trendSeasonLabel,
            onSelect = {
                val start = it.code.toInt()
                val end = last?.code?.toInt() ?: start
                onRangeChange(start..maxOf(start, end))
            }
        )
        FilterDropdown(
            label = strings.getString(R.string.page_to),
            options = options,
            selected = last,
            optionLabel = FilterOption::trendSeasonLabel,
            onSelect = {
                val end = it.code.toInt()
                val start = first?.code?.toInt() ?: end
                onRangeChange(minOf(start, end)..end)
            }
        )
    }
}

@Composable
private fun FilterChipGroup(
    label: String,
    options: List<FilterOption>,
    isSelected: (FilterOption) -> Boolean,
    onClick: (FilterOption) -> Unit,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    hint: String? = null
) {
    val strings = LocalResources.current
    BalanceFilterGroup(label, hint) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TacticalFilterChip(label = strings.getString(R.string.page_all), selected = allSelected, onClick = onSelectAll)
            options.forEach { option ->
                TacticalFilterChip(
                    label = gameName(option.name),
                    selected = isSelected(option),
                    onClick = { onClick(option) }
                )
            }
        }
    }
}

@Composable
private fun BalanceFilterGroup(
    label: String,
    hint: String? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    TacticalCard(compact = true, containerColor = colors.surfaceContainer, border = TacticalStyle.tileBorder()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (hint != null) {
                        Text(
                            hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                action?.invoke()
            }
            content()
        }
    }
}

// ────────────────────────────────────────────
//  下拉选择器
// ────────────────────────────────────────────

@Composable
private fun FilterDropdown(
    label: String,
    options: List<FilterOption>,
    selected: FilterOption?,
    onSelect: (FilterOption) -> Unit,
    onClearSelection: (() -> Unit)? = null,
    clearLabel: String? = null,
    optionLabel: (FilterOption) -> String = FilterOption::name
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val valueStyle = MaterialTheme.typography.bodyMedium.tacticalTabular()
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selected?.let { gameName(optionLabel(it)) } ?: clearLabel.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            shape = TacticalStyle.tileShape,
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
            textStyle = valueStyle
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = TacticalStyle.tileShape,
            containerColor = colors.surfaceContainerHigh,
            border = TacticalStyle.tileBorder()
        ) {
            if (onClearSelection != null && clearLabel != null) {
                SelectableDropdownMenuItem(
                    selected = selected == null,
                    text = { Text(clearLabel, style = valueStyle) },
                    shapes = MenuDefaults.itemShapes(),
                    onClick = {
                        onClearSelection()
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
            options.forEach { option ->
                SelectableDropdownMenuItem(
                    selected = option.code == selected?.code,
                    text = { Text(gameName(optionLabel(option)), style = valueStyle) },
                    shapes = MenuDefaults.itemShapes(),
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

// ────────────────────────────────────────────
//  进攻/防守切换 + 排序栏
// ────────────────────────────────────────────

@Composable
internal fun BalanceSideToggle(
    showAttackers: Boolean,
    onSideToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = TacticalStyle.tileShape,
        color = colors.surfaceContainerLow,
        border = TacticalStyle.tileBorder()
    ) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(1.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SideOption(
                attack = false, selected = !showAttackers, enabled = enabled,
                modifier = Modifier.weight(1f).fillMaxHeight(), onSelect = { onSideToggle(false) }
            )
            VerticalDivider(Modifier.fillMaxHeight(), color = TacticalStyle.dividerColor())
            SideOption(
                attack = true, selected = showAttackers, enabled = enabled,
                modifier = Modifier.weight(1f).fillMaxHeight(), onSelect = { onSideToggle(true) }
            )
        }
    }
}

@Composable
private fun SideOption(attack: Boolean, selected: Boolean, enabled: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val active = enabled && selected
    val contentColor = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.48f)
        active -> colors.onPrimaryContainer
        else -> colors.onSurfaceVariant
    }
    Row(
        modifier.heightIn(min = 48.dp)
            .background(if (active) colors.primaryContainer else colors.surfaceContainerLow)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = {
                if (!selected) onSelect()
            })
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (attack) Icons.Outlined.FlashOn else Icons.Outlined.Shield,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = contentColor
        )
        Text(
            if (attack) strings.getString(R.string.page_attack) else strings.getString(R.string.page_defense),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor
        )
    }
}

@Composable
internal fun SideAndSortBar(
    showAttackers: Boolean,
    sortField: SortField,
    sortOrder: SortOrder,
    scoreAvailable: Boolean,
    onSideToggle: (Boolean) -> Unit,
    onSortChange: (SortField) -> Unit,
    enabled: Boolean = true
) {
    val strings = LocalResources.current
    var sortMenuOpen by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(start = BalancePageGutter, end = BalancePageGutter, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BalanceSideToggle(showAttackers, onSideToggle, modifier = Modifier.fillMaxWidth(), enabled = enabled)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box {
                OutlinedButton(
                    onClick = { sortMenuOpen = true }, modifier = Modifier.heightIn(min = 48.dp),
                    enabled = enabled, shape = TacticalStyle.tileShape,
                    border = TacticalStyle.tileBorder(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(strings.getString(R.string.page_sort, sortField.displayName(strings)), modifier = Modifier.padding(end = 4.dp))
                    Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false },
                    shape = TacticalStyle.tileShape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = TacticalStyle.tileBorder()
                ) {
                    SortField.entries.forEach { field ->
                        SelectableDropdownMenuItem(
                            selected = field == sortField,
                            enabled = field != SortField.SCORE || scoreAvailable,
                            text = { Text(field.displayName(strings)) },
                            shapes = MenuDefaults.itemShapes(),
                            onClick = {
                                sortMenuOpen = false
                                if (field != sortField) onSortChange(field)
                            }
                        )
                    }
                }
            }
            FilledTonalButton(
                onClick = { onSortChange(sortField) }, modifier = Modifier.heightIn(min = 48.dp),
                enabled = enabled, shape = TacticalStyle.tileShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                val descending = sortOrder == SortOrder.DESC
                Text(
                    if (descending) strings.getString(R.string.page_desc) else strings.getString(R.string.page_asc),
                    Modifier.clearAndSetSemantics {
                        contentDescription = if (descending) strings.getString(R.string.page_toggle_asc) else strings.getString(R.string.page_toggle_desc)
                    }
                )
            }
        }
    }
}

// ────────────────────────────────────────────
//  角色数据列表
// ────────────────────────────────────────────

private val rankingListPadding = PaddingValues(horizontal = BalancePageGutter, vertical = 8.dp)
private val rankingListSpacing = Arrangement.spacedBy(8.dp)

@Composable
internal fun HeroBalanceList(
    list: List<HeroBalanceData>,
    listKey: String,
    characterMap: Map<Int, CharacterMeta>,
    positionMap: Map<String, PositionMeta>,
    sortField: SortField,
    compareMap: Map<Int, HeroBalanceData>?,
    seasonCode: String,
    compareSeasonCode: String?,
    comparisonMalformed: Boolean,
    showScoreNote: Boolean,
    settingsError: ApiResult.Error? = null,
    dataError: ApiResult.Error? = null,
    isRefreshing: Boolean = false,
    onRetry: () -> Unit
) {
    val strings = LocalResources.current
    val hasComparisonValues = remember(compareMap, compareSeasonCode, list) {
        compareSeasonCode != null && list.any { hero ->
            compareMap?.get(hero.id)?.let { baseline ->
                SortField.entries.any { baseline.valueFor(it, compareSeasonCode) != null }
            } == true
        }
    }
    val comparisonLegend = when {
        hasComparisonValues -> strings.getString(R.string.page_pp)
        compareSeasonCode != null && !comparisonMalformed -> strings.getString(R.string.page_no_comparison)
        else -> null
    }
    val comparisonWarning = when {
        !comparisonMalformed -> null
        hasComparisonValues -> strings.getString(R.string.page_old_comparison)
        else -> strings.getString(R.string.page_missing_compare)
    }
    val warnings = listOfNotNull(
        settingsError?.let { strings.getString(R.string.page_old_settings) },
        dataError?.let { strings.getString(R.string.page_old_ranking) },
        comparisonWarning
    )
    key(listKey) {
        val listState = rememberLazyListState()

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = rankingListPadding,
            verticalArrangement = rankingListSpacing
        ) {
            if (warnings.isNotEmpty()) item(key = "refresh-error") {
                val warningTitle = when {
                    warnings.size > 1 -> strings.getString(R.string.page_partial)
                    settingsError != null -> strings.getString(R.string.page_failed_settings)
                    dataError != null -> strings.getString(R.string.page_failed_rank)
                    comparisonMalformed && hasComparisonValues -> strings.getString(R.string.page_failed_compare)
                    else -> strings.getString(R.string.page_missing_compare)
                }
                val warningSupporting = when {
                    warnings.size > 1 -> warnings.joinToString("\n") { "$it。" }
                    settingsError != null -> strings.getString(R.string.page_keep_filters)
                    dataError != null -> strings.getString(R.string.page_keep_rank)
                    comparisonMalformed && hasComparisonValues -> strings.getString(R.string.page_keep_compare)
                    else -> null
                }
                WikiListGroupError(
                    message = listOfNotNull(
                        settingsError?.let { strings.getString(R.string.page_settings_error,
                            it.message
                        ) },
                        dataError?.let { strings.getString(R.string.page_ranking_error, it.message) },
                        strings.getString(R.string.page_malformed).takeIf { comparisonMalformed }
                    ).joinToString("\n"),
                    loading = isRefreshing,
                    title = warningTitle,
                    supportingText = warningSupporting,
                    tactical = true,
                    modifier = Modifier,
                    onRetry = onRetry
                )
            }
            if (list.isEmpty()) {
                item(key = "empty") { TacticalEmptyResults(message = strings.getString(R.string.page_no_rank)) }
            }
            if (list.isNotEmpty() && comparisonLegend != null) {
                item(key = "comparison-legend") {
                    Text(
                        comparisonLegend,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (list.isNotEmpty() && showScoreNote) {
                item(key = "score-availability") {
                    Text(
                        strings.getString(R.string.page_score_help),
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            itemsIndexed(list, key = { _, item -> item.id }) { index, hero ->
                val meta = characterMap[hero.id]
                val position = meta?.let { positionMap[it.positionCode] }

                BalanceHeroCard(
                    rank = index + 1,
                    hero = hero,
                    compareHero = compareMap?.get(hero.id),
                    meta = meta,
                    positionName = position?.name.orEmpty(),
                    highlightField = sortField,
                    seasonCode = seasonCode,
                    compareSeasonCode = compareSeasonCode.takeIf { hasComparisonValues }
                )
            }
            item(key = "bottom-nav-spacer") {
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}

@Composable
internal fun BalanceHeroListSkeleton(hasComparison: Boolean, showScoreNote: Boolean, highlightField: SortField) = ShimmerGroup {
    val strings = LocalResources.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = strings.getString(R.string.page_loading_rank)
            liveRegion = LiveRegionMode.Polite
        },
        userScrollEnabled = false,
        contentPadding = rankingListPadding,
        verticalArrangement = rankingListSpacing
    ) {
        if (hasComparison) {
            item { BalanceSkeletonLabel(78.dp, MaterialTheme.typography.labelSmall) }
        }
        if (showScoreNote) {
            item { BalanceSkeletonLabel(132.dp, MaterialTheme.typography.labelSmall) }
        }
        items(5) { index ->
            BalanceHeroCardSkeleton(topRank = index < 3, hasComparison = hasComparison, highlightField = highlightField)
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}
