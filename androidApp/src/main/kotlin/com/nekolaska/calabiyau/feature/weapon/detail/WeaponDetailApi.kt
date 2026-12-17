package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.core.cache.KeyedCachedWikiApi
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleSnapshot
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponArtworkGallery
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponAugmentMode
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataSection
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDiagram
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponExtractionProfile
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponDetailParser
import com.nekolaska.calabiyau.feature.weapon.detail.source.WeaponDetailSource
import com.nekolaska.calabiyau.feature.weapon.detail.source.WeaponMainImageSource
import data.ApiResult
import data.ErrorKind
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Orchestrates the article and its optional dependencies. Image loading never blocks article display. */
object WeaponDetailApi {
    private val reader = WeaponDetailReader({ name, force -> load(name, force) })

    /** 武器详情 */
    data class WeaponDetail(
        val name: String,
        val user: String,           // 使用者
        val type: String,           // 类型（自动步枪等）
        val obtainMethod: String,   // 获得方式
        val description: String,    // 介绍
        val fireRate: String,       // 射速
        val mobileFireRate: String, // 移动端射速
        val aimSpeed: String,       // 瞄准速度
        val spreadControl: String,  // 散射控制
        val recoilControl: String,  // 后坐力控制
        val reloadSpeed: String,    // 装填速度
        val moveSpeedChange: String,// 移速变化
        val stringDamage: String,   // PC 弦化伤害；移动端数据保留在 extraStats
        val maxAmmo: String,        // 最大备弹数
        val magCapacity: String,    // 弹匣容量
        val mobileMagCapacity: String, // 移动端弹匣容量
        val secondaryAttack: String,// 辅助攻击
        val fireMode: String,       // 开火模式
        val magnification: String,  // 放大倍率
        val damageTable: List<DamageRow>, // 伤害表
        val baseDamage: String,     // 基础伤害
        val headMultiplier: String, // 头部倍率
        val upperMultiplier: String,// 上肢倍率
        val lowerMultiplier: String,// 下肢倍率
        val imageUrl: String?,      // 武器图片
        val subPages: List<SubPage>,// 子页面
        val cooldowns: Map<String, Int> = emptyMap(), // 冷却时间（模式名→秒数），仅战术道具
        val itemEffect: String = "", // 战术道具效果（ITEM EFFECT），独立于介绍
        val performanceData: List<WeaponDataSection> = emptyList(),
        val mechanics: List<WeaponDataSection> = emptyList(),
        val extraStats: Map<String, String> = emptyMap(),
        val damageDescription: String = "",
        val mobileDamageCoefficients: WeaponDamageCoefficients? = null,
        val diagrams: List<WeaponDiagram> = emptyList(),
        val augmentations: List<WeaponAugmentMode> = emptyList(),
        val mobileSpreadControl: String = "",
        val mobileRecoilControl: String = "",
        val mobileReloadSpeed: String = "",
        val mobileMoveSpeedChange: String = "",
        val imageThumbnailUrl: String? = null,
        val extraction: WeaponExtractionProfile? = null,
        internal val mainImageFiles: List<String> = emptyList(),
        val artworkGallery: WeaponArtworkGallery? = null,
        val detailWarning: String? = null,
        val showingPreviousDetail: Boolean = false
    ) {
        // The main template uses an enumeration comma; a middle dot belongs to the character's full name.
        val users = user.split('、').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    data class DamageRow(
        val distance: String,   // 距离（10米、20米等）
        val head: String,
        val upper: String,
        val lower: String
    )

    data class SubPage(
        val title: String,
        val displayName: String,
        val wikiUrl: String
    )


    /**
     * 获取武器详情。
     * @param weaponName 武器名（如"警探"）
     */
    suspend fun fetchWeaponDetail(
        weaponName: String,
        forceRefresh: Boolean = false
    ): ApiResult<WeaponDetail> = reader.read(weaponName, forceRefresh)

    internal suspend fun load(
        weaponName: String,
        forceRefresh: Boolean,
        loadArticle: WikiArticleLoader = WikiParseSource::loadArticle,
        loadCooldowns: suspend (String, Boolean) -> ApiResult.Success<Map<String, Int>>? = WeaponDetailSource::fetchCooldowns
    ): ApiResult<WikiArticleSnapshot<WeaponDetail>> =
        withContext(Dispatchers.IO) {
            try {
                if (forceRefresh) WeaponMainImageSource.invalidate(weaponName)
                val article = readDetailArticle(weaponName, forceRefresh, loadArticle)
                    ?: return@withContext ApiResult.Error(
                        "请求失败，且无离线缓存",
                        kind = ErrorKind.NETWORK
                    )
                val parsed = article.value

                // Current tactical pages embed the cooldown table. Only older payloads need a secondary request.
                val cooldown = if (parsed.needsCooldown) loadCooldowns(weaponName, forceRefresh) else null
                val detail = parsed.detail.copy(
                    mainImageFiles = parsed.imageFiles,
                    cooldowns = cooldown?.value ?: parsed.detail.cooldowns
                )

                ApiResult.Success(
                    WikiArticleSnapshot(detail, article.isFromCache, article.ageMs),
                    isOffline = article.isFromCache || cooldown?.isOffline == true,
                    cacheAgeMs = maxOf(article.ageMs, cooldown?.cacheAgeMs ?: 0L)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnusableWikiHtml) {
                ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            } catch (e: Exception) {
                ApiResult.Error("获取武器详情失败: ${e.message}", kind = e.toErrorKind())
            }
        }

    internal suspend fun fetchMainImage(
        detail: WeaponDetail,
        forceRefresh: Boolean,
        loadImage: suspend (List<String>, Boolean, OfflineCache.WriteTicket) -> OfflineCache.CacheResult? = WeaponMainImageSource::resolveWeaponImageUrl,
        onImage: (String) -> Unit
    ) = WeaponMainImageSource.fetchMainImage(detail, forceRefresh, loadImage, onImage)

    internal suspend fun readDetailArticle(
        name: String,
        forceRefresh: Boolean,
        load: WikiArticleLoader = WikiParseSource::loadArticle
    ): WikiArticleSnapshot<ParsedWeaponDetail>? =
        WeaponDetailSource.readDetailArticle(name, forceRefresh, load)

    internal fun parseWeaponWikitext(
        name: String,
        wikitext: String,
        isTactical: Boolean = false,
        renderedHtml: String = "",
        resolvedImageUrl: String? = null
    ): WeaponDetail? = WeaponDetailParser.parse(name, wikitext, isTactical, renderedHtml)
        ?.detail?.let { detail -> if (resolvedImageUrl == null) detail else detail.copy(imageUrl = resolvedImageUrl) }

    internal data class ParsedWeaponDetail(
        val detail: WeaponDetail,
        val imageFiles: List<String>,
        val needsCooldown: Boolean
    )
}

internal class WeaponDetailReader(
    private val load: suspend (String, Boolean) -> ApiResult<WikiArticleSnapshot<WeaponDetailApi.WeaponDetail>>,
    cacheName: String = "WeaponDetailApi"
) : KeyedCachedWikiApi<String, WikiArticleSnapshot<WeaponDetailApi.WeaponDetail>>(cacheName) {
    suspend fun read(key: String, forceRefresh: Boolean = false): ApiResult<WeaponDetailApi.WeaponDetail> =
        when (val result = fetch(key, forceRefresh)) {
            is ApiResult.Success -> ApiResult.Success(result.value.value, result.isOffline, result.cacheAgeMs)
            is ApiResult.Error -> result
        }

    override fun shouldCache(value: WikiArticleSnapshot<WeaponDetailApi.WeaponDetail>) = value.value.detailWarning == null

    // A cached secondary dependency can mark the result offline without making the body stale.
    override fun shouldEvictUncacheableSuccess(value: WikiArticleSnapshot<WeaponDetailApi.WeaponDetail>) =
        !value.isFromCache && value.value.detailWarning == null

    override suspend fun fetchFromNetwork(key: String, forceRefresh: Boolean) = load(key, forceRefresh)
}
