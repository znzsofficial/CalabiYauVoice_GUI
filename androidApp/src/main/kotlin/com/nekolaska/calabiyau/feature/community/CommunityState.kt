package com.nekolaska.calabiyau.feature.community

import androidx.compose.runtime.*
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import com.nekolaska.calabiyau.core.wiki.WikiCookieSession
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
    },
    private val cookieSession: WikiCookieSession = WikiAuthHelper.session
) {
    private class Session(val owner: Long, val cookie: String, val version: Long)
    private var session by mutableStateOf<Session?>(null)
    // A revalidated session of the same owner still needs new rules and interaction state.
    val sessionKey: Any? get() = session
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
            is ApiResult.Error -> {
                ruleError = result
                if (result.sessionRejected()) onError(result)
            }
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
                is ApiResult.Error -> {
                    // A lost response may already have applied a block. Never render the
                    // old rules while resolving the write, or after the recovery read fails.
                    rules = null
                    if (result.sessionRejected()) {
                        onError(result)
                        return@moderate
                    }
                    loadRules()
                    if (!owns(s)) return@moderate
                    val confirmed = rules ?: return@moderate // ruleError owns the retry UI
                    if ((rule in confirmed) != (commentId != null)) onError(result)
                }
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
    private val history = CommunityHistory()
    private var positionOwner: Long? = null
    var hasNewerActivity by mutableStateOf(false)
        private set
    private var currentKind by mutableStateOf<CommunityActivity?>(null)
    private var firstBatchReady by mutableStateOf(false)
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

    /** Keep only cursor/row anchors during same-cookie verification, never private rows or rules. */
    fun reset(revalidating: Boolean = false) {
        positionOwner = if (revalidating) owner else null
        if (positionOwner == null) history.reset()
        clearSession()
    }

    private fun clearSession() {
        session = null
        ruleVersion++; rules = null; ruleError = null
        generation++
        writing?.cancel()
        states.clear(); busy = false
        clearActivity()
    }

    fun bind(owner: Long, cookie: String) {
        val current = cookie == currentCookie()
        if (!current || owner != positionOwner) history.reset()
        positionOwner = null
        clearSession()
        if (current) session = Session(owner, cookie, cookieSession.version)
    }

    private fun owns(s: Session) = session === s && currentCookie() == s.cookie && cookieSession.version == s.version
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
                        if (check is ApiResult.Error && check.sessionRejected()) onError(check)
                        else if (applied != enabled) onError(result)
                        if (!owns(s)) return@launch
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
        firstBatchReady = false
        activityItems = emptyList(); next = null; activityError = null; loadingActivity = false
    }

    fun activityReady(kind: CommunityActivity?) = firstBatchReady && currentKind == kind

    fun rememberActivityPosition(index: Int, offset: Int) {
        if (firstBatchReady && activityItems.isNotEmpty()) {
            history.rememberPosition(activityItems.getOrNull(index), index, offset)
        }
    }

    fun activityPosition(headers: Int) = history.restore(activityItems, headers)

    fun openActivity(kind: CommunityActivity?, newest: Boolean = false) {
        clearActivity()
        val window = history.begin(kind, newest)
        next = window.before
        hasNewerActivity = window.before != null
        fetchActivity(kind, window.pages)
    }

    fun loadActivity(kind: CommunityActivity? = null) {
        if (firstBatchReady && currentKind != kind) return
        fetchActivity(kind, 1)
    }

    private fun fetchActivity(kind: CommunityActivity?, pages: Int) {
        val s = session ?: return
        if (!owns(s) || loadingActivity || (activityItems.isNotEmpty() && next == null)) return
        val token = ++activityGeneration
        currentKind = kind
        loadingActivity = true; activityError = null
        activityRead = scope.launch {
            try {
                var cursor = next
                val rows = activityItems.associateByTo(linkedMapOf()) { it.id }
                for (page in 1..pages) {
                    if (!owns(s) || token != activityGeneration) return@launch
                    val result = if (kind == null) saved(s.cookie, cursor) else activity(s.cookie, kind, cursor)
                    if (!owns(s) || token != activityGeneration) return@launch
                    val response = when (result) {
                        is ApiResult.Success -> result.value
                        is ApiResult.Error -> {
                            activityError = result
                            if (result.sessionRejected()) {
                                onError(result)
                                return@launch
                            }
                            break
                        }
                    }
                    if (kind != null && response.comments.any { it.authorWikiUserId != s.owner }) {
                        val error = ApiResult.Error("Identity changed", apiCode = "IDENTITY_CHANGED")
                        activityError = error
                        onError(error)
                        return@launch
                    }
                    history.recordPage(cursor, rows.size)
                    for (comment in response.comments) rows[comment.id] = comment
                    cursor = response.nextCursor
                    if (cursor == null) break
                }
                activityItems = rows.values.toList()
                next = cursor
            } finally {
                if (token == activityGeneration && owns(s)) {
                    loadingActivity = false
                    firstBatchReady = true
                }
            }
        }
    }
}
