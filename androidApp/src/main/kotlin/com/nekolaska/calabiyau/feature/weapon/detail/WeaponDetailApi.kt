package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.KeyedCachedWikiApi
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiArticleSnapshot
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiTemplate
import com.nekolaska.calabiyau.core.wiki.htmlHeadingLevel
import com.nekolaska.calabiyau.core.wiki.wikiNamedArguments
import com.nekolaska.calabiyau.core.wiki.wikiTemplates
import com.nekolaska.calabiyau.core.wiki.withoutWikiComments
import com.nekolaska.calabiyau.feature.weapon.detail.parser.TacticalItemEffectParser
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponPublishedSections
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponSupplementaryDataParser
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponAugmentMode
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDiagram
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataSection
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients
import data.ApiResult
import data.ErrorKind
import data.SharedJson
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import util.buildParseUrl
import util.buildWikiUrl
import util.wikiPathEncode

/**
 * 武器详情 API（Android）。
 *
 * 通过 MediaWiki parse API 获取武器页面的 wikitext，
 * 解析 `{{武器|...}}` 和 `{{武器伤害|...}}` 模板参数。
 */
object WeaponDetailApi {

    private const val API = "https://wiki.biligame.com/klbq/api.php"
    private val reader = WeaponDetailReader(::load)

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
        val mobileMoveSpeedChange: String = ""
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
    ): ApiResult<WeaponDetail> = reader.fetch(weaponName, forceRefresh)

    private suspend fun load(weaponName: String, forceRefresh: Boolean): ApiResult<WeaponDetail> =
        withContext(Dispatchers.IO) {
            try {
                val article = readDetailArticle(weaponName, forceRefresh)
                    ?: return@withContext ApiResult.Error(
                        "请求失败，且无离线缓存",
                        kind = ErrorKind.NETWORK
                    )
                val parsed = article.value

                // Current tactical pages embed the cooldown table. Only older payloads need
                // the secondary request; pure parsing itself must never fetch the network.
                val image = resolveWeaponImageUrl(parsed.imageFiles, forceRefresh)
                val cooldown = if (parsed.needsCooldown) fetchCooldowns(weaponName, forceRefresh) else null
                val detail = parsed.detail.copy(
                    imageUrl = image?.payload,
                    cooldowns = cooldown?.value ?: parsed.detail.cooldowns
                )

                ApiResult.Success(
                    detail,
                    isOffline = article.isFromCache || image?.isFromCache == true || cooldown?.isOffline == true,
                    cacheAgeMs = maxOf(article.ageMs, image?.ageMs ?: 0L, cooldown?.cacheAgeMs ?: 0L)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnusableWikiHtml) {
                ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            } catch (e: Exception) {
                ApiResult.Error("获取武器详情失败: ${e.message}", kind = e.toErrorKind())
            }
        }

    internal suspend fun readDetailArticle(
        name: String,
        forceRefresh: Boolean,
        load: WikiArticleLoader = WikiParseSource::loadArticle
    ): WikiArticleSnapshot<ParsedWeaponDetail>? {
        val request = WikiArticleRequest(
            page = name, type = OfflineCache.Type.WEAPON_DETAIL, key = name,
            force = forceRefresh, cacheOnly = false
        )
        return WikiParseSource.readArticle(request, load) { wikitext, html ->
            val visible = wikitext?.withoutWikiComments() ?: return@readArticle null
            parseVisibleWeaponWikitext(name, visible, isTactical = false, renderedHtml = html.orEmpty())
        }
    }

    internal fun parseWeaponWikitext(
        name: String,
        wikitext: String,
        isTactical: Boolean = false,
        renderedHtml: String = "",
        resolvedImageUrl: String? = null
    ): WeaponDetail? = parseVisibleWeaponWikitext(name, wikitext.withoutWikiComments(), isTactical, renderedHtml)
        ?.detail?.copy(imageUrl = resolvedImageUrl)

    internal data class ParsedWeaponDetail(
        val detail: WeaponDetail,
        val imageFiles: List<String>,
        val needsCooldown: Boolean
    )

    private fun parseVisibleWeaponWikitext(
        name: String,
        visible: String,
        isTactical: Boolean,
        renderedHtml: String
    ): ParsedWeaponDetail? {
        val templates = visible.wikiTemplates().groupBy { it.name }
        val templateNames = listOf("武器-近战武器", "武器-副武器", "武器-战术道具", "武器")
        val main = templateNames.firstNotNullOfOrNull { templates[it]?.firstOrNull() } ?: return null
        val matchedTemplate = main.name
        val weaponParams = main.namedParameters()
        if (weaponParams.isEmpty()) return null

        // 判断是否为战术道具
        val isTacticalEquipment = isTactical || matchedTemplate == "武器-战术道具" ||
            (weaponParams["类型"] ?: weaponParams["武器种类"]) == "战术道具"

        // If both sections exist, keep the legacy damage template first. The main template fills blanks.
        val damage = templates["武器伤害"]?.firstOrNull() ?: templates["武器详细数据"]?.firstOrNull()
        val damageParams = damage?.namedParameters().orEmpty()
        val allDamageParams: (String) -> String? = { key ->
            damageParams[key]?.takeIf { it.isNotBlank() } ?: weaponParams[key]?.takeIf { it.isNotBlank() }
        }

        val document = Jsoup.parse(renderedHtml)
        val damageTable = readDamageRows(document, matchedTemplate, weaponParams, damageParams.isNotEmpty(), allDamageParams)
        val subPages = templates["页顶导航"]?.firstOrNull()?.arguments?.wikiNamedArguments()?.mapNotNull { (pageTitle, displayName) ->
            displayName.takeIf { it.isNotBlank() }?.let {
                SubPage(pageTitle, it, "https://wiki.biligame.com/klbq/${pageTitle.wikiPathEncode()}")
            }
        }.orEmpty()
        return assembleWeaponDetail(name, visible, matchedTemplate, weaponParams, damageParams, allDamageParams, subPages,
            damageTable, document, renderedHtml.isBlank(), isTacticalEquipment)
    }

    private fun readDamageRows(
        document: Document,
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
        val htmlDamages = parseWeaponDamageFromHtml(document, isMelee)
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
        visible: String,
        matchedTemplate: String,
        weaponParams: Map<String, String>,
        damageParams: Map<String, String>,
        allDamageParams: (String) -> String?,
        subPages: List<SubPage>,
        damageTable: List<DamageRow>,
        document: Document,
        hasOnlyWikitext: Boolean,
        isTacticalEquipment: Boolean
    ): ParsedWeaponDetail {
        val user = weaponParams["使用者"] ?: ""

        // 清理 description 中的 wiki 标记
        val rawDesc = weaponParams["介绍"] ?: weaponParams["武器介绍"] ?: ""
        val cleanDesc = cleanDescription(rawDesc)

        val cooldowns = if (isTacticalEquipment) parseCooldownTable(document, name) else emptyMap()
        val itemEffect = if (isTacticalEquipment) {
            TacticalItemEffectParser.parse(document, weaponParams["效果"].orEmpty())
        } else ""

        // 重焰等页面：基础伤害/部位倍率仅存在于渲染的系数表中，模板参数缺失时回填
        val coefficients = parseDamageCoefficientsFromHtml(document)
        val mobileCoefficients = parseDamageCoefficientsFromHtml(document, mobile = true)
        val mobileValues = listOf("基础伤害", "头部倍率", "上肢倍率", "下肢倍率").map { key ->
            allDamageParams("${key}移动端") ?: allDamageParams("移动端$key")
        }

        val published = WeaponPublishedSections(document)
        val upgrades = WeaponPublishedSections.augmentationSource(visible).wikiTemplates("弦能增幅网络3/武器")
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
            imageUrl = null,
            subPages = subPages,
            cooldowns = cooldowns,
            itemEffect = itemEffect,
            performanceData = WeaponSupplementaryDataParser.performance(document, damageParams, hasOnlyWikitext),
            mechanics = WeaponSupplementaryDataParser.mechanics(document),
            diagrams = published.diagrams(),
            augmentations = published.augmentations(upgrades),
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
        return ParsedWeaponDetail(detail, weaponImageFiles(name, matchedTemplate, weaponParams["武器图片"]),
            isTacticalEquipment && cooldowns.isEmpty())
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
        forceRefresh: Boolean
    ): OfflineCache.CacheResult? {
        // 依次尝试候选文件名（不同页面时代的命名格式不同），命中即返回
        for (fileName in fileNames) {
            val cacheResult = OfflineCache.fetchWithCache(
                type = OfflineCache.Type.WEAPON_DETAIL,
                key = "image_$fileName",
                forceRefresh = forceRefresh
            ) { fetchImageUrl(fileName) }
            if (!cacheResult?.payload.isNullOrBlank()) return cacheResult
        }
        return null
    }

    /**
     * 候选文件名：显式"武器图片"参数优先；否则按模板类型合成。
     * 2026-09 起副武器/近战/战术道具图库采用「武器-<名>.png」前缀格式，
     * 主武器仍为「<名>-weapon.png」；两种格式互为回退候选。
     */
    private fun weaponImageFiles(name: String, template: String, explicit: String?): List<String> = when {
        !explicit.isNullOrBlank() -> listOf(explicit)
        template == "武器" -> listOf("$name-weapon.png", "武器-$name.png")
        else -> listOf("武器-$name.png", "$name-weapon.png")
    }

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

    private fun parseWeaponDamageFromHtml(document: Document, isMelee: Boolean): List<DamageRow> {
        val headline = damageSectionHeadings.firstNotNullOfOrNull { document.getElementById(it) }
            ?: document.select("span.mw-headline").firstOrNull { it.text().trim() in damageSectionHeadings }?.parent()
            ?: return emptyList()
        val sectionStart = headline.parent()?.takeIf { it.htmlHeadingLevel() != null } ?: headline
        val sectionElements = generateSequence(sectionStart.nextElementSibling()) { it.nextElementSibling() }
            .takeWhile { it.htmlHeadingLevel() == null }
            .toList()

        return sectionElements.flatMap { element ->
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
        }
    }

    /**
     * 从「武器部位伤害系数」表提取基础伤害与部位倍率（重焰等副武器页面：
     * 模板不带这些参数，仅存在于渲染的系数表中）。按 mobile 分别读取 PC/移动端，不能交叉回填。
     */
    private fun parseDamageCoefficientsFromHtml(document: Document, mobile: Boolean = false): WeaponDamageCoefficients? {
        val table = document.select("table.klbqtable").firstOrNull { t ->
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

    /** 获取图片 URL */
    private suspend fun fetchImageUrl(fileName: String): String? {
        return try {
            val url = buildWikiUrl(API, "action" to "query", "titles" to "文件:$fileName", "prop" to "imageinfo", "iiprop" to "url", "redirects" to "1", "format" to "json")
            val body = WikiEngine.safeGet(url) ?: return null
            val json = SharedJson.parseToJsonElement(body).jsonObject
            json["query"]?.jsonObject?.get("pages")?.jsonObject?.values
                ?.firstOrNull()?.jsonObject?.get("imageinfo")
                ?.let { it as? JsonArray }
                ?.firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.content
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null }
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
    private val load: suspend (String, Boolean) -> ApiResult<WeaponDetailApi.WeaponDetail>,
    cacheName: String = "WeaponDetailApi"
) : KeyedCachedWikiApi<String, WeaponDetailApi.WeaponDetail>(cacheName) {
    override suspend fun fetchFromNetwork(key: String, forceRefresh: Boolean) = load(key, forceRefresh)
}
