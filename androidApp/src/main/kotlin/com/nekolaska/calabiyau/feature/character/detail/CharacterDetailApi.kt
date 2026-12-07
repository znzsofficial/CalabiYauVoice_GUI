package com.nekolaska.calabiyau.feature.character.detail

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.MemoryCacheRegistry
import com.nekolaska.calabiyau.core.cache.VersionedMemoryCache
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiArticleSnapshot
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.core.wiki.WikiTemplate
import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.core.wiki.fetchBatchImageUrls
import com.nekolaska.calabiyau.core.wiki.htmlHeadingLevel
import com.nekolaska.calabiyau.core.wiki.wikiTemplates
import com.nekolaska.calabiyau.core.wiki.withoutWikiComments
import data.ApiResult
import data.ErrorKind
import data.SharedJson
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.nekolaska.calabiyau.core.wiki.HtmlText
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URLDecoder
import util.buildWikiUrl
import util.wikiPathEncode

/**
 * 角色详情 API（Android）。
 *
 * 通过 MediaWiki parse API 获取角色页面的 wikitext，
 * 解析 `{{超弦体|...}}` 模板参数提取角色信息。
 */
object CharacterDetailApi {

    private const val API = "https://wiki.biligame.com/klbq/api.php"
    private const val WIKI_BASE = "https://wiki.biligame.com"
    private data class CachedDetail(val detail: CharacterDetail, val settings: Map<String, CharacterSettingInfo>)
    private val detailCache = VersionedMemoryCache<String, CachedDetail>()
    private val settingsApi = CharacterSettingsApi()

    init {
        MemoryCacheRegistry.register("CharacterDetailApi") {
            detailCache.clear()
        }
    }

    /** 角色详情信息 */
    data class CharacterDetail(
        val name: String,
        val englishName: String,
        val japaneseName: String,
        val gender: String,
        val role: String,
        val faction: String,
        val summary: String,
        val identity: String,
        val activeArea: String,
        val height: String,
        val weight: String,
        val birthday: String,
        val age: String,
        val cnVoiceActor: String,
        val jpVoiceActor: String,
        val weaponName: String,
        val weaponType: String,
        val weaponIntro: String,
        val traits: String,
        val hobbies: String,
        val diet: String,
        val quote: String,
        val description: String,
        val observerQuote: String,
        val avatarUrl: String?,
        val portraitUrl: String? = null,
        val subPages: List<SubPage>,
        val skills: List<SkillInfo>,
        val augmentationModes: List<AugmentationMode>,
        val stories: List<StoryEntry>,
        val positionName: String = role,
        val positionDuty: String = "",
        val settingSummary: String = "",
        val settingObserverQuote: String = "",
        val lifeInfo: List<InfoPair> = emptyList(),
        val relations: List<InfoPair> = emptyList(),
        val updateHistory: List<UpdateEntry> = emptyList(),
        val settingLoadError: String? = null,
        val isSuperstring: Boolean = false,
        val crystalDossier: CrystalDossier? = null
    )

    data class InfoPair(
        val label: String,
        val value: String
    )

    data class CrystalDossier(
        val id: String?,
        val zodiac: String?,
        val combatValues: List<InfoPair>,
        val cnVoiceActorUrl: String?,
        val jpVoiceActorUrl: String?
    )

    /** 更新改动历史条目 */
    data class UpdateEntry(
        val date: String,
        val changes: List<String>
    )

    data class SubPage(
        val title: String,
        val displayName: String,
        val wikiUrl: String
    )

    /** 技能信息 */
    data class SkillInfo(
        val slot: String,
        val name: String,
        val description: String,
        val videoUrl: String?,
        val iconUrl: String? = null,
        val valueGroups: List<SkillValueGroup> = emptyList()
    )

    data class SkillValueGroup(
        val mode: String,
        val values: List<InfoPair>
    )

    data class AugmentationMode(
        val mode: String,
        val entries: List<AugmentationEntry>
    )

    data class AugmentationEntry(
        val group: String,
        val option: String,
        val value: String
    )

    /** 角色故事/相关剧情条目 */
    data class StoryEntry(
        val title: String,
        val imageFileName: String,
        val pageUrl: String,
        val imageUrl: String?,
        val section: String
    )


