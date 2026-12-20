package com.nekolaska.calabiyau.core.navigation

import com.nekolaska.calabiyau.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.util.bestEffort
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import com.nekolaska.calabiyau.core.wiki.WikiUserApi
import data.ApiResult
import data.CustomUserApi
import data.CommunityTopic
import data.CustomUserProfile
import data.ProfileComment
import data.ProfileCommentsResponse
import data.SharedJson
import data.UserSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

internal fun ApiResult.Error.sessionRejected() = invalidatesNotificationSession() || apiCode == "IDENTITY_CHANGED"

internal data class BoardPage(
    val comments: List<ProfileComment> = emptyList(),
    val root: ProfileComment? = null,
    val nextCursor: String? = null,
    val total: Int = 0,
    val pinned: List<ProfileComment> = emptyList()
) {
    fun withRoot(updated: ProfileComment): BoardPage {
        val present = comments.any { it.id == updated.id }
        val remove = updated.deleted && updated.replyCount == 0
        return copy(
            pinned = if (remove || updated.deleted || updated.pinnedAt == null) pinned.filterNot { it.id == updated.id }
                else pinned.map { if (it.id == updated.id) updated else it },
            comments = if (remove) comments.filterNot { it.id == updated.id }
                else comments.map { if (it.id == updated.id) updated else it },
            total = (total - if (present && remove) 1 else 0).coerceAtLeast(0)
        )
    }

    fun afterDelete(comment: ProfileComment): BoardPage {
        fun ProfileComment.deletedCopy() = copy(deleted = true, content = "该留言已删除", authorBid = "", authorWikiUserId = null,
            authorName = "已删除留言", authorTag = null, authorAvatarUrl = null, replyToName = null, replyToTag = null,
            title = null, replyPreview = null, replyToWikiId = null, likeCount = 0)
        val newRoot = when {
            root?.id == comment.id -> root.deletedCopy()
            root != null && root.id == comment.rootId && !comment.deleted -> root.copy(replyCount = (root.replyCount - 1).coerceAtLeast(0))
            else -> root
        }
        val updated = comments.map {
            when {
                it.id == comment.id -> it.deletedCopy()
                it.replyToId == comment.id -> it.copy(replyToName = "已删除留言", replyToTag = null, replyPreview = null, replyToWikiId = null)
                else -> it
            }
        }
        val page = copy(comments = updated, root = newRoot)
        return if (root == null && comment.rootId == null) page.withRoot(comment.deletedCopy()) else page
    }

    fun afterLoadFailure(error: ApiResult.Error): BoardPage =
        if (error.invalidatesDiscussion()) BoardPage() else this
}

