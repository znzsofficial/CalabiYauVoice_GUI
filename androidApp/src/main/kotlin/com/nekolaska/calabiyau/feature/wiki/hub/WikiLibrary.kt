package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.R
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionLabelRes
import java.net.URI
import util.wikiPathEncode

internal const val MAX_WIKI_FAVORITES = 200
internal const val MAX_WIKI_HISTORY = 100
private const val ARTICLE_ROOT = "https://wiki.biligame.com/klbq/"

private val directoryTitles by lazy {
    buildMap<WikiRoute, Int> {
        for (entry in hubSearchEntries) {
            val label = entry.titleRes ?: continue
            if (entry.targetRoute !in this) put(entry.targetRoute, label)
        }
    }
}

/** Only stable navigation identities belong here, never artwork URLs, WebView titles or back stacks. */
internal data class WikiLibraryEntry(
    val key: String,
    val title: String,
    val category: Int,
    val route: WikiRoute?
) {
    private val drops get() = (route as? WikiRoute.ExtractionCatalog)?.takeIf { it.kind == ExtractionCatalogKind.DROPS }
    val pageTitleRes: Int? get() = when {
        drops != null -> R.string.hub_extraction_drops
        route != null && key.startsWith("page|") -> directoryTitles[route]
        else -> null
    }
    val difficultyRes: Int? get() = drops?.let { extractionLabelRes(it.difficulty.label) }

    val articleUrl: String? get() = if (route == null) ARTICLE_ROOT + title.split('/').joinToString("/") {
        it.wikiPathEncode()
    } else null
}

private fun String.validLibraryName() = length in 1..240 && isNotBlank() && trim() == this &&
    none { it.isISOControl() || it in "?#%&=|\\\uFFFD" } && !contains("://")

private val excludedSegments = setOf(
    ".", "..", "首页", "登录", "登入", "登出", "注册", "用户登录", "用户登出", "退出登录", "用户注册",
    "login", "logout", "signin", "userlogin", "userlogout", "passport", "oauth", "oauth2", "auth", "callback", "token"
)

private fun wikiOriginal(title: String): WikiLibraryEntry? {
    if (!title.validLibraryName() || ':' in title || '：' in title) return null
    if (title.split('/').any { segment ->
            segment.isBlank() || segment.trim().lowercase() in excludedSegments ||
                segment.endsWith(".php", ignoreCase = true)
        }) return null
    return WikiLibraryEntry("web|$title", title, R.string.hub_wiki_source, null)
}

internal fun WikiWebLoadState.libraryEntry(): WikiLibraryEntry? =
    visibleUrl?.takeIf { displaysDocument(it) }?.let(::wikiOriginalEntry)

internal fun wikiOriginalEntry(url: String): WikiLibraryEntry? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (uri.scheme != "https" || uri.rawAuthority != "wiki.biligame.com" || uri.rawQuery != null ||
        !uri.rawPath.startsWith("/klbq/")) return null
    // Anchor jumps are reads of the same article. Never persist the fragment itself.
    return wikiOriginal(uri.path.removePrefix("/klbq/").replace('_', ' '))
}

private fun namedEntry(type: String, name: String): WikiLibraryEntry? {
    if (!name.validLibraryName()) return null
    val [category, route] = when (type) {
        "character" -> R.string.quick_characters to WikiRoute.CharDetail(name, null)
        "weapon" -> R.string.quick_weapons to WikiRoute.WeaponDetail(name)
        "map" -> R.string.page_map to WikiRoute.MapDetail(name, null)
        "mode" -> R.string.hub_maps_by_mode to WikiRoute.ModeMaps(name)
        "costume" -> R.string.quick_costumes to WikiRoute.Costumes(name)
        "skin" -> R.string.page_skins to WikiRoute.WeaponSkins(name)
        "trend" -> R.string.hub_trend to WikiRoute.BalanceTrend(name)
        else -> return null
    }
    return WikiLibraryEntry("$type|$name", name, category, route)
}

