package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.KeyedCachedWikiApi
import com.nekolaska.calabiyau.core.wiki.ImageUrlBatch
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiArticleSnapshot
import com.nekolaska.calabiyau.core.wiki.WikiParseLogger
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiTemplate
import com.nekolaska.calabiyau.core.wiki.htmlHeadingLevel
import com.nekolaska.calabiyau.core.wiki.wikiNamedArguments
import com.nekolaska.calabiyau.core.wiki.wikiTemplates
import com.nekolaska.calabiyau.core.wiki.withoutWikiComments
import com.nekolaska.calabiyau.feature.weapon.detail.parser.TacticalItemEffectParser
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponArticleSections
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponExtractionParser
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponPublishedSections
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponSourceSections
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponSupplementaryDataParser
import com.nekolaska.calabiyau.feature.weapon.detail.parser.parseWeaponArtworkGallery
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponArtworkGallery
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponAugmentMode
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDiagram
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataSection
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponExtractionProfile
import data.ApiResult
import data.ErrorKind
import data.SharedJson
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import util.buildParseUrl
import util.wikiPathEncode

/**
 * 武器详情 API（Android）。
 *
 * 通过 MediaWiki parse API 获取武器页面的 wikitext，
 * 解析 `{{武器|...}}` 和 `{{武器伤害|...}}` 模板参数。
 */
object WeaponDetailApi {

