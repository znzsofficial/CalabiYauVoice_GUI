package com.nekolaska.calabiyau.feature.community

import com.nekolaska.calabiyau.core.wiki.CookieSessionGuard
import data.ApiResult
import data.ErrorKind
import data.ReplyNotification
import data.ReplyNotificationsResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BoardNotificationsStateTest {
    @Test
    fun summaryDefersLoadingAndEmptyPagesExpireFromTheLastSuccessfulRefresh() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var time = 0L
            var calls = 0
            val state = BoardNotificationsState(scope, { "A" }, { _, _ ->
                calls++
                ApiResult.Success(ReplyNotificationsResponse())
            }, now = { time })
            state.initialize(0)
            assertEquals(0, calls)
            assertFalse(state.canMarkRead)
            assertFalse(state.firstPageResolved)
            state.openInbox()
            assertTrue(state.firstPageResolved)
            time = 29_999L
            state.openInbox()
            assertEquals(1, calls)
            time++
            state.openInbox()
            assertEquals(2, calls)
            state.refresh()
            assertEquals(3, calls)
            state.initialize(null)
            state.openInbox()
            assertEquals(4, calls)
        } finally { scope.cancel() }
    }

    @Test
    fun initializationRevokesOldRowsAndPendingWritesEvenForTheSameAccount() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var cookie = "A"
            val calls = mutableListOf<String>()
            val receipt = CompletableDeferred<ApiResult<ReplyNotificationsResponse>>()
            val state = BoardNotificationsState(scope, { cookie }, { login, _ ->
                calls += login
                ApiResult.Success(ReplyNotificationsResponse(
                    notifications = listOf(ReplyNotification(9, 1, 2)), latestId = 9, unreadCount = 1, nextCursor = "8"))
            }, { _, _, _ -> receipt.await() })
            state.initialize(null)
            val owner = state.listOwner
            state.markRead(owner) { error("revoked write") }
            state.initialize(4)
            receipt.complete(ApiResult.Success(ReplyNotificationsResponse(success = true)))
            assertEquals(4, state.unread)
            assertFalse(state.loading)
            assertTrue(state.items.isEmpty())
            assertEquals(null, state.nextCursor)
            assertEquals(null, state.listOwner)
            state.more(owner)
            state.openInbox()
            cookie = "B"
            state.openInbox()
            assertEquals(listOf("A", "A", "B"), calls)
            state.initialize(3)
            cookie = ""
            state.syncAccount()
            assertEquals(0, state.unread)
        } finally { scope.cancel() }
    }

    @Test
    fun reopeningReusesConfirmedReadsButReloadsAfterNewArrivalsOrErrors() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var calls = 0
            var writes = 0
            val state = BoardNotificationsState(scope, { "A" }, { _, _ ->
                if (++calls == 3) ApiResult.Error("offline", ErrorKind.NETWORK)
                else ApiResult.Success(ReplyNotificationsResponse(
                    notifications = listOf(ReplyNotification(9, 1, 2), ReplyNotification(8, 1, 3)),
                    latestId = 9, unreadCount = 2))
            }, { _, _, _ ->
                if (++writes == 3) ApiResult.Error("missing receipt", ErrorKind.TIMEOUT)
                else ApiResult.Success(ReplyNotificationsResponse(success = true, unreadCount = 1))
            })
            state.openInbox()
            state.markRead(state.listOwner, state.items.first())
            state.openInbox()
            assertTrue(state.items.first().read)
            assertEquals(1, calls)
            state.markRead(state.listOwner)
            state.openInbox()
            assertEquals(2, calls)
            state.markRead(state.listOwner)
            state.openInbox()
            assertEquals(NotificationFailure.MARK_READ, state.issue?.failure)
            state.openInbox()
            assertEquals(null, state.issue)
            assertEquals(4, calls)
            assertEquals(3, writes)
        } finally { scope.cancel() }
    }

    @Test
    fun resetAfterBlockDiscardsPreviousInboxEvenWithTheSameCookie() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var calls = 0
            val old = CompletableDeferred<ApiResult<ReplyNotificationsResponse>>()
            val state = BoardNotificationsState(scope, { "account" }, { _, _ ->
                if (++calls == 1) old.await() else ApiResult.Success(ReplyNotificationsResponse())
            })
            state.refresh()
            state.reset()
            state.refresh()
            old.complete(ApiResult.Success(ReplyNotificationsResponse(
                notifications = listOf(ReplyNotification(9, 1, 2)), unreadCount = 1)))
            assertTrue(state.items.isEmpty())
            assertEquals(0, state.unread)
            assertFalse(state.loading)
        } finally { scope.cancel() }
    }

    @Test
    fun oldResponseCannotReplaceNewAccountOrUnlockItsRequest() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var cookie = "A"
            val a = CompletableDeferred<ApiResult<ReplyNotificationsResponse>>()
            val b = CompletableDeferred<ApiResult<ReplyNotificationsResponse>>()
            val state = BoardNotificationsState(scope, { cookie }, { value, _ ->
                if (value == "A") a.await() else b.await()
            })
            state.refresh()
            cookie = "B"
            state.refresh()
            a.complete(ApiResult.Success(ReplyNotificationsResponse(
                notifications = listOf(ReplyNotification(9, 1, 2)), unreadCount = 1)))
            assertTrue(state.loading)
            assertTrue(state.items.isEmpty())
            b.complete(ApiResult.Success(ReplyNotificationsResponse(
                notifications = listOf(ReplyNotification(10, 1, 3)), unreadCount = 1)))
            assertEquals(10L, state.items.single().id)
            assertFalse(state.loading)
        } finally { scope.cancel() }
    }

    @Test
    fun temporaryFailurePreservesListCursorUnreadAndReadAllBoundary() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var result: ApiResult<ReplyNotificationsResponse> = ApiResult.Success(ReplyNotificationsResponse(
                notifications = listOf(ReplyNotification(9, 1, 2)), unreadCount = 3, latestId = 9, nextCursor = "8"))
            var boundary: Long? = null
            val state = BoardNotificationsState(scope, { "cookie" }, { _, _ -> result }, { _, _, through ->
                boundary = through
                ApiResult.Success(ReplyNotificationsResponse(success = true, unreadCount = 0))
            })
            state.refresh()
            for (failure in listOf(ApiResult.Error("offline", ErrorKind.NETWORK), ApiResult.Error("busy", httpStatus = 503))) {
                result = failure
                state.more(state.listOwner)
                assertEquals(3, state.unread)
                assertEquals(9L, state.items.single().id)
                assertEquals("8", state.nextCursor)
                assertTrue(state.stale)
            }
            state.markRead(state.listOwner)
            assertEquals(9L, boundary)
            assertEquals(0, state.unread)
            assertEquals(NotificationFailure.MORE, state.pageIssue?.failure)
            result = ApiResult.Error("expired", httpStatus = 401)
            state.refresh()
            assertTrue(state.items.isEmpty())
            assertEquals(0, state.unread)
            assertFalse(state.stale)
            assertEquals(NotificationFailure.SIGN_IN, state.issue?.failure)
        } finally { scope.cancel() }
    }

    @Test
    fun recoveryKeepsTheFailedPageAndNeverRepeatsAMarkReadRequest() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val pages = mutableListOf<String?>()
            var cookie = "account-a"
            var pageAvailable = false
            var firstPageAvailable = true
            var readRequests = 0
            val state = BoardNotificationsState(
                scope,
                cookies = { cookie },
                fetch = { _, before ->
                    pages += before
                    when {
                        before == null && !firstPageAvailable -> ApiResult.Error("refresh timeout", ErrorKind.TIMEOUT)
                        before == null -> ApiResult.Success(ReplyNotificationsResponse(
                            notifications = listOf(ReplyNotification(9, 1, 2)), latestId = 9, nextCursor = "8"
                        ))
                        !pageAvailable -> ApiResult.Error("timeout", ErrorKind.TIMEOUT)
                        before == "8" -> ApiResult.Success(ReplyNotificationsResponse(
                            notifications = listOf(ReplyNotification(8, 1, 3)), latestId = 12, nextCursor = "7"
                        ))
                        else -> ApiResult.Success(ReplyNotificationsResponse(notifications = listOf(ReplyNotification(7, 1, 4))))
                    }
                },
                read = { _, id, boundary ->
                    assertEquals(null, id)
                    assertEquals(9L, boundary)
                    readRequests++
                    ApiResult.Error("receipt missing", ErrorKind.NETWORK)
                }
            )
            state.refresh()
            state.more(state.listOwner)
            assertEquals(NotificationFailure.MORE, state.pageIssue?.failure)
            pageAvailable = true
            state.recover(requireNotNull(state.pageIssue))
            assertEquals(listOf(null, "8", "8"), pages)
            assertEquals(listOf(9L, 8L), state.items.map { it.id })

            state.markRead(state.listOwner)
            assertEquals(NotificationFailure.MARK_READ, state.issue?.failure)
            assertEquals(listOf(9L, 8L), state.items.map { it.id })
            state.markRead(state.listOwner)
            state.markRead(state.listOwner, state.items.first())
            assertEquals(1, readRequests)
            assertTrue(state.canOpen(state.listOwner, state.items.first()))
            state.more(state.listOwner)
            assertEquals(listOf(9L, 8L, 7L), state.items.map { it.id })
            firstPageAvailable = false
            state.recover(requireNotNull(state.issue))
            assertEquals(NotificationFailure.MARK_READ, state.issue?.failure)
            assertEquals("receipt missing", state.issue?.cause?.message)
            assertFalse(state.canMarkRead)
            firstPageAvailable = true
            state.recover(requireNotNull(state.issue))
            assertEquals(listOf(null, "8", "8", "7", null, null), pages)
            assertEquals(1, readRequests)
            assertEquals(null, state.issue)

            pageAvailable = false
            state.more(state.listOwner)
            cookie = "account-b"
            state.recover(requireNotNull(state.pageIssue))
            assertEquals(listOf(null, "8", "8", "7", null, null, "8", null), pages)
            assertEquals(1, readRequests)
        } finally { scope.cancel() }
    }

    @Test
    fun staleRowAndReadAllCallbacksCannotActOnAnotherAccount() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var cookie = "account-a"
            val original = ReplyNotification(9, 1, 2)
            val writes = mutableListOf<Triple<String, Long?, Long?>>()
            val state = BoardNotificationsState(
                scope,
                cookies = { cookie },
                fetch = { account, _ -> ApiResult.Success(ReplyNotificationsResponse(
                    notifications = listOf(if (account == "account-a") original else original.copy()),
                    latestId = if (account == "account-a") 9 else 12
                )) },
                read = { login, id, boundary ->
                    writes += Triple(login, id, boundary)
                    ApiResult.Success(ReplyNotificationsResponse(success = true))
                }
            )
            state.refresh()
            val oldList = state.listOwner
            cookie = "account-b"
            state.markRead(oldList, original)
            state.refresh()
            assertFalse(state.canOpen(oldList, original))
            state.markRead(oldList, original)
            state.markRead(oldList)
            assertTrue(writes.isEmpty())
            state.markRead(state.listOwner)
            assertEquals(listOf(Triple<String, Long?, Long?>("account-b", null, 12L)), writes)
        } finally { scope.cancel() }
    }

    @Test
    fun logoutInvalidatesTheInFlightWriteEvenIfTheSameCookieReappears() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val guard = CookieSessionGuard()
            val cookie = "account-a"
            val writeReceipt = CompletableDeferred<ApiResult<ReplyNotificationsResponse>>()
            val page = ReplyNotificationsResponse(notifications = listOf(ReplyNotification(9, 1, 2)), latestId = 9, unreadCount = 1)
            var acknowledged = false
            val state = BoardNotificationsState(
                scope, { cookie }, { _, _ -> ApiResult.Success(page) }, { _, _, _ -> writeReceipt.await() },
                captureSession = {
                    val ticket = guard.capture(it, cookie)
                    val isCurrent = { guard.isCurrent(ticket, cookie) }
                    isCurrent
                }
            )
            state.refresh()
            state.markRead(state.listOwner) { acknowledged = true }
            guard.invalidate()
            writeReceipt.complete(ApiResult.Success(ReplyNotificationsResponse(success = true)))
            assertFalse(acknowledged)
            assertFalse(state.loading)
            assertTrue(state.items.isEmpty())
            assertEquals(NotificationFailure.ACCOUNT_CHANGED, state.issue?.failure)
            state.refresh()
            assertEquals(1, state.unread)
        } finally { scope.cancel() }
    }

    @Test
    fun aSuccessfulHttpResponseWithoutAWriteReceiptLeavesItemsUnchanged() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val item = ReplyNotification(9, 1, 2)
            val state = BoardNotificationsState(scope, { "account-a" }, { _, _ ->
                ApiResult.Success(ReplyNotificationsResponse(notifications = listOf(item), latestId = 9, unreadCount = 1))
            }, { _, _, _ -> ApiResult.Success(ReplyNotificationsResponse()) })
            state.refresh()
            state.markRead(state.listOwner)
            assertEquals(NotificationFailure.MARK_READ, state.issue?.failure)
            assertFalse(state.items.single().read)
            assertEquals(1, state.unread)
        } finally { scope.cancel() }
    }

    @Test
    fun accountSwitchClearsCachedNotificationsBeforeRequestCompletes() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var cookie = "A"
            val state = BoardNotificationsState(scope, { cookie }, { value, _ ->
                if (value == "A") ApiResult.Success(ReplyNotificationsResponse(
                    notifications = listOf(ReplyNotification(9, 1, 2)), unreadCount = 1))
                else ApiResult.Error("offline", ErrorKind.NETWORK)
            })
            state.refresh()
            assertEquals(1, state.items.size)
            cookie = "B"
            state.refresh()
            assertTrue(state.items.isEmpty())
            assertEquals(0, state.unread)
        } finally { scope.cancel() }
    }

    @Test
    fun suspendedRefreshCannotLandAfterAccountSwitch() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var cookie = "A"
            val gate = CompletableDeferred<ApiResult<ReplyNotificationsResponse>>()
            var calls = 0
            val state = BoardNotificationsState(scope, { cookie }, { value, _ ->
                calls++
                if (value == "B") ApiResult.Error("offline", ErrorKind.NETWORK)
                else if (calls == 1) ApiResult.Success(ReplyNotificationsResponse(
                    notifications = listOf(ReplyNotification(9, 1, 2)), unreadCount = 1))
                else gate.await()
            })
            state.refresh()
            assertEquals(1, state.items.size)
            state.refresh()
            cookie = "B"
            state.refresh()
            assertTrue(state.items.isEmpty())
            assertEquals(0, state.unread)
            gate.complete(ApiResult.Success(ReplyNotificationsResponse(
                notifications = listOf(ReplyNotification(9, 1, 2)), unreadCount = 5)))
            assertTrue(state.items.isEmpty())
            assertEquals(0, state.unread)
        } finally { scope.cancel() }
    }
}
