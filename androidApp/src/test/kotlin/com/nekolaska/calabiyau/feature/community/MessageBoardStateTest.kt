package com.nekolaska.calabiyau.feature.community

import data.CommunityTopic
import data.CommunityRules
import com.nekolaska.calabiyau.core.wiki.WikiCookieSession
import data.ApiResult
import data.CustomUserProfile
import data.ErrorKind
import data.ProfileComment
import data.ProfileCommentsResponse
import data.UserSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

internal class TestBoardPreferences : BoardPreferences {
    override var nickname: String? = null
    override var postAsGuest = true
    override var guestId: String? = "00000000-0000-4000-8000-000000000001"
    override var draftsJson: String? = null
    override fun flushDrafts() = true
}

class MessageBoardStateTest {
    @Test fun bootstrapSuppliesPrivateStateAndCompactPagesKeepPins() = runBlocking {
        val pin = ProfileComment(9, "Alice", content = "pinned")
        val profile = CustomUserProfile("Alice", 1, bio = "current")
        val board = MessageBoardState(this, TestBoardPreferences(), { "A" },
            fetchSession = { error("redundant identity") }, fetchProfile = { error("redundant profile") },
            fetchRules = { error("redundant rules") },
            bootstrap = { ApiResult.Success(data.CommunityBootstrap(UserSession("Alice", 1), profile, 1,
                listOf(data.CommunityRule("block", 2)), 7)) },
            source = CommunitySource(page = { _, _, cursor, _ ->
                ApiResult.Success(if (cursor == null) ProfileCommentsResponse(total = 2,
                    pinnedComments = listOf(pin), nextCursor = "3:2", hasMore = true)
                else ProfileCommentsResponse(compact = true, comments = listOf(pin.copy(id = 3))))
            }))
        yield()
        assertEquals(7, board.initialUnread)
        assertSame(profile, board.profile)
        assertTrue(board.community.blocked(2))
        board.loadMore(); yield()
        assertEquals(2, board.total)
        assertEquals(listOf(pin), board.pinned)
        assertEquals(3L, board.comments.single().id)
    }