    private const val API = "https://wiki.biligame.com/klbq/api.php"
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
        loadCooldowns: suspend (String, Boolean) -> ApiResult.Success<Map<String, Int>>? = ::fetchCooldowns
    ): ApiResult<WikiArticleSnapshot<WeaponDetail>> =
        withContext(Dispatchers.IO) {
            try {
                if (forceRefresh) OfflineCache.captureWrite(OfflineCache.Type.WEAPON_DETAIL, mainImageKey(weaponName))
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
        loadImage: suspend (List<String>, Boolean, OfflineCache.WriteTicket) -> OfflineCache.CacheResult? = ::resolveWeaponImageUrl,
        onImage: (String) -> Unit
    ) {
        if (detail.imageUrl != null || detail.mainImageFiles.isEmpty()) return
        val context = currentCoroutineContext()
        val ticket = OfflineCache.captureWrite(OfflineCache.Type.WEAPON_DETAIL, mainImageKey(detail.name))
        val result = try {
            withContext(Dispatchers.IO) { loadImage(detail.mainImageFiles, forceRefresh, ticket) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        val url = originalWeaponImageUrl(result?.payload) ?: return
        OfflineCache.publishIfCurrent(ticket) {
            context.ensureActive()
            onImage(url)
        }
    }

    private fun mainImageKey(weaponName: String) = "main-image:$weaponName"

    internal suspend fun readDetailArticle(
        name: String,
        forceRefresh: Boolean,
        load: WikiArticleLoader = WikiParseSource::loadArticle
    ): WikiArticleSnapshot<ParsedWeaponDetail>? {
        val request = WikiArticleRequest(
            page = name, type = OfflineCache.Type.WEAPON_DETAIL, key = name,
            force = forceRefresh, cacheOnly = false
        )
        val article = WikiParseSource.readArticleWithCompleteness(request, load, { it.detail.detailWarning }) { wikitext, html ->
            val visible = wikitext?.withoutWikiComments() ?: return@readArticleWithCompleteness null
            parseVisibleWeaponWikitext(name, visible, isTactical = false, renderedHtml = html.orEmpty(), validateBody = true)
        } ?: return null
        val issue = article.incompleteReason ?: return article
        val parsed = article.value
        return article.copy(value = parsed.copy(detail = parsed.detail.copy(
            detailWarning = issue,
            showingPreviousDetail = article.isFromCache
        )))
    }

    internal fun parseWeaponWikitext(
        name: String,
        wikitext: String,
        isTactical: Boolean = false,
        renderedHtml: String = "",
        resolvedImageUrl: String? = null
    ): WeaponDetail? = parseVisibleWeaponWikitext(name, wikitext.withoutWikiComments(), isTactical, renderedHtml)
        ?.detail?.let { detail -> if (resolvedImageUrl == null) detail else detail.copy(imageUrl = resolvedImageUrl) }

    internal data class ParsedWeaponDetail(
        val detail: WeaponDetail,
        val imageFiles: List<String>,
        val needsCooldown: Boolean
    )

    private fun parseVisibleWeaponWikitext(
        name: String,
        visible: String,
        isTactical: Boolean,
        renderedHtml: String,
        validateBody: Boolean = false
    ): ParsedWeaponDetail? {
        val source = WeaponSourceSections(visible)
        val templates = source.regularSource.wikiTemplates().groupBy { it.name }
        val templateNames = listOf("武器-近战武器", "武器-副武器", "武器-战术道具", "武器")
        val main = templateNames.firstNotNullOfOrNull { templates[it]?.firstOrNull() } ?: return null
        val matchedTemplate = main.name
        val weaponParams = main.namedParameters()
        if (weaponParams.isEmpty()) return null
        if (validateBody) {
            val declaredName = weaponParams["武器名称"]?.takeIf { it.isNotBlank() && !it.startsWith("{{") }
            if (declaredName != null && declaredName != name) return null
            if (weaponParams.none { (key, value) -> key != "武器图片" && key != "武器名称" && value.isNotBlank() }) return null
        }

        // 判断是否为战术道具
        val isTacticalEquipment = isTactical || matchedTemplate == "武器-战术道具" ||
            (weaponParams["类型"] ?: weaponParams["武器种类"]) == "战术道具"

        // If both sections exist, keep the legacy damage template first. The main template fills blanks.
        val damage = templates["武器伤害"]?.firstOrNull() ?: templates["武器详细数据"]?.firstOrNull()
        val damageParams = damage?.namedParameters().orEmpty()
        val allDamageParams: (String) -> String? = { key ->
            damageParams[key]?.takeIf { it.isNotBlank() } ?: weaponParams[key]?.takeIf { it.isNotBlank() }
        }

        val sections = WeaponArticleSections(Jsoup.parse(renderedHtml))
        val hasOnlyWikitext = renderedHtml.isBlank()
        val performanceParams = templates["武器详细数据"]?.firstOrNull()?.namedParameters()?.let { damageParams + it } ?: damageParams
        val performance = WeaponSupplementaryDataParser.performance(
            sections, performanceParams, hasOnlyWikitext,
            expectRenderedTemplateValues = validateBody,
            sourceDetailSection = source.section("武器详细数据")
        )
        val missing = if (!validateBody || hasOnlyWikitext) emptyList() else buildList {
            addAll(sections.missingRegularSections(source.publishedRegularTitles()))
            if (performance.missing.isNotEmpty()) add("武器详细数据：${performance.missing.take(8).joinToString("、")}")
        }
        val issue = missing.takeIf { it.isNotEmpty() }?.joinToString("；")?.also {
            WikiParseLogger.warnMalformed("WeaponDetail.$name", it, renderedHtml)
        }
        // With no complete fallback only expose confirmed template data; do not combine an
        // incomplete render's formula, units or damage with those from a different response.
        val readableSections = if (issue == null) sections else WeaponArticleSections(Jsoup.parse(""))
        val damageTable = readDamageRows(readableSections, matchedTemplate, weaponParams, damageParams.isNotEmpty(), allDamageParams)
        val subPages = visible.wikiTemplates("页顶导航").firstOrNull()?.arguments?.wikiNamedArguments()?.mapNotNull { (pageTitle, displayName) ->
            displayName.takeIf { it.isNotBlank() }?.let {
                SubPage(pageTitle, it, "https://wiki.biligame.com/klbq/${pageTitle.wikiPathEncode()}")
            }
        }.orEmpty()
        return assembleWeaponDetail(name, source, matchedTemplate,
            weaponParams, allDamageParams, subPages, damageTable, readableSections, hasOnlyWikitext, isTacticalEquipment,
            if (issue == null) performance.sections else performance.sourceOnly, issue)
    }

    private fun readDamageRows(
        sections: WeaponArticleSections,
        matchedTemplate: String,
        weaponParams: Map<String, String>,
        hasDamageTemplate: Boolean,
        allDamageParams: (String) -> String?
    ): List<DamageRow> {
        val damageTable = mutableListOf<DamageRow>()

        // 1. 尝试从模板解析 (PC / 霰弹枪单值)。新页面距离参数可能带"伤害"后缀（如 10米头部伤害）。
        val distances = listOf("10", "15", "20", "25", "30", "40", "50")
        val isShotgun = (weaponParams["类型"] ?: weaponParams["武器种类"]).orEmpty().contains("霰弹")
        val hasShotgunPelletParams = isShotgun && distances.any { allDamageParams("${it}米") != null }

        if (hasShotgunPelletParams) {
            // 霰弹枪（潮音/自由意志/鸣火等）：全弹丸总伤害呈单值（10米=120等），
            // 优先提取常规全弹丸衰减，避免被模板末尾附带的增幅独头弹参数（如10米头部=132）干扰。
            distances.forEach { d ->
                val pellet = allDamageParams("${d}米")
                if (!pellet.isNullOrBlank()) {
                    damageTable.add(DamageRow("${d}米", pellet, "", ""))
                }
            }
            distances.forEach { d ->
                val mobilePellet = allDamageParams("${d}米移动端") ?: allDamageParams("移动端${d}米")
                if (!mobilePellet.isNullOrBlank()) {
                    damageTable.add(DamageRow("移动端·${d}米", mobilePellet, "", ""))
                }
            }
        } else {
            val hasDistanceBodyParams = distances.any { d ->
                weaponParams.containsKey("${d}米头部") || weaponParams.containsKey("${d}米头部伤害")
            }
            if (hasDamageTemplate || weaponParams.containsKey("基础伤害") || hasDistanceBodyParams) {
                distances.forEach { d ->
                    val head = allDamageParams("${d}米头部") ?: allDamageParams("${d}米头部伤害")
                    val upper = allDamageParams("${d}米上肢") ?: allDamageParams("${d}米上肢伤害")
                    val lower = allDamageParams("${d}米下肢") ?: allDamageParams("${d}米下肢伤害")
                    // 蓄力射击变体（如狙击枪谢幕曲的开镜蓄力：X米头部蓄力等），独立于基础行存在
                    val chargeHead = allDamageParams("${d}米头部蓄力") ?: allDamageParams("${d}米头部蓄力伤害")
                    val chargeUpper = allDamageParams("${d}米上肢蓄力") ?: allDamageParams("${d}米上肢蓄力伤害")
                    val chargeLower = allDamageParams("${d}米下肢蓄力") ?: allDamageParams("${d}米下肢蓄力伤害")
                    if (head != null || upper != null || lower != null) {
                        damageTable.add(DamageRow("${d}米", head ?: "-", upper ?: "-", lower ?: "-"))
                    }
                    if (chargeHead != null || chargeUpper != null || chargeLower != null) {
                        damageTable.add(
                            DamageRow("${d}米·蓄力", chargeHead ?: "-", chargeUpper ?: "-", chargeLower ?: "-")
                        )
                    }
                    if (head != null || upper != null || lower != null || chargeHead != null || chargeUpper != null || chargeLower != null) {
                        return@forEach
                    }
                    val pellet = allDamageParams("${d}米")
                    if (!pellet.isNullOrBlank()) {
                        damageTable.add(DamageRow("${d}米", pellet, "", ""))
                    }
                }
                distances.forEach { d ->
                    val pellet = allDamageParams("${d}米移动端") ?: allDamageParams("移动端${d}米")
                    if (!pellet.isNullOrBlank()) {
                        damageTable.add(DamageRow("移动端·${d}米", pellet, "", ""))
                        return@forEach
                    }
                    // 新一代页面移动端参数形态：10米头部移动端 / 10米上肢移动端 / 10米下肢移动端
                    val mobileHead = allDamageParams("${d}米头部移动端")
                    if (!mobileHead.isNullOrBlank()) {
                        damageTable.add(
                            DamageRow(
                                "移动端·${d}米",
                                mobileHead,
                                allDamageParams("${d}米上肢移动端") ?: "-",
                                allDamageParams("${d}米下肢移动端") ?: "-"
                            )
                        )
                    }
                }
            }
        }
        
        // 2. 尝试从 HTML 解析 (移动端/副武器/旧版近战)
        val isMelee = matchedTemplate == "武器-近战武器"
        val htmlDamages = parseWeaponDamageFromHtml(sections, isMelee)
        if (htmlDamages.isNotEmpty()) {
            // 合并时去重，但由于移动端通常带有“移动端”前缀，故直接添加。
            // 谢幕曲等霰弹枪页面的"武器伤害"章节是性能参数键值表
            // （单发间隔/散布/换弹时间等），按黑名单排除以免污染伤害表；
            // 近战键值行（伤害/攻击距离/判定范围）与移动端行必须保留。
            val perfKeys = listOf(
                "单发间隔", "快速换弹", "空仓换弹", "换弹时间", "拉栓时间",
                "散布", "衰减速度", "射速", "弹匣容量", "有效射程", "切枪"
            )
            damageTable.addAll(
                htmlDamages.filter { h ->
                    perfKeys.none { k -> h.distance.contains(k) } &&
                        damageTable.none { it.distance == h.distance }
                }
            )
        }
        if (isMelee) {
            // Keep readable rendered values for overlapping rows; source parameters fill gaps.
            for (sourceRow in parseMeleeDamageParams(weaponParams)) {
                val label = sourceRow.distance
                if (damageTable.none { rendered ->
                    rendered.distance == label ||
                        ('·' !in label && "移动端" !in rendered.distance && rendered.distance.substringAfterLast('·') == label)
                }) {
                    damageTable.add(sourceRow)
                }
            }
        }
        return damageTable
    }

    private fun assembleWeaponDetail(
        name: String,
        source: WeaponSourceSections,
        matchedTemplate: String,
        weaponParams: Map<String, String>,
        allDamageParams: (String) -> String?,
        subPages: List<SubPage>,
        damageTable: List<DamageRow>,
        sections: WeaponArticleSections,
        hasOnlyWikitext: Boolean,
        isTacticalEquipment: Boolean,
        performanceData: List<WeaponDataSection>,
        detailWarning: String?
    ): ParsedWeaponDetail {
        val document = sections.document
        val user = weaponParams["使用者"] ?: ""

        // 清理 description 中的 wiki 标记
        val rawDesc = weaponParams["介绍"] ?: weaponParams["武器介绍"] ?: ""
        val cleanDesc = cleanDescription(rawDesc)

        val cooldowns = if (isTacticalEquipment) parseCooldownTable(document, name) else emptyMap()
        val itemEffect = if (isTacticalEquipment) {
            TacticalItemEffectParser.parse(document, weaponParams["效果"].orEmpty())
        } else ""

        // 重焰等页面：基础伤害/部位倍率仅存在于渲染的系数表中，模板参数缺失时回填
        val tables = sections.tables()
        val coefficients = parseDamageCoefficientsFromHtml(tables)
        val mobileCoefficients = parseDamageCoefficientsFromHtml(tables, mobile = true)
        val mobileValues = listOf("基础伤害", "头部倍率", "上肢倍率", "下肢倍率").map { key ->
            allDamageParams("${key}移动端") ?: allDamageParams("移动端$key")
        }

        val published = WeaponPublishedSections(sections)
        val renderedImage = renderedWeaponImageUrl(document)
        val originalImage = originalWeaponHeroUrl(renderedImage)
        val upgrades = source.section(WeaponPublishedSections.augmentationTitle).wikiTemplates("弦能增幅网络3/武器")
            .asSequence().map(WikiTemplate::namedParameters)
        val detail = WeaponDetail(
            name = name,
            user = user,
            type = weaponParams["类型"] ?: weaponParams["武器种类"] ?: "",
            obtainMethod = weaponParams["获得方式"] ?: weaponParams["获取方式"] ?: "",
            description = cleanDesc,
            fireRate = WeaponStat.FIRE_RATE.read(weaponParams),
            mobileFireRate = WeaponStat.MOBILE_FIRE_RATE.read(weaponParams),
            aimSpeed = WeaponStat.AIM_SPEED.read(weaponParams),
            spreadControl = WeaponStat.SPREAD_CONTROL.read(weaponParams),
            mobileSpreadControl = WeaponStat.MOBILE_SPREAD_CONTROL.read(weaponParams),
            recoilControl = WeaponStat.RECOIL_CONTROL.read(weaponParams),
            mobileRecoilControl = WeaponStat.MOBILE_RECOIL_CONTROL.read(weaponParams),
            reloadSpeed = WeaponStat.RELOAD_SPEED.read(weaponParams),
            mobileReloadSpeed = WeaponStat.MOBILE_RELOAD_SPEED.read(weaponParams),
            moveSpeedChange = WeaponStat.MOVE_SPEED_CHANGE.read(weaponParams),
            mobileMoveSpeedChange = WeaponStat.MOBILE_MOVE_SPEED_CHANGE.read(weaponParams),
            stringDamage = WeaponStat.STRING_DAMAGE.read(weaponParams),
            maxAmmo = WeaponStat.MAX_AMMO.read(weaponParams),
            magCapacity = WeaponStat.MAG_CAPACITY.read(weaponParams),
            mobileMagCapacity = WeaponStat.MOBILE_MAG_CAPACITY.read(weaponParams),
            secondaryAttack = WeaponStat.SECONDARY_ATTACK.read(weaponParams),
            fireMode = weaponParams["开火模式"] ?: "",
            magnification = WeaponStat.MAGNIFICATION.read(weaponParams),
            damageTable = damageTable,
            baseDamage = allDamageParams("基础伤害") ?: coefficients?.baseDamage ?: "",
            headMultiplier = allDamageParams("头部倍率") ?: coefficients?.head ?: "",
            upperMultiplier = allDamageParams("上肢倍率") ?: coefficients?.upper ?: "",
            lowerMultiplier = allDamageParams("下肢倍率") ?: coefficients?.lower ?: "",
            imageUrl = originalImage,
            imageThumbnailUrl = renderedImage?.takeUnless { it == originalImage },
            subPages = subPages,
            cooldowns = cooldowns,
            itemEffect = itemEffect,
            performanceData = performanceData,
            detailWarning = detailWarning,
            mechanics = WeaponSupplementaryDataParser.mechanics(sections),
            diagrams = published.diagrams(),
            augmentations = published.augmentations(upgrades),
            extraction = WeaponExtractionParser.parse(name, source, sections, hasOnlyWikitext),
            artworkGallery = parseWeaponArtworkGallery(name, sections),
            extraStats = buildMap {
                for (stat in WeaponStat.entries) {
                    if (stat.detailValue != null) continue
                    val value = stat.read(weaponParams)
                    if (value.isNotBlank()) put(stat.label, value)
                }
            },
            damageDescription = TacticalItemEffectParser.parse("", weaponParams["伤害说明"].orEmpty()),
            mobileDamageCoefficients = if (mobileValues.any { !it.isNullOrBlank() } || mobileCoefficients != null) {
                WeaponDamageCoefficients(
                    mobileValues[0] ?: mobileCoefficients?.baseDamage.orEmpty(),
                    mobileValues[1] ?: mobileCoefficients?.head.orEmpty(),
                    mobileValues[2] ?: mobileCoefficients?.upper.orEmpty(),
                    mobileValues[3] ?: mobileCoefficients?.lower.orEmpty()
                )
            } else null
        )
        val primary = matchedTemplate == "武器" && !isTacticalEquipment
        return ParsedWeaponDetail(
            detail = detail,
            imageFiles = if (originalImage == null) weaponImageFiles(detail, primary, weaponParams["武器图片"]) else emptyList(),
            needsCooldown = isTacticalEquipment && cooldowns.isEmpty()
        )
    }

    private val spoiler = Regex("""\{\{黑幕\|([^}]*)\}\}""")
    private val infoTooltip = Regex("""\{\{#info:[^}]*\}\}""")
    private val lineBreak = Regex("""<br\s*/?>\s*""")
    private val htmlTag = Regex("<[^>]+>")
    private val extraLineBreaks = Regex("""\n{3,}""")

    private fun cleanDescription(raw: String): String = raw
        .replace(spoiler, "$1")
        .replace(infoTooltip, "")
        .replace(lineBreak, "\n")
        .replace(htmlTag, "")
        .replace(extraLineBreaks, "\n\n")
        .trim()

    private suspend fun resolveWeaponImageUrl(
        fileNames: List<String>,
        forceRefresh: Boolean,
        ticket: OfflineCache.WriteTicket
    ): OfflineCache.CacheResult? {
        // Keep the original per-file disk keys for source-only caches; at most one lookup on a disk miss.
        var batch: ImageUrlBatch? = null
        for (fileName in fileNames) {
            val image = OfflineCache.fetchWithCache(
                type = OfflineCache.Type.WEAPON_DETAIL,
                key = "image_$fileName",
                forceRefresh = forceRefresh,
                validatePayload = { originalWeaponImageUrl(it) != null }
            ) {
                val images = batch ?: WikiEngine.readImageUrls(fileNames, forceRefresh).also { batch = it }
                // Later aliases may start after a cache clear while still carrying a pre-clear batch.
                var url: String? = null
                OfflineCache.publishIfCurrent(ticket) { url = originalWeaponImageUrl(images.urls[fileName]) }
                url
            }
            if (image != null) return image
        }
        return null
    }

    private fun weaponImageFiles(detail: WeaponDetail, primary: Boolean, explicit: String?): List<String> = buildList {
        explicit?.removePrefix("文件:")?.removePrefix("File:")?.trim()?.takeIf(String::isNotBlank)?.let(::add)
        val suffix = "${detail.name}-weapon.png"
        val prefix = "武器-${detail.name}.png"
        if (primary) {
            add(suffix)
            add(prefix)
            // The catalog only uses the legacy character alias for a weapon with one confirmed user.
            detail.users.singleOrNull()?.let { add("$it-weapon.png") }
        } else {
            add(prefix)
            add(suffix)
        }
    }.distinct()

    /** Wiki 将"武器伤害"章节改名为"武器详细数据"，两个标题都要能定位。 */
    private val damageSectionHeadings = setOf("武器伤害", "武器详细数据")
    private val distanceLabel = Regex("""\d+米""")

    private fun parseMeleeDamageParams(params: Map<String, String>): List<DamageRow> = buildList {
        fun addValue(key: String, label: String) {
            val raw = params[key]?.takeIf { it.isNotBlank() } ?: return
            val value = TacticalItemEffectParser.parse("", raw)
            if (value.isNotBlank()) add(DamageRow(label, value, "", ""))
        }
        val damageGroups = listOf(
            "" to "伤害·3D状态的敌方角色",
            "弦化" to "伤害·弦化状态的敌方角色",
            "移动端" to "伤害（移动端）·3D状态的敌方角色",
            "移动端弦化" to "伤害（移动端）·弦化状态的敌方角色"
        )
        for ((prefix, label) in damageGroups) {
            for (action in listOf("轻击", "冲刺攻击", "重击")) {
                addValue(prefix + action, "$label·$action")
            }
        }
        val attributes = listOf(
            "攻击距离" to "攻击距离",
            "攻击判定" to "攻击判定范围",
            "冲刺判定" to "冲刺攻击触发判定范围",
            "部位倍率" to "部位伤害倍率"
        )
        for ((key, label) in attributes) {
            addValue(key, label)
        }
    }

    private fun parseWeaponDamageFromHtml(sections: WeaponArticleSections, isMelee: Boolean): List<DamageRow> {
        val normal = sections.regularHeadings(damageSectionHeadings)
        val sectionStart = if (normal != null) {
            damageSectionHeadings.firstNotNullOfOrNull { title ->
                normal.firstOrNull { WeaponArticleSections.headingTitle(it) == title }
            } ?: return emptyList()
        } else {
            val document = sections.document
            val headline = damageSectionHeadings.firstNotNullOfOrNull { document.getElementById(it) }
                ?: document.select("span.mw-headline").firstOrNull { it.text().trim() in damageSectionHeadings }?.parent()
                ?: return emptyList()
            headline.parent()?.takeIf { it.htmlHeadingLevel() != null } ?: headline
        }

        return sections.content(sectionStart).flatMap { element ->
            when {
                element.tagName() == "table" && element.hasClass("klbqtable") -> parseDamageTable(element, isMelee)
                // 章节内的补充说明段落（如重焰的「补充：射速为200发/分钟。」）
                element.tagName() == "p" -> element.text().trim()
                    .takeIf { it.startsWith("补充：") }
                    ?.removePrefix("补充：")?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { listOf(DamageRow("补充", it, "", "")) }
                    ?: emptyList()
                else -> emptyList()
            }
        }.toList()
    }

    /**
     * 从「武器部位伤害系数」表提取基础伤害与部位倍率（重焰等副武器页面：
     * 模板不带这些参数，仅存在于渲染的系数表中）。按 mobile 分别读取 PC/移动端，不能交叉回填。
     */
    private fun parseDamageCoefficientsFromHtml(tables: List<Element>, mobile: Boolean = false): WeaponDamageCoefficients? {
        val table = tables.firstOrNull { t ->
            val title = t.selectFirst("tr")?.text().orEmpty()
            title.contains("武器部位伤害系数") && title.contains("移动端") == mobile
        } ?: return null

        var base = ""
        var head = ""
        var upper = ""
        var lower = ""
        table.select("tr").forEach { row ->
            val cells = row.select("> th, > td").map { it.text().trim() }
            var i = 0
            while (i + 1 < cells.size) {
                when (cells[i]) {
                    "基础伤害" -> base = cells[i + 1]
                    "头部" -> head = cells[i + 1]
                    "上肢" -> upper = cells[i + 1]
                    "下肢" -> lower = cells[i + 1]
                }
                i += 2
            }
        }
        if (base.isBlank() && head.isBlank()) return null
        return WeaponDamageCoefficients(base, head, upper, lower)
    }

    private fun parseDamageTable(table: Element, isMelee: Boolean): List<DamageRow> {
        val caption = table.selectFirst("caption")?.text()?.trim().orEmpty()
        // 重焰等副武器页面的"武器部位伤害系数"表是倍率说明，不是伤害值，整体排除
        if (table.text().contains("武器部位伤害系数")) return emptyList()
        val rows = table.select("tr")

        if (rows.isEmpty()) {
            return caption
                .takeIf { it.startsWith("补充：") }
                ?.removePrefix("补充：")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let { listOf(DamageRow("补充", it, "", "")) }
                ?: emptyList()
        }

        // 转置表（重焰等）：首行为距离列（10米/15米/20米），后续行首为部位名。
        // wiki 源码用 "|  | 10米 || 15米" 语法，距离列渲染为 td 而非 th
        val transposedHeader = rows.firstOrNull()?.select("> th, > td") ?: emptyList()
        if (transposedHeader.count { distanceLabel.matches(it.text().trim()) } >= 2) {
            return parseTransposedDamageTable(table)
        }

        val hasDistanceHeader = rows.any { row ->
            row.select("th").any { cell -> distanceLabel.matches(cell.text().trim()) }
        }

        return if (hasDistanceHeader) {
            parseDistanceDamageTable(table, caption)
        } else {
            parseSimpleDamageTable(table, caption, isMelee)
        }
    }

    /**
     * 转置伤害表（重焰等副武器）：
     * ```
     * |      | 10米 | 15米 | 20米 |
     * | 头部 | 85   | 49   | 36   |
     * | 上身 | 85   | 49   | 36   |
     * ```
     * 列为距离、行为部位，且部位名用"上身/下身"而非"上肢/下肢"。
     */
    private fun parseTransposedDamageTable(table: Element): List<DamageRow> {
        val rows = table.select("tr")
        if (rows.isEmpty()) return emptyList()

        val distances = (rows.firstOrNull() ?: return emptyList())
            .select("> th, > td")
            .map { it.text().trim() }
            .filter(distanceLabel::matches)
        if (distances.isEmpty()) return emptyList()

        val valuesByPart = mutableMapOf<String, List<String>>()
        rows.drop(1).forEach { row ->
            val cells = row.select("> th, > td")
            if (cells.size < 2) return@forEach
            val part = normalizeBodyPart(cells.firstOrNull()?.text()?.trim().orEmpty())
            if (part.isBlank()) return@forEach
            valuesByPart[part] = cells.drop(1).map { it.text().trim() }
        }

        val headValues = valuesByPart["头部"]
        val upperValues = valuesByPart["上肢"]
        val lowerValues = valuesByPart["下肢"]
        if (headValues == null && upperValues == null && lowerValues == null) return emptyList()

        return distances.mapIndexed { index, distance ->
            DamageRow(
                distance = distance,
                head = headValues?.getOrNull(index).orEmpty().ifBlank { "-" },
                upper = upperValues?.getOrNull(index).orEmpty().ifBlank { "-" },
                lower = lowerValues?.getOrNull(index).orEmpty().ifBlank { "-" }
            )
        }
    }

    private fun normalizeBodyPart(raw: String): String = when (raw) {
        "上身" -> "上肢"
        "下身" -> "下肢"
        else -> raw
    }

    private fun parseDistanceDamageTable(table: Element, caption: String): List<DamageRow> {
        val isMobile = caption.contains("移动端")
        val prefix = if (isMobile) "移动端·" else ""

        return table.select("tr").mapNotNull { row ->
            val header = row.selectFirst("th")?.text()?.trim().orEmpty()
            val valueCells = row.select("td")
            if (!distanceLabel.matches(header) || valueCells.isEmpty()) return@mapNotNull null

            if (valueCells.size == 1) {
                // 移动端单值表（重焰等）：| 10米 | 85 —— 全弹丸总伤
                DamageRow(distance = "$prefix$header", head = valueCells[0].text().trim(), upper = "", lower = "")
            } else {
                DamageRow(
                    distance = "$prefix$header",
                    head = valueCells.getOrNull(0)?.text()?.trim().orEmpty(),
                    upper = valueCells.getOrNull(1)?.text()?.trim().orEmpty(),
                    lower = valueCells.getOrNull(2)?.text()?.trim().orEmpty()
                )
            }
        }
    }

    private fun parseSimpleDamageTable(table: Element, caption: String, isMelee: Boolean): List<DamageRow> {
        val tablePrefix = caption
            .removePrefix("射击目标为靶场人形靶")
            .trim()
            .ifBlank { caption }

        val parsedRows = table.select("tr").flatMap { row ->
            val cells = row.select("> th, > td")
            if (cells.size < 2) return@flatMap emptyList()

            val header = cells.firstOrNull()?.text()?.trim().orEmpty()
            val valueCell = cells.drop(1).firstOrNull() ?: return@flatMap emptyList()
            if (header.isBlank()) return@flatMap emptyList()

            when {
                // 近战武器 / 特殊副武器嵌套列表结构
                valueCell.select("> dl > dt").isNotEmpty() && valueCell.select("> ul > li").isNotEmpty() -> {
                    val expandedRows = mutableListOf<DamageRow>()
                    var currentGroup = ""

                    valueCell.children().forEach { child ->
                        when {
                            child.tagName().equals("dl", ignoreCase = true) -> {
                                currentGroup = child.selectFirst("dt")
                                    ?.text()
                                    ?.trim()
                                    ?.removeSuffix("：")
                                    .orEmpty()
                            }

                            child.tagName().equals("ul", ignoreCase = true) -> {
                                child.select("> li")
                                    .map { it.text().trim() }
                                    .filter { it.isNotBlank() }
                                    .forEach { itemText ->
                                        val parts = itemText.split('：', ':', limit = 2)
                                        val actionName = parts.getOrNull(0)?.trim().orEmpty()
                                        val damageValue = parts.getOrNull(1)?.trim().orEmpty()
                                        val rowLabel = buildString {
                                            append(header)
                                            if (currentGroup.isNotBlank()) append("·").append(currentGroup)
                                            if (actionName.isNotBlank()) append("·").append(actionName)
                                        }
                                        // An explicit empty action is a source fallback gap; old undelimited items are values.
                                        val rowValue = if (isMelee && parts.size == 2) {
                                            damageValue
                                        } else {
                                            damageValue.ifBlank { itemText }
                                        }
                                        if (rowLabel.isNotBlank() && rowValue.isNotBlank()) {
                                            expandedRows += DamageRow(rowLabel, rowValue, "", "")
                                        }
                                    }
                            }
                        }
                    }

                    expandedRows
                }

                else -> {
                    val text = valueCell.text().trim()
                    if (text.isBlank()) {
                        emptyList()
                    } else {
                        val label = buildString {
                            if (tablePrefix.isNotBlank()) append(tablePrefix).append("·")
                            append(header)
                        }
                        listOf(DamageRow(label, text, "", ""))
                    }
                }
            }
        }

        if (parsedRows.isNotEmpty()) return parsedRows

        return caption
            .takeIf { it.startsWith("补充：") }
            ?.removePrefix("补充：")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { listOf(DamageRow("补充", it, "", "")) }
            ?: emptyList()
    }

    /**
     * 从「战术道具冷却时间表」页面获取指定道具的冷却时间。
     * @return 模式名→冷却秒数 的映射，如 {"极限推进模式" to 40, "弦区争夺模式" to 60}
     */
    private suspend fun fetchCooldowns(weaponName: String, forceRefresh: Boolean): ApiResult.Success<Map<String, Int>>? {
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

    /**
     * 解析冷却时间表 HTML，提取指定道具在各模式下的冷却时间。
     */
    private fun parseCooldownTable(document: Document, weaponName: String): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        document.select("table.klbqtable").forEach { table ->
            val modeName = table.selectFirst("caption")?.text()?.trim().orEmpty()
            if (modeName.isBlank()) return@forEach

            table.select("tr").drop(1).forEach { row ->
                val cells = row.select("> th, > td")
                    .map { it.text().trim() }
                    .filter { it.isNotBlank() }
                if (cells.size >= 2 && cells[0] == weaponName) {
                    cells[1].toIntOrNull()?.let { result[modeName] = it }
                }
            }
        }
        return result
    }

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
