package com.nekolaska.calabiyau.core.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.util.bestEffort
import data.ApiResult
import data.ProfileComment
import data.ProfileCommentsResponse
import data.SharedJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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

/** Public rows and navigation only. Account-specific state never enters a cached page. */
internal class BoardPages(
    private val scope: CoroutineScope,
    private val readListCache: suspend () -> String?,
    private val reserveListWrite: suspend () -> (suspend (String) -> Unit),
    private val fetchPage: suspend (String?, Long?, Long?) -> ApiResult<ProfileCommentsResponse>,
    source: CommunitySource?,
    private val onDiscovered: () -> Unit,
    private val onDiscussionLoaded: (complete: Boolean) -> Unit,
    private val onUnavailable: () -> Unit,
    private val onError: (ApiResult.Error) -> Unit
) {
    var transport = source
        private set
    var current by mutableStateOf(BoardPage())
        private set
    var threadId by mutableStateOf<Long?>(null)
        private set
    var filter by mutableStateOf(CommunityFilter())
        private set
    var revision by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    var discoveryUnverified by mutableStateOf(false)
        private set
    var focusedReplyId by mutableStateOf<Long?>(null)
        private set
    var focusScrollPending by mutableStateOf(false)
        private set

    private var list: BoardPage? = null
    private val legacyThreads = mutableMapOf<Long, BoardPage>()
    private var readJob: Job? = null
    private var generation = 0L

    fun finishFocusScroll() { focusScrollPending = false }

    private fun cancelRead() {
        generation++
        readJob?.cancel()
        loading = false
    }

    fun resetList(value: CommunityFilter) {
        cancelRead()
        filter = value
        list = null
        current = BoardPage()
    }

    fun selectThread(id: Long?, root: ProfileComment? = null, focus: Long? = null) {
        cancelRead()
        threadId = id
        focusedReplyId = focus
        focusScrollPending = focus != null
        current = if (id == null) list ?: BoardPage() else legacyThreads[id] ?: BoardPage(root = root)
    }

    val hasList get() = list != null

    private fun save(page: BoardPage) {
        current = page
        val id = threadId
        if (id == null) {
            list = page
        } else {
            page.root?.let { list = list?.withRoot(it) }
            if (transport == null) legacyThreads[id] = page
        }
    }

    fun confirmDelete(comment: ProfileComment) {
        cancelRead()
        save(current.afterDelete(comment))
        if (threadId == null) {
            legacyThreads[comment.id]?.let { legacyThreads[comment.id] = it.afterDelete(comment) }
        }
    }

    fun refresh(keepFocus: Boolean = false) {
        if (!keepFocus) {
            focusedReplyId = null
            focusScrollPending = false
        }
        load(null, focusedReplyId)
    }

    fun more() {
        if (!loading && !discoveryUnverified) current.nextCursor?.let { load(it, null) }
    }

    private fun load(cursor: String?, focus: Long?) {
        cancelRead()
        val token = generation
        val selected = threadId
        val source = transport
        val discovery = source == null && cursor == null && selected == null
        if (discovery) discoveryUnverified = true
        loading = true
        // Only legacy first pages may be stored. A live response, including an
        // empty page, always wins, regardless of the order in which reads finish.
        if (discovery && current.comments.isEmpty()) {
            scope.launch {
                readListCache()?.let { cached ->
                    bestEffort {
                        val data = SharedJson.decodeFromString<ProfileCommentsResponse>(cached)
                        if (token == generation && discoveryUnverified && !data.communityEnabled &&
                            data.comments.isNotEmpty()) save(data.page())
                    }
                }
            }
        }

        readJob = scope.launch {
            try {
                val publish = if (discovery) reserveListWrite() else null
                if (token != generation) return@launch
                val result = if (source == null) fetchPage(cursor, selected, focus)
                    else source.page(filter, selected, cursor, focus)
                if (token != generation) return@launch
                when (result) {
                    is ApiResult.Success -> {
                        val data = result.value
                        if (discovery) {
                            discoveryUnverified = false
                            if (data.communityEnabled) {
                                transport = CommunitySource()
                                legacyThreads.clear()
                                onDiscovered()
                            }
                        }
                        val page = data.page()
                        if (cursor == null) {
                            revision++
                            save(page)
                        } else {
                            save(page.copy(comments = (current.comments + page.comments).distinctBy { it.id }))
                        }
                        if (selected != null) onDiscussionLoaded(cursor == null && focus == null && !data.hasMore)
                        if (!data.communityEnabled) publish?.invoke(SharedJson.encodeToString(data))
                    }
                    is ApiResult.Error -> {
                        if (focus != null && result.apiCode == "FOCUS_UNAVAILABLE") {
                            onUnavailable()
                            refresh()
                            return@launch
                        }
                        if (selected != null && result.invalidatesDiscussion()) {
                            onUnavailable()
                            current = current.afterLoadFailure(result)
                            legacyThreads.remove(selected)
                            list = list?.let { old ->
                                val kept = old.comments.filterNot { it.id == selected }
                                old.copy(comments = kept, pinned = old.pinned.filterNot { it.id == selected },
                                    total = (old.total - (old.comments.size - kept.size)).coerceAtLeast(0))
                            }
                        }
                        onError(result)
                    }
                }
            } finally {
                if (token == generation) loading = false
            }
        }
    }

    private fun ProfileCommentsResponse.page() = BoardPage(comments, root, nextCursor, total, pinnedComments)
}
