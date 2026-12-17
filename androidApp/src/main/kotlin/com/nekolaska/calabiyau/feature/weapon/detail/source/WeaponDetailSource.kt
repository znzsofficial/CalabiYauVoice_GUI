package com.nekolaska.calabiyau.feature.weapon.detail.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiArticleSnapshot
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.ParsedWeaponDetail
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponDetailParser
import com.nekolaska.calabiyau.feature.weapon.detail.parser.parseCooldownTable
import data.ApiResult
import data.SharedJson
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import util.buildParseUrl

internal object WeaponDetailSource {
    private const val API = "https://wiki.biligame.com/klbq/api.php"

    suspend fun readDetailArticle(
        name: String,
        forceRefresh: Boolean,
        load: WikiArticleLoader = WikiParseSource::loadArticle
    ): WikiArticleSnapshot<ParsedWeaponDetail>? {
        val request = WikiArticleRequest(
            page = name, type = OfflineCache.Type.WEAPON_DETAIL, key = name,
            force = forceRefresh, cacheOnly = false
        )
        val article = WikiParseSource.readArticleWithCompleteness(request, load, { it.detail.detailWarning }) { wikitext, html ->
            WeaponDetailParser.parse(name, wikitext ?: return@readArticleWithCompleteness null,
                isTactical = false, renderedHtml = html.orEmpty(), validateBody = true)
        } ?: return null
        val issue = article.incompleteReason ?: return article
        val parsed = article.value
        return article.copy(value = parsed.copy(detail = parsed.detail.copy(
            detailWarning = issue,
            showingPreviousDetail = article.isFromCache
        )))
    }

    /**
     * 从「战术道具冷却时间表」页面获取指定道具的冷却时间。
     * @return 模式名→冷却秒数 的映射，如 {"极限推进模式" to 40, "弦区争夺模式" to 60}
     */
    suspend fun fetchCooldowns(weaponName: String, forceRefresh: Boolean): ApiResult.Success<Map<String, Int>>? {
        return try {
            val url = buildParseUrl(API, "战术道具冷却时间表", "text")
            val source = OfflineCache.fetchWithCache(
                type = OfflineCache.Type.WEAPON_DETAIL,
                key = "tactical_cooldowns_v1",
                forceRefresh = forceRefresh, validatePayload = { WikiParseSource.isValidParsePayload(it, "text") }
            ) { WikiEngine.safeGet(url) } ?: return null
            val json = SharedJson.parseToJsonElement(source.payload).jsonObject
            val html = json["parse"]?.jsonObject?.get("text")
                ?.jsonObject?.get("*")?.jsonPrimitive?.content ?: return null
            ApiResult.Success(parseCooldownTable(Jsoup.parse(html), weaponName), source.isFromCache, source.ageMs)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
