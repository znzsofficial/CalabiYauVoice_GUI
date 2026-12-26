package com.nekolaska.calabiyau.feature.community

import com.nekolaska.calabiyau.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import data.ApiResult
import data.CustomUserApi
import data.ReplyNotification
import data.ReplyNotificationsResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private const val INBOX_REUSE_MS = 30_000L

internal enum class NotificationFailure(val title: Int) {
    SIGN_IN(R.string.core_ui_signin),
    ACCOUNT_CHANGED(R.string.core_ui_changed),
    REFRESH(R.string.core_ui_notification_error),
    MORE(R.string.core_ui_notification_more_error),
    MARK_READ(R.string.core_ui_read_error)
}

internal data class NotificationIssue(val failure: NotificationFailure, val cause: ApiResult.Error? = null)

internal class BoardNotificationsState(
    private val scope: CoroutineScope,
    private val cookies: () -> String?,
    private val fetch: suspend (String, String?) -> ApiResult<ReplyNotificationsResponse> = CustomUserApi::fetchNotifications,
    private val read: suspend (String, Long?, Long?) -> ApiResult<ReplyNotificationsResponse> = CustomUserApi::readNotifications,
    private val captureSession: (String) -> (() -> Boolean) = { cookie -> { cookies() == cookie } },
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val onSessionRejected: (ApiResult.Error) -> Unit = {}
) {
    constructor(scope: CoroutineScope, onRejected: (ApiResult.Error) -> Unit = {}) : this(scope, WikiAuthHelper::getWikiCookies, captureSession = { cookie ->
        val ticket = WikiAuthHelper.beginCookieRequest(cookie)
        val isCurrent = { WikiAuthHelper.isCurrentRequest(ticket) }
        isCurrent
    }, onSessionRejected = onRejected)

    private class Account(val cookie: String, val isCurrent: () -> Boolean)

    /** The callbacks and read-all boundary belong to the first page that rendered them. */
    class ListOwner internal constructor(internal val latestId: Long?)

    var items by mutableStateOf<List<ReplyNotification>>(emptyList())
        private set
    var unread by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    var issue by mutableStateOf<NotificationIssue?>(null)
        private set
    var pageIssue by mutableStateOf<NotificationIssue?>(null)
        private set
    var nextCursor by mutableStateOf<String?>(null)
        private set
    var listOwner by mutableStateOf<ListOwner?>(null)
        private set
    private var account: Account? = null
    private var firstPageAt: Long? = null
    var initialization by mutableIntStateOf(0)
        private set

    val firstPageResolved get() = listOwner != null || issue != null || pageIssue != null || items.isNotEmpty()
    val stale: Boolean get() = pageIssue != null || issue?.failure == NotificationFailure.REFRESH ||
        issue?.failure == NotificationFailure.MARK_READ
    val canMarkRead: Boolean get() = !loading && listOwner != null && issue?.failure != NotificationFailure.MARK_READ

    fun syncAccount() {
        val cookie = cookies()?.takeUnless { it.isBlank() }
        val previous = account
        if (cookie == previous?.cookie && previous?.isCurrent?.invoke() != false) return
        account = cookie?.let { Account(it, captureSession(it)) }
        val changed = previous != null || issue?.failure == NotificationFailure.ACCOUNT_CHANGED
        clear()
        if (changed) issue = NotificationIssue(
            if (cookie == null) NotificationFailure.SIGN_IN else NotificationFailure.ACCOUNT_CHANGED
        )
        loading = false
    }

    fun initialize(unreadCount: Int?) {
        reset()
        initialization++
        if (unreadCount == null) {
            refresh()
            return
        }
        syncAccount()
        if (account != null) unread = unreadCount.coerceAtLeast(0)
    }

    fun openInbox() {
        syncAccount()
        val loadedAt = firstPageAt
        if (loadedAt != null && !stale && now() - loadedAt in 0L until INBOX_REUSE_MS) return
        refresh()
    }

    fun refresh() {
        syncAccount()
        val login = account
        if (login == null) clearWithIssue(NotificationFailure.SIGN_IN) else load(login, null)
    }

    /** Revoke old callbacks and in-flight reads even when the cookie did not change. */
    fun reset() {
        account = null
        loading = false
        clear()
    }

    fun canOpen(owner: ListOwner?, item: ReplyNotification): Boolean {
        val login = account ?: return false
        return !loading && owner != null && owner === listOwner && items.any { it === item } && ownsAccount(login)
    }

    fun more(owner: ListOwner?) {
        syncAccount()
        val login = account ?: return
        if (owner == null || owner !== listOwner) return
        nextCursor?.let { load(login, it) }
    }

    fun recover(displayed: NotificationIssue) {
        val failure = displayed.failure
        val currentIssue = if (failure == NotificationFailure.MORE) pageIssue else issue
        if (displayed !== currentIssue) return
        syncAccount()
        when (failure) {
            NotificationFailure.MORE -> if (pageIssue === displayed) more(listOwner) else refresh()
            // A missing write receipt is resolved by reading, without replaying the write.
            NotificationFailure.ACCOUNT_CHANGED, NotificationFailure.REFRESH, NotificationFailure.MARK_READ -> refresh()
            NotificationFailure.SIGN_IN -> Unit
        }
    }

    private fun load(login: Account, before: String?) {
        if (!ownsAccount(login) || loading) return
        if (before == null) firstPageAt = null
        loading = true
        scope.launch {
            try {
                if (!ownsAccount(login)) return@launch
                val result = fetch(login.cookie, before)
                currentCoroutineContext().ensureActive()
                if (!ownsAccount(login)) return@launch
                when (result) {
                    is ApiResult.Success -> {
                        items = if (before == null) result.value.notifications else (items + result.value.notifications).distinctBy { it.id }
                        unread = result.value.unreadCount
                        nextCursor = result.value.nextCursor
                        pageIssue = null
                        // Freeze the read-all boundary at the first page so notifications
                        // arriving while paging are not marked read without being displayed.
                        if (before == null) {
                            firstPageAt = now()
                            listOwner = ListOwner(result.value.latestId)
                            issue = null
                        }
                    }
                    is ApiResult.Error -> handleFailure(result, if (before == null) NotificationFailure.REFRESH else NotificationFailure.MORE)
                }
            } finally { if (account === login) loading = false }
        }
    }

    fun markRead(owner: ListOwner?, item: ReplyNotification? = null, onSuccess: () -> Unit = {}) {
        syncAccount()
        val login = account ?: return
        if (owner == null || owner !== listOwner || !ownsAccount(login) || !canMarkRead) return
        if (item != null && (item.read || items.none { it === item })) return
        val id = item?.id
        val boundary = if (id == null) owner.latestId else null
        if (id == null && boundary == null) return
        loading = true
        scope.launch {
            try {
                if (!ownsAccount(login)) return@launch
                val result = read(login.cookie, id, boundary)
                currentCoroutineContext().ensureActive()
                if (!ownsAccount(login)) return@launch
                when (result) {
                    is ApiResult.Success -> {
                        if (!result.value.success) {
                            issue = NotificationIssue(NotificationFailure.MARK_READ)
                            return@launch
                        }
                        items = items.map { if (it.id == id || (boundary != null && it.id <= boundary)) it.copy(read = true) else it }
                        if (boundary != null) listOwner = ListOwner(boundary)
                        val remaining = result.value.unreadCount
                        val expected = if (boundary != null) 0 else unread - 1
                        if (remaining != expected) firstPageAt = null
                        unread = remaining
                        onSuccess()
                    }
                    is ApiResult.Error -> handleFailure(result, NotificationFailure.MARK_READ)
                }
            } catch (e: CancellationException) {
                if (ownsAccount(login)) issue = NotificationIssue(NotificationFailure.MARK_READ)
                throw e
            } finally { if (account === login) loading = false }
        }
    }

    private fun ownsAccount(login: Account): Boolean {
        if (login !== account) return false
        if (login.isCurrent()) return true
        account = null
        clearWithIssue(NotificationFailure.ACCOUNT_CHANGED)
        loading = false
        return false
    }

    private fun handleFailure(error: ApiResult.Error, failure: NotificationFailure) {
        if (error.sessionRejected()) {
            clearWithIssue(NotificationFailure.SIGN_IN)
            onSessionRejected(error)
            return
        }
        val next = NotificationIssue(failure, error)
        if (failure == NotificationFailure.MORE) pageIssue = next
        else if (issue?.failure != NotificationFailure.MARK_READ) issue = next
    }

    private fun clearWithIssue(failure: NotificationFailure) {
        clear()
        issue = NotificationIssue(failure)
    }

    private fun clear() {
        firstPageAt = null
        items = emptyList()
        unread = 0
        nextCursor = null
        listOwner = null
        issue = null
        pageIssue = null
    }
}
