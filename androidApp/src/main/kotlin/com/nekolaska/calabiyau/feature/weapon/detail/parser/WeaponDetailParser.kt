package com.nekolaska.calabiyau.feature.weapon.detail.parser

import com.nekolaska.calabiyau.core.wiki.WikiParseLogger
import com.nekolaska.calabiyau.core.wiki.WikiTemplate
import com.nekolaska.calabiyau.core.wiki.wikiNamedArguments
import com.nekolaska.calabiyau.core.wiki.wikiTemplates
import com.nekolaska.calabiyau.core.wiki.withoutWikiComments
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.ParsedWeaponDetail
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.SubPage
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponStat
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataSection
import com.nekolaska.calabiyau.feature.weapon.detail.originalWeaponHeroUrl
import com.nekolaska.calabiyau.feature.weapon.detail.renderedWeaponImageUrl
import org.jsoup.Jsoup
import util.wikiPathEncode

/** Pure article parsing. Completeness checking may reject a render, never mix two revisions. */
internal object WeaponDetailParser {
    fun parse(
        name: String,
        wikitext: String,
        isTactical: Boolean,
        renderedHtml: String,
        validateBody: Boolean = false
    ): ParsedWeaponDetail? {
        val visible = wikitext.withoutWikiComments()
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
        val detailed = templates["武器详细数据"]?.firstOrNull()
        val performanceParams = if (detailed != null && detailed !== damage)
            damageParams + detailed.namedParameters() else damageParams
        val body = readBody(name, source, performanceParams, renderedHtml, validateBody)
        val sections = body.sections
        val profile = WeaponDamageParser(weaponParams, damageParams)
            .parse(sections, melee = matchedTemplate == "武器-近战武器")
        val subPages = visible.wikiTemplates("页顶导航").firstOrNull()?.arguments?.wikiNamedArguments()?.mapNotNull { (pageTitle, displayName) ->
            displayName.takeIf { it.isNotBlank() }?.let {
                SubPage(pageTitle, it, "https://wiki.biligame.com/klbq/${pageTitle.wikiPathEncode()}")
            }
        }.orEmpty()
        val document = sections.document
        val user = weaponParams["使用者"] ?: ""

        // 清理 description 中的 wiki 标记
        val rawDesc = weaponParams["介绍"] ?: weaponParams["武器介绍"] ?: ""
        val cleanDesc = cleanDescription(rawDesc)

        val cooldowns = if (isTacticalEquipment) parseCooldownTable(document, name) else emptyMap()
        val itemEffect = if (isTacticalEquipment) {
            TacticalItemEffectParser.parse(document, weaponParams["效果"].orEmpty())
        } else ""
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
            damageTable = profile.rows,
            baseDamage = profile.pc.baseDamage,
            headMultiplier = profile.pc.head,
            upperMultiplier = profile.pc.upper,
            lowerMultiplier = profile.pc.lower,
            imageUrl = originalImage,
            imageThumbnailUrl = renderedImage?.takeUnless { it == originalImage },
            subPages = subPages,
            cooldowns = cooldowns,
            itemEffect = itemEffect,
            performanceData = body.performance,
            detailWarning = body.warning,
            mechanics = WeaponSupplementaryDataParser.mechanics(sections),
            diagrams = published.diagrams(),
            augmentations = published.augmentations(upgrades),
            extraction = WeaponExtractionParser.parse(name, source, sections, renderedHtml.isBlank()),
            artworkGallery = parseWeaponArtworkGallery(name, sections),
            extraStats = buildMap {
                for (stat in WeaponStat.entries) {
                    if (stat.detailValue != null) continue
                    val value = stat.read(weaponParams)
                    if (value.isNotBlank()) put(stat.label, value)
                }
            },
            damageDescription = TacticalItemEffectParser.parse("", weaponParams["伤害说明"].orEmpty()),
            mobileDamageCoefficients = profile.mobile
        )
        val primary = matchedTemplate == "武器" && !isTacticalEquipment
        return ParsedWeaponDetail(
            detail = detail,
            imageFiles = if (originalImage == null) weaponImageFiles(detail, primary, weaponParams["武器图片"]) else emptyList(),
            needsCooldown = isTacticalEquipment && cooldowns.isEmpty()
        )
    }

    private data class ReadableBody(
        val sections: WeaponArticleSections,
        val performance: List<WeaponDataSection>,
        val warning: String?
    )

    private fun readBody(
        name: String,
        source: WeaponSourceSections,
        performanceParams: Map<String, String>,
        renderedHtml: String,
        validateBody: Boolean
    ): ReadableBody {
        val sections = WeaponArticleSections(Jsoup.parse(renderedHtml))
        val hasOnlyWikitext = renderedHtml.isBlank()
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
        return ReadableBody(readableSections, if (issue == null) performance.sections else performance.sourceOnly, issue)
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
}
