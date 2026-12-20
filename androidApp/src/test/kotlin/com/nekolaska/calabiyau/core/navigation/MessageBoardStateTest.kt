package com.nekolaska.calabiyau.core.navigation

import data.ApiResult
import data.ErrorKind
import data.ProfileComment
import data.ProfileCommentsResponse
import data.SharedJson
import data.UserSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

internal class TestBoardPreferences : BoardPreferences {
    override var nickname: String? = null
    override var postAsGuest = true
    override var lastIdentity: String? = null
    override var guestId: String? = "00000000-0000-4000-8000-000000000001"
    override var draftsJson: String? = null
    override fun flushDrafts() = true
}

class MessageBoardStateTest {
    @Test fun restoredGuestReplyRetainsTargetDespiteFailedSessionAndOffPageReply() = runBlocking {
        val prefs = TestBoardPreferences()
        val topic = ProfileComment(10, "owner", content = "question")
        val target = ProfileComment(12, "other", 23, "private name", content = "answer", rootId = 10)
        var offPage = false
        val source = CommunitySource(page = { _, id, _, _ ->
            ApiResult.Success(when {
                id == null -> ProfileCommentsResponse(comments = listOf(topic))
                offPage -> ProfileCommentsResponse(root = topic, hasMore = true, nextCursor = "older")
                else -> ProfileCommentsResponse(root = topic, comments = listOf(target))
            })
        })
        fun board() = MessageBoardState(this, preferences = prefs, cookies = { "expired" },
            fetchSession = { ApiResult.Error("Expired", httpStatus = 401) }, source = source)
        val first = board()
        yield()
        first.openThread(topic)
        yield()
        first.selectReply(target)
        first.draft = "first"
        assertFalse(prefs.draftsJson.orEmpty().contains("private name"))
        offPage = true
        val restored = board()
        yield()
        restored.openThread(topic)
        yield()
        restored.refresh()
        yield()
        restored.draft = "changed"
        assertEquals(12L, restored.replyTarget?.id)
        assertEquals(23L, restored.replyTarget?.authorWikiUserId)
        assertEquals("#12", restored.replyTarget?.displayAuthor())
        assertEquals("changed", restored.draft)
    }

    @Test fun confirmedDeleteCannotReturnFromDiskInANewScreen() = runBlocking {
        var disk: String? = null
        var online = true
        val row = ProfileComment(1, "A", content = "removed")
        val page = ProfileCommentsResponse(comments = listOf(row), pinnedComments = listOf(row))
        val scope = CoroutineScope(coroutineContext + Job())
        fun screen() = MessageBoardState(scope, { disk }, { { json -> disk = json } }, TestBoardPreferences(), { "session" },
            fetchSession = { ApiResult.Success(UserSession("A", 12)) }, fetchProfile = { ApiResult.Success(null) },
            fetchPage = { _, _, _ -> if (online) ApiResult.Success(page) else ApiResult.Error("offline") },
            deleteRemote = { _, _ -> online = false; ApiResult.Success(Unit) }, invalidateListCache = { disk = null })
        try {
            val first = screen(); yield(); assertTrue(disk!!.contains("removed"))
            first.delete(row); yield(); yield(); assertTrue(disk == null)
            val second = screen(); yield(); assertTrue(second.comments.isEmpty() && second.pinned.isEmpty())
        } finally { scope.cancel() }
    }
    @Test
    fun lateDiskCacheCannotResurrectRowsAfterAConfirmedEmptyServerResponse() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val disk = CompletableDeferred<String?>()
            val networkReached = CompletableDeferred<Unit>()
            val state = MessageBoardState(scope, { disk.await() }, { {} }, TestBoardPreferences(), { null },
                fetchPage = { _, _, _ -> networkReached.complete(Unit); ApiResult.Success(ProfileCommentsResponse()) })
            networkReached.await()
            disk.complete(SharedJson.encodeToString(ProfileCommentsResponse(
                comments = listOf(ProfileComment(1, "A", content = "hidden old row")), total = 1)))
            yield()
            assertTrue(state.comments.isEmpty()); assertTrue(state.pinned.isEmpty())
            assertEquals(0, state.total); assertFalse(state.loading)
        } finally { scope.cancel() }
    }

    @Test
    fun anonymousTypingAndSendingWorkDespiteWikiIdentityFailureAndRetryKeepsItsCredential() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val prefs = TestBoardPreferences()
            val sent = mutableListOf<Pair<PendingBoardPost, String?>>()
            val first = CompletableDeferred<Unit>()
            val second = CompletableDeferred<Unit>()
            val state = MessageBoardState(scope, { null }, { {} }, prefs, { "invalid Wiki cookie" },
                fetchSession = { ApiResult.Error("Wiki unavailable", httpStatus = 503) },
                fetchPage = { _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) },
                post = { _, pending, cookie, _ ->
                    sent.add(pending to cookie)
                    if (sent.size == 1) first.complete(Unit) else second.complete(Unit)
                    ApiResult.Error("response lost", ErrorKind.TIMEOUT)
                })
            yield()
            assertFalse(state.identityLoaded)
            state.draft = "anonymous draft"
            assertEquals("anonymous draft", state.draft)
            state.send(); withTimeout(5000.milliseconds) { first.await() }; yield()
            state.togglePostingAsGuest()
            assertTrue(state.postingAsGuest)
            assertEquals("上次发送结果待确认，重试仍使用原身份。", state.error)
            state.send(); withTimeout(5000.milliseconds) { second.await() }; yield()
            assertEquals(sent[0].first.requestId, sent[1].first.requestId)
            assertEquals(listOf<String?>(null, null), sent.map { it.second })
            assertTrue(sent.all { it.first.submissionActor == "guest:${prefs.guestId}" })
        } finally { scope.cancel() }
    }

    @Test
    fun recoveringIdentityDoesNotEraseAnonymousTypingAndRetriesAreBackedOff() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            var time = 0L
            var calls = 0
            val state = MessageBoardState(scope, { null }, { {} }, TestBoardPreferences(), { "cookie" },
                fetchSession = {
                    if (++calls == 1) ApiResult.Error("unavailable", httpStatus = 503)
                    else ApiResult.Success(UserSession("A", 7))
                }, fetchProfile = { ApiResult.Success(null) },
                fetchPage = { _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) }, now = { time })
            yield()
            state.draft = "still typing"
            time = 19_999; state.syncIdentity(); yield(); assertEquals(1, calls)
            time = 20_000; state.syncIdentity(); yield()
            assertEquals(2, calls); assertTrue(state.identityLoaded)
            assertEquals("still typing", state.draft)
            state.togglePostingAsGuest()
            state.draft = "signed draft"
            state.togglePostingAsGuest()
            assertEquals("still typing", state.draft)
            state.togglePostingAsGuest()
            assertEquals("signed draft", state.draft)
        } finally { scope.cancel() }
    }
}
