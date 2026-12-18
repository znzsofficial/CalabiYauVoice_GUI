package data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import util.buildWikiUrl

@Serializable
internal data class NativeVoiceRole(val pageId: Long, val title: String)

internal object NativeVoiceCatalog {
    // Keep in sync with downloadPage/src/search/voice/voiceCharacterCatalog.json.
    const val SCHEMA_VERSION = 1
    const val UPDATED_AT = "2026-12-04T00:00:00Z"
    val bundled = listOf(
        NativeVoiceRole(9243, "艾卡"), NativeVoiceRole(422, "奥黛丽·格罗夫"),
        NativeVoiceRole(421, "白墨"), NativeVoiceRole(13804, "珐格兰丝"),
        NativeVoiceRole(1307, "绯莎"), NativeVoiceRole(8091, "芙拉薇娅"),
        NativeVoiceRole(11605, "加拉蒂亚·利里"), NativeVoiceRole(79, "拉薇"),
        NativeVoiceRole(19762, "蕾欧娜"), NativeVoiceRole(418, "令"),
        NativeVoiceRole(420, "玛德蕾娜·利里"), NativeVoiceRole(22272, "玛拉"),
        NativeVoiceRole(1308, "梅瑞狄斯"), NativeVoiceRole(347, "米雪儿·李"),
        NativeVoiceRole(408, "明"), NativeVoiceRole(36877, "诺诺"),
        NativeVoiceRole(27044, "千代"), NativeVoiceRole(33187, "汐"),
        NativeVoiceRole(419, "香奈美"), NativeVoiceRole(392, "信"),
        NativeVoiceRole(406, "心夏"), NativeVoiceRole(423, "星绘"),
        NativeVoiceRole(407, "伊薇特"), NativeVoiceRole(16109, "忧雾"),
        NativeVoiceRole(30725, "爆裂魔怪"), NativeVoiceRole(31188, "刺镰魔怪"),
        NativeVoiceRole(32684, "莉莉丝"), NativeVoiceRole(30726, "冥荆皇女"),
        NativeVoiceRole(30727, "血荆皇女")
    )

    private const val MAX_ROLES = 128
    private const val MAX_CATEGORY_PAGES = 16

    fun isComplete(roles: List<NativeVoiceRole>): Boolean =
        roles.size <= MAX_ROLES && roles.size * 4 >= bundled.size * 3 &&
            roles.all { it.pageId > 0 && isNativeVoiceRoleTitle(it.title) } &&
            roles.distinctBy { it.pageId }.size == roles.size && roles.distinctBy { it.title }.size == roles.size

    suspend fun refresh(read: suspend (String) -> JsonObject): List<NativeVoiceRole> {
        val hyper = readCategory("超弦体", MAX_ROLES, read)
        if (hyper.isEmpty()) invalidCatalog()
        val crystal = readCategory("晶源体", MAX_ROLES, read)
        if (crystal.isEmpty()) invalidCatalog()
        val roles = (hyper + crystal).distinct()
        if (!isComplete(roles)) invalidCatalog()
        return roles
    }

    suspend fun readCategory(category: String, maxMembers: Int, read: suspend (String) -> JsonObject): List<NativeVoiceRole> {
        val roles = mutableListOf<NativeVoiceRole>()
        val seen = mutableSetOf<String>()
        var cursor: String? = null
        var generic: String? = null
        do {
            currentCoroutineContext().ensureActive()
            val root = read(buildWikiUrl(
                WikiEngineCore.API_BASE_URL,
                "action" to "query", "list" to "categorymembers", "cmtitle" to "Category:$category",
                "cmnamespace" to "0", "cmtype" to "page", "cmlimit" to "500", "format" to "json",
                "continue" to generic, "cmcontinue" to cursor
            ))
            val query = root["query"] as? JsonObject ?: invalidCatalog()
            val members = query["categorymembers"] as? JsonArray ?: invalidCatalog()
            for (element in members) {
                val member = element as? JsonObject ?: invalidCatalog()
                val namespace = (member["ns"] as? JsonPrimitive)?.takeUnless { it.isString }?.content
                val pageId = (member["pageid"] as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toLongOrNull()
                val title = member["title"].nativeVoiceString()
                if (namespace != "0" || pageId == null || pageId <= 0 || title.isNullOrBlank()) {
                    invalidCatalog()
                }
                roles.add(NativeVoiceRole(pageId, title))
                if (roles.size > maxMembers) invalidCatalog()
            }
            val rawNext = root["continue"] ?: break
            val next = rawNext as? JsonObject ?: invalidCatalog()
            val nextCursor = next["cmcontinue"].nativeVoiceString()?.takeUnless { it.isBlank() || it.length > 1024 }
                ?: invalidCatalog()
            generic = next["continue"]?.let {
                it.nativeVoiceString()?.takeUnless { token -> token.isBlank() || token.length > 1024 } ?: invalidCatalog()
            }
            if (!seen.add(nextCursor) || seen.size >= MAX_CATEGORY_PAGES) invalidCatalog()
            cursor = nextCursor
        } while (true)
        return roles
    }

    private fun invalidCatalog(): Nothing = throw WikiQueryFailure("Wiki 返回的角色目录不完整", issue = WikiLookupIssue.Reason.AGENTS)
}

internal fun isNativeVoiceRoleTitle(title: String): Boolean =
    title.isNotBlank() && title == title.trim() && title != "." && title != ".." &&
        title.toByteArray(Charsets.UTF_8).size <= 255 && title.none { it.isISOControl() || it in "/\\<>[]{}|#" }
