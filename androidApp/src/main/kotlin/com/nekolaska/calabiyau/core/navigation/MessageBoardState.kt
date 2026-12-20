package com.nekolaska.calabiyau.core.navigation

import com.nekolaska.calabiyau.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import data.ApiResult
import data.CustomUserApi
import data.CommunityTopic
import data.CustomUserProfile
import data.ProfileComment
import data.ProfileCommentsResponse
import data.UserSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Screen-owned state: leaving the screen cancels its scope; switching threads cancels stale reads. */
internal class MessageBoardState(
    private val scope: CoroutineScope,
    // 列表缓存读写可注入（测试传内存实现）；默认走 OfflineCache
    readListCache: suspend () -> String? = {
        OfflineCache.getEntry(OfflineCache.Type.MESSAGE_BOARD, "public_list")?.content
    },
    reserveListWrite: suspend () -> (suspend (String) -> Unit) = {
        val ticket = OfflineCache.captureWrite(OfflineCache.Type.MESSAGE_BOARD, "public_list")
        val publish: suspend (String) -> Unit = { json -> OfflineCache.put(ticket, json) }
        publish
    },
    private val preferences: BoardPreferences = AppBoardPreferences,
    private val cookies: () -> String? = WikiAuthHelper::getWikiCookies,
    // An explicit board refresh/re-entry must not resurrect an account rejected by a
    // private endpoint just because the exact same cookie was cached for 60 seconds.
    fetchSession: suspend (String) -> ApiResult<UserSession> = { CustomUserApi.fetchSession(it, forceRefresh = true) },
    fetchProfile: suspend (Long) -> ApiResult<CustomUserProfile?> = { CustomUserApi.fetchProfile(wikiId = it) },
    fetchPage: suspend (String?, Long?, Long?) -> ApiResult<ProfileCommentsResponse> = { cursor, rootId, focusId ->
        CustomUserApi.fetchComments(bid = "__public__", before = cursor, rootId = rootId, focusId = focusId)
    },
    private val post: suspend (String, PendingBoardPost, String?, String) -> ApiResult<ProfileComment> = { target, pending, cookie, guestId ->
        CustomUserApi.postComment(target, pending.content, cookie, pending.authorName, pending.requestId, guestId, pending.replyToId)
    },
    now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val deleteRemote: suspend (Long, String) -> ApiResult<Unit> = CustomUserApi::deleteComment,
    private val textFor: (Int, String) -> String = { _, fallback -> fallback },
    private val errorText: (ApiResult.Error) -> String = { it.message },
    private val invalidateListCache: suspend () -> Unit = { OfflineCache.invalidate(OfflineCache.Type.MESSAGE_BOARD, "public_list") },
    source: CommunitySource? = null,
    private val socialFactory: (() -> CommunityState)? = null
) {
    private val identity = BoardIdentity(scope, cookies, now, fetchSession, fetchProfile, ::identityChanged)
    private val pages = BoardPages(
        scope, readListCache, reserveListWrite, fetchPage, source,
        onDiscovered = ::enterCommunity,
        onDiscussionLoaded = ::discussionLoaded,
        onUnavailable = ::discussionUnavailable,
        onError = ::pageFailed
    )

    val userInfo get() = identity.user
    val profile get() = identity.profile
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
    var error by mutableStateOf<String?>(null)
        private set
    var community by mutableStateOf(source?.let { newCommunity() })
        private set
    // An unfinished legacy draft keeps its original transport. It must still respect the
    // current viewer's privacy rules once a community-capable server has been discovered.
    var viewer by mutableStateOf(community)
        private set
    val canContinueAsGuest get() = identity.signedOut && !postingAsGuest
    val viewerPending: Boolean get() =
        (pages.discoveryUnverified && identity.hasCookie) ||
            (viewer != null && ((!identityLoaded && !(identity.signedOut && postingAsGuest)) ||
                (userInfo != null && viewer?.rules == null)))

    private fun newCommunity() = socialFactory?.invoke() ?: CommunityState(scope, cookies, ::handleSessionError)

    fun handleSessionError(result: ApiResult.Error) {
        error = errorText(result)
        identity.reject(result)
    }

    private fun enterCommunity() {
        viewer = newCommunity().also { social ->
            val owner = userInfo?.id
            val cookie = identityCookie
            if (owner != null && cookie != null) social.bind(owner, cookie)
        }
        bindDraftIdentity()
    }

    var published by mutableIntStateOf(0)
        private set
    private val drafts = BoardDraftStore({ preferences.draftsJson }, { preferences.draftsJson = it })
    private var draftVersion by mutableIntStateOf(0)
    private fun editable() = !posting && (postingAsGuest || (identityLoaded && cookies() == identityCookie))
    val postTitle: String get() { draftVersion; return if (postingAsGuest || cookies() == identityCookie) drafts.get(null).title else "" }
    val postTopic: CommunityTopic get() {
        draftVersion
        if (!postingAsGuest && (!identityLoaded || cookies() != identityCookie)) return filter.topic ?: CommunityTopic.GENERAL
        return CommunityTopic.entries.find { it.wire == drafts.get(null).topic } ?: filter.topic ?: CommunityTopic.GENERAL
    }
    fun editPost(title: String, topic: CommunityTopic) {
        if (community == null || threadId != null || !editable() || title.length > 60 || title.any { it in "\r\n\u2028\u2029" }) return
        drafts.editPost(title, topic.wire)
        draftVersion++
    }

    fun changeFilter(value: CommunityFilter) {
        if (community == null || threadId != null || posting || deletingId != null || value == filter) return
        pages.resetList(value)
        error = null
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
                if (community != null && threadId == null && drafts.get(null).topic == null) {
                    drafts.editPost(postTitle, postTopic.wire)
                }
                drafts.edit(threadId, value)
                draftVersion++
            }
        }
    private val guestId = preferences.guestId?.takeIf { it.isNotBlank() }
        ?: UUID.randomUUID().toString().also { preferences.guestId = it }

    /** 登录用户可选择以匿名（访客）身份发言；跨会话记忆 */
    var postingAsGuest by mutableStateOf(preferences.postAsGuest)
        private set

    val replyTargetBlocked: Boolean get() {
        if (viewer?.blocked(root?.authorWikiUserId) == true) return true
        val target = replyTarget ?: return false
        val author = target.authorWikiUserId ?: comments.find { it.id == target.id }?.authorWikiUserId
        return viewer?.blocked(author) == true
    }
    val canSend: Boolean
        get() = !viewerPending && canSubmitDraft && !replyTargetUnavailable && !replyTargetBlocked

    private val canSubmitDraft: Boolean
        get() {
            if (posting || loading || deletingId != null) return false
            if (!postingAsGuest && !identityLoaded) return false
            val discussionAcceptsReplies = threadId == null || root?.deleted == false
            return discussionAcceptsReplies && draft.isNotBlank() && (community == null || threadId != null || postTitle.isNotBlank())
        }

    fun togglePostingAsGuest() {
        if (posting || drafts.get(threadId).pending != null) {
            error = if (posting) textFor(R.string.core_ui_posting, "留言正在发送，暂时无法切换身份。")
                else textFor(R.string.core_ui_pending, "上次发送结果待确认，重试仍使用原身份。")
            return
        }
        postingAsGuest = !postingAsGuest
        if (identity.signedOut && postingAsGuest) error = null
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
        // Capability belongs to the server. The editor and retry namespace belong to
        // this author and this discussion, including when the cookie changes in place.
        if (owner != null) {
            community = viewer?.takeUnless { drafts.hasLegacyDraft(owner, threadId) }
        }
        drafts.useIdentity(if (community != null && owner != null) "community:$owner" else owner)
        draftVersion++
    }

    private var resumePending = false

    init {
        refresh()
    }

    fun syncIdentity() {
        if (resumePending && !mutating) {
            refreshBoard(keepFocus = true)
        } else identity.sync()
    }

    private val mutating get() = posting || deletingId != null || viewer?.busy == true

    fun resumeBoard() {
        // Defer same-cookie revalidation during writes rather than discarding a receipt.
        // A changed account still invalidates the previous generation immediately.
        resumePending = viewer != null || identity.hasCookie || pages.discoveryUnverified
        syncIdentity()
    }

    private fun identityChanged() {
        replyTarget = null
        if (!identityLoaded) {
            viewer?.reset()
            identity.failure?.let { error = errorText(it) }
        } else {
            val owner = userInfo
            if (owner != null) viewer?.bind(owner.id, checkNotNull(identityCookie))
        }
        bindDraftIdentity()
        if (identityLoaded || postingAsGuest) restoreReplyTarget()
    }

    fun updateNickname(value: String) {
        if (posting || value.length > 20) return
        if (drafts.get(threadId).retryFor(threadId) != null) {
            error = textFor(R.string.core_ui_pending, "上次发送结果待确认，重试仍使用原身份。")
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
        error = null
        pages.selectThread(id, initialRoot, focus)
        bindDraftIdentity()
        restoreReplyTarget()
        pages.refresh(keepFocus = true)
    }

    fun closeThread() {
        if (posting || deletingId != null) return
        error = null
        pages.selectThread(null)
        replyTarget = null
        bindDraftIdentity()
        if (!pages.hasList || pages.discoveryUnverified) refresh()
    }

    fun selectReply(comment: ProfileComment?) {
        if (!postingAsGuest && cookies() != identityCookie) { syncIdentity(); return }
        if ((identityLoaded || postingAsGuest) && !posting && root?.deleted != true && comment?.deleted != true) {
            replyTarget = comment
            drafts.selectTarget(threadId, comment?.id, comment?.displayAuthor()?.takeIf { viewer == null },
                comment?.authorWikiUserId)
            draftVersion++
        }
    }

    private fun restoreReplyTarget() {
        val stored = drafts.get(threadId)
        replyTarget = stored.replyToId?.let { id ->
            comments.find { it.id == id } ?: ProfileComment(id = id, authorBid = "#$id",
                authorWikiUserId = stored.replyToWikiId, authorName = stored.replyToName.takeIf { viewer == null }, content = "")
        }
        if ((identityLoaded || postingAsGuest) && (root?.deleted == true || replyTarget?.deleted == true)) {
            drafts.markTargetUnavailable(threadId)
            draftVersion++
        }
    }

    private fun discussionUnavailable() {
        viewer?.clearActivity()
    }

    private fun pageFailed(result: ApiResult.Error) {
        if (result.invalidatesDiscussion()) replyTarget = null
        error = errorText(result)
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
        resumePending = false
        error = null
        identity.refresh()
        pages.refresh(keepFocus)
    }

    // A confirmed mutation changes content, not the session. Rebinding here would
    // discard the private list's return position and reload unrelated account data.
    private fun refreshAfterWrite() {
        if (resumePending) refreshBoard(keepFocus = false) else pages.refresh()
    }

    fun finishFocusScroll() = pages.finishFocusScroll()

    fun loadMore() {
        if (mutating || loading || nextCursor == null) return
        error = null
        pages.more()
    }

    fun send() {
        if (!canSend) return
        val selected = threadId
        val cookie = if (postingAsGuest) null else cookies()
        if (!postingAsGuest && cookie != identityCookie) {
            identity.refresh()
            error = textFor(R.string.core_ui_changed_unsent, "登录身份已切换，本次未发送")
            return
        }
        val authorName = if (cookie.isNullOrBlank()) nickname.trim().ifBlank { null } else null
        val actor = drafts.currentOwner ?: return
        val submissionSource = pages.transport.takeIf { community != null }
        val ownerId = if (cookie.isNullOrBlank()) null else userInfo?.id ?: return
        val submissionActor = if (ownerId == null) "guest:$guestId" else "wiki:$ownerId"
        val authToken = identity.generation
        val targetBid = root?.targetBid ?: "__public__"
        val previousRequest = drafts.get(selected).pending?.requestId
        val pending = try { drafts.prepare(selected, authorName, actor, submissionActor, targetBid) }
            catch (e: DraftBlocked) { error = textFor(e.label, "留言未发送"); return }
        // Only unlock a newly created request known not to have reached the server.
        // A failed retry says nothing about whether the original request was accepted.
        fun unsent() {
            if (previousRequest == pending.requestId) return
            drafts.acknowledge(selected, pending.requestId, actor, sent = false)
            draftVersion++
        }
        draftVersion++
        posting = true; error = null
        scope.launch {
            try {
                if (!withContext(Dispatchers.IO) { preferences.flushDrafts() }) {
                    unsent()
                    error = textFor(R.string.core_ui_draft_error, "待发送留言保存失败")
                    return@launch
                }
                if (!postingAsGuest && (authToken != identity.generation || cookies() != cookie)) {
                    unsent()
                    error = textFor(R.string.core_ui_changed_unsent, "登录身份已切换，本次未发送")
                    return@launch
                }
                val response = if (submissionSource == null) post(pending.targetBid ?: targetBid, pending, cookie, guestId)
                    else submissionSource.publish(pending, cookie?.takeIf { it.isNotBlank() }, ownerId, guestId)
                if (!postingAsGuest && (authToken != identity.generation || cookies() != cookie)) {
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
                        if (submissionSource == null && viewer != null) bindDraftIdentity()
                        if (submissionSource != null && selected == null) {
                            published++
                            pages.resetList(CommunityFilter(CommunityTopic.entries.find { it.wire == pending.topic }))
                        }
                        refreshAfterWrite()
                    }
                    is ApiResult.Error -> {
                        if (ownerId != null) handleSessionError(result) else error = errorText(result)
                        if (result.apiCode in setOf("IDEMPOTENT_RESULT_DELETED", "IDEMPOTENT_RESULT_HIDDEN")) {
                            drafts.acknowledge(selected, pending.requestId, actor)
                            draftVersion++
                            error = textFor(R.string.core_ui_posted_removed, "此前的留言已发送，但现在已被删除或隐藏。")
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
        deletingId = comment.id; error = null
        scope.launch {
            var success = false
            try {
                if (!identity.owns(token)) return@launch
                when (val result = deleteRemote(comment.id, cookie)) {
                    is ApiResult.Success -> {
                        success = true
                        withContext(kotlinx.coroutines.NonCancellable) { invalidateListCache() }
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