/** Screen-owned state: leaving the screen cancels its scope; switching threads cancels stale reads. */
internal class MessageBoardState(
    private val scope: CoroutineScope,
    // 列表缓存读写可注入（测试传内存实现）；默认走 OfflineCache
    private val readListCache: suspend () -> String? = {
        OfflineCache.getEntry(OfflineCache.Type.MESSAGE_BOARD, "public_list")?.content
    },
    private val reserveListWrite: suspend () -> (suspend (String) -> Unit) = {
        val ticket = OfflineCache.captureWrite(OfflineCache.Type.MESSAGE_BOARD, "public_list")
        val publish: suspend (String) -> Unit = { json -> OfflineCache.put(ticket, json) }
        publish
    },
    private val preferences: BoardPreferences = AppBoardPreferences,
    private val cookies: () -> String? = WikiAuthHelper::getWikiCookies,
    // An explicit board refresh/re-entry must not resurrect an account rejected by a
    // private endpoint just because the exact same cookie was cached for 60 seconds.
    private val fetchSession: suspend (String) -> ApiResult<UserSession> = { CustomUserApi.fetchSession(it, forceRefresh = true) },
    private val fetchProfile: suspend (Long) -> ApiResult<CustomUserProfile?> = { CustomUserApi.fetchProfile(wikiId = it) },
    private val fetchPage: suspend (String?, Long?, Long?) -> ApiResult<ProfileCommentsResponse> = { cursor, rootId, focusId ->
        CustomUserApi.fetchComments(bid = "__public__", before = cursor, rootId = rootId, focusId = focusId)
    },
    private val post: suspend (String, PendingBoardPost, String?, String) -> ApiResult<ProfileComment> = { target, pending, cookie, guestId ->
        CustomUserApi.postComment(target, pending.content, cookie, pending.authorName, pending.requestId, guestId, pending.replyToId)
    },
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val deleteRemote: suspend (Long, String) -> ApiResult<Unit> = CustomUserApi::deleteComment,
    private val textFor: (Int, String) -> String = { _, fallback -> fallback },
    private val errorText: (ApiResult.Error) -> String = { it.message },
    private val invalidateListCache: suspend () -> Unit = { OfflineCache.invalidate(OfflineCache.Type.MESSAGE_BOARD, "public_list") },
    source: CommunitySource? = null,
    private val socialFactory: (() -> CommunityState)? = null
) {
    private var activeSource = source
    var userInfo by mutableStateOf<WikiUserApi.UserInfo?>(null)
        private set
    var profile by mutableStateOf<CustomUserProfile?>(null)
        private set
    var identityLoaded by mutableStateOf(false)
        private set
    private var preferredNickname by mutableStateOf(preferences.nickname.orEmpty())
    val nickname: String
        get() {
            draftVersion
            val retry = drafts.get(threadId).retryFor(threadId) ?: return preferredNickname
            return retry.authorName.orEmpty()
        }
    var comments by mutableStateOf<List<ProfileComment>>(emptyList())
        private set
    var pinned by mutableStateOf<List<ProfileComment>>(emptyList())
        private set
    var root by mutableStateOf<ProfileComment?>(null)
        private set
    var threadId by mutableStateOf<Long?>(null)
        private set
    var replyTarget by mutableStateOf<ProfileComment?>(null)
        private set
    var nextCursor by mutableStateOf<String?>(null)
        private set
    var total by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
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
    private var discoveryUnverified by mutableStateOf(false)
    var verifyingIdentity by mutableStateOf(false)
        private set
    private var signedOut by mutableStateOf(false)
    val canContinueAsGuest get() = signedOut && !postingAsGuest
    val viewerPending: Boolean get() =
        (discoveryUnverified && !observedCookie.isNullOrBlank()) ||
            (viewer != null && ((!identityLoaded && !(signedOut && postingAsGuest)) ||
                (userInfo != null && viewer?.rules == null)))

    private fun newCommunity() = socialFactory?.invoke() ?: CommunityState(scope, cookies, ::handleSessionError)

    fun handleSessionError(result: ApiResult.Error) {
        error = errorText(result)
        if (!result.sessionRejected()) return
        authGeneration++
        identityJob?.cancel()
        nextIdentityRetryAt = Long.MAX_VALUE
        verifyingIdentity = false
        clearIdentity()
        signedOut = result.httpStatus == 401
    }
    private fun enterCommunity() {
        if (viewer == null) {
            viewer = newCommunity().also { social ->
                val owner = userInfo?.id
                val cookie = identityCookie
                if (identityLoaded && owner != null && cookie != null) social.bind(owner, cookie)
            }
            threadPages.clear()
        }
        // Read live quotes and author IDs even while finishing an old draft.
        if (activeSource == null) activeSource = CommunitySource()
        bindDraftIdentity()
    }
    var filter by mutableStateOf(CommunityFilter())
        private set
    var published by mutableIntStateOf(0)
        private set
    var pageRevision by mutableIntStateOf(0)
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
        cancelRead()
        filter = value
        boardPage = null; pageLoaded = false
        restorePage(BoardPage())
        load(null)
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
    private var boardPage: BoardPage? = null
    private val threadPages = mutableMapOf<Long, BoardPage>()
    private var pageLoaded = false
    private var listJob: Job? = null
    private var generation = 0
    private var identityCookie: String? = null
    private var identityJob: Job? = null
    private var authGeneration = 0
    private var observedCookie: String? = null
    private var nextIdentityRetryAt = Long.MAX_VALUE
    var focusedReplyId by mutableStateOf<Long?>(null)
        private set
    var focusScrollPending by mutableStateOf(false)
        private set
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
        if (signedOut && postingAsGuest) error = null
        preferences.postAsGuest = postingAsGuest
        bindDraftIdentity()
        restoreReplyTarget()
        if (!postingAsGuest && !identityLoaded) refreshIdentity()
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

    /** 上次发言身份的缓存文案，身份识别完成前先展示，避免转圈等待 */
    val cachedIdentityLabel: String?
        get() = preferences.lastIdentity?.takeIf { it.isNotBlank() }

    init {
        refresh()
    }

    fun syncIdentity() {
        if (cookies() != observedCookie || (!identityLoaded && identityJob?.isActive != true && now() >= nextIdentityRetryAt)) refreshIdentity()
    }

    fun resumeBoard() {
        // A stable Cookie does not prove the server session or privacy rules are still valid.
        if (viewer != null && !posting && deletingId == null && viewer?.busy != true) refresh()
        else syncIdentity()
    }

    private fun clearIdentity() {
        viewer?.reset()
        identityLoaded = false
        identityCookie = null
        userInfo = null
        profile = null
        replyTarget = null
        bindDraftIdentity()
    }

    private fun refreshIdentity() {
        val token = ++authGeneration
        identityJob?.cancel()
        nextIdentityRetryAt = Long.MAX_VALUE
        signedOut = false
        clearIdentity()
        val cookie = cookies()
        observedCookie = cookie
        verifyingIdentity = true
        identityJob = scope.launch {
            try {
                if (!cookie.isNullOrBlank()) {
                    val result = fetchSession(cookie)
                    if (token != authGeneration || cookies() != cookie) return@launch
                    when (result) {
                        is ApiResult.Success -> {
                            userInfo = WikiUserApi.UserInfo(result.value.wikiUserId, result.value.bid)
                            viewer?.bind(result.value.wikiUserId, cookie)
                        }
                        is ApiResult.Error -> {
                            error = errorText(result)
                            signedOut = result.httpStatus == 401
                            if (!result.sessionRejected()) nextIdentityRetryAt = now() + 20_000
                            return@launch
                        }
                    }
                }
                if (token != authGeneration || cookies() != cookie) return@launch
                identityCookie = cookie
                identityLoaded = true
                verifyingIdentity = false
                bindDraftIdentity()
                preferences.lastIdentity = userInfo?.name ?: "访客"
                restoreReplyTarget()
                userInfo?.let { user ->
                    when (val result = fetchProfile(user.id)) {
                        is ApiResult.Success -> if (token == authGeneration && cookies() == cookie) profile = result.value
                        is ApiResult.Error -> Unit
                    }
                }
            } finally {
                if (token == authGeneration) {
                    verifyingIdentity = false
                    if (cookies() != cookie) clearIdentity()
                }
            }
        }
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
        if (posting || deletingId != null) return
        focusedReplyId = null
        focusScrollPending = false
        savePage()
        cancelRead()
        threadId = comment.rootId ?: comment.id
        bindDraftIdentity()
        val cached = threadPages[threadId]
        pageLoaded = cached != null
        restorePage(cached ?: BoardPage(root = if (comment.rootId == null) comment else null))
        restoreReplyTarget()
        load(null)
    }

    fun closeThread() {
        if (posting || deletingId != null) return
        focusedReplyId = null
        focusScrollPending = false
        savePage()
        cancelRead()
        threadId = null; root = null; replyTarget = null
        bindDraftIdentity()
        val cached = boardPage
        pageLoaded = cached != null
        restorePage(cached ?: BoardPage())
        if (cached == null) refresh()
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

    private fun page() = BoardPage(comments, root, nextCursor, total, pinned)
    private fun restorePage(page: BoardPage) {
        comments = page.comments; root = page.root; nextCursor = page.nextCursor; total = page.total
        pinned = page.pinned
    }
    private fun savePage() {
        if (!pageLoaded) return
        val id = threadId
        if (id == null) boardPage = page() else if (viewer == null) threadPages[id] = page()
    }
    private fun cancelRead() {
        generation++
        listJob?.cancel()
        loading = false; error = null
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
    private fun updateCachedRoot() {
        root?.let { boardPage = boardPage?.withRoot(it) }
    }

    fun refresh() {
        if (posting || deletingId != null) return
        refreshIdentity()
        focusedReplyId = null
        focusScrollPending = false
        load(null)
    }

    fun openNotification(rootId: Long, commentId: Long) {
        if (posting || deletingId != null) return
        savePage(); cancelRead()
        threadId = rootId
        bindDraftIdentity()
        val cached = threadPages[rootId]
        pageLoaded = cached != null
        restorePage(cached ?: BoardPage())
        restoreReplyTarget()
        focusedReplyId = commentId
        focusScrollPending = true
        load(null, commentId)
    }

    fun finishFocusScroll() { focusScrollPending = false }

    fun loadMore() {
        if (loading || posting || deletingId != null) return
        nextCursor?.let { load(it) }
    }

    private fun load(cursor: String?, focusId: Long? = null) {
        listJob?.cancel()
        val token = ++generation
        val selected = threadId
        val discovery = activeSource == null && cursor == null && selected == null
        if (discovery) discoveryUnverified = true
        var networkSucceeded = false

        // Only the legacy board has a disk cache. With a login cookie, keep cached
        // rows behind the privacy gate until the live capability check completes.
        if (activeSource == null && cursor == null && focusId == null && selected == null && comments.isEmpty()) {
            scope.launch {
                readListCache()?.let { cached ->
                    bestEffort {
                        val data = SharedJson.decodeFromString<ProfileCommentsResponse>(cached)
                        if (token == generation && !networkSucceeded && comments.isEmpty() && data.comments.isNotEmpty()) {
                            comments = data.comments
                            root = data.root
                            pinned = data.pinnedComments
                            total = data.total
                            nextCursor = data.nextCursor
                            pageLoaded = true
                            if (!viewerPending) loading = false
                        }
                    }
                }
            }
        }

        loading = true; error = null
        listJob = scope.launch {
            try {
                val publish = if (activeSource == null && cursor == null && focusId == null && selected == null) reserveListWrite() else null
                val source = activeSource
                val response = if (source == null) fetchPage(cursor, selected, focusId)
                    else source.page(filter, selected, cursor, focusId)
                when (val result = response) {
                    is ApiResult.Success -> if (token == generation) {
                        val data = result.value
                        if (discovery) {
                            discoveryUnverified = false
                            if (data.communityEnabled) enterCommunity()
                            else {
                                viewer?.reset()
                                viewer = null
                            }
                        }
                        networkSucceeded = true
                        comments = if (cursor == null) data.comments else (comments + data.comments).distinctBy { it.id }
                        pageLoaded = true
                        nextCursor = data.nextCursor; total = data.total
                        root = data.root
                        pinned = data.pinnedComments
                        if (cursor == null) pageRevision++
                        if (selected != null) restoreReplyTarget()
                        val target = replyTarget
                        if ((identityLoaded || postingAsGuest) && target != null && cursor == null &&
                            focusId == null && !data.hasMore && comments.none { it.id == target.id }) {
                            drafts.markTargetUnavailable(threadId)
                            draftVersion++
                        }
                        updateCachedRoot()
                        savePage()
                        if (!data.communityEnabled) publish?.invoke(SharedJson.encodeToString(data))
                    }
                    is ApiResult.Error -> if (token == generation) {
                        error = errorText(result)
                        if (focusId != null && result.apiCode == "FOCUS_UNAVAILABLE") {
                            viewer?.clearActivity()
                            focusedReplyId = null
                            focusScrollPending = false
                            load(null)
                            return@launch
                        }
                        if (selected != null && result.invalidatesDiscussion()) {
                            if (viewer != null) {
                                boardPage = boardPage?.let { old ->
                                    old.copy(comments = old.comments.filterNot { it.id == selected }, pinned = old.pinned.filterNot { it.id == selected })
                                }
                                viewer?.clearActivity()
                            }
                            restorePage(page().afterLoadFailure(result))
                            threadPages.remove(selected)
                            pageLoaded = false
                        }
                    }
                }
            } finally {
                if (token == generation) {
                    loading = false
                }
            }
        }
    }

    fun send() {
        if (!canSend) return
        val selected = threadId
        val cookie = if (postingAsGuest) null else cookies()
        if (!postingAsGuest && cookie != identityCookie) {
            refreshIdentity()
            error = textFor(R.string.core_ui_changed_unsent, "登录身份已切换，本次未发送")
            return
        }
        val authorName = if (cookie.isNullOrBlank()) nickname.trim().ifBlank { null } else null
        val actor = drafts.currentOwner ?: return
        val submissionSource = activeSource.takeIf { community != null }
        val ownerId = if (cookie.isNullOrBlank()) null else userInfo?.id ?: return
        val submissionActor = if (ownerId == null) "guest:$guestId" else "wiki:$ownerId"
        val authToken = authGeneration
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
                if (!postingAsGuest && (authToken != authGeneration || cookies() != cookie)) {
                    unsent()
                    error = textFor(R.string.core_ui_changed_unsent, "登录身份已切换，本次未发送")
                    return@launch
                }
                val response = if (submissionSource == null) post(pending.targetBid ?: targetBid, pending, cookie, guestId)
                    else submissionSource.publish(pending, cookie?.takeIf { it.isNotBlank() }, ownerId, guestId)
                if (!postingAsGuest && (authToken != authGeneration || cookies() != cookie)) {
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
                            filter = CommunityFilter(CommunityTopic.entries.find { it.wire == pending.topic })
                            boardPage = null; restorePage(BoardPage()); pageLoaded = false
                        }
                        load(null)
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
        val token = authGeneration
        deletingId = comment.id; error = null
        scope.launch {
            var success = false
            try {
                when (val result = deleteRemote(comment.id, cookie)) {
                    is ApiResult.Success -> {
                        success = true
                        cancelRead()
                        withContext(kotlinx.coroutines.NonCancellable) { invalidateListCache() }
                        // Commit the server-confirmed tombstone locally before attempting a read.
                        restorePage(page().afterDelete(comment))
                        if (identityLoaded && cookie == identityCookie && (root?.deleted == true || replyTarget?.id == comment.id)) {
                            drafts.markTargetUnavailable(threadId)
                            draftVersion++
                        }
                        if (threadId == null) {
                            threadPages[comment.id]?.let { threadPages[comment.id] = it.afterDelete(comment) }
                        }
                        updateCachedRoot()
                        savePage()
                    }
                    is ApiResult.Error -> if (token == authGeneration && cookies() == cookie) handleSessionError(result)
                }
            } finally { deletingId = null }
            if (success) refresh()
        }
    }
}