internal fun WikiRoute.libraryEntry(): WikiLibraryEntry? {
    val title = when (this) {
        WikiRoute.Home, WikiRoute.QuickEntryEditor, WikiRoute.GameplayHub, WikiRoute.DecorationHub,
        WikiRoute.CatalogHub, WikiRoute.ExtensionHub, WikiRoute.Navigation -> return null
        is WikiRoute.CharDetail -> return namedEntry("character", name)
        is WikiRoute.WeaponDetail -> return namedEntry("weapon", name)
        is WikiRoute.MapDetail -> return namedEntry("map", name)
        is WikiRoute.ModeMaps -> return namedEntry("mode", templateName)
        is WikiRoute.Costumes -> if (character == null) "时装" else return namedEntry("costume", character)
        is WikiRoute.WeaponSkins -> if (weapon == null) "武器外观" else return namedEntry("skin", weapon)
        is WikiRoute.BalanceTrend -> if (character == null) "平衡趋势" else return namedEntry("trend", character)
        WikiRoute.Characters -> "角色一览"
        WikiRoute.Weapons -> "武器一览"
        WikiRoute.Maps -> "地图一览"
        WikiRoute.Items -> "功能道具（PC 端）"
        WikiRoute.MobileItems -> "功能道具（移动端）"
        WikiRoute.Activities -> "活动"
        WikiRoute.Announcements -> "公告资讯"
        WikiRoute.GameModes -> "战斗模式"
        WikiRoute.MobileGameModes -> "战斗模式（移动端）"
        WikiRoute.QiuqiuBattle -> "丘丘大作战"
        WikiRoute.SoloBattle -> "个人乱斗"
        WikiRoute.ExtractionHub -> "弦溯战线"
        WikiRoute.ExtractionMode -> "弦溯战线玩法"
        WikiRoute.ExtractionSources -> "掉落来源"
        WikiRoute.ExtractionGuns -> "弦溯枪械"
        WikiRoute.ExtractionArmor -> "弦溯防具"
        WikiRoute.ExtractionWorkshop -> "弦溯工坊"
        is WikiRoute.ExtractionCatalog -> if (kind == ExtractionCatalogKind.DROPS) "${kind.title}（${difficulty.label}）" else kind.title
        WikiRoute.WeaponRanking -> "主武器理论排行"
        WikiRoute.BalanceData -> "平衡数据"
        WikiRoute.Voting -> "投票"
        WikiRoute.BioCards -> "生化卡牌（PC 端）"
        WikiRoute.BioMobileCards -> "生化卡牌（移动端）"
        WikiRoute.Story -> "剧情故事"
        WikiRoute.GameHistory -> "游戏历史"
        WikiRoute.Submissions -> "投稿作品"
        WikiRoute.Memes -> "梗百科"
        WikiRoute.Collaborations -> "联动"
        WikiRoute.Bgm -> "BGM"
        WikiRoute.Wallpapers -> "壁纸"
        WikiRoute.Stickers -> "表情包"
        WikiRoute.Comics -> "四格漫画"
        WikiRoute.MeowLanguage -> "喵言喵语"
        WikiRoute.GameTips -> "游戏 Tips"
        WikiRoute.PcGameSettings -> "PC 游戏设置"
        WikiRoute.BeginnerGuide -> "新人入坑指南"
        is WikiRoute.Mechanics -> kind.pageName
        WikiRoute.Baseplates -> "基板"
        WikiRoute.PersonalCards -> "个性名片"
        WikiRoute.Encasings -> "封装"
        WikiRoute.Medals -> "勋章（PC 端）"
        WikiRoute.MobileMedals -> "勋章（移动端）"
        WikiRoute.Sprays -> "喷漆"
        WikiRoute.ChatBubbles -> "聊天气泡（PC 端）"
        WikiRoute.MobileChatBubbles -> "聊天气泡（移动端）"
        WikiRoute.Headgear -> "头套"
        WikiRoute.StringerActions -> "超弦体动作"
        WikiRoute.StringerTalents -> "超弦体天赋"
        WikiRoute.StringerPushCards -> "超弦推进卡牌"
        WikiRoute.AvatarFrames -> "头像框"
        WikiRoute.RoomAppearances -> "房间外观"
        WikiRoute.LoungeFigures -> "休息室手办"
        WikiRoute.VehicleSkins -> "极限推进模式载具外观"
        WikiRoute.Oath -> "誓约"
        WikiRoute.Imprints -> "印迹"
        WikiRoute.Achievements -> "成就"
        WikiRoute.PlayerLevels -> "玩家等级"
        WikiRoute.InteractionItems -> "互动道具"
    }
    return WikiLibraryEntry("page|${encode()}", title, R.string.hub_wiki_page, this)
}

private fun restoreEntry(key: String): WikiLibraryEntry? {
    if (key.length !in 1..260 || '|' !in key) return null
    val value = key.substringAfter('|')
    return when (val type = key.substringBefore('|')) {
        "web" -> wikiOriginal(value)
        "page" -> {
            // Never decode serialized detail routes or arbitrary URL fields from a damaged record.
            if ('|' in value && value !in setOf("costumes|", "weaponSkins|") &&
                !value.startsWith("mechanics|") && !value.startsWith("extractionCatalog|")) return null
            decodeRoute(value)?.libraryEntry()?.takeIf { it.key == key || value == "extractionCatalog|DROPS|legacy" }
        }
        else -> namedEntry(type, value)
    }
}

/** Writes are serialized on the UI thread. The Hub and its overlaid WebView share the same state. */
internal class WikiLibrary(
    savedFavorites: String = "",
    savedHistory: String = "",
    private val save: (String, String) -> Unit = { _, _ -> }
) {
    private fun restore(raw: String, limit: Int) = raw.lineSequence().mapNotNull(::restoreEntry)
        .distinctBy { it.key }.take(limit).toList()

    var favorites by mutableStateOf(restore(savedFavorites, MAX_WIKI_FAVORITES))
        private set
    var history by mutableStateOf(restore(savedHistory, MAX_WIKI_HISTORY))
        private set

    fun visit(entry: WikiLibraryEntry) {
        if (history.firstOrNull() == entry) return
        updateHistory((listOf(entry) + (history - entry)).take(MAX_WIKI_HISTORY))
    }

    fun forget(entry: WikiLibraryEntry) = updateHistory(history - entry)
    fun clearHistory() = updateHistory(emptyList())

    private fun updateHistory(next: List<WikiLibraryEntry>) {
        history = next
        save("history", next.joinToString("\n") { it.key })
    }

    fun toggle(entry: WikiLibraryEntry): Boolean {
        favorites = when {
            entry in favorites -> favorites - entry
            favorites.size >= MAX_WIKI_FAVORITES -> return false
            else -> listOf(entry) + favorites
        }
        save("favorites", favorites.joinToString("\n") { it.key })
        return true
    }
}

private var sharedLibrary: WikiLibrary? = null

@Composable
internal fun rememberWikiLibrary(): WikiLibrary {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        sharedLibrary ?: run {
            val prefs = context.getSharedPreferences("wiki_library_v1", Context.MODE_PRIVATE)
            WikiLibrary(prefs.getString("favorites", null).orEmpty(), prefs.getString("history", null).orEmpty()) { key, data ->
                prefs.edit { putString(key, data) }
            }.also { sharedLibrary = it }
        }
    }
}
