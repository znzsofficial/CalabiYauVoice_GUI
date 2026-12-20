package com.nekolaska.calabiyau.core.navigation

import androidx.compose.runtime.*
import data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class CommunityFilter(val topic: CommunityTopic? = null, val query: String = "")

/** Reuses the board's page/draft lifecycle; only the transport and draft namespace differ. */
internal class CommunitySource(
    val page: suspend (CommunityFilter, Long?, String?, Long?) -> ApiResult<ProfileCommentsResponse> = { filter, root, cursor, focus ->
        CustomUserApi.community.posts(filter.topic, filter.query, cursor, root, focus)
    },
    val publish: suspend (PendingBoardPost, String?, Long?, String) -> ApiResult<ProfileComment> = { pending, cookie, owner, guest ->
        CustomUserApi.community.publish(pending.content, pending.title, CommunityTopic.entries.find { it.wire == pending.topic },
            pending.replyToId, pending.requestId, cookie, owner, guest, pending.authorName)
    }
)

/** Private state is scoped to one verified session and never enters a BoardPage or the disk cache. */
internal class CommunityState(
    private val scope: CoroutineScope,
    private val currentCookie: () -> String?,
    private val onError: (ApiResult.Error) -> Unit,
    private val read: suspend (String, Set<Long>) -> ApiResult<List<CommentInteraction>> = { cookie, ids ->
        CustomUserApi.community.interactions(cookie, ids)
    },
    private val write: suspend (String, Long, Long, InteractionKind, Boolean) -> ApiResult<CommentInteraction?> = { cookie, owner, id, kind, enabled ->
        CustomUserApi.community.setInteraction(cookie, owner, id, kind, enabled)
    },
    private val saved: suspend (String, String?) -> ApiResult<ProfileCommentsResponse> = { cookie, cursor ->
        CustomUserApi.community.bookmarks(cookie, cursor)
    },
    private val activity: suspend (String, CommunityActivity, String?) -> ApiResult<ProfileCommentsResponse> = { cookie, kind, cursor ->
        CustomUserApi.community.activity(cookie, kind, cursor)
    },
    private val preferences: suspend (String, Long, CommunityRule?, Long?) -> ApiResult<Set<CommunityRule>> = { cookie, owner, rule, id ->
        CustomUserApi.community.rules(cookie, owner, rule, id)
    },
    private val submitReport: suspend (String, Long, Long, ReportReason) -> ApiResult<Unit> = { cookie, owner, id, reason ->
        CustomUserApi.community.report(cookie, owner, id, reason)
    }
) {
    private class Session(val owner: Long, val cookie: String)
    private var session by mutableStateOf<Session?>(null)
    val owner get() = session?.takeIf(::owns)?.owner
    var rules by mutableStateOf<Set<CommunityRule>?>(null)
        private set
    var ruleError by mutableStateOf<ApiResult.Error?>(null)
        private set
    private var ruleVersion = 0L
    var reportReceipt by mutableIntStateOf(0)
        private set

    fun blocked(id: Long?) = id != null && rules?.contains(CommunityRule("block",id)) == true
    fun reloadRules() { scope.launch { loadRules() } }

    suspend fun loadRules() {
        val s = session ?: return
        if (!owns(s)) return
        val token = ++ruleVersion
        ruleError = null
        val result = preferences(s.cookie,s.owner,null,null)
        if (token != ruleVersion || !owns(s)) return
        when (result) {
            is ApiResult.Success -> rules = result.value
            is ApiResult.Error -> ruleError = result
        }
    }

    private fun moderate(action: suspend (String, Long) -> Unit) {
        val s = session ?: return
        if (!owns(s) || busy) return
        busy = true
        writing = scope.launch {
            try { if (owns(s)) action(s.cookie,s.owner) }
            finally { if (session === s) busy = false }
        }
    }

    fun changeRule(rule: CommunityRule, commentId: Long?) {
        val s = session ?: return
        moderate { cookie, id ->
            val token = ++ruleVersion
            val result = preferences(cookie,id,rule,commentId)
            if (token != ruleVersion || !owns(s)) return@moderate
            when (result) {
                is ApiResult.Success -> rules = result.value
                is ApiResult.Error -> { onError(result); loadRules() }
            }
        }
    }

    fun report(commentId: Long, reason: ReportReason) {
        val s = session ?: return
        moderate { cookie, id ->
            val result = submitReport(cookie,id,commentId,reason)
            if (!owns(s)) return@moderate
            when (result) {
                is ApiResult.Success -> reportReceipt++
                is ApiResult.Error -> onError(result)
            }
        }
    }
    private val states = mutableStateMapOf<Long, CommentInteraction>()
    private var writing: Job? = null
    private var activityRead: Job? = null
    private var generation = 0L
    private var activityGeneration = 0L
    var busy by mutableStateOf(false)
        private set
    var activityItems by mutableStateOf<List<ProfileComment>>(emptyList())
        private set
    var next by mutableStateOf<String?>(null)
        private set
    var loadingActivity by mutableStateOf(false)
        private set
    var activityError by mutableStateOf<ApiResult.Error?>(null)
        private set

    fun reset() {
        session = null
        ruleVersion++; rules = null; ruleError = null
        generation++
        writing?.cancel()
        states.clear(); busy = false
        clearActivity()
    }

    fun bind(owner: Long, cookie: String) {
        reset()
        if (cookie == currentCookie()) session = Session(owner, cookie)
    }

    private fun owns(s: Session) = session === s && currentCookie() == s.cookie
    fun state(id: Long) = states[id]?.takeIf { session?.let(::owns) == true }

    suspend fun hydrate(ids: Set<Long>, refresh: Boolean = false) {
        val s = session ?: return
        if (busy || !owns(s)) return
        val token = ++generation
        states.keys.toList().filterNot(ids::contains).forEach(states::remove)
        val pending = if (refresh) ids else ids.filterNot(states::containsKey)
        for (group in pending.chunked(53)) {
            if (generation != token || !owns(s)) return
            val result = read(s.cookie, group.toSet())
            if (generation != token || !owns(s)) return
            group.forEach(states::remove)
            when (result) {
                is ApiResult.Success -> result.value.forEach { states[it.commentId] = it }
                is ApiResult.Error -> { onError(result); return }
            }
        }
    }

    fun toggle(id: Long, kind: InteractionKind) {
        val s = session ?: return
        val previous = state(id) ?: return
        if (busy) return
        val enabled = if (kind == InteractionKind.LIKE) !previous.liked else !previous.bookmarked
        generation++ // a read started before this mutation cannot overwrite its receipt
        busy = true
        writing = scope.launch {
            try {
                if (!owns(s)) return@launch
                val result = write(s.cookie, s.owner, id, kind, enabled)
                if (!owns(s)) return@launch
                val confirmed = when (result) {
                    is ApiResult.Success -> result.value
                    is ApiResult.Error -> {
                        // Uncertain writes get exactly one read, never another mutation.
                        val check = if ((result.httpStatus ?: 500) >= 500 || result.httpStatus == 408 || result.kind == ErrorKind.PARSE)
                            read(s.cookie, setOf(id)) else null
                        if (!owns(s)) return@launch
                        val actual = (check as? ApiResult.Success)?.value?.singleOrNull()
                        val applied = if (kind == InteractionKind.LIKE) actual?.liked else actual?.bookmarked
                        if (applied != enabled) onError(result)
                        actual
                    }
                }
                if (confirmed == null) states.remove(id) else states[id] = confirmed
                if (kind == InteractionKind.BOOKMARK) clearActivity()
            } finally { if (session === s) busy = false }
        }
    }

    fun clearActivity() {
        activityGeneration++; activityRead?.cancel()
        activityItems = emptyList(); next = null; activityError = null; loadingActivity = false
    }

    fun loadActivity(kind: CommunityActivity? = null) {
        val s = session ?: return
        if (!owns(s) || loadingActivity || (activityItems.isNotEmpty() && next == null)) return
        val token = ++activityGeneration
        loadingActivity = true; activityError = null
        activityRead = scope.launch {
            try {
                if (!owns(s) || token != activityGeneration) return@launch
                val result = if (kind == null) saved(s.cookie, next) else activity(s.cookie, kind, next)
                if (!owns(s) || token != activityGeneration) return@launch
                when (result) {
                    is ApiResult.Error -> activityError = result
                    is ApiResult.Success -> {
                        if (kind != null && result.value.comments.any { it.authorWikiUserId != s.owner }) {
                            activityError = ApiResult.Error("Identity changed", apiCode = "IDENTITY_CHANGED")
                            return@launch
                        }
                        activityItems = (activityItems + result.value.comments).distinctBy { it.id }
                        next = result.value.nextCursor
                    }
                }
            } finally { if (token == activityGeneration) loadingActivity = false }
        }
    }
}
