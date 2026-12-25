package data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import util.awaitResponseText
import util.wikiPathEncode

enum class CommunityTopic(val wire: String) {
    GENERAL("general"), GUIDES("guides"), TEAM("team"), FEEDBACK("feedback")
}

enum class InteractionKind(val wire: String) { LIKE("like"), BOOKMARK("bookmark") }
enum class CommunityActivity(val path: String) { MINE("community/mine"), LIKES("community/received-likes") }
enum class ReportReason(val wire: String) { SPAM("spam"), ABUSE("abuse"), OTHER("other") }
@Serializable data class CommunityRule(val kind: String, val target: Long)
@Serializable data class CommunityRules(val owner: Long, val rules: List<CommunityRule>)
@Serializable data class CommunityBootstrap(
    val user: UserSession, val profile: CustomUserProfile?, val owner: Long,
    val rules: List<CommunityRule>, val unreadCount: Int
)

@Serializable
data class CommentInteraction(val commentId: Long, val liked: Boolean, val bookmarked: Boolean, val likeCount: Int)

/** Never combine the private interaction response with a serializable public page. */
class CommunityApi internal constructor(private val client: OkHttpClient, origin: String) {
    private val base = "$origin/api/user/"
    private fun request(path: String, cookie: String? = null) = Request.Builder().url(base + path).apply {
        if (cookie != null) {
            require(cookie.isNotBlank())
            header("X-Wiki-Cookie", cookie)
        }
    }

    private suspend fun <T> call(build: () -> Request.Builder, decode: (JsonObject) -> T): ApiResult<T> =
        ioApiCall("社区请求失败") {
            val response = client.newCall(build().build()).awaitResponseText(maxBodyBytes = 1024 * 1024)
            val body = runCatching { SharedJson.parseToJsonElement(response.body).jsonObject }.getOrNull()
            if (!response.isSuccessful || body?.containsKey("error") == true) {
                return@ioApiCall ApiResult.Error("社区请求失败", ErrorKind.NETWORK, response.code,
                    (body?.get("errorCode") as? JsonPrimitive)?.contentOrNull)
            }
            if (body == null) return@ioApiCall ApiResult.Error("社区响应无效", ErrorKind.PARSE)
            try { ApiResult.Success(decode(body)) }
            catch (_: IllegalArgumentException) { ApiResult.Error("社区响应无效", ErrorKind.PARSE) }
        }

    suspend fun bootstrap(cookie: String): ApiResult<CommunityBootstrap> = call({
        request("community/bootstrap", cookie)
    }) { body ->
        val data = SharedJson.decodeFromJsonElement<CommunityBootstrap>(body)
        require(data.owner > 0 && data.user.wikiUserId == data.owner && data.user.bid.isNotBlank())
        require("profile" in body && (data.profile == null || data.profile.wikiUserId == data.owner))
        require(data.unreadCount >= 0 && data.rules.all { it.target > 0 && it.kind in setOf("block", "mute") })
        data
    }

    private fun page(body: JsonObject, rootId: Long? = null): ProfileCommentsResponse {
        require(body["comments"] is JsonArray && "nextCursor" in body)
        val page = SharedJson.decodeFromJsonElement<ProfileCommentsResponse>(body)
        require(page.root?.id == rootId && (rootId == null || page.root?.targetBid == "__public__"))
        require((page.comments + page.pinnedComments).all { it.id > 0 && it.targetBid == "__public__" && it.rootId == rootId })
        return page
    }

    suspend fun posts(topic: CommunityTopic? = null, query: String = "", before: String? = null,
                      rootId: Long? = null, focusId: Long? = null): ApiResult<ProfileCommentsResponse> = call({
        request(buildString {
            if (rootId == null) {
                append("community/posts?size=20")
                topic?.let { append("&topic=${it.wire}") }
                if (query.isNotBlank()) append("&q=${query.trim().wikiPathEncode()}")
            } else {
                append("community/replies?rootId=$rootId")
                focusId?.let { append("&focusId=$it") }
            }
            before?.let { append("&before=${it.wikiPathEncode()}&compact=1") }
        })
    }) { page(it, rootId) }

