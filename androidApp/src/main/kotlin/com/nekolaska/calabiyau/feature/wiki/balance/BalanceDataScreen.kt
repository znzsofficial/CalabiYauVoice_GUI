package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.ErrorState
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.usage.BalanceTrendLoadOutcome
import com.nekolaska.calabiyau.core.usage.UsageStats
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceSettings
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData
import com.nekolaska.calabiyau.feature.wiki.balance.model.PositionMeta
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

private enum class TrendVisit { NOT_OPEN, OPEN, REPORTED }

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

    val requests = remember { BalanceScreenState() }
    val settings = requests.settings
    val isLoadingSettings = requests.isLoadingSettings
    val isLoadingData = requests.isLoadingData
    val settingsError = requests.settingsError
    var settingsRetryTrigger by remember { mutableIntStateOf(0) }
    var settingsRefreshForTrend by remember { mutableStateOf(false) }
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
    val selectedMode = settings?.modes?.find { it.code == filterState.applied.mode }
    val selectedMap = settings?.maps?.find { it.code == filterState.applied.map }
    val selectedSeason = settings?.seasons?.find { it.code == filterState.applied.season }
    val selectedSeason2 = settings?.seasons?.find { it.code == filterState.applied.compareSeason }
    val seasonCode = filterState.applied.season.orEmpty()
    val selectedRanks = settings?.ranks?.filter { it.code in filterState.applied.ranks }.orEmpty()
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
    fun reloadSettings(forTrend: Boolean = false) {
        settingsRefreshForTrend = forTrend
        settingsRetryTrigger++
    }

    fun refreshRanking(query: BalanceDataQuery?, revalidateSettings: Boolean = true) {
        requests.clearRankingError()
        rankingRefresh = BalanceRankingRefresh(query, rankingFilterVersion, ++rankingRefreshVersion, revalidateSettings)
    }

    val settingsRequestVersion = settingsRetryTrigger
    val forTrend = settingsRefreshForTrend
    val settingsTabVersion = tabVersion.takeIf { forTrend }
    LaunchedEffect(settingsRequestVersion, settingsTabVersion) {
        val fresh = if (forTrend) {
            if (!showTrend) return@LaunchedEffect
            requests.refreshTrendSettings {
                settingsRequestVersion == settingsRetryTrigger && showTrend && settingsTabVersion == tabVersion
            }
        } else {
            if (requests.settings == null) {
                requests.loadSettings(force = settingsRequestVersion != 0) { settingsRequestVersion == settingsRetryTrigger }
            } else null
        } ?: return@LaunchedEffect
        applyFilters(filterState.reconcile(fresh))
    }

    // Only an applied query or an explicit retry/refresh can trigger a POST, never draft/side/sort edits.
    val query = if (settings != null) filterState.applied.queryOrNull() else null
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
        if (isCurrent(rankingRequest) && rankingRefresh == refresh) rankingRefresh = null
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
    fun retryFailedTrendSeasons() {
        if (!requests.isLoadingSettings && !trend.isLoading) trend.requestFailedRetry()
    }
    fun refreshCurrentTab() {
        if (requests.isLoadingSettings || (if (showTrend) trend.isLoading else requests.isLoadingData)) return
        when {
            showTrend -> reloadSettings(forTrend = true)
            settings == null -> reloadSettings()
            else -> refreshRanking(filterState.applied.queryOrNull())
        }
    }
    val isRefreshing = isLoadingSettings || if (showTrend) trend.isLoading else isLoadingData
    val balanceResult = requests.resultFor(query)
    val dataError = requests.dataErrorFor(query)

    // 排序后的列表
    val sortedList = remember(balanceResult, showAttackers, sortField, sortOrder, seasonCode) {
        val heroes = if (showAttackers) balanceResult?.attackers else balanceResult?.defenders
        filterState.rankHeroes(heroes.orEmpty())
    }

    val trendPalette = rememberBalanceTrendPalette()
    val activeTrendPalette = trendPalette.takeIf { showTrend }
    Scaffold(
        containerColor = activeTrendPalette?.page ?: MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            BalanceDataTopBar(
                onBack = onBack,
                onRefresh = ::refreshCurrentTab,
                refreshEnabled = !isRefreshing,
                containerColor = activeTrendPalette?.page ?: Color.Unspecified
            )
        }
    ) { padding ->
        when {
            isLoadingSettings && settings == null -> {
                BalanceDataPageSkeleton(Modifier.padding(padding))
            }
            settingsError != null && settings == null -> {
                ErrorState(
                    message = settingsError.message,
                    kind = settingsError.kind,
                    onRetry = { reloadSettings(forTrend = showTrend) },
                    modifier = Modifier.padding(padding)
                )
            }
            settings != null -> {
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = ::refreshCurrentTab,
                    state = rememberPullToRefreshState(),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    Column(Modifier.fillMaxSize()) {
                        BalanceDataTabs(showTrend, activeTrendPalette) { nextTrend ->
                            if (showTrend != nextTrend) {
                                tabVersion++
                                if (nextTrend) rankingRefresh = null else settingsRefreshForTrend = false
                                showTrend = nextTrend
                                trendVisit = TrendVisit.NOT_OPEN
                            }
                        }
                        // 模式 / 赛季 / 地图 / 段位收进弹层，避免短屏上把角色列表挤没。
                        val openFilters = { filterState = filterState.beginEditing(settings) }
                        if (!showTrend) {
                            FilterSummaryBar(
                                mode = selectedMode?.name,
                                season = selectedSeason?.name,
                                map = selectedMap?.name,
                                rankNames = selectedRanks.map { it.name },
                                compareSeason = selectedSeason2?.name,
                                onOpen = openFilters
                            )
                        }
                        filterState.draft?.let { draft ->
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

                        if (showTrend) {
                            if (settingsError != null) {
                                Text(
                                    "赛季设置刷新失败，仍使用上次加载的赛季。",
                                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            val trendSummary = balanceFilterSummary(
                                mode = selectedMode?.name,
                                season = null,
                                map = selectedMap?.name,
                                rankNames = selectedRanks.map { it.name },
                                compareSeason = null
                            )
                            tabState.SaveableStateProvider("trend") {
                                BalanceTrendPanel(
                                    seasons = trendSeasons,
                                    results = trend.seasonsFor(trendScope),
                                    isLoading = isRefreshing,
                                    scopeLabels = trendSummary.scopeLabels,
                                    onOpenScope = openFilters,
                                    showAttackers = showAttackers,
                                    onSideToggle = { filterState = filterState.copy(showAttackers = it) },
                                    characterMap = characterMap,
                                    palette = trendPalette,
                                    onRetry = ::retryFailedTrendSeasons,
                                    initialHeroId = initialHeroId,
                                    unmatchedCharacterName = initialTrendCharacter.takeIf { initialHeroId == null },
                                    onLoadOutcome = if (trackTrend && trendVisit != TrendVisit.REPORTED) ::recordTrendVisit else null
                                )
                            }
                            return@Column
                        }

                        // ── 进攻/防守切换 + 排序 ──
                        SideAndSortBar(
                            showAttackers = showAttackers,
                            sortField = sortField,
                            sortOrder = sortOrder,
                            scoreAvailable = BalanceSeasons.supportsScore(seasonCode),
                            onSideToggle = { filterState = filterState.copy(showAttackers = it) },
                            onSortChange = { field ->
                                filterState = if (sortField == field) {
                                    filterState.copy(sortOrder = if (sortOrder == SortOrder.DESC) SortOrder.ASC else SortOrder.DESC)
                                } else {
                                    filterState.copy(sortField = field, sortOrder = SortOrder.DESC)
                                }
                            }
                        )

                        // ── 数据列表 ──
                        Box(Modifier.fillMaxSize()) {
                            val loadError = dataError ?: settingsError
                            val refreshError = listOfNotNull(
                                settingsError?.let { "筛选设置刷新失败，仍使用上次加载的选项：${it.message}" },
                                dataError?.message
                            ).joinToString("\n").ifEmpty { null }
                            val comparisonMalformed = balanceResult?.comparisonMalformed == true
                            when {
                                isRefreshing && balanceResult == null -> BalanceHeroListSkeleton(Modifier.fillMaxSize())
                                loadError != null && balanceResult == null -> ErrorState(
                                    message = loadError.message,
                                    kind = loadError.kind,
                                    onRetry = {
                                        refreshRanking(query, revalidateSettings = dataError == null)
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                                sortedList.isEmpty() -> Text(
                                    when {
                                        refreshError != null -> refreshError
                                        comparisonMalformed -> "主赛季暂无数据，对比数据暂时无法读取。"
                                        else -> "暂无数据，试试其他赛季或筛选条件。"
                                    },
                                    Modifier.align(Alignment.Center),
                                    color = if (refreshError != null || comparisonMalformed) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                else -> {
                                    val compareData = balanceResult?.compareData
                                    HeroBalanceList(
                                        list = sortedList,
                                        listKey = "$showAttackers-${sortField.name}-${sortOrder.name}-$seasonCode-${selectedSeason2?.code.orEmpty()}",
                                        characterMap = characterMap,
                                        positionMap = positionMap,
                                        sortField = sortField,
                                        compareMap = if (showAttackers) compareData?.attackers else compareData?.defenders,
                                        seasonCode = seasonCode,
                                        compareSeason = selectedSeason2,
                                        comparisonMalformed = comparisonMalformed,
                                        refreshError = refreshError
                                    )
                                }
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
    containerColor: Color = Color.Unspecified
) {
    TopAppBar(
        title = { Text("平衡数据", fontWeight = FontWeight.Bold) },
        navigationIcon = { BackNavButton(onClick = onBack) },
        actions = { RefreshActionButton(onClick = onRefresh, enabled = refreshEnabled) },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = containerColor)
    )
}

@Composable
internal fun BalanceDataTabs(showTrend: Boolean, palette: BalanceTrendPalette?, onShowTrend: (Boolean) -> Unit) {
    val selectedIndex = if (showTrend) 1 else 0
    val activeColor = if (palette == null) TabRowDefaults.primaryContentColor else MaterialTheme.colorScheme.primary
    val inactiveColor = if (palette == null) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
    PrimaryTabRow(
        selectedTabIndex = selectedIndex,
        containerColor = palette?.page ?: TabRowDefaults.primaryContainerColor,
        indicator = {
            if (palette == null) {
                TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = true), width = Dp.Unspecified)
            } else {
                TabRowDefaults.SecondaryIndicator(
                    Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = false),
                    height = 2.dp,
                    color = activeColor
                )
            }
        }
    ) {
        Tab(selected = !showTrend, onClick = { onShowTrend(false) }, text = { Text("排名") },
            selectedContentColor = activeColor, unselectedContentColor = inactiveColor)
        Tab(selected = showTrend, onClick = { onShowTrend(true) }, text = { Text("趋势") },
            selectedContentColor = activeColor, unselectedContentColor = inactiveColor)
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
    onOpen: () -> Unit
) {
    val summary = balanceFilterSummary(mode, season, map, rankNames, compareSeason)
    val hasCompare = summary.compareLabel != null
    TacticalCard(
        onClick = onOpen,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        highlighted = hasCompare,
        accentColor = MaterialTheme.colorScheme.primary
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TacticalFramedIcon(icon = Icons.Outlined.Tune, size = TacticalStyle.compactIconFrameSize, highlighted = hasCompare)
                FlowRow(
                    Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "统计范围",
                        modifier = Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    summary.compareLabel?.let { label ->
                        Text(label, Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
                Icon(Icons.Outlined.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(summary.headline, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
                Text(
                    "筛选条件",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                FilterDropdown(
                    label = "模式",
                    options = settings.modes,
                    selected = selectedMode,
                    onSelect = { onDraftChange(draft.copy(mode = it.code)) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (showSeasonFilters) {
                    FilterDropdown(
                        label = "赛季",
                        options = settings.seasons,
                        selected = selectedSeason,
                        onSelect = { onDraftChange(draft.copy(season = it.code)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    FilterDropdown(
                        label = "对比赛季",
                        options = settings.seasons.filter { it.code != selectedSeason?.code },
                        selected = selectedSeason2,
                        onSelect = { onDraftChange(draft.copy(compareSeason = it.code)) },
                        onClearSelection = { onDraftChange(draft.copy(compareSeason = null)) },
                        clearLabel = "不对比",
                        placeholderText = "不对比",
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (trendSeasonOptions.isNotEmpty()) {
                    TrendSeasonRangeFields(trendSeasonOptions, draft.trendSeasonRange) { range ->
                        onDraftChange(draft.copy(trendSeasonRange = range))
                    }
                }
                FilterChipGroup(
                    label = "地图",
                    options = settings.maps,
                    isSelected = { draft.map == it.code },
                    onClick = { onDraftChange(draft.copy(map = if (draft.map == it.code) null else it.code)) },
                    allSelected = draft.map == null,
                    onSelectAll = { onDraftChange(draft.copy(map = null)) }
                )
                FilterChipGroup(
                    label = "段位",
                    hint = "可多选",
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
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.align(Alignment.CenterVertically)
                ) { Text("重置筛选") }
                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    FilledTonalButton(
                        onClick = onApply,
                        enabled = draft.mode != null && draft.season != null,
                        shape = TacticalStyle.tileShape
                    ) { Text("应用筛选") }
                }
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
    val seasons = selectTrendSeasons(options, range)
    val first = seasons.firstOrNull()
    val last = seasons.lastOrNull()
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("赛季区间", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = { onRangeChange(null) }, enabled = range != null) { Text("最近六季") }
    }
    FilterDropdown(
        modifier = Modifier.fillMaxWidth(),
        label = "起始赛季",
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
        modifier = Modifier.fillMaxWidth(),
        label = "结束赛季",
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
    val colors = MaterialTheme.colorScheme
    TacticalCard(
        compact = true,
        containerColor = colors.surfaceContainer,
        border = TacticalStyle.tileBorder()
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
                if (hint != null) {
                    Text(hint, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TacticalFilterOptionChip(selected = allSelected, label = "全部", onClick = onSelectAll)
                options.forEach { option ->
                    TacticalFilterOptionChip(
                        selected = isSelected(option),
                        label = option.name,
                        onClick = { onClick(option) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TacticalFilterOptionChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = TacticalStyle.badgeShape,
        border = TacticalStyle.cardBorder(highlighted = selected),
        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
            selectedContainerColor = colors.primaryContainer.copy(alpha = 0.65f),
            selectedLabelColor = colors.onPrimaryContainer,
            containerColor = colors.surfaceContainerLow,
            labelColor = colors.onSurface
        ),
        label = { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
    )
}

// ────────────────────────────────────────────
//  下拉选择器
// ────────────────────────────────────────────

@Composable
private fun FilterDropdown(
    modifier: Modifier = Modifier,
    label: String,
    options: List<FilterOption>,
    selected: FilterOption?,
    onSelect: (FilterOption) -> Unit,
    onClearSelection: (() -> Unit)? = null,
    clearLabel: String? = null,
    placeholderText: String? = null,
    optionLabel: (FilterOption) -> String = FilterOption::name
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected?.let(optionLabel).orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            placeholder = placeholderText?.let { { Text(it, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            if (onClearSelection != null && clearLabel != null) {
                DropdownMenuItem(
                    text = { Text(clearLabel) },
                    onClick = {
                        onClearSelection()
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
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
internal fun SideAndSortBar(
    showAttackers: Boolean,
    sortField: SortField,
    sortOrder: SortOrder,
    scoreAvailable: Boolean,
    onSideToggle: (Boolean) -> Unit,
    onSortChange: (SortField) -> Unit
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        // 进攻/防守切换
        ButtonGroup(
            overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(it) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            listOf(false, true).forEach { attack ->
                val label = if (attack) "进攻方" else "防守方"
                val icon = if (attack) Icons.Outlined.FlashOn else Icons.Outlined.Shield
                val selected = showAttackers == attack
                customItem(
                    buttonGroupContent = {
                        FilledTonalToggleButton(
                            checked = selected, onCheckedChange = { if (!selected) onSideToggle(attack) },
                            shapes = if (attack) ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else ButtonGroupDefaults.connectedLeadingButtonShapes(),
                            icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        ) { Text(label) }
                    },
                    menuContent = { menu ->
                        SelectableDropdownMenuItem(
                            selected = selected, text = { Text(label) }, shapes = MenuDefaults.itemShapes(),
                            onClick = { if (!selected) onSideToggle(attack); menu.dismiss() }
                        )
                    }
                )
            }
        }

        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box {
                OutlinedButton(
                    onClick = { sortMenuOpen = true }, shape = TacticalStyle.tileShape,
                    border = TacticalStyle.tileBorder(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text("排序：${sortField.label}", modifier = Modifier.padding(end = 4.dp))
                    Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                    SortField.entries.forEach { field ->
                        SelectableDropdownMenuItem(
                            selected = field == sortField,
                            enabled = field != SortField.SCORE || scoreAvailable,
                            text = { Text(field.label) },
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
                onClick = { onSortChange(sortField) }, shape = TacticalStyle.tileShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(if (sortOrder == SortOrder.DESC) "降序 ↓" else "升序 ↑")
            }
        }
    }
}

// ────────────────────────────────────────────
//  角色数据列表
// ────────────────────────────────────────────

@Composable
private fun HeroBalanceList(
    list: List<HeroBalanceData>,
    listKey: String,
    characterMap: Map<Int, CharacterMeta>,
    positionMap: Map<String, PositionMeta>,
    sortField: SortField,
    compareMap: Map<Int, HeroBalanceData>?,
    seasonCode: String,
    compareSeason: FilterOption?,
    comparisonMalformed: Boolean,
    refreshError: String?
) {
    val compareSeasonSupportsScore = compareSeason == null || BalanceSeasons.supportsScore(compareSeason.code)
    key(listKey) {
        val listState = rememberLazyListState()

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (refreshError != null) {
                item(key = "refresh-error") {
                    Text(refreshError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            if (compareSeason != null) {
                item(key = "comparison-legend") {
                    val label = "对比 ${compareSeason.name}"
                    Text(
                        when {
                            comparisonMalformed && !compareMap.isNullOrEmpty() ->
                                "$label · pp 表示百分点\n对比数据刷新失败，仍显示上次加载的结果。"
                            comparisonMalformed -> "$label：暂时无法读取对比数据。"
                            compareMap.isNullOrEmpty() -> "$label：暂无数据。"
                            else -> "$label · pp 表示百分点"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (comparisonMalformed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!BalanceSeasons.supportsScore(seasonCode) || !compareSeasonSupportsScore) {
                item(key = "score-availability") {
                    Text(
                        "表现分从 S8 赛季开始提供。",
                        style = MaterialTheme.typography.labelSmall,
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
                    compareSeasonCode = compareSeason?.code
                )
            }
            item(key = "bottom-nav-spacer") {
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}

@Composable
private fun BalanceDataPageSkeleton(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        // 对齐 FilterSummaryBar
        TacticalCard(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            accentColor = MaterialTheme.colorScheme.primary
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShimmerBox(Modifier.size(TacticalStyle.compactIconFrameSize), shape = TacticalStyle.iconFrameShape)
                    ShimmerBox(Modifier.width(64.dp).height(14.dp))
                    Spacer(Modifier.weight(1f))
                    ShimmerBox(Modifier.size(20.dp), shape = TacticalStyle.pillShape)
                }
                ShimmerBox(Modifier.fillMaxWidth(0.72f).height(16.dp))
            }
        }

        // 对齐 SideAndSortBar
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ShimmerBox(Modifier.width(84.dp).height(32.dp), shape = TacticalStyle.tileShape)
            ShimmerBox(Modifier.width(84.dp).height(32.dp), shape = TacticalStyle.tileShape)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ShimmerBox(Modifier.width(126.dp).height(40.dp), shape = TacticalStyle.tileShape)
            ShimmerBox(Modifier.width(72.dp).height(40.dp), shape = TacticalStyle.tileShape)
        }

        BalanceHeroListSkeleton(Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun BalanceHeroListSkeleton(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(5) { index ->
            BalanceHeroCardSkeleton(topRank = index < 3)
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@Composable
private fun BalanceHeroCardSkeleton(topRank: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    TacticalCard(
        compact = true,
        highlighted = topRank,
        accentColor = if (topRank) colors.primary else colors.outlineVariant.copy(alpha = 0.65f)
    ) {
        BoxWithConstraints(Modifier.padding(14.dp)) {
            val compact = maxWidth < (280 * LocalDensity.current.fontScale).dp
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (compact) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShimmerBox(Modifier.size(48.dp), shape = TacticalStyle.iconFrameShape)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ShimmerBox(Modifier.width(88.dp).height(16.dp))
                            ShimmerBox(Modifier.width(68.dp).height(14.dp))
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ShimmerBox(Modifier.width(36.dp).height(12.dp))
                        ShimmerBox(Modifier.width(72.dp).height(24.dp))
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ShimmerBox(Modifier.size(48.dp), shape = TacticalStyle.iconFrameShape)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ShimmerBox(Modifier.width(96.dp).height(16.dp))
                            ShimmerBox(Modifier.width(72.dp).height(14.dp))
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ShimmerBox(Modifier.width(36.dp).height(12.dp))
                            ShimmerBox(Modifier.width(68.dp).height(24.dp))
                        }
                    }
                }

                HorizontalDivider(color = TacticalStyle.dividerColor())

                val columns = if (compact) 2 else 4
                repeat(if (compact) 2 else 1) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(columns) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = TacticalStyle.tileShape,
                                color = colors.surfaceContainer,
                                border = TacticalStyle.tileBorder()
                            ) {
                                Column(
                                    Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ShimmerBox(Modifier.width(42.dp).height(11.dp))
                                    ShimmerBox(Modifier.width(50.dp).height(15.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
