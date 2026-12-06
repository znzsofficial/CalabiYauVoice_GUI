package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.runtime.*
import com.nekolaska.calabiyau.feature.wiki.balance.api.BalanceDataApi
import com.nekolaska.calabiyau.feature.wiki.balance.model.*
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Request orchestration only. Applied/draft filters retain their own saved, pure state machine. */
internal class BalanceScreenState(
    private val fetchSettings: suspend (Boolean) -> ApiResult<BalanceSettings> = BalanceDataApi::fetchSettings,
    private val fetchRanking: suspend (BalanceDataQuery, Boolean) -> ApiResult<BalanceResult>,
    val trend: BalanceTrendState = BalanceTrendState()
) {
    constructor(
        fetchSettings: suspend (Boolean) -> ApiResult<BalanceSettings> = BalanceDataApi::fetchSettings,
        fetchData: (suspend (BalanceDataQuery) -> ApiResult<BalanceResult>)? = null,
        trend: BalanceTrendState = BalanceTrendState()
    ) : this(
        fetchSettings,
        { query, refresh -> fetchData?.invoke(query) ?: BalanceDataApi.fetchQuery(query, refresh) },
        trend
    )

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
