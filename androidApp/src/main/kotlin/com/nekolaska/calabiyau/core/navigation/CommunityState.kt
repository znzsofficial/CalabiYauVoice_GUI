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
    }
) {
    private class Session(val owner: Long, val cookie: String)
    private var session: Session? = null
    private val states = mutableStateMapOf<Long, CommentInteraction>()
    private var writing: Job? = null
    private var bookmarkRead: Job? = null
    private var generation = 0L
    private var bookmarkGeneration = 0L
    var busy by mutableStateOf(false)
        private set
    var bookmarks by mutableStateOf<List<ProfileComment>>(emptyList())
        private set
    var next by mutableStateOf<String?>(null)
        private set
    var loadingBookmarks by mutableStateOf(false)
        private set
    var bookmarkError by mutableStateOf<ApiResult.Error?>(null)
        private set

    fun reset() {
        session = null
        generation++
        writing?.cancel()
        states.clear(); busy = false
        clearBookmarks()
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
                if (kind == InteractionKind.BOOKMARK) clearBookmarks()
            } finally { if (session === s) busy = false }
        }
    }

    fun clearBookmarks() {
        bookmarkGeneration++; bookmarkRead?.cancel()
        bookmarks = emptyList(); next = null; bookmarkError = null; loadingBookmarks = false
    }

    fun loadBookmarks() {
        val s = session ?: return
        if (!owns(s) || loadingBookmarks || (bookmarks.isNotEmpty() && next == null)) return
        val token = ++bookmarkGeneration
        loadingBookmarks = true; bookmarkError = null
        bookmarkRead = scope.launch {
            try {
                val result = saved(s.cookie, next)
                if (!owns(s) || token != bookmarkGeneration) return@launch
                when (result) {
                    is ApiResult.Error -> bookmarkError = result
                    is ApiResult.Success -> {
                        bookmarks = (bookmarks + result.value.comments).distinctBy { it.id }
                        next = result.value.nextCursor
                    }
                }
            } finally { if (token == bookmarkGeneration) loadingBookmarks = false }
        }
    }
}