    @Test fun bootstrapFallbackOnlyForMissingEndpoint() = runBlocking {
        for (code in listOf(404, 401, 503)) {
            var fallback = 0
            val board = MessageBoardState(this, TestBoardPreferences(), { "A" },
                bootstrap = { ApiResult.Error("failure", httpStatus = code) },
                fetchSession = { fallback++; ApiResult.Success(UserSession("Alice", 1)) },
                fetchProfile = { ApiResult.Success(null) },
                source = CommunitySource(page = { _, _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) }))
            yield()
            assertEquals(if (code == 404) 1 else 0, fallback)
            assertEquals(code == 404, board.identityLoaded)
        }
    }

    @Test fun shortResumeSkipsHealthyReadsButRetriesFailedPageAndHonorsDeadline() = runBlocking {
        var time = 0L
        var reads = 0
        val board = MessageBoardState(this, TestBoardPreferences(), { null }, now = { time },
            source = CommunitySource(page = { _, _, _, _ ->
                if (++reads == 1) ApiResult.Error("offline", ErrorKind.NETWORK)
                else ApiResult.Success(ProfileCommentsResponse())
            }))
        yield()
        assertFalse(board.viewerPending)
        board.onForeground()
        yield()
        assertEquals(2, reads)
        time = 59_999
        board.onForeground()
        yield()
        assertEquals(2, reads)
        time = 60_000
        board.onForeground()
        yield()
        assertEquals(3, reads)
    }

    @Test fun shortResumeRechecksExpiredGuestAndSameCookieNewSession() = runBlocking {
        val session = WikiCookieSession()
        session.guard.observe("A")
        var checks = 0
        var prefetches = 0
        val board = MessageBoardState(this, TestBoardPreferences(), { "A" }, session = session,
            now = { 0L }, fetchSession = {
                if (++checks == 1) ApiResult.Error("expired", httpStatus = 401)
                else ApiResult.Success(UserSession("Alice", 1))
            }, fetchProfile = { ApiResult.Success(null) },
            fetchRules = { prefetches++; ApiResult.Success(CommunityRules(1, emptyList())) },
            source = CommunitySource(page = { _, _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) }))
        yield()
        assertFalse(board.viewerPending)
        board.onForeground()
        yield()
        board.community.loadRules()
        assertEquals(2, checks)
        assertFalse(board.viewerPending)
        val before = prefetches
        board.onForeground()
        yield()
        assertEquals(2, checks)
        session.guard.invalidate()
        session.guard.observe("A")
        board.onForeground()
        assertTrue(board.viewerPending)
        assertEquals(null, board.community.rules)
        yield()
        board.community.loadRules()
        assertEquals(3, checks)
        assertEquals(before + 1, prefetches)
    }

    @Test fun editorReceiptWinsOverLateProfileReadAndCannotCrossSessions() = runBlocking {
        val session = WikiCookieSession()
        session.guard.observe("A")
        val delayed = CompletableDeferred<CustomUserProfile>()
        val board = MessageBoardState(this, TestBoardPreferences(), { "A" }, session = session,
            fetchSession = { ApiResult.Success(UserSession("Alice", 1)) },
            fetchProfile = { ApiResult.Success(delayed.await()) },
            source = CommunitySource(page = { _, _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) }))
        yield()
        val version = board.sessionVersion
        val fresh = CustomUserProfile("Alice", 1, bio = "new bio")
        val saved = fresh.copy(customName = "edited")
        assertTrue(board.acceptProfile(1, version, fresh))
        assertTrue(board.acceptProfile(1, version, saved))
        delayed.complete(fresh.copy(bio = "old bio"))
        yield()
        assertSame(saved, board.profile)
        assertFalse(board.acceptProfile(1, version, fresh.copy(wikiUserId = 2)))
        session.guard.invalidate()
        session.guard.observe("A")
        assertFalse(board.acceptProfile(1, version, fresh))
        assertSame(saved, board.profile)
    }

    @Test fun recoveringSessionRetriesOnlyAnInterruptedFirstPage() = runBlocking {
        suspend fun checkFailure(error: ApiResult.Error, expectedReads: Int) {
            var time = 0L
            var reads = 0
            val board = MessageBoardState(this, TestBoardPreferences(), { "A" },
                now = { time }, fetchProfile = { ApiResult.Success(null) },
                fetchSession = {
                    if (time == 0L) ApiResult.Error("offline", ErrorKind.NETWORK)
                    else ApiResult.Success(UserSession("Alice", 1))
                },
                source = CommunitySource(page = { _, _, _, _ ->
                    if (++reads == 1) error else ApiResult.Success(ProfileCommentsResponse())
                }))
            yield()
            assertEquals(1, reads)
            time = 20_000
            board.syncIdentity()
            yield()
            yield()
            assertEquals(expectedReads, reads)
            if (expectedReads == 2) assertEquals(null, board.error)
            else assertSame(error, assertIs<BoardError.Request>(board.error).cause)
        }
        checkFailure(ApiResult.Error("offline", ErrorKind.NETWORK), 2)
        checkFailure(ApiResult.Error("timeout", ErrorKind.TIMEOUT), 2)
        checkFailure(ApiResult.Error("limited", ErrorKind.NETWORK, 429), 1)
        checkFailure(ApiResult.Error("closed", ErrorKind.NETWORK, 404), 1)
    }

    @Test fun rapidReturnToIdenticalCookiesStillRevokesTheOldBoard() = runBlocking {
        val session = WikiCookieSession()
        session.guard.observe("A")
        val expired = mutableListOf<Long>()
        var checks = 0
        val board = MessageBoardState(this, preferences = TestBoardPreferences(), cookies = { "A" },
            session = session, onSessionExpired = { expired += it },
            source = CommunitySource(page = { _, _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) }),
            fetchSession = {
                if (++checks == 1) ApiResult.Success(UserSession("Alice", 1))
                else ApiResult.Error("expired", httpStatus = 401)
            }, fetchProfile = { ApiResult.Success(null) })
        yield()
        assertEquals(1L, board.community.owner)
        session.guard.observe("B")
        session.guard.observe("A")
        assertEquals(null, board.community.owner)
        board.syncIdentity()
        yield()
        assertEquals(2, checks)
        assertEquals(listOf(session.version), expired)
        assertEquals(null, board.userInfo)
    }

    @Test fun lateProfileCannotReplaceTheNewOwnerEvenWhenNetworkIgnoresCancellation() = runBlocking {
        val reply = CompletableDeferred<Unit>()
        var cookie = "A"
        val board = MessageBoardState(this, preferences = TestBoardPreferences(), cookies = { cookie },
            source = CommunitySource(page = { _, _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) }),
            fetchSession = { ApiResult.Success(UserSession(it, if (it == "A") 1 else 2)) },
            fetchProfile = { owner ->
                if (owner == 1L) withContext(NonCancellable) { reply.await() }
                ApiResult.Success(CustomUserProfile("user-$owner", owner))
            })
        yield()
        assertEquals(1L, board.viewerId)
        cookie = "B"
        board.syncIdentity()
        assertTrue(board.viewerPending)
        assertEquals(null, board.userInfo)
        yield()
        reply.complete(Unit)
        yield()
        assertEquals(2L, board.userInfo?.id)
        assertEquals(2L, board.viewerId)
        assertEquals(2L, board.profile?.wikiUserId)
    }

    @Test fun deletingFromDiscussionRefreshesContentWithoutDiscardingTheHistorySession() = runBlocking {
        val row = ProfileComment(7, "Alice", content = "text", authorWikiUserId = 1)
        var reads = 0
        var deleted = false
        val board = MessageBoardState(this, preferences = TestBoardPreferences().apply { postAsGuest = false },
            cookies = { "A" }, fetchSession = { ApiResult.Success(UserSession("Alice", 1)) },
            fetchProfile = { ApiResult.Success(null) },
            deleteRemote = { _, _ -> deleted = true; ApiResult.Success(Unit) },
            source = CommunitySource(page = { _, thread, _, _ ->
                reads++
                ApiResult.Success(ProfileCommentsResponse(root = thread?.let { row.copy(deleted = deleted) }))
            }))
        yield()
        val session = assertNotNull(board.community.sessionKey)
        board.openThread(row)
        yield()
        board.delete(row)
        yield()
        yield()
        assertEquals(3, reads)
        assertTrue(board.root?.deleted == true)
        assertSame(session, board.community.sessionKey)
    }

    @Test fun resumeDuringDeletionRechecksSameCookieAfterTheMutationFinishes() = runBlocking {
        val receipt = CompletableDeferred<ApiResult<Unit>>()
        var verifications = 0
        val row = ProfileComment(7, "Alice", content = "text")
        val board = MessageBoardState(this, preferences = TestBoardPreferences().apply { postAsGuest = false },
            cookies = { "A" }, fetchSession = {
                if (++verifications == 1) ApiResult.Success(UserSession("Alice", 1))
                else ApiResult.Error("expired", httpStatus = 401)
            }, fetchProfile = { ApiResult.Success(null) }, deleteRemote = { _, _ -> receipt.await() },
            source = CommunitySource(page = { _, _, _, _ -> ApiResult.Success(ProfileCommentsResponse(comments = listOf(row))) }))
        yield()
        board.delete(row)
        yield()
        board.resumeBoard()
        assertEquals(1, verifications)
        receipt.complete(ApiResult.Error("offline"))
        yield()
        board.syncIdentity()
        yield()
        assertEquals(2, verifications)
        assertTrue(board.canContinueAsGuest)
        assertFalse(board.identityLoaded)
        assertEquals("expired", assertIs<BoardError.Request>(board.error).cause.message)
    }

    @Test fun latePageDoesNotReplaceDiscussionAndHiddenRootIsEvictedFromFeed() = runBlocking {
        val page = CompletableDeferred<Unit>()
        val row = ProfileComment(7, "Alice", content = "text")
        val board = MessageBoardState(this, TestBoardPreferences(), { null },
            source = CommunitySource(page = { _, thread, cursor, _ ->
                when {
                    cursor != null -> {
                        withContext(NonCancellable) { page.await() }
                        ApiResult.Success(ProfileCommentsResponse(comments = listOf(row.copy(id = 9))))
                    }
                    thread != null -> ApiResult.Error("hidden", apiCode = "DISCUSSION_UNAVAILABLE")
                    else -> ApiResult.Success(ProfileCommentsResponse(comments = listOf(row), pinnedComments = listOf(row),
                        total = 1, nextCursor = "cursor"))
                }
            }))
        yield()
        board.loadMore()
        yield()
        board.openThread(row)
        yield()
        page.complete(Unit)
        yield()
        assertEquals("hidden", assertIs<BoardError.Request>(board.error).cause.message)
        assertTrue(board.comments.isEmpty())
        board.closeThread()
        assertTrue(board.comments.isEmpty())
        assertTrue(board.pinned.isEmpty())
        assertEquals(0, board.total)
    }

    @Test fun resumePreservesNotificationFocusWithoutReplayingTheScroll() = runBlocking {
        val focusRequests = mutableListOf<Long?>()
        val root = ProfileComment(12, "Bob", content = "post")
        val board = MessageBoardState(this, preferences = TestBoardPreferences(), cookies = { null },
            source = CommunitySource(page = { _, thread, _, focus ->
                if (thread != null) focusRequests.add(focus)
                ApiResult.Success(ProfileCommentsResponse(root = root.takeIf { thread != null }))
            }))
        yield()
        board.openNotification(12, 24)
        yield()
        board.finishFocusScroll()
        board.resumeBoard()
        yield()
        assertEquals(listOf<Long?>(24, 24), focusRequests)
        assertEquals(24L, board.focusedReplyId)
        assertFalse(board.focusScrollPending)
    }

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
        var online = true
        val row = ProfileComment(1, "A", content = "removed")
        val page = ProfileCommentsResponse(comments = listOf(row), pinnedComments = listOf(row))
        val scope = CoroutineScope(coroutineContext + Job())
        fun screen() = MessageBoardState(scope, TestBoardPreferences(), { "session" },
            fetchSession = { ApiResult.Success(UserSession("A", 12)) }, fetchProfile = { ApiResult.Success(null) },
            source = CommunitySource(page = { _, _, _, _ -> if (online) ApiResult.Success(page) else ApiResult.Error("offline") }),
            deleteRemote = { _, _ -> online = false; ApiResult.Success(Unit) })
        try {
            val first = screen(); yield(); assertEquals(listOf(row), first.comments)
            first.delete(row); yield(); yield(); assertTrue(first.comments.isEmpty())
            val second = screen(); yield(); assertTrue(second.comments.isEmpty() && second.pinned.isEmpty())
        } finally { scope.cancel() }
    }
    @Test fun filteredPageReplacesAnUnfinishedFeed() = runBlocking {
        val late = CompletableDeferred<Unit>()
        val state = MessageBoardState(this, TestBoardPreferences(), { null },
            source = CommunitySource(page = { filter, _, _, _ ->
                if (filter.topic == null) {
                    withContext(NonCancellable) { late.await() }
                    ApiResult.Success(ProfileCommentsResponse(comments = listOf(ProfileComment(1, "A", content = "older"))))
                } else ApiResult.Success(ProfileCommentsResponse())
            }))
        yield()
        state.changeFilter(CommunityFilter(CommunityTopic.GUIDES))
        yield()
        late.complete(Unit)
        yield()
        assertTrue(state.comments.isEmpty())
        assertEquals(CommunityTopic.GUIDES, state.filter.topic)
    }

    @Test
    fun anonymousTypingAndSendingWorkDespiteWikiIdentityFailureAndRetryKeepsItsCredential() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val prefs = TestBoardPreferences()
            val sent = mutableListOf<Pair<PendingBoardPost, String?>>()
            val first = CompletableDeferred<Unit>()
            val second = CompletableDeferred<Unit>()
            val state = MessageBoardState(scope, prefs, { "invalid Wiki cookie" },
                fetchSession = { ApiResult.Error("Expired", httpStatus = 401) },
                source = CommunitySource(page = { _, _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) },
                    publish = { pending, cookie, _, _ ->
                    sent.add(pending to cookie)
                    if (sent.size == 1) first.complete(Unit) else second.complete(Unit)
                    ApiResult.Error("response lost", ErrorKind.TIMEOUT)
                }))
            yield()
            assertFalse(state.identityLoaded)
            state.editPost("title", CommunityTopic.GENERAL)
            state.draft = "anonymous draft"
            assertEquals("anonymous draft", state.draft)
            state.send(); withTimeout(5000.milliseconds) { first.await() }; yield()
            state.togglePostingAsGuest()
            assertTrue(state.postingAsGuest)
            assertEquals(BoardError.Label(com.nekolaska.calabiyau.R.string.core_ui_pending), state.error)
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
            val state = MessageBoardState(scope, TestBoardPreferences(), { "cookie" },
                fetchSession = {
                    if (++calls == 1) ApiResult.Error("unavailable", httpStatus = 503)
                    else ApiResult.Success(UserSession("A", 7))
                }, fetchProfile = { ApiResult.Success(null) },
                source = CommunitySource(page = { _, _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) }), now = { time })
            yield()
            state.draft = "still typing"
            time = 19_999; state.syncIdentity(); yield(); assertEquals(1, calls)
            time = 20_000; state.syncIdentity(); yield()
            assertEquals(2, calls); assertTrue(state.identityLoaded)
            assertEquals(null, state.error)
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