    /**
     * 获取角色详情。
     * @param characterName 角色名（如"米雪儿·李"）
     */
    suspend fun fetchCharacterDetail(
        characterName: String,
        forceRefresh: Boolean = false
    ): ApiResult<CharacterDetail> =
        withContext(Dispatchers.IO) {
            try {
                if (!forceRefresh) {
                    detailCache.get(characterName)?.takeIf { it.settings === settingsApi.currentSnapshot() }
                        ?.let { return@withContext ApiResult.Success(it.detail) }
                }
                val ticket = detailCache.begin(characterName)

                val article = readDetailArticle(characterName, forceRefresh)
                    ?: return@withContext ApiResult.Error(
                        "请求失败，且无离线缓存",
                        kind = ErrorKind.NETWORK
                    )
                val baseDetail = article.value

                val extras = settingsApi.fetch(forceRefresh = forceRefresh)
                val settingResult = extras as? ApiResult.Success

                val detail = baseDetail.copy(
                    avatarUrl = fetchAvatarUrl(characterName),
                    skills = run {
                        val numbers = mapOf("Q" to 1, "P" to 2, "X" to 3, "E" to 4)
                        val files = baseDetail.skills.map { "${characterName}技能${numbers[it.slot] ?: 1}.png" }
                        val urls = fetchImageUrls(files)
                        baseDetail.skills.mapIndexed { i, skill -> skill.copy(iconUrl = urls[files[i]]) }
                    },
                    stories = run {
                        val urls = fetchImageUrls(baseDetail.stories.map { it.imageFileName })
                        baseDetail.stories.map { it.copy(imageUrl = urls[it.imageFileName]) }
                    }
                )

                val finalDetail = mergeSettingsResult(detail, extras, settingsApi.currentSnapshot())
                val offline = article.isFromCache || settingResult?.isOffline == true
                currentCoroutineContext().ensureActive()
                if (!article.isFromCache) {
                    val cacheable = settingResult?.takeUnless { it.isOffline }?.let { CachedDetail(finalDetail, it.value) }
                    detailCache.publish(characterName, ticket, cacheable)
                }

                ApiResult.Success(
                    finalDetail,
                    isOffline = offline,
                    cacheAgeMs = maxOf(article.ageMs, settingResult?.cacheAgeMs ?: 0L)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnusableWikiHtml) {
                ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            } catch (e: Exception) {
                ApiResult.Error("获取角色详情失败: ${e.message}", kind = e.toErrorKind())
            }
        }

    internal suspend fun readDetailArticle(
        name: String,
        forceRefresh: Boolean,
        load: WikiArticleLoader = WikiParseSource::loadArticle
    ): WikiArticleSnapshot<CharacterDetail>? {
        val request = WikiArticleRequest(
            page = name, type = OfflineCache.Type.CHARACTER_DETAIL, key = name,
            force = forceRefresh, cacheOnly = false
        )
        return WikiParseSource.readArticle(request, load) { wikitext, html ->
            wikitext?.let { parseCharacterWikitext(name, it, html) }
        }
    }

    /**
     * 直接从各角色页面 `{{超弦体}}` / `{{晶源体}}` 表格模板中批量解析定位。
     * 不再依赖“超弦体定位”聚合页，避免聚合页结构变动导致所有角色定位串到同一类。
     */
    suspend fun fetchCharacterPositions(
        characterNames: Collection<String>,
        forceRefresh: Boolean = false
    ): Map<String, String> = withContext(Dispatchers.IO) {
        coroutineScope {
            characterNames
                .filter { it.isNotBlank() }
                .distinct()
                .map { characterName ->
                    async {
                        try {
                            readCharacterPosition(characterName, forceRefresh)?.let { characterName to it }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
                .awaitAll()
                .filterNotNull()
                .toMap()
        }
    }

    internal suspend fun readCharacterPosition(characterName: String, forceRefresh: Boolean,
        load: WikiArticleLoader = WikiParseSource::loadArticle): String? {
        val request = WikiArticleRequest(characterName, OfflineCache.Type.CHARACTER_DETAIL,
            "position_$characterName", forceRefresh, cacheOnly = false, prop = "wikitext")
        return WikiParseSource.readArticle(request, load) { wikitext, _ ->
            wikitext?.let(::parseCharacterPositionFromWikitext)
        }?.value
    }

    /** 从 `{{超弦体}}` 或 `{{晶源体}}` 及同修订的渲染正文解析详情。 */
    internal fun parseCharacterWikitext(name: String, wikitext: String, html: String? = null): CharacterDetail? {
        // 先尝试超弦体模板，再尝试晶源体模板
        val templates = wikitext.wikiTemplates()
        val template = templates.firstOrNull { it.name == "超弦体" }
            ?: templates.firstOrNull { it.name == "晶源体" } ?: return null
        val isCrystal = template.name == "晶源体"
        val params = template.namedParameters()
        val role = characterPosition(templates, if (isCrystal) null else params["定位"]).orEmpty()

        // 提取 {{页顶导航 ... }} 中的子页面
        val subPages = templates.firstOrNull { it.name == "页顶导航" }
            ?.namedParameters()?.let(::parseSubPages).orEmpty()

        val document = html?.takeIf(String::isNotBlank)?.let(Jsoup::parse)
        val skills = parseSkills(name, wikitext, isCrystal, document)
        val augmentationModes = readAugmentationModes(wikitext, document)
        val stories = parseStories(wikitext.withoutWikiComments())

        // 晶源体的声优字段是合并的 "声优"，需拆分中/日
        val voiceRaw = if (isCrystal) clean(params["声优"]) else ""
        val cnVoice: String
        val jpVoice: String
        if (isCrystal && voiceRaw.isNotEmpty()) {
            // 格式如 "中文：王美心\n日文：佐々木未来"
            cnVoice = voiceRaw.lineSequence()
                .firstOrNull { it.startsWith("中文") }?.substringAfter("：")?.trim() ?: voiceRaw
            jpVoice = voiceRaw.lineSequence()
                .firstOrNull { it.startsWith("日文") }?.substringAfter("：")?.trim() ?: ""
        } else {
            cnVoice = clean(params["中文声优"])
            jpVoice = clean(params["日文声优"])
        }

        val traitKey = if (isCrystal) "晶源体特性" else "超弦体特性"
        val fallbackTraitKey = if (isCrystal) "超弦体特性" else "晶源体特性"
        return CharacterDetail(
            name = name,
            englishName = clean(params["英文名"]),
            japaneseName = clean(params["日文名"]),
            gender = clean(params["性别"]),
            role = role,
            faction = if (isCrystal) "晶源体" else clean(params["阵营"]),
            summary = clean(params["角色简介"].takeUnless { it.isNullOrBlank() } ?: params["简介"]),
            identity = clean(params["身份"]),
            activeArea = clean(params["活动区域"]),
            height = clean(params["身高"]),
            weight = clean(params["体重"]),
            birthday = clean(params["生日"]),
            age = clean(params["年龄"]),
            cnVoiceActor = cnVoice,
            jpVoiceActor = jpVoice,
            weaponName = clean(params["武器名称"]),
            weaponType = clean(params["武器类型"]),
            weaponIntro = clean(params["武器介绍"]),
            traits = clean(params[traitKey].takeUnless { it.isNullOrBlank() } ?: params[fallbackTraitKey]),
            hobbies = clean(params["兴趣爱好"]),
            diet = clean(params["饮食习惯"]),
            quote = clean(params["个性语录"]),
            description = clean(params["简介"]),
            observerQuote = clean(params["观测语录"]),
            avatarUrl = null,
            portraitUrl = document?.let { parseFirstCostumePortraitUrl(name, it) },
            subPages = subPages,
            skills = skills,
            augmentationModes = augmentationModes,
            stories = stories,
            updateHistory = document?.let(::parseUpdateHistory).orEmpty(),
            isSuperstring = !isCrystal && role != "晶源体",
            crystalDossier = if (isCrystal) CrystalDossierParser.parse(params, document, cnVoice, jpVoice, ::clean) else null
        )
    }

    internal fun mergeSettingsResult(
        detail: CharacterDetail,
        result: ApiResult<Map<String, CharacterSettingInfo>>,
        knownSettings: Map<String, CharacterSettingInfo>?
    ): CharacterDetail {
        val settings = when (result) {
            is ApiResult.Success -> result.value
            is ApiResult.Error -> knownSettings.orEmpty()
        }
        val info = settings[CharacterSettingsParser.identity(detail.name)] ?: CharacterSettingInfo()
        return mergeExtraInfo(detail, info).copy(settingLoadError = (result as? ApiResult.Error)?.message)
    }

    internal fun mergeExtraInfo(
        detail: CharacterDetail,
        extraInfo: CharacterSettingInfo
    ): CharacterDetail {
        val mergedLifeInfo = extraInfo.lifeInfo.filterNot { extra ->
            val normalizedValue = normalizeText(extra.value)
            when (extra.label) {
                "生日" -> normalizedValue == normalizeText(detail.birthday)
                "年龄" -> normalizedValue == normalizeText(detail.age)
                "身高" -> normalizedValue == normalizeText(detail.height)
                "体重" -> normalizedValue == normalizeText(detail.weight)
                "活动区域" -> normalizedValue == normalizeText(detail.activeArea)
                "兴趣爱好" -> normalizedValue == normalizeText(detail.hobbies)
                "饮食习惯" -> normalizedValue == normalizeText(detail.diet)
                "个性语录" -> normalizedValue == normalizeText(detail.quote)
                else -> false
            }
        }

        val settingSummary = extraInfo.settingSummary
        val normalizedSummary = normalizeText(settingSummary)
        val repeatsSummary = normalizedSummary == normalizeText(detail.summary) ||
            normalizedSummary == normalizeText(detail.description)
        val settingQuote = extraInfo.settingObserverQuote.takeUnless {
            normalizeText(it) == normalizeText(detail.observerQuote)
        }.orEmpty()

        return detail.copy(
            settingSummary = if (repeatsSummary) "" else settingSummary,
            settingObserverQuote = settingQuote,
            lifeInfo = mergedLifeInfo,
            relations = extraInfo.relations
        )
    }

    internal fun parseCharacterPositionFromWikitext(wikitext: String): String? {
        val templates = wikitext.wikiTemplates()
        return characterPosition(templates, templates.firstOrNull { it.name == "超弦体" }?.namedParameters()?.get("定位"))
    }

    private fun characterPosition(templates: List<WikiTemplate>, position: String?): String? =
        clean(position).takeIf { it.isNotBlank() } ?: "晶源体".takeIf { templates.any { it.name == "晶源体" } }

    private val whitespace = Regex("""\s+""")

    private fun normalizeText(text: String): String {
        return text
            .replace(whitespace, "")
            .replace("：", ":")
            .trim()
    }

    private val spoiler = Regex("""\{\{黑幕\|([^}]*?)\}\}""")
    private val infoTooltip = Regex("""\{\{#info:[^}]*?\}\}""")
    private val lineBreak = Regex("""<br\s*/?>\n?""")
    private val bold = Regex("'''([^']*?)'''")
    private val italic = Regex("''([^']*?)''")
    private val labelledLink = Regex("""\[\[[^|\]]*?\|([^\]]*?)\]\]""")
    private val plainLink = Regex("""\[\[([^\]]*?)\]\]""")
    private val htmlTag = Regex("<[^>]+>")

    /** 清理 Wiki 标记 */
    private fun clean(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(spoiler, "$1")
            .replace(infoTooltip, "")
            .replace(lineBreak, "\n")
            .replace(bold, "$1")
            .replace(italic, "$1")
            .replace(labelledLink, "$1")
            .replace(plainLink, "$1")
            .replace(htmlTag, "")
            .trim()
    }

    // ────────────────────────────────────────
    //  技能解析
    // ────────────────────────────────────────

    private val SKILL_SLOTS = listOf(
        Triple(1, "Q", "主动技能"),
        Triple(2, "P", "被动技能"),
        Triple(3, "X", "终极技能"),
        Triple(4, "E", "战术技能")
    )

    private val skillVideoUrl = Regex("url=([^}]+)")
    private val skillMarker = Regex("""^__SKILL_IMAGE_(\d+)__$""")
    private val skillValueColor = Regex("""\{\{Color\|[^|}]*\|([^}]*?)\}\}""")

    private fun parseVideoUrl(raw: String?): String? = raw?.let { skillVideoUrl.find(it)?.groupValues?.get(1)?.trim() }

    private fun parseSkills(
        characterName: String,
        wikitext: String,
        isCrystal: Boolean,
        document: Document?
    ): List<SkillInfo> {
        var skills: List<SkillInfo>
        // 技能图片编号映射：超弦体 Q=1,P=2,X=3,E=4；晶源体 Q=1,X=3

        if (isCrystal) {
            val params = wikitext.wikiTemplates("晶源体技能").firstOrNull()?.namedParameters() ?: return emptyList()
            val result = mutableListOf<SkillInfo>()
            val active = clean(params["主动技能解析"])
            if (active.isNotBlank()) {
                val videoUrl = parseVideoUrl(params["主动技能视频演示"])
                result.add(SkillInfo(slot = "Q", name = "主动技能", description = active, videoUrl = videoUrl))
            }
            val ultimate = clean(params["终极技能解析"])
            if (ultimate.isNotBlank()) {
                val videoUrl = parseVideoUrl(params["终极技能视频演示"])
                result.add(SkillInfo(slot = "X", name = "终极技能", description = ultimate, videoUrl = videoUrl))
            }
            skills = result
        } else {
            val params = wikitext.wikiTemplates("角色技能").firstOrNull()?.namedParameters()
                ?: return document?.let { parseRenderedSkillFallback(characterName, it) }.orEmpty()
            skills = SKILL_SLOTS.mapNotNull { (num, slot, name) ->
                val desc = clean(params["技能${num}解析"])
                if (desc.isBlank()) return@mapNotNull null
                SkillInfo(
                    slot = slot,
                    name = name,
                    description = desc,
                    videoUrl = parseVideoUrl(params["技能${num}视频演示"]),
                    valueGroups = parseSkillValueGroups(params["技能${num}数值"])
                )
            }
            if (document != null) {
                if (skills.isEmpty()) return parseRenderedSkillFallback(characterName, document)
                val blocks = parseRenderedSkillBlocks(characterName, document)
                if (blocks.isNotEmpty()) {
                    skills = skills.map { skill ->
                        blocks[skill.slot]?.first()
                            ?.let { skill.copy(name = it) }
                            ?: skill
                    }
                }
            }
        }

        return skills
    }

    private fun parseRenderedSkillFallback(characterName: String, document: Document): List<SkillInfo> {
        val blocks = parseRenderedSkillBlocks(characterName, document)
        return SKILL_SLOTS.mapNotNull { (_, slot, _) ->
            val block = blocks[slot] ?: return@mapNotNull null
            SkillInfo(
                slot = slot,
                name = block.first(),
                description = block.drop(1).joinToString("\n"),
                videoUrl = null
            )
        }
    }

    private fun parseRenderedSkillBlocks(characterName: String, document: Document): Map<String, List<String>> {
        val headline = document.getElementById("角色技能")
            ?: document.select(".mw-headline").firstOrNull { it.text().trim() == "角色技能" }
            ?: return emptyMap()
        val sectionStart = headline.parent()?.takeIf { it.htmlHeadingLevel() != null } ?: headline
        val wrapper = Jsoup.parse("<div id='skill-section-wrapper'></div>")
        val container = wrapper.getElementById("skill-section-wrapper") ?: return emptyMap()
        generateSequence(sectionStart.nextElementSibling()) { it.nextElementSibling() }
            .takeWhile { it.htmlHeadingLevel() == null }
            .forEach { container.appendChild(it.clone()) }

        val ignoredLabels = setOf("技能描述", "技能视频演示", "技能解析", "技能数值")
        val slotLabels = SKILL_SLOTS.map { it.third }.toSet()
        val imageAltPattern = Regex("""^${Regex.escape(characterName)}技能(\d+)\.(?:png|jpg|jpeg|webp)$""", RegexOption.IGNORE_CASE)
        val chunks = mutableListOf<String>()
        collectRenderedSkillChunks(container, imageAltPattern, chunks)

        return SKILL_SLOTS.mapNotNull { (num, slot, _) ->
            val marker = "__SKILL_IMAGE_${num}__"
            val start = chunks.indexOf(marker)
            if (start == -1) return@mapNotNull null
            val end = chunks.withIndex()
                .drop(start + 1)
                .firstOrNull { skillMarker.matches(it.value) }
                ?.index ?: chunks.size
            val block = chunks.subList(start + 1, end)
                .filterNot { it in ignoredLabels || it in slotLabels }
                .filterNot { it.startsWith("文件:") }
                .takeIf { it.size >= 2 && isRenderedSkillDescriptionBlock(it) }
                ?: return@mapNotNull null
            slot to block
        }.toMap()
    }

    private fun collectRenderedSkillChunks(
        element: org.jsoup.nodes.Element,
        imageAltPattern: Regex,
        chunks: MutableList<String>
    ) {
        element.childNodes().forEach { node ->
            when (node) {
                is org.jsoup.nodes.Element -> {
                    if (node.tagName() == "img") {
                        imageAltPattern.matchEntire(node.attr("alt").trim())?.let { match ->
                            chunks += "__SKILL_IMAGE_${match.groupValues[1]}__"
                        }
                    }
                    collectRenderedSkillChunks(node, imageAltPattern, chunks)
                }

                is org.jsoup.nodes.TextNode -> {
                    node.text()
                        .collapseWikiWhitespace()
                        .trim()
                        .takeIf { it.isNotBlank() }
                        ?.let { chunks += it }
                }
            }
        }
    }

    private fun isRenderedSkillDescriptionBlock(block: List<String>): Boolean {
        val first = block.firstOrNull().orEmpty()
        val second = block.getOrNull(1).orEmpty()
        if (first.isBlank() || second.isBlank()) return false
        if (first.contains("/") || first.contains("-变化")) return false
        if (first.endsWith("模式") || first.endsWith("乱斗") || first.endsWith("冲突")) return false
        if (second in setOf("冷却时间", "点数需求", "触发阈值", "技能数值")) return false
        return true
    }

    private fun parseSkillValueGroups(raw: String?): List<SkillValueGroup> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.wikiTemplates("角色技能/数值").mapNotNull { template ->
            val params = template.namedParameters()
            val mode = clean(params["模式"]).ifBlank { "默认" }
            val values = params
                .filterKeys { it != "模式" }
                .mapNotNull { (key, value) ->
                    val cleaned = cleanSkillValue(value)
                    if (key.isBlank() || cleaned.isBlank()) null else InfoPair(key, cleaned)
                }
            values.takeIf { it.isNotEmpty() }?.let { SkillValueGroup(mode = mode, values = it) }
        }
    }

    private fun cleanSkillValue(raw: String): String {
        return clean(raw)
            .replace(skillValueColor, "$1")
            .trim()
    }

    /** 弦能增幅网络3 模板中的数值元数据参数，不是属性变化条目，不应出现在界面上。 */
    private val augmentationMetadataKeys = setOf("角色", "模式", "护甲值", "护甲值移动端", "移动速度")
    private val partTarget = Regex("""^Parts(\d+)Group(\d+)Change$""")
    private val skillTarget = Regex("""^(.+)Group(\d+)Change$""")
    private val partChange = Regex("""^Parts(\d+)组(\d+)属性变化$""")
    private val skillChange = Regex("""^(.+)组(\d+)属性变化$""")
    private val equivalentModes = Regex("弦能增幅网络((?:【[^】]+】[、，]?)+)完全一致")
    private val bracketedMode = Regex("【([^】]+)】")

    internal fun parseAugmentationModes(wikitext: String, html: String? = null): List<AugmentationMode> =
        readAugmentationModes(wikitext, html?.takeIf(String::isNotBlank)?.let(Jsoup::parse))

    private fun readAugmentationModes(wikitext: String, document: Document?): List<AugmentationMode> {
        val tabParams = wikitext.wikiTemplates("弦能增幅网络Tabs").firstOrNull()?.namedParameters() ?: return emptyList()
        val modeNames = tabParams.keys.map { clean(it) }
        val renderedLabels = document?.let { parseRenderedAugmentationLabels(it, modeNames) }.orEmpty()
        val explicitModes = tabParams.mapNotNull { (modeName, modeContent) ->
            val cleanModeName = clean(modeName)
            val entries = (modeContent.wikiTemplates("弦能增幅网络3").firstOrNull()?.namedParameters() ?: return@mapNotNull null)
                .filterKeys { it !in augmentationMetadataKeys }
                .mapNotNull { (key, value) ->
                    parseAugmentationEntry(key, value, renderedLabels["$cleanModeName|$key"])
                }
            if (entries.isEmpty()) null else AugmentationMode(
                mode = cleanModeName,
                entries = entries
            )
        }
        return explicitModes + parseEquivalentAugmentationModes(wikitext.withoutWikiComments(), explicitModes)
    }

    private fun parseRenderedAugmentationLabels(document: Document, modeNames: List<String>): Map<String, String> {
        val result = mutableMapOf<String, String>()
        val sortedModeNames = modeNames.sortedByDescending { it.length }
        document.select(".upgrade-row[data-target]").forEach { row ->
            val target = decodeHtmlTarget(row.attr("data-target"))
                .removePrefix("#mc_collapse-")
                .trim()
            val mode = sortedModeNames.firstOrNull { target.startsWith(it) } ?: return@forEach
            val suffix = target.removePrefix(mode)
            val key = partTarget.matchEntire(suffix)?.let { match ->
                "Parts${match.groupValues[1]}组${match.groupValues[2]}属性变化"
            } ?: skillTarget.matchEntire(suffix)?.let { match ->
                "${match.groupValues[1]}组${match.groupValues[2]}属性变化"
            } ?: return@forEach
            val label = row.selectFirst(".upgrade-text")?.let { HtmlText.clean(it.html()) }.orEmpty()
            if (label.isNotBlank()) {
                result["$mode|$key"] = label
            }
        }
        return result
    }

    private fun decodeHtmlTarget(target: String): String {
        return runCatching { URLDecoder.decode(target, Charsets.UTF_8.name()) }
            .getOrDefault(target)
    }

    private fun parseEquivalentAugmentationModes(
        wikitext: String,
        explicitModes: List<AugmentationMode>
    ): List<AugmentationMode> {
        if (explicitModes.isEmpty()) return emptyList()
        val existingModes = explicitModes.map { it.mode }.toSet()
        val additions = mutableListOf<AugmentationMode>()
        equivalentModes.findAll(wikitext).forEach { match ->
            val names = bracketedMode
                .findAll(match.groupValues[1])
                .map { it.groupValues[1] }
                .toList()
            val source = names.firstNotNullOfOrNull { mode -> explicitModes.firstOrNull { it.mode == mode } }
                ?: return@forEach
            names.filter { it !in existingModes && additions.none { added -> added.mode == it } }
                .forEach { mode -> additions += source.copy(mode = mode) }
        }
        return additions
    }

    private fun parseAugmentationEntry(key: String, rawValue: String, renderedLabel: String? = null): AugmentationEntry? {
        val value = cleanSkillValue(rawValue)
        if (value.isBlank()) return null

        val partsMatch = partChange.matchEntire(key)
        if (partsMatch != null) {
            return AugmentationEntry(
                group = augmentationPartLabel(partsMatch.groupValues[1]),
                option = renderedLabel?.takeIf { it.isNotBlank() } ?: augmentationValueTitle(value),
                value = value
            )
        }

        val skillMatch = skillChange.matchEntire(key)
        if (skillMatch != null) {
            return AugmentationEntry(
                group = skillMatch.groupValues[1],
                option = renderedLabel?.takeIf { it.isNotBlank() } ?: augmentationValueTitle(value),
                value = value
            )
        }

        return AugmentationEntry(group = "其他", option = key, value = value)
    }

    private fun augmentationPartLabel(part: String): String {
        return when (part) {
            "1" -> "核心"
            "2" -> "暴击"
            "4" -> "续航"
            "5" -> "操控"
            else -> "Parts $part"
        }
    }

    private fun augmentationValueTitle(value: String): String {
        val firstLine = value.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        return firstLine.substringBefore('：').trim().ifBlank { "属性变化" }
    }

    // ────────────────────────────────────────
    //  角色故事解析
    // ────────────────────────────────────────

    private val characterStoryHeading = Regex("""===\s*角色故事\s*===""")
    private val relatedStoryHeading = Regex("""===\s*相关剧情\s*===""")
    private val nextStoryHeading = Regex("""===\s*[^=]+\s*===""")

    private fun parseStories(wikitext: String): List<StoryEntry> {
        val entries = mutableListOf<StoryEntry>()
        // 按区域分割
        val storySection = extractSection(wikitext, characterStoryHeading)
        val relatedSection = extractSection(wikitext, relatedStoryHeading)

        fun parseSection(text: String?, section: String) {
            if (text.isNullOrBlank()) return
            text.wikiTemplates("NavChara").forEach { template ->
                val (imageFile, pagePath, title) = template.arguments.takeIf { it.size >= 3 } ?: return@forEach
                if (imageFile.isBlank() || pagePath.isBlank() || title.isBlank()) return@forEach
                val encoded = pagePath.wikiPathEncode()
                entries.add(
                    StoryEntry(
                        title = title,
                        imageFileName = imageFile,
                        pageUrl = "$WIKI_BASE/klbq/$encoded",
                        imageUrl = null, // 稍后批量获取
                        section = section
                    )
                )
            }
        }
        parseSection(storySection, "角色故事")
        parseSection(relatedSection, "相关剧情")

        // 批量获取封面图 URL
        return entries
    }

    /** 提取 === 标题 === 下的内容，直到下一个 === 或文末 */
    private fun extractSection(wikitext: String, heading: Regex): String? {
        val match = heading.find(wikitext) ?: return null
        val start = match.range.last + 1
        val nextHeading = nextStoryHeading.find(wikitext, start)
        val end = nextHeading?.range?.first ?: wikitext.length
        return wikitext.substring(start, end)
    }

    private suspend fun fetchImageUrls(fileNames: List<String>): Map<String, String> = try {
        fetchBatchImageUrls(fileNames, API) { url -> WikiEngine.safeGet(url) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyMap()
    }

    /**
     * 从 {{页顶导航|...}} 解析子页面列表。
     */
    private fun parseSubPages(parameters: Map<String, String>): List<SubPage> =
        parameters.mapNotNull { (pageTitle, value) ->
            val displayName = clean(value).takeIf { it.isNotBlank() } ?: return@mapNotNull null
            SubPage(pageTitle, displayName, "$WIKI_BASE/klbq/${pageTitle.wikiPathEncode()}")
        }

    /**
     * 获取角色头像 URL。
     */
    private suspend fun fetchAvatarUrl(characterName: String): String? {
        return try {
            val url = buildWikiUrl(API, "action" to "query", "titles" to "文件:${characterName}头像.png", "prop" to "imageinfo", "iiprop" to "url", "redirects" to "1", "format" to "json")
            val body = WikiEngine.safeGet(url) ?: return null
            val json = SharedJson.parseToJsonElement(body).jsonObject
            json["query"]?.jsonObject?.get("pages")?.jsonObject?.values
                ?.firstOrNull()?.jsonObject?.get("imageinfo")
                ?.let { it as? JsonArray }
                ?.firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.content
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            null
        }
    }

    private fun parseFirstCostumePortraitUrl(characterName: String, document: Document): String? {
        val fileNamePattern = Regex(
            """^${Regex.escape(characterName)}-[^|\]\n{}]+立绘\.(?:png|jpg|jpeg|webp)$""",
            RegexOption.IGNORE_CASE
        )
        val image = document.select("img[src][alt]")
            .firstOrNull { img -> fileNamePattern.matches(img.attr("alt").trim()) }
            ?: return null
        return WikiImageUrls.originalFromThumbnail(image.attr("src"))
    }

    // ────────────────────────────────────────
    //  更新改动历史解析（从渲染 HTML）
    // ────────────────────────────────────────

    /**
     * 从渲染后的 HTML 中解析更新改动历史。
     * 结构：`<div class="alert alert-warning">日期</div>` 后跟 `<ul><li>...</li></ul>`
     */
    private fun parseUpdateHistory(document: Document): List<UpdateEntry> {
        val headline = document.getElementById("更新改动历史") ?: return emptyList()
        val sectionStart = headline.parent()?.takeIf { it.htmlHeadingLevel() != null } ?: headline
        val sectionElements = generateSequence(sectionStart.nextElementSibling()) { it.nextElementSibling() }
            .takeWhile { it.htmlHeadingLevel() == null }
            .toList()
        if (sectionElements.isEmpty()) return emptyList()

        val wrapper = Jsoup.parse("<div id='update-history-wrapper'></div>")
        val container = wrapper.getElementById("update-history-wrapper") ?: return emptyList()
        sectionElements.forEach { container.appendChild(it.clone()) }

        val entries = mutableListOf<UpdateEntry>()
        var currentDate = ""
        var currentChanges = mutableListOf<String>()

        fun flushEntry() {
            if (currentDate.isNotBlank() && currentChanges.isNotEmpty()) {
                entries += UpdateEntry(date = currentDate, changes = currentChanges.toList())
            }
            currentDate = ""
            currentChanges = mutableListOf()
        }

        container.allElements
            .drop(1)
            .forEach { element ->
                when {
                    element.tagName() == "div" && element.hasClass("alert") && element.hasClass("alert-warning") -> {
                        flushEntry()
                        currentDate = HtmlText.clean(element.html())
                    }

                    element.tagName() == "li" && currentDate.isNotBlank() -> {
                        HtmlText.clean(element.html())
                            .takeIf { it.isNotBlank() }
                            ?.let { currentChanges += it }
                    }
                }
            }

        flushEntry()
        return entries
    }

}
