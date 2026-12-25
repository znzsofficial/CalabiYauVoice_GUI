package com.nekolaska.calabiyau.feature.community

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import com.nekolaska.calabiyau.core.wiki.WikiCookieSession
import data.ApiResult
import data.CommunityRules
import data.CommunityBootstrap
import data.CommunityTopic
import data.CustomUserApi
import data.CustomUserProfile
import data.ProfileComment
import data.UserSession
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface BoardError {
    data class Label(@androidx.annotation.StringRes val id: Int) : BoardError
    data class Request(val cause: ApiResult.Error) : BoardError
}

/** Screen-owned state: leaving the screen cancels its scope; switching threads cancels stale reads. */
internal class MessageBoardState(
    private val scope: CoroutineScope,
    private val preferences: BoardPreferences = AppBoardPreferences,
    private val cookies: () -> String? = WikiAuthHelper::getWikiCookies,
    fetchSession: suspend (String) -> ApiResult<UserSession> = CustomUserApi::fetchSession,
    fetchProfile: suspend (Long) -> ApiResult<CustomUserProfile?> = { CustomUserApi.fetchProfile(wikiId = it) },
    private val postLegacyDraft: suspend (String, PendingBoardPost, String?, String) -> ApiResult<ProfileComment> = { target, pending, cookie, guestId ->
        CustomUserApi.postComment(target, pending.content, cookie, pending.authorName, pending.requestId, guestId, pending.replyToId)
    },
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val deleteRemote: suspend (Long, String) -> ApiResult<Unit> = CustomUserApi::deleteComment,
    private val source: CommunitySource = CommunitySource(),
    socialFactory: (() -> CommunityState)? = null,
    session: WikiCookieSession = WikiAuthHelper.session,
    fetchRules: (suspend (String) -> ApiResult<CommunityRules>)? = null,
    bootstrap: (suspend (String) -> ApiResult<CommunityBootstrap>)? = null,
    private val onSessionExpired: (Long) -> Unit = {}
) {
    val community = socialFactory?.invoke() ?: CommunityState(scope, cookies, ::handleSessionError, cookieSession = session)
    private val identity = BoardIdentity(scope, cookies, session, now, { cookie ->
        if (fetchRules != null) community.prefetchRules(cookie, fetchRules)
        fetchSession(cookie)
    }, fetchProfile, ::identityChanged, bootstrap)
    val initialUnread get() = identity.initial?.unreadCount
    private val pages = BoardPages(
        scope, source,
        onDiscussionLoaded = ::discussionLoaded,
        onUnavailable = ::discussionUnavailable,
        onError = ::pageFailed
    )

    val userInfo get() = identity.user
    val profile get() = identity.profile
    val sessionVersion get() = identity.version
    fun acceptProfile(owner: Long, version: Long, profile: CustomUserProfile?) =
        identity.acceptProfile(owner, version, profile)
    val identityLoaded get() = identity.loaded
    val verifyingIdentity get() = identity.verifying
    private val identityCookie get() = identity.verifiedCookie

    private var preferredNickname by mutableStateOf(preferences.nickname.orEmpty())
    val nickname: String
        get() {
            draftVersion
            val retry = drafts.get(threadId).retryFor(threadId) ?: return preferredNickname
            return retry.authorName.orEmpty()
        }
    val comments get() = pages.current.comments
    val pinned get() = pages.current.pinned
    val root get() = pages.current.root
    val threadId get() = pages.threadId
    val nextCursor get() = pages.current.nextCursor
    val total get() = pages.current.total
    val loading get() = pages.loading
    val filter get() = pages.filter
    val pageRevision get() = pages.revision
    val focusedReplyId get() = pages.focusedReplyId
    val focusScrollPending get() = pages.focusScrollPending

    var replyTarget by mutableStateOf<ProfileComment?>(null)
        private set
    var posting by mutableStateOf(false)
        private set
    var deletingId by mutableStateOf<Long?>(null)
        private set
    private var operationError by mutableStateOf<BoardError?>(null)
    val error: BoardError?
        get() = identity.failure?.takeIf { viewerPending }?.let { BoardError.Request(it) } ?: operationError

    // UI positions survive revalidation. Permissions always use the live session.
    var viewerId by mutableStateOf<Long?>(null)
        private set
    var legacyDraft by mutableStateOf(false)
        private set
    val canContinueAsGuest get() = identity.signedOut && !postingAsGuest
    val viewerPending: Boolean get() =
        (!identityLoaded && !(identity.signedOut && postingAsGuest)) ||
            (userInfo != null && community.rules == null)

    fun handleSessionError(result: ApiResult.Error) {
        if (!result.sessionRejected()) operationError = BoardError.Request(result)
        identity.reject(result)
    }

    var published by mutableIntStateOf(0)
        private set
    var repliesSent by mutableIntStateOf(0)
        private set
    private val drafts = BoardDraftStore({ preferences.draftsJson }, { preferences.draftsJson = it })
    private var draftVersion by mutableIntStateOf(0)
    val hasPostDraft get() = threadId == null && (draft.isNotBlank() || postTitle.isNotBlank())
    private fun editable() = !posting && (postingAsGuest || (identityLoaded && cookies() == identityCookie))
    val postTitle: String get() { draftVersion; return if (postingAsGuest || cookies() == identityCookie) drafts.get(null).title else "" }
    val postTopic: CommunityTopic get() {
        draftVersion
        if (!postingAsGuest && (!identityLoaded || cookies() != identityCookie)) return filter.topic ?: CommunityTopic.GENERAL
        return CommunityTopic.entries.find { it.wire == drafts.get(null).topic } ?: filter.topic ?: CommunityTopic.GENERAL
    }
    fun editPost(title: String, topic: CommunityTopic) {
        if (legacyDraft || threadId != null || !editable() || title.length > 60 || title.any { it in "\r\n\u2028\u2029" }) return
        drafts.editPost(title, topic.wire)
        draftVersion++
    }

    fun changeFilter(value: CommunityFilter) {
        if (threadId != null || posting || deletingId != null || value == filter) return
        pages.resetList(value)
        operationError = null
        pages.refresh()
    }

    val replyTargetIssue: Int?
        get() { draftVersion; return drafts.get(threadId).replyTargetIssue }
    val replyTargetUnavailable: Boolean get() = replyTargetIssue != null
    var draft: String
        get() { draftVersion; return if (postingAsGuest || cookies() == identityCookie) drafts.get(threadId).content else "" }
        set(value) {
            if (posting) return
            if (!postingAsGuest && (!identityLoaded || cookies() != identityCookie)) { syncIdentity(); return }
            if (value.length <= 200) {
                if (!legacyDraft && threadId == null && drafts.get(null).topic == null) {
                    drafts.editPost(postTitle, postTopic.wire)
                }
                drafts.edit(threadId, value)
                if (legacyDraft && value.isEmpty() && drafts.get(threadId).pending == null) {
                    bindDraftIdentity()
                } else draftVersion++
            }
        }
    private val guestId = preferences.guestId?.takeIf { it.isNotBlank() }
        ?: UUID.randomUUID().toString().also { preferences.guestId = it }

    /** 登录用户可选择以匿名（访客）身份发言；跨会话记忆 */
    var postingAsGuest by mutableStateOf(preferences.postAsGuest)
        private set

    val replyTargetBlocked: Boolean get() {
        if (community.blocked(root?.authorWikiUserId)) return true
        val target = replyTarget ?: return false
        val author = target.authorWikiUserId ?: comments.find { it.id == target.id }?.authorWikiUserId
        return community.blocked(author)
    }
    val canSend: Boolean
        get() = !viewerPending && canSubmitDraft && !replyTargetUnavailable && !replyTargetBlocked

    private val canSubmitDraft: Boolean
        get() {
            if (posting || loading || deletingId != null) return false
            if (!postingAsGuest && !identityLoaded) return false
            val discussionAcceptsReplies = threadId == null || root?.deleted == false
            return discussionAcceptsReplies && draft.isNotBlank() && (legacyDraft || threadId != null || postTitle.isNotBlank())
        }

    fun togglePostingAsGuest() {
        if (posting || drafts.get(threadId).pending != null) {
            operationError = if (posting) BoardError.Label(R.string.core_ui_posting)
                else BoardError.Label(R.string.core_ui_pending)
            return
        }
        postingAsGuest = !postingAsGuest
        preferences.postAsGuest = postingAsGuest
        bindDraftIdentity()
        restoreReplyTarget()
        if (!postingAsGuest && !identityLoaded) identity.refresh()
    }

    private fun bindDraftIdentity() {
        val owner = when {
            postingAsGuest -> "guest:$guestId"
            identityLoaded -> userInfo?.id?.let { "wiki:$it" } ?: "guest:$guestId"
            else -> null
        }
        legacyDraft = owner != null && drafts.hasLegacyDraft(owner, threadId)
        drafts.useIdentity(if (legacyDraft) owner else owner?.let { "community:$it" })
        draftVersion++
    }

    private var resumePending by mutableStateOf(false)
    val nextIdentityCheck get() = if (resumePending && !mutating) 0L else identity.retryAt
    val waitingForNetwork get() = identity.waitingForNetwork

    fun reconnect() {
        if (identity.waitingForNetwork) identity.refresh()
    }

    private var lastRefreshAt = 0L

    init {
        refresh()
    }

    fun syncIdentity() {
        if (resumePending && !mutating) {
            refreshBoard(keepFocus = true)
        } else identity.sync()
    }

    private val mutating get() = posting || deletingId != null || community.busy

    fun onForeground(notificationsStale: Boolean = false) {
        if (identity.loaded && identity.current() && !viewerPending && community.ruleError == null &&
            operationError !is BoardError.Request && community.activityError == null &&
            !notificationsStale && now() - lastRefreshAt < 60_000L) return
        resumeBoard()
    }

    fun resumeBoard() {
        // Defer same-cookie revalidation during writes rather than discarding a receipt.
        // A changed account still invalidates the previous generation immediately.
        resumePending = true
        syncIdentity()
    }

    private fun identityChanged() {
        replyTarget = null
        if (!identityLoaded) {
            community.reset(revalidating = identity.verifying && identity.failure == null)
            if (identity.signedOut) {
                viewerId = null
                onSessionExpired(identity.version)
            }
        } else {
            val owner = userInfo
            if (viewerId != owner?.id) {
                viewerId = owner?.id
                if (operationError is BoardError.Label) operationError = null
            }
            if (owner != null) community.bind(owner.id, checkNotNull(identityCookie), identity.initial?.rules?.toSet())
            else community.reset()
            val failure = operationError as? BoardError.Request
            if (failure != null && pages.isInterruptedRefresh(failure.cause)) {
                operationError = null
                pages.refresh(keepFocus = true)
            }
        }
        bindDraftIdentity()
        if (identityLoaded || postingAsGuest) restoreReplyTarget()
    }

    fun updateNickname(value: String) {
        if (posting || value.length > 20) return
        if (drafts.get(threadId).retryFor(threadId) != null) {
            operationError = BoardError.Label(R.string.core_ui_pending)
            return
        }
        preferredNickname = value
        preferences.nickname = value
    }

    fun openThread(comment: ProfileComment) {
        showThread(comment.rootId ?: comment.id, comment.takeIf { it.rootId == null }, null)
    }

    fun openNotification(rootId: Long, commentId: Long) {
        showThread(rootId, null, commentId)
    }

    private fun showThread(id: Long, initialRoot: ProfileComment?, focus: Long?) {
        if (posting || deletingId != null) return
        operationError = null
        pages.selectThread(id, initialRoot, focus)
        bindDraftIdentity()
        restoreReplyTarget()
        pages.refresh(keepFocus = true)
    }

    fun closeThread() {
        if (posting || deletingId != null) return
        operationError = null
        pages.selectThread(null)
        replyTarget = null
        bindDraftIdentity()
        if (!pages.hasList) refresh()
    }

    fun selectReply(comment: ProfileComment?) {
        if (!postingAsGuest && cookies() != identityCookie) { syncIdentity(); return }
        if ((identityLoaded || postingAsGuest) && !posting && root?.deleted != true && comment?.deleted != true) {
            replyTarget = comment
            drafts.selectTarget(threadId, comment?.id, null,
                comment?.authorWikiUserId)
            draftVersion++
        }
    }

    private fun restoreReplyTarget() {
        val stored = drafts.get(threadId)
        replyTarget = stored.replyToId?.let { id ->
            comments.find { it.id == id } ?: ProfileComment(id = id, authorBid = "#$id",
                authorWikiUserId = stored.replyToWikiId, authorName = null, content = "")
        }
        if ((identityLoaded || postingAsGuest) && (root?.deleted == true || replyTarget?.deleted == true)) {
            drafts.markTargetUnavailable(threadId)
            draftVersion++
        }
    }

    private fun discussionUnavailable() {
        community.invalidateActivity()
    }

    private fun pageFailed(result: ApiResult.Error) {
        if (result.invalidatesDiscussion()) replyTarget = null
        operationError = BoardError.Request(result)
    }

    private fun discussionLoaded(complete: Boolean) {
        restoreReplyTarget()
        val target = replyTarget ?: return
        if (complete && (identityLoaded || postingAsGuest) && comments.none { it.id == target.id }) {
            drafts.markTargetUnavailable(threadId)
            draftVersion++
        }
    }

    fun refresh() {
        if (!mutating) refreshBoard(keepFocus = false)
    }

    private fun refreshBoard(keepFocus: Boolean) {
        lastRefreshAt = now()
        resumePending = false
        operationError = null
        identity.refresh()
        pages.refresh(keepFocus)
    }

    // A confirmed mutation changes content, not the session. Rebinding here would
    // discard the private list's return position and reload unrelated account data.
    private fun refreshAfterWrite() {
        community.invalidateActivity()
        if (resumePending) refreshBoard(keepFocus = false) else pages.refresh()
    }

    fun finishFocusScroll() = pages.finishFocusScroll()

    fun loadMore() {
        if (posting || deletingId != null || community.navigationBusy || loading || nextCursor == null) return
        operationError = null
        pages.more()
    }

    fun send() {
        if (!canSend) return
        val selected = threadId
        val cookie = if (postingAsGuest) null else cookies()
        if (!postingAsGuest && cookie != identityCookie) {
            identity.refresh()
            operationError = BoardError.Label(R.string.core_ui_changed_unsent)
            return
        }
        val authorName = if (cookie.isNullOrBlank()) nickname.trim().ifBlank { null } else null
        val actor = drafts.currentOwner ?: return
        val submissionSource = source.takeUnless { legacyDraft }
        val ownerId = if (cookie.isNullOrBlank()) null else userInfo?.id ?: return
        val submissionActor = if (ownerId == null) "guest:$guestId" else "wiki:$ownerId"
        val authToken = identity.generation
        val targetBid = root?.targetBid ?: "__public__"
        val previousRequest = drafts.get(selected).pending?.requestId
        val pending = try { drafts.prepare(selected, authorName, actor, submissionActor, targetBid) }
            catch (e: DraftBlocked) { operationError = BoardError.Label(e.label); return }
        // Only unlock a newly created request known not to have reached the server.
        // A failed retry says nothing about whether the original request was accepted.
        fun unsent() {
            if (previousRequest == pending.requestId) return
            drafts.acknowledge(selected, pending.requestId, actor, sent = false)
            draftVersion++
        }
        draftVersion++
        posting = true; operationError = null
        scope.launch {
            try {
                if (!withContext(Dispatchers.IO) { preferences.flushDrafts() }) {
                    unsent()
                    operationError = BoardError.Label(R.string.core_ui_draft_error)
                    return@launch
                }
                if (!postingAsGuest && !identity.owns(authToken)) {
                    unsent()
                    operationError = BoardError.Label(R.string.core_ui_changed_unsent)
                    return@launch
                }
                val response = if (submissionSource == null) postLegacyDraft(pending.targetBid ?: targetBid, pending, cookie, guestId)
                    else submissionSource.publish(pending, cookie?.takeIf { it.isNotBlank() }, ownerId, guestId)
                if (!postingAsGuest && !identity.owns(authToken)) {
                    if (response is ApiResult.Success) {
                        drafts.acknowledge(selected, pending.requestId, actor)
                        draftVersion++
                    }
                    return@launch
                }
                when (val result = response) {
                    is ApiResult.Success -> {
                        drafts.acknowledge(selected, pending.requestId, actor)
                        draftVersion++
                        if (postingAsGuest || (identityLoaded && identityCookie == cookie)) replyTarget = null
                        if (submissionSource == null) bindDraftIdentity()
                        if (selected == null) {
                            published++
                            val topic = CommunityTopic.entries.find { it.wire == pending.topic }
                            pages.resetList(CommunityFilter(if (filter.topic == null) null else topic))
                        } else {
                            repliesSent++
                        }
                        refreshAfterWrite()
                    }
                    is ApiResult.Error -> {
                        if (ownerId != null) handleSessionError(result) else operationError = BoardError.Request(result)
                        if (result.apiCode in setOf("IDEMPOTENT_RESULT_DELETED", "IDEMPOTENT_RESULT_HIDDEN")) {
                            drafts.acknowledge(selected, pending.requestId, actor)
                            draftVersion++
                            operationError = BoardError.Label(R.string.core_ui_posted_removed)
                            return@launch
                        }
                        val sameIdentity = postingAsGuest || (identityLoaded && identityCookie == cookie)
                        if (selected != null && sameIdentity && result.apiCode == "REPLY_TARGET_UNAVAILABLE") {
                            drafts.markTargetUnavailable(selected)
                            draftVersion++
                        }
                    }
                }
            } finally { posting = false }
        }
    }

    fun delete(comment: ProfileComment) {
        if (!identityLoaded || cookies() != identityCookie) { syncIdentity(); return }
        if (posting || loading || deletingId != null || comment.deleted) return
        val cookie = cookies() ?: return
        val token = identity.generation
        deletingId = comment.id; operationError = null
        scope.launch {
            var success = false
            try {
                if (!identity.owns(token)) return@launch
                when (val result = deleteRemote(comment.id, cookie)) {
                    is ApiResult.Success -> {
                        success = true
                        // Commit the server-confirmed tombstone locally before attempting a read.
                        pages.confirmDelete(comment)
                        if (identity.owns(token) && identityLoaded && (root?.deleted == true || replyTarget?.id == comment.id)) {
                            drafts.markTargetUnavailable(threadId)
                            draftVersion++
                        }
                    }
                    is ApiResult.Error -> if (identity.owns(token)) handleSessionError(result)
                }
            } finally { deletingId = null }
            if (success && identity.owns(token)) refreshAfterWrite()
        }
    }
}
