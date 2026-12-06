package com.nekolaska.calabiyau.feature.wiki.balance.api

import com.nekolaska.calabiyau.core.cache.MemoryCacheRegistry
import com.nekolaska.calabiyau.feature.wiki.balance.BalanceDataQuery
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceResult
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceSettings
import com.nekolaska.calabiyau.feature.wiki.balance.parser.BalanceDataParsers
import com.nekolaska.calabiyau.feature.wiki.balance.source.BalanceDataRemoteSource
import com.nekolaska.calabiyau.feature.wiki.balance.source.BalanceHttpResult
import data.ApiResult
import data.BalanceQueryKey
import data.BalanceRequestCache
import data.ErrorKind
import data.toErrorKind
import kotlinx.coroutines.CancellationException

/** 官网平衡数据 API（Android）。 */
object BalanceDataApi {
    private const val CHART_ID = "338985"
    private const val IDE_TOKEN = "b7FM3m"

    private val settingsRequests = BalanceRequestCache<Unit, BalanceSettings>(maxEntries = 1, reuseLastGoodOnError = true)
    private val dataRequests = BalanceRequestCache<BalanceQueryKey, BalanceResult>(
        mergeSuccess = { latest, previous ->
            if (latest.comparisonMalformed && previous?.compareData != null) latest.copy(compareData = previous.compareData)
            else latest
        },
        isComplete = { !it.comparisonMalformed }
    )

    init {
        MemoryCacheRegistry.register("BalanceDataApi") {
            settingsRequests.clear()
            dataRequests.clear()
        }
    }

    suspend fun fetchSettings(forceRefresh: Boolean = false): ApiResult<BalanceSettings> =
        settingsRequests.load(Unit, forceRefresh) {
            read(BalanceDataRemoteSource::fetchSettingsBody, BalanceDataParsers::parseSettings)
        }

    suspend fun fetch(
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false,
        allowMemoryCache: Boolean = true
    ): ApiResult<BalanceSettings> = if (cacheOnly) {
        ApiResult.Error("平衡数据暂无离线资料", kind = ErrorKind.NETWORK)
    } else {
        fetchSettings(forceRefresh = forceRefresh || !allowMemoryCache)
    }

    internal suspend fun fetchQuery(query: BalanceDataQuery, forceRefresh: Boolean): ApiResult<BalanceResult> =
        fetchBalanceData(query.mode, query.map, query.ranks, query.season, query.compareSeason, forceRefresh)

    suspend fun fetchBalanceData(
        modeCode: String,
        mapCode: String,
        rankCodes: List<String>,
        season1Code: String,
        season2Code: String = "0",
        forceRefresh: Boolean = false
    ): ApiResult<BalanceResult> {
        val ranks = rankCodes.toList()
        val key = BalanceQueryKey.of(modeCode, mapCode, ranks, season1Code, season2Code)
        return dataRequests.load(key, forceRefresh) {
            val payload = BalanceDataParsers.buildBalancePayload(
                CHART_ID, IDE_TOKEN, key.mode, key.map, ranks.ifEmpty { key.ranks }, key.season, key.compareSeason
            )
            read({ BalanceDataRemoteSource.fetchBalanceDataBody(payload) }) { body ->
                BalanceDataParsers.parseBalanceResult(body, compareRequested = key.compareSeason != "0")
            }
        }
    }

    private suspend fun <T> read(request: suspend () -> BalanceHttpResult, parse: (String) -> T): ApiResult<T> {
        val response = try {
            request()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ApiResult.Error(e.message ?: "网络错误", kind = e.toErrorKind())
        }
        if (response.code !in 200..299) {
            return ApiResult.Error(
                "HTTP ${response.code}",
                kind = when (response.code) {
                    403, 429, 503 -> ErrorKind.CDN_BLOCKED
                    404 -> ErrorKind.NOT_FOUND
                    else -> ErrorKind.NETWORK
                },
                httpStatus = response.code
            )
        }
        val body = response.body ?: return ApiResult.Error("网络错误", kind = ErrorKind.NETWORK)
        return try {
            ApiResult.Success(parse(body))
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoSuchElementException) {
            ApiResult.Error(e.message ?: "查询失败", kind = ErrorKind.NOT_FOUND)
        } catch (e: Exception) {
            ApiResult.Error(e.message?.removePrefix("SERVER_MSG:") ?: "返回数据格式异常", kind = ErrorKind.PARSE)
        }
    }
}
