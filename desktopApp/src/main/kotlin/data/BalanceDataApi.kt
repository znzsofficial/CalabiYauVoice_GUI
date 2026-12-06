package data

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import util.awaitResponseText
import util.withSafeReadRetries

/**
 * 官网平衡数据 API（Desktop）。
 *
 * 数据来源：https://klbq.idreamsky.com/balanceData
 * 后端 API：https://klbq-prod-www.idreamsky.com
 *
 * 两步获取：
 * 1. GET  /api/pages/KLBQ_BALANCE/index → 设置选项（模式/地图/段位/赛季/角色列表）
 * 2. POST /api/common/ide              → 平衡数据（胜率/选取率/KD/伤害/评分）
 */
object BalanceDataApi {

    private const val BASE_URL = "https://klbq-prod-www.idreamsky.com"
    private const val CHART_ID = "338985"
    private const val IDE_TOKEN = "b7FM3m"

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    /** 独立的 OkHttpClient，不使用 Wiki 的 UA/Referer */
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .withSafeReadRetries(retryReadStatuses = false, guardImmediateReadFollowUp = true)
        .build()

    private val json = SharedJson

    // ── 数据模型 ──

    sealed interface ApiResult<out T> {
        data class Success<T>(val data: T, val isOffline: Boolean = false) : ApiResult<T>
        data class Error(val message: String) : ApiResult<Nothing>
    }

    data class FilterOption(val code: String, val name: String)

    data class CharacterMeta(
        val code: String,
        val name: String,
        val positionCode: String,
        val campCode: Int,
        val imageUrl: String
    )

    data class PositionMeta(
        val code: String,
        val name: String,
        val imageUrl: String
    )

    data class BalanceSettings(
        val modes: List<FilterOption>,
        val maps: List<FilterOption>,
        val ranks: List<FilterOption>,
        val seasons: List<FilterOption>,
        val positions: List<PositionMeta>,
        val characters: List<CharacterMeta>
    )

    data class HeroBalanceData(
        val id: Int,
        val heroName: String,
        val winRate: Double?,
        val selectRate: Double?,
        val kd: Double?,
        val damageAve: Double?,
        val score: Double?
    ) {
        internal fun hasStats(scoreAvailable: Boolean): Boolean =
            !BalanceResponse.Hero.isPlaceholder(winRate, selectRate, kd, damageAve, score) &&
            (winRate != null || selectRate != null || kd != null || damageAve != null || (scoreAvailable && score != null))
    }

    data class BalanceResult(
        val attackers: List<HeroBalanceData>,
        val defenders: List<HeroBalanceData>,
        internal val comparisonMalformed: Boolean = false
    )

    // ── 缓存 ──

    private val settingsRequests = BalanceRequestCache<Unit, BalanceSettings>(maxEntries = 1, reuseLastGoodOnError = true)
    private val dataRequests = BalanceRequestCache<BalanceQueryKey, BalanceResult>(isComplete = { !it.comparisonMalformed })

    // ── 公共 API ──

    suspend fun fetchSettings(forceRefresh: Boolean = false): ApiResult<BalanceSettings> =
        settingsRequests.load(Unit, forceRefresh) {
            val request = Request.Builder().url("$BASE_URL/api/pages/KLBQ_BALANCE/index").build()
            read(request, ::parseSettings)
        }.toDesktopResult()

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
            val payload = buildJsonObject {
                put("iChartId", CHART_ID)
                put("iSubChartId", CHART_ID)
                put("sIdeToken", IDE_TOKEN)
                put("mode", key.mode)
                put("map", key.map)
                putJsonArray("rank") { ranks.ifEmpty { key.ranks }.forEach { add(it) } }
                put("season1", key.season)
                put("season2", key.compareSeason)
            }
            val request = Request.Builder().url("$BASE_URL/api/common/ide").apply {
                post(payload.toString().toRequestBody(JSON_MEDIA))
            }.build()
            read(request) { body ->
                // The desktop result exposes only the primary season, even to direct callers.
                val response = BalanceResponse.parse(body, compareRequested = key.compareSeason != "0")
                BalanceResult(
                    attackers = response.attackers.map { it.toHero() },
                    defenders = response.defenders.map { it.toHero() },
                    comparisonMalformed = response.comparisonMalformed
                )
            }
        }.toDesktopResult()
    }

    internal fun parseSettings(body: String): BalanceSettings {
        val root = json.parseToJsonElement(body).jsonObject
        val code = root["code"]?.jsonPrimitive?.intOrNull ?: error("返回数据格式异常")
        if (code != 0) error(root["msg"]?.jsonPrimitive?.contentOrNull ?: "未知错误")

        val value = root["data"]!!.jsonObject["value"]!!.jsonObject
        val setting = value["setting"]!!.jsonObject
        val roleList = value["role_list"]!!.jsonObject

        fun parseEntry(item: JsonElement) = json.parseToJsonElement(item.jsonObject.requiredContent("content")).jsonObject

        fun parseOptions(arr: JsonArray): List<FilterOption> = arr.map { item ->
            val content = parseEntry(item)
            FilterOption(content.requiredContent("code"), content.requiredContent("name"))
        }

        val modes = parseOptions(setting["mode"]!!.jsonArray)
        check(modes.isNotEmpty() && modes.none { it.code.isBlank() }) { "返回数据格式异常" }
        val maps = parseOptions(setting["map"]!!.jsonArray)
        val ranks = parseOptions(setting["rank"]!!.jsonArray)
        val seasons = BalanceSeasons.merge(
            parseOptions(setting["season"]!!.jsonArray), FilterOption::code, ::FilterOption
        )
        val positions = roleList["position"]!!.jsonArray.map { item ->
            val content = parseEntry(item)
            PositionMeta(
                code = content.requiredContent("position_code"),
                name = content.requiredContent("position_name"),
                imageUrl = content.requiredContent("position_image")
            )
        }
        val characters = roleList["role_list"]!!.jsonArray.map { item ->
            val content = parseEntry(item)
            CharacterMeta(
                code = content.requiredContent("character_code"),
                name = content.requiredContent("character_name"),
                positionCode = content.requiredContent("position_code"),
                campCode = content.requiredContent("camp_code").toIntOrNull() ?: 0,
                imageUrl = content.requiredContent("character_image")
            )
        }
        return BalanceSettings(modes, maps, ranks, seasons, positions, characters)
    }

    private fun JsonObject.requiredContent(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull ?: error("返回数据格式异常")

    private fun BalanceResponse.Hero.toHero() = HeroBalanceData(
        id, name, winRate, selectRate, kd, damageAve, score
    )

    private suspend fun <T> read(request: Request, parse: (String) -> T): data.ApiResult<T> = try {
        val response = client.newCall(request).awaitResponseText()
        if (response.isSuccessful) data.ApiResult.Success(parse(response.body))
        else data.ApiResult.Error("HTTP ${response.code}")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        data.ApiResult.Error(e.message ?: "返回数据格式异常")
    }

    private fun <T> data.ApiResult<T>.toDesktopResult(): ApiResult<T> = when (this) {
        is data.ApiResult.Success -> ApiResult.Success(value, isOffline)
        is data.ApiResult.Error -> ApiResult.Error(message)
    }
}