    suspend fun publish(content: String, title: String?, topic: CommunityTopic?, replyTo: Long?, requestId: String,
                        cookie: String?, owner: Long?, guestId: String, nickname: String?): ApiResult<ProfileComment> = call({
        require((cookie == null) == (owner == null))
        val payload = buildJsonObject {
            put("targetBid", "__public__")
            put("content", content)
            if (replyTo == null) {
                put("title", requireNotNull(title))
                put("topic", requireNotNull(topic).wire)
            } else put("replyToId", replyTo)
            if (owner != null) put("expectedWikiUserId", owner) else nickname?.let { put("authorName", it) }
        }
        request(if (replyTo == null) "community/posts" else "community/replies", cookie)
            .header("Idempotency-Key", requestId).apply { if (owner == null) header("X-Guest-Id", guestId) }
            .post(payload.toString().toRequestBody(JSON))
    }) { body ->
        val receipt = SharedJson.decodeFromJsonElement<ProfileCommentPostResponse>(body)
        val row = requireNotNull(receipt.comment)
        require(receipt.success && row.id > 0 && row.targetBid == "__public__" && !row.deleted && row.content == content)
        require(row.authorWikiUserId == owner && (owner != null || row.isGuest) && row.replyToId == replyTo)
        if (replyTo == null) require(row.title == title && row.topic == topic?.wire)
        row
    }

    suspend fun bookmarks(cookie: String, before: String? = null) = call({
        request("bookmarks?size=20" + (before?.let { "&before=${it.wikiPathEncode()}" } ?: ""), cookie)
    }) { page(it) }

    suspend fun activity(cookie: String, kind: CommunityActivity, before: String? = null) = call({
        request("${kind.path}?size=20" + (before?.let { "&before=${it.wikiPathEncode()}" } ?: ""), cookie)
    }) { body ->
        require(body["comments"] is JsonArray && "nextCursor" in body)
        SharedJson.decodeFromJsonElement<ProfileCommentsResponse>(body).also { page ->
            require(page.comments.all { it.id > 0 && it.targetBid == "__public__" && !it.deleted && !it.isGuest &&
                (kind != CommunityActivity.LIKES || it.receivedLikes > 0) })
        }
    }

    suspend fun interactions(cookie: String, ids: Set<Long>) = call({
        require(ids.size in 1..53 && ids.all { it > 0 })
        request("interactions?ids=${ids.joinToString(",")}", cookie)
    }) { body ->
        val rows = SharedJson.decodeFromJsonElement<List<CommentInteraction>>(requireNotNull(body["states"]))
        require(rows.all { it.commentId in ids && it.likeCount >= 0 } && rows.distinctBy { it.commentId }.size == rows.size)
        rows
    }

    suspend fun setInteraction(cookie: String, owner: Long, id: Long, kind: InteractionKind, enabled: Boolean) = call({
        val payload = buildJsonObject {
            put("expectedWikiUserId", owner); put("commentId", id); put("kind", kind.wire)
        }.toString().toRequestBody(JSON)
        request("interactions", cookie).apply { if (enabled) put(payload) else delete(payload) }
    }) { body ->
        require(body["success"] == JsonPrimitive(true))
        val row = SharedJson.decodeFromJsonElement<CommentInteraction?>(requireNotNull(body["state"]))
        if (row == null) require(!enabled) else {
            require(row.commentId == id && row.likeCount >= 0)
            require((if (kind == InteractionKind.LIKE) row.liked else row.bookmarked) == enabled)
        }
        row
    }

    suspend fun report(cookie: String, owner: Long, id: Long, reason: ReportReason) = call({
        val payload = buildJsonObject {
            put("expectedWikiUserId",owner); put("commentId",id); put("reason",reason.wire)
        }.toString().toRequestBody(JSON)
        request("community/reports",cookie).post(payload)
    }) { require(it["success"] == JsonPrimitive(true)) }

    suspend fun fetchRules(cookie: String): ApiResult<CommunityRules> = call({
        request("community/preferences", cookie)
    }) {
        val result = SharedJson.decodeFromJsonElement<CommunityRules>(it)
        require(result.owner > 0 && result.rules.all { row -> row.kind in setOf("block", "mute") && row.target > 0 })
        result
    }

    suspend fun rules(cookie: String, owner: Long, rule: CommunityRule? = null, commentId: Long? = null) = call({
        val builder = request("community/preferences",cookie)
        if (rule == null) builder else {
            val payload = buildJsonObject {
                put("expectedWikiUserId",owner); put("kind",rule.kind); put("target",rule.target)
                if (commentId != null) put("commentId",commentId)
            }.toString().toRequestBody(JSON)
            if (commentId == null) builder.delete(payload) else builder.put(payload)
        }
    }) {
        val result = SharedJson.decodeFromJsonElement<CommunityRules>(it)
        require(result.owner == owner && result.rules.all { row -> row.kind in setOf("block","mute") && row.target > 0 })
        if (rule != null) require((rule in result.rules) == (commentId != null))
        result.rules.toSet()
    }

    private companion object { val JSON = "application/json; charset=utf-8".toMediaType() }
}
