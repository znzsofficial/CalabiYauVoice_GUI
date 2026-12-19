package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.runtime.*
import com.nekolaska.calabiyau.feature.wiki.balance.api.BalanceDataApi
import com.nekolaska.calabiyau.feature.wiki.balance.model.*
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One visit. Only the tab and filter delegates are saved; request identities are local to this visit. */
internal class BalanceScreenState(
    private val fetchSettings: suspend (Boolean) -> ApiResult<BalanceSettings> = BalanceDataApi::fetchSettings,
    private val fetchRanking: suspend (BalanceDataQuery, Boolean) -> ApiResult<BalanceResult>,
    val trend: BalanceTrendState = BalanceTrendState(),
    savedFilters: MutableState<BalanceFilterState> = mutableStateOf(BalanceFilterState()),
    savedTab: MutableState<Boolean> = mutableStateOf(false)
) {
    constructor(
        fetchSettings: suspend (Boolean) -> ApiResult<BalanceSettings> = BalanceDataApi::fetchSettings,
        fetchData: (suspend (BalanceDataQuery) -> ApiResult<BalanceResult>)? = null,
        trend: BalanceTrendState = BalanceTrendState(),
        savedFilters: MutableState<BalanceFilterState> = mutableStateOf(BalanceFilterState()),
        savedTab: MutableState<Boolean> = mutableStateOf(false)
    ) : this(
        fetchSettings,
        { query, refresh -> fetchData?.invoke(query) ?: BalanceDataApi.fetchQuery(query, refresh) },
        trend, savedFilters, savedTab
    )

    var filters by savedFilters
        private set
    var showTrend by savedTab
        private set
    val selection by derivedStateOf { BalanceQuerySelection(settings, filters) }
    val trendSeasons by derivedStateOf { selectTrendSeasons(trendSeasonOptions, filters.applied.trendSeasonRange) }

    // Initial settings belong to both tabs. A manual reload belongs only to the tab that requested it.
    class SettingsRequest(val force: Boolean, val refreshTrend: Boolean = false)
    var settingsRequest by mutableStateOf<SettingsRequest?>(SettingsRequest(force = false))
        private set

    data class RankingRequest(val query: BalanceDataQuery?, val generation: Int)
    data class TrendRequest(val scope: BalanceDataQuery, val seasons: List<FilterOption>, val generation: Int, val trigger: Int)
    private var rankingGeneration by mutableIntStateOf(0)
    private var trendGeneration by mutableIntStateOf(0)
    private enum class Refresh { SETTINGS_AND_DATA, DATA }
    private var rankingRefresh by mutableStateOf<Refresh?>(null)
    val rankingRequest get() = if (showTrend || settings == null) null else RankingRequest(selection.query, rankingGeneration)
    val trendRequest get() = if (!showTrend) null else selection.query?.let {
        TrendRequest(it.trendScope(), trendSeasons, trendGeneration, trend.loadTrigger)
    }
    val isRefreshing get() = isLoadingSettings || settingsRequest != null ||
        (if (showTrend) trend.isLoading else isLoadingData || rankingRefresh != null)

    fun selectTab(trendTab: Boolean) {
        if (showTrend == trendTab) return
        showTrend = trendTab
        rankingGeneration++
        trendGeneration++
        rankingRefresh = null
        if (settingsRequest?.force == true) {
            settingsRequest = if (settings == null) SettingsRequest(force = true) else null
        }
    }

    fun openFilters() { settings?.let { filters = filters.beginEditing(it) } }
    fun changeDraft(codes: BalanceFilterCodes) { settings?.let { filters = filters.changeDraft(codes, it) } }
    fun resetDraft() { settings?.let { filters = filters.resetDraft(it, forTrend = showTrend) } }
    fun cancelDraft() { filters = filters.cancelDraft() }
    fun applyDraft() { settings?.let { applyFilters(filters.applyDraft(it)) } }
    fun selectSide(attackers: Boolean) { filters = filters.copy(showAttackers = attackers) }
    fun sortBy(field: BalanceMetric) {
        val ascending = filters.sortField == field && filters.sortOrder == BalanceSortOrder.DESC
        filters = filters.copy(sortField = field, sortOrder = if (ascending) BalanceSortOrder.ASC else BalanceSortOrder.DESC)
    }

    private fun applyFilters(next: BalanceFilterState) {
        val before = filters.applied.queryOrNull()
        val after = next.applied.queryOrNull()
        if (before != after) {
            rankingGeneration++
            rankingRefresh = null
        }
        if (before?.trendScope() != after?.trendScope() || filters.applied.trendSeasonRange != next.applied.trendSeasonRange) {
            trendGeneration++
        }
        filters = next
    }

    fun refreshCurrentTab() {
        if (isRefreshing) return
        if (showTrend || settings == null) settingsRequest = SettingsRequest(force = true, refreshTrend = showTrend)
        else refreshRanking(revalidateSettings = true)
    }

    fun retryRanking() {
        if (showTrend || isRefreshing) return
        val query = selection.query
        if (dataErrorFor(query) != null || resultFor(query)?.comparisonMalformed == true) {
            refreshRanking(revalidateSettings = settingsError != null)
        } else settingsRequest = SettingsRequest(force = true)
    }

    private fun refreshRanking(revalidateSettings: Boolean) {
        rankingRefresh = if (revalidateSettings) Refresh.SETTINGS_AND_DATA else Refresh.DATA
        rankingGeneration++
    }

    fun retryTrendFailures(retrySettings: Boolean, retrySeasons: Boolean) {
        if (!showTrend || isRefreshing) return
        if (retrySettings) settingsRequest = SettingsRequest(force = true)
        if (retrySeasons) trend.requestFailedRetry()
    }

    suspend fun runSettings(request: SettingsRequest) {
        fun current() = settingsRequest === request
        try {
            val fresh = if (request.refreshTrend) refreshTrendSettings(::current) else loadSettings(request.force, ::current)
            if (fresh != null) applyFilters(filters.reconcile(fresh))
        } finally {
            if (current()) settingsRequest = null
        }
    }

    suspend fun runRanking(request: RankingRequest) {
        fun current() = rankingRequest == request
        if (!current()) return
        val refresh = rankingRefresh
        try {
            if (refresh == Refresh.SETTINGS_AND_DATA) {
                val fresh = loadSettings(force = true, isCurrent = ::current)
                if (!current()) return
                if (fresh != null) applyFilters(filters.reconcile(fresh))
                if (!current()) {
                    // Reconciliation changed the key. Only the new effect owns the forced POST.
                    rankingRefresh = Refresh.DATA
                    return
                }
            }
            if (refresh != null || request.query == null || resultFor(request.query) == null) {
                loadData(request.query, forceRefresh = refresh != null, isCurrent = ::current)
            }
        } finally {
            if (current()) rankingRefresh = null
        }
    }

    suspend fun runTrend(request: TrendRequest) = loadTrend(request.scope, request.seasons) { trendRequest == request }

    var settings by mutableStateOf<BalanceSettings?>(null)
        private set
    val trendSeasonOptions by derivedStateOf {
        settings?.seasons.orEmpty().filter { (it.code.toIntOrNull() ?: 0) > 0 }
    }
    var result by mutableStateOf<BalanceResult?>(null)
        private set
    var isLoadingSettings by mutableStateOf(true)
        private set
    var isLoadingData by mutableStateOf(false)
        private set
    var settingsError by mutableStateOf<ApiResult.Error?>(null)
        private set
    var dataError by mutableStateOf<ApiResult.Error?>(null)
        private set
    private var resultQuery by mutableStateOf<BalanceDataQuery?>(null)
    private var dataErrorQuery by mutableStateOf<BalanceDataQuery?>(null)
    private var settingsVersion = 0L
    private var dataVersion = 0L

    fun resultFor(query: BalanceDataQuery?): BalanceResult? = result.takeIf { query == resultQuery }

    fun dataErrorFor(query: BalanceDataQuery?): ApiResult.Error? = dataError.takeIf { query == dataErrorQuery }

    private fun clearRankingError() {
        dataError = null
        dataErrorQuery = null
    }

    suspend fun refreshTrendSettings(isCurrent: () -> Boolean = { true }): BalanceSettings? =
        loadSettings(force = true, isCurrent = isCurrent)?.also { if (settingsError == null) trend.requestRefresh() }

    suspend fun loadTrend(scope: BalanceDataQuery, options: List<FilterOption>, isCurrent: () -> Boolean = { true }) {
        trend.load(scope, options, onSeasonLoaded = { query, data, refreshed ->
            if (query == resultQuery || query == dataErrorQuery) {
                if (query == dataErrorQuery && (refreshed || result == null)) clearRankingError()
                result = data
                resultQuery = query
            }
        }, isCurrent = isCurrent)
    }

    suspend fun loadSettings(force: Boolean, isCurrent: () -> Boolean = { true }): BalanceSettings? {
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) return null
        val ticket = ++settingsVersion
        isLoadingSettings = true
        return try {
            val response = fetchSettings(force)
            currentCoroutineContext().ensureActive()
            if (ticket != settingsVersion || !isCurrent()) null else when (response) {
                is ApiResult.Success -> {
                    settingsError = if (response.isOffline) ApiResult.Error("未能读取最新设置", kind = ErrorKind.NETWORK) else null
                    response.value.also { settings = it }
                }
                is ApiResult.Error -> { settingsError = response; null }
            }
        } finally {
            if (ticket == settingsVersion) isLoadingSettings = false
        }
    }

    suspend fun loadData(
        query: BalanceDataQuery?,
        forceRefresh: Boolean = false,
        isCurrent: () -> Boolean = { true }
    ) {
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) return
        val ticket = ++dataVersion
        if (query != dataErrorQuery) clearRankingError()
        if (query != resultQuery) {
            result = null
            resultQuery = null
        }
        if (query == null) {
            isLoadingData = false
            return
        }
        isLoadingData = true
        try {
            val response = fetchRanking(query, forceRefresh)
            currentCoroutineContext().ensureActive()
            if (ticket != dataVersion || !isCurrent()) return
            when (response) {
                is ApiResult.Success -> {
                    val loaded = response.value
                    val previousComparison = result?.compareData
                    result = if (loaded.comparisonMalformed && loaded.compareData == null && previousComparison != null) {
                        loaded.copy(compareData = previousComparison)
                    } else loaded
                    resultQuery = query
                    if (response.isOffline) {
                        dataError = ApiResult.Error("未能读取最新排名，仍显示上次加载的数据。", kind = ErrorKind.NETWORK)
                        dataErrorQuery = query
                    } else {
                        clearRankingError()
                        trend.acceptRankingResult(query, loaded, forceRefresh)
                    }
                }
                is ApiResult.Error -> {
                    dataError = response
                    dataErrorQuery = query
                }
            }
        } finally {
            if (ticket == dataVersion) isLoadingData = false
        }
    }
}
