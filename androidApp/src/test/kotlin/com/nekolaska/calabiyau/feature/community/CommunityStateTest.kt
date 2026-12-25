package com.nekolaska.calabiyau.feature.community

import data.*
import kotlinx.coroutines.*
import kotlin.test.*

class CommunityStateTest {
    private val original = CommentInteraction(12, false, false, 0)

    @Test fun verificationRestoresOnlyTheSameOwnersPositionAndReloadsRows() = runBlocking {
        var cookie = "A"
        var text = "old"
        val state = CommunityState(this, { cookie }, { error("unexpected failure") }, saved = { _, _ ->
            ApiResult.Success(ProfileCommentsResponse(comments = listOf(ProfileComment(12, "Bob", content = text))))
        })
        state.bind(101, cookie)
        state.openActivity(null)
        yield()
        state.rememberActivityPosition(0, 31)
        state.reset(revalidating = true)
        assertNull(state.owner)
        assertTrue(state.activityItems.isEmpty())
        text = "updated"
        state.bind(101, cookie)
        state.openActivity(null)
        yield()
        assertEquals("updated", state.activityItems.single().content)
        assertEquals(0 to 31, state.activityPosition(0))
        state.reset(revalidating = true)
        state.bind(102, cookie)
        state.openActivity(null)
        yield()
        assertEquals(0 to 0, state.activityPosition(0))
        state.rememberActivityPosition(0, 42)
        cookie = "B"
        state.reset(revalidating = true)
        state.bind(102, cookie)
        state.openActivity(null)
        yield()
        assertEquals(0 to 0, state.activityPosition(0))
    }

    @Test fun legacyDraftsFollowTheCurrentAuthorAndThread() = runBlocking {
        var cookie = "Alice"
        val prefs = TestBoardPreferences().apply { postAsGuest = false }
        BoardDraftStore({ null }, { prefs.draftsJson = it }).apply {
            useIdentity("wiki:101")
            edit(null, "legacy post")
            useIdentity("wiki:102")
            edit(7, "legacy reply")
            useIdentity("community:wiki:102")
            editPost("Bob title", CommunityTopic.TEAM.wire)
            edit(null, "Bob body")
        }
        val row = ProfileComment(7, "Alice", content = "thread")
        val source = CommunitySource(page = { _, root, _, _ ->
            ApiResult.Success(if (root != null) ProfileCommentsResponse(root = row) else ProfileCommentsResponse(comments = listOf(row)))
        })
        val board = MessageBoardState(this, preferences = prefs, source = source, cookies = { cookie },
            fetchSession = { ApiResult.Success(UserSession(it, if (it == "Alice") 101 else 102)) },
            fetchProfile = { ApiResult.Success(null) })
        yield()
        assertTrue(board.legacyDraft)
        assertEquals("legacy post", board.draft)
        cookie = "Bob"; board.syncIdentity(); yield()
        assertFalse(board.legacyDraft)
        assertEquals("Bob title", board.postTitle)
        assertEquals(CommunityTopic.TEAM, board.postTopic)
        board.openThread(row); yield()
        assertTrue(board.legacyDraft)
        assertEquals("legacy reply", board.draft)
        board.closeThread()
        assertEquals("Bob body", board.draft)
        cookie = "Alice"; board.syncIdentity(); yield()
        assertTrue(board.legacyDraft)
        assertEquals("legacy post", board.draft)
        assertEquals("", board.postTitle)
    }

    @Test fun clearingAnUnsentLegacyDraftRestoresTheCommunityComposer() = runBlocking {
        val prefs = TestBoardPreferences()
        BoardDraftStore({ null }, { prefs.draftsJson = it }).apply {
            useIdentity("guest:${prefs.guestId}")
            edit(null, "old draft")
        }
        val board = MessageBoardState(this, preferences = prefs, cookies = { null },
            source = CommunitySource(page = { _, _, _, _ -> ApiResult.Success(ProfileCommentsResponse()) }))
        yield()
        assertTrue(board.legacyDraft)
        board.draft = ""
        assertFalse(board.legacyDraft)
        board.editPost("new title", CommunityTopic.TEAM)
        assertEquals("new title", board.postTitle)
    }

    @Test fun unavailableCommunityNeverSwitchesToLegacyPosting() = runBlocking {
        val board = MessageBoardState(this, preferences = TestBoardPreferences(), cookies = { null },
            source = CommunitySource(page = { _, _, _, _ -> ApiResult.Error("closed", apiCode = "COMMUNITY_UNAVAILABLE") }))
        yield()
        assertFalse(board.legacyDraft)
        assertFalse(board.loading)
        assertEquals("closed", assertIs<BoardError.Request>(board.error).cause.message)
        board.draft = "body"
        assertFalse(board.canSend)
    }

    @Test fun sessionChangesNeverRenderBeforeTheViewersRules() = runBlocking {
        var cookie = "A"
        val feed = CompletableDeferred<ApiResult<ProfileCommentsResponse>>()
        val first = CompletableDeferred<ApiResult<UserSession>>()
        val block = CommunityRule("block", 102)
        val social = CommunityState(this, { cookie }, { error("unexpected failure") },
            preferences = { _, owner, _, _ -> ApiResult.Success(if (owner == 101L) setOf(block) else emptySet()) })
        val board = MessageBoardState(this,
            preferences = TestBoardPreferences().apply { postAsGuest = false }, cookies = { cookie },
            fetchSession = { if (it == "A") first.await() else ApiResult.Success(UserSession("B", 103)) },
            fetchProfile = { ApiResult.Success(null) }, source = CommunitySource(page = { _, _, _, _ -> feed.await() }),
            socialFactory = { social })
        yield()
        assertTrue(board.viewerPending)
        feed.complete(ApiResult.Success(ProfileCommentsResponse()))
        yield()
        assertTrue(board.viewerPending)
        first.complete(ApiResult.Success(UserSession("A", 101)))
        yield()
        assertTrue(board.viewerPending)
        social.loadRules()
        assertFalse(board.viewerPending)
        assertTrue(social.blocked(102))
        val old = social.sessionKey
        cookie = "B"
        board.syncIdentity()
        assertTrue(board.viewerPending)
        yield()
        assertNotSame(old, social.sessionKey)
        assertTrue(board.viewerPending)
        social.loadRules()
        assertFalse(board.viewerPending)
        assertFalse(social.blocked(102))
        board.handleSessionError(ApiResult.Error("expired", httpStatus = 401))
        assertNull(board.userInfo)
        assertNull(social.owner)
        assertTrue(board.viewerPending)
        assertTrue(board.canContinueAsGuest)
        board.togglePostingAsGuest()
        assertFalse(board.viewerPending)
        assertNull(board.error)
        assertTrue(board.postingAsGuest)
        assertFalse(board.identityLoaded)
    }

    @Test fun lostBlockReceiptAndFailedReadDoNotReuseUnblockedRules() = runBlocking {
        var requests = 0
        val social = CommunityState(this, { "A" }, {}, preferences = { _, _, _, _ ->
            if (++requests == 1) ApiResult.Success(emptySet()) else ApiResult.Error("offline")
        })
        social.bind(101, "A")
        social.loadRules()
        social.changeRule(CommunityRule("block", 102), 12)
        yield()
        assertNull(social.rules)
        assertNotNull(social.ruleError)
        assertEquals(3, requests)
    }

    @Test fun lostModerationReceiptUsesReadBackAndDoesNotRetryTheWrite() = runBlocking {
        var server = emptySet<CommunityRule>()
        var writes = 0
        val social = CommunityState(this, { "Alice" }, { error("confirmed changes must not show a failure") },
            preferences = { _, _, rule, comment ->
                if (rule == null) ApiResult.Success(server)
                else {
                    writes++
                    server = if (comment != null) server + rule else server - rule
                    ApiResult.Error("response lost")
                }
            })
        social.bind(101, "Alice")
        social.loadRules()
        val rule = CommunityRule("block", 102)
        social.changeRule(rule, 3); yield()
        assertTrue(social.blocked(102))
        social.changeRule(rule, null); yield()
        assertEquals(emptySet(), social.rules)
        assertEquals(2, writes)
    }

    @Test fun moderationKeepsRulesPrivateAndNeverResubmitsReports() = runBlocking {
        var cookie = "A"
        val delivered = CompletableDeferred<Unit>()
        var sent = 0
        val block = CommunityRule("block",102)
        val social = CommunityState(this, { cookie }, { error("stale result") }, preferences = { _,_,rule,comment ->
            ApiResult.Success(if (rule != null && comment != null) setOf(rule) else emptySet())
        },submitReport = { _,_,_,_ ->
            sent++
            withContext(NonCancellable) { delivered.await() }
            ApiResult.Success(Unit)
        })
        social.bind(101,cookie); social.loadRules()
        social.changeRule(block,12); yield(); assertTrue(social.blocked(102)); assertFalse(social.blocked(null))
        social.changeRule(block,null); yield(); assertFalse(social.blocked(102))
        repeat(2) { social.report(12,ReportReason.SPAM) }
        yield(); cookie = "B"; social.bind(103,cookie); delivered.complete(Unit); yield()
        assertEquals(1,sent); assertEquals(0,social.reportReceipt); assertNull(social.rules)
        assertFalse(social.busy)
    }

    @Test fun pendingFeedPreservesDraftAndEditorIdentity() = runBlocking {
        for (hasDraft in listOf(false,true)) {
            val prefs = TestBoardPreferences()
            if (hasDraft) BoardDraftStore({ null }, { prefs.draftsJson = it }).apply {
                useIdentity("guest:${prefs.guestId}"); edit(null,"pending legacy",null,null)
            }
            val response = CompletableDeferred<ApiResult<ProfileCommentsResponse>>()
            val board = MessageBoardState(this, preferences = prefs, cookies = { null },
                source = CommunitySource(page = { _, _, _, _ -> response.await() }))
            yield()
            assertTrue(board.loading)
            assertEquals(hasDraft, board.legacyDraft)
            assertEquals(hasDraft, board.hasPostDraft)
            response.complete(ApiResult.Success(ProfileCommentsResponse()))
            yield()
            assertEquals(hasDraft, board.legacyDraft)
            if (hasDraft) assertEquals("pending legacy",board.draft)
        }
    }

    @Test fun activityRejectsForeignRowsAndLateTabResults() = runBlocking {
        val row = ProfileComment(99,"Alice",authorWikiUserId = 101,content = "mine")
        val delayed = CompletableDeferred<Unit>()
        val state = CommunityState(this,{ "A" },{},activity = { _, kind, _ ->
            if (kind == CommunityActivity.MINE) withContext(NonCancellable) { delayed.await() }
            ApiResult.Success(ProfileCommentsResponse(comments = listOf(if (kind == CommunityActivity.MINE) row else row.copy(authorWikiUserId = 102))))
        })
        state.bind(101,"A"); state.loadActivity(CommunityActivity.MINE); yield()
        state.clearActivity(); state.loadActivity(CommunityActivity.LIKES); yield(); delayed.complete(Unit); yield()
        assertEquals("IDENTITY_CHANGED",state.activityError?.apiCode); assertTrue(state.activityItems.isEmpty())
    }

    @Test fun activityReturnRefetchesBoundedPagesWithoutSharingDepthOrOldContent() = runBlocking {
        var calls = 0
        var content = "old"
        val state = CommunityState(this, { "A" }, { error("unexpected failure") }, saved = { _, before ->
            calls++
            val id = before?.toLong() ?: 1L
            val row = ProfileComment(id, "Alice", content = content)
            ApiResult.Success(ProfileCommentsResponse(comments = listOf(row), nextCursor = (id + 1).toString()))
        })
        state.bind(101, "A")
        state.openActivity(null)
        yield()
        repeat(3) { state.loadActivity(); yield() }
        assertEquals(4, calls)
        state.clearActivity()
        content = "fresh"
        state.openActivity(null)
        assertFalse(state.activityReady(null))
        assertTrue(state.activityItems.isEmpty())
        yield()
        assertTrue(state.activityReady(null))
        assertEquals(listOf("fresh", "fresh", "fresh"), state.activityItems.map { it.content })
        assertEquals(7, calls)
        state.bind(102, "A")
        state.openActivity(null)
        yield()
        assertEquals(8, calls)
    }

    @Test fun deepBookmarksRecoverByIdAndKeepDeletedRowsOutOfTheWindow() = runBlocking {
        val calls = mutableListOf<String?>()
        val ids = (90L downTo 1L).toMutableList()
        val state = CommunityState(this, { "A" }, { error("unexpected failure") }, saved = { _, cursor ->
            calls += cursor
            val page = ids.filter { it < (cursor?.toLong() ?: Long.MAX_VALUE) }.take(20)
            ApiResult.Success(ProfileCommentsResponse(
                comments = page.map { ProfileComment(it, "Bob", content = "post $it") },
                nextCursor = page.lastOrNull()?.takeIf { it > 1 }?.toString()
            ))
        })
        state.bind(101, "A")
        state.openActivity(null)
        yield()
        repeat(4) { state.loadActivity(); yield() }
        state.rememberActivityPosition(64, 17)
        state.clearActivity()
        ids.remove(44L)
        calls.clear()
        state.openActivity(null)
        yield()
        assertEquals(listOf<String?>("51", "30", "10"), calls)
        assertTrue(state.hasNewerActivity)
        val (index, offset) = state.activityPosition(3)
        assertEquals(26L, state.activityItems[index - 3].id)
        assertEquals(17, offset)
        assertFalse(state.activityItems.any { it.id == 44L })
        state.rememberActivityPosition(index - 3, offset)
        ids.remove(26L)
        state.openActivity(null)
        yield()
        val fallback = state.activityPosition(3)
        assertEquals(25L, state.activityItems[fallback.first - 3].id)
        assertEquals(0, fallback.second)
        state.openActivity(null, newest = true)
        yield()
        assertFalse(state.hasNewerActivity)
        assertEquals(90L, state.activityItems.first().id)
        assertEquals(0 to 0, state.activityPosition(2))
    }

    @Test fun cachedBookmarksRestoreThreePagesAndExpireWithoutExtendingOnReturn() = runBlocking {
        var now = 0L
        var reads = 0
        val state = CommunityState(this, { "A" }, { error("unexpected failure") }, saved = { _, cursor ->
            reads++
            val id = cursor?.toLong() ?: 1L
            ApiResult.Success(ProfileCommentsResponse(comments = listOf(ProfileComment(id, "Bob", content = "item")),
                nextCursor = (id + 1).toString()))
        }, nowMillis = { now })
        state.bind(1, "A", emptySet())
        state.openActivity(null); yield()
        repeat(5) { state.loadActivity(); yield() }
        state.rememberActivityPosition(3, 15)
        state.clearActivity()
        assertTrue(state.activityItems.isEmpty())
        now = 25_000
        state.openActivity(null)
        assertTrue(state.activityReady(null))
        assertEquals(listOf(3L, 4L, 5L), state.activityItems.map { it.id })
        assertEquals(3 to 15, state.activityPosition(2))
        assertEquals("6", state.next)
        assertEquals(6, reads)
        state.clearActivity()
        now = 30_001
        state.openActivity(null); yield()
        assertEquals(9, reads)
        state.clearActivity(); state.invalidateActivity(); state.openActivity(null); yield()
        assertEquals(12, reads)
        assertEquals(3 to 15, state.activityPosition(2))
    }

    @Test fun initialRulesAreSessionScopedAndRuleChangesEvictCachedRows() = runBlocking {
        val block = CommunityRule("block", 2)
        var reads = 0
        val state = CommunityState(this, { "A" }, {}, preferences = { _, _, _, _ -> ApiResult.Success(emptySet()) },
            saved = { _, _ -> reads++; ApiResult.Success(ProfileCommentsResponse()) })
        state.bind(1, "old", setOf(block))
        assertNull(state.rules)
        state.bind(1, "A", setOf(block))
        assertTrue(state.blocked(2))
        state.openActivity(null); yield(); state.clearActivity()
        state.changeRule(block, null)
        assertTrue(state.navigationBusy)
        yield()
        assertFalse(state.blocked(2))
        state.openActivity(null); yield()
        assertEquals(2, reads)
        state.clearActivity(); state.bind(2, "A")
        assertNull(state.rules)
        state.openActivity(null); yield()
        assertEquals(3, reads)
    }

    @Test fun lateRefreshKeepsReceiptAndHydratesOtherRowsDuringIndependentWrites() = runBlocking {
        val refresh = CompletableDeferred<Unit>()
        val first = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        var writes = 0
        val state = CommunityState(this, { "A" }, { error("unexpected failure") }, read = { _, ids ->
            if (14L in ids) refresh.await()
            ApiResult.Success(ids.map { original.copy(commentId = it) })
        }, write = { _, _, id, _, _ ->
            writes++
            if (id == 12L) first.await() else second.await()
            ApiResult.Success(original.copy(commentId = id, liked = true, likeCount = 8))
        })
        state.bind(1, "A"); state.hydrate(setOf(12, 13))
        val reading = launch { state.hydrate(setOf(12, 13, 14), refresh = true) }
        yield()
        state.toggle(12, InteractionKind.LIKE); state.toggle(12, InteractionKind.BOOKMARK)
        state.toggle(13, InteractionKind.LIKE)
        assertTrue(state.busy); assertFalse(state.navigationBusy)
        assertEquals(original.copy(liked = true, likeCount = 1), state.state(12))
        first.complete(Unit); yield()
        assertFalse(state.isPending(12)); assertTrue(state.isPending(13))
        refresh.complete(Unit); reading.join()
        assertEquals(8, state.state(12)?.likeCount)
        assertNotNull(state.state(14))
        state.hydrate(setOf(12, 13, 14, 15))
        assertNotNull(state.state(15)); assertTrue(state.busy)
        second.complete(Unit); yield()
        assertEquals(2, writes); assertFalse(state.busy)
    }

    @Test fun bookmarkReceiptRefreshesAnAlreadyReopenedList() = runBlocking {
        val release = CompletableDeferred<Unit>()
        var reads = 0
        val state = CommunityState(this, { "A" }, {},
            read = { _, _ -> ApiResult.Success(listOf(original.copy(bookmarked = true))) },
            write = { _, _, _, _, _ -> release.await(); ApiResult.Success(original) },
            saved = { _, _ ->
                val rows = if (++reads == 1) listOf(ProfileComment(12, "Bob", content = "saved")) else emptyList()
                ApiResult.Success(ProfileCommentsResponse(comments = rows))
            })
        state.bind(1, "A", emptySet())
        state.openActivity(null); yield(); state.clearActivity()
        state.hydrate(setOf(12)); state.toggle(12, InteractionKind.BOOKMARK)
        state.openActivity(null)
        assertTrue(state.activityReady(null))
        release.complete(Unit); yield(); yield()
        assertTrue(state.activityReady(null)); assertTrue(state.activityItems.isEmpty())
        assertEquals(2, reads)
    }

    @Test fun returnToFeedReusesRecentInteractionsAndRejectedWritesRollBack() = runBlocking {
        var reads = 0
        val state = CommunityState(this, { "A" }, {}, read = { _, ids ->
            reads++
            ApiResult.Success(ids.map { original.copy(commentId = it) })
        }, write = { _, _, _, _, _ -> ApiResult.Error("limited", httpStatus = 429) })
        state.bind(1, "A"); state.hydrate(setOf(12, 13)); state.hydrate(setOf(12, 14))
        state.toggle(12, InteractionKind.BOOKMARK)
        assertTrue(state.state(12)!!.bookmarked)
        yield()
        assertEquals(original, state.state(12))
        state.hydrate(setOf(12, 13))
        assertEquals(2, reads)
        state.hydrate((1L..200L).toSet()); state.hydrate(emptySet())
        assertTrue((1L..200L).count { state.state(it) != null } <= 106)
    }

    @Test fun paginationRequestsOnlyNewIdsAndRefreshRemovesMissingRows() = runBlocking {
        val batches = mutableListOf<Set<Long>>()
        val state = CommunityState(this, { "A" }, { error("unexpected failure") }, read = { _, ids ->
            batches.add(ids)
            ApiResult.Success(if (batches.size > 2) emptyList() else ids.map { original.copy(commentId = it) })
        })
        state.bind(42, "A")
        state.hydrate(setOf(12)); state.hydrate(setOf(12, 13))
        assertEquals(listOf(setOf(12L),setOf(13L)), batches)
        state.hydrate(setOf(12,13), refresh = true)
        assertNull(state.state(12)); assertNull(state.state(13))
    }

    @Test fun communityPagesKeepReturnPositionAndRetryTheOriginalPostWithoutLegacyFallback() = runBlocking {
        val prefs = TestBoardPreferences()
        val submissions = mutableListOf<PendingBoardPost>()
        val row = ProfileComment(12, "anon", content = "正文", title = "攻略", topic = "guides", targetBid = "__public__")
        val source = CommunitySource(page = { filter, root, before, _ ->
            when {
                root != null -> ApiResult.Success(ProfileCommentsResponse(root = row))
                filter.topic == CommunityTopic.GUIDES -> ApiResult.Success(ProfileCommentsResponse(
                    comments = listOf(if (before == null) row else row.copy(id = 11)), nextCursor = if (before == null) "10:12" else null))
                else -> ApiResult.Success(ProfileCommentsResponse())
            }
        }, publish = { pending, cookie, owner, _ ->
            assertNull(cookie); assertNull(owner); submissions += pending
            if (submissions.size == 1) ApiResult.Error("closed",apiCode = "COMMUNITY_UNAVAILABLE") else ApiResult.Success(row)
        })
        fun screen() = MessageBoardState(this, preferences = prefs, cookies = { null },
            postLegacyDraft = { _,_,_,_ -> error("legacy post") }, source = source)
        val board = screen(); yield()
        board.changeFilter(CommunityFilter(CommunityTopic.GUIDES)); yield()
        board.loadMore(); yield(); board.openThread(row); yield(); board.closeThread()
        assertEquals(listOf(12L,11L),board.comments.map { it.id })
        board.editPost("攻略", board.postTopic); board.draft = "正文"; board.send()
        withTimeout(3000) { while (board.posting) yield() }
        assertEquals(1, submissions.size); assertEquals("正文", board.draft)
        val restored = screen(); yield()
        assertEquals("攻略",restored.postTitle); assertEquals(CommunityTopic.GUIDES,restored.postTopic)
        restored.send(); withTimeout(3000) { while (restored.posting) yield() }
        assertEquals(2, submissions.size); assertEquals(submissions.first(), submissions.last())
        assertEquals("",restored.postTitle); assertEquals("",restored.draft)
    }

    @Test fun confirmedPostReturnsToAllBoardsAndReplyKeepsTheDiscussion() = runBlocking {
        val post = ProfileComment(12, "anon", content = "body", title = "title", topic = "guides")
        val board = MessageBoardState(this, preferences = TestBoardPreferences(), cookies = { null },
            source = CommunitySource(
                page = { _, root, _, _ -> ApiResult.Success(ProfileCommentsResponse(root = root?.let { post })) },
                publish = { pending, _, _, _ ->
                    ApiResult.Success(if (pending.replyToId == null) post else post.copy(id = 13, rootId = post.id))
                }
            ))
        yield()
        board.changeFilter(CommunityFilter(query = "old search"))
        yield()
        board.editPost("title", CommunityTopic.GUIDES)
        board.draft = "body"
        board.send()
        withTimeout(3000) { while (board.posting || board.loading) yield() }
        assertEquals(CommunityFilter(), board.filter)
        assertEquals(1, board.published)
        board.openThread(post)
        yield()
        board.draft = "reply"
        board.send()
        withTimeout(3000) { while (board.posting || board.loading) yield() }
        assertEquals(post.id, board.threadId)
        assertEquals(1, board.repliesSent)
        assertEquals(1, board.published)
        assertEquals("", board.draft)
    }

    @Test fun uncertainWriteReadsOnceAndNeverReplays() = runBlocking {
        var reads = 0
        var writes = 0
        val confirmed = original.copy(liked = true, likeCount = 1)
        val state = CommunityState(this, { "A" }, { error("confirmation should win") },
            read = { _, _ -> ApiResult.Success(listOf(if (++reads == 1) original else confirmed)) },
            write = { _, owner, id, kind, enabled ->
                assertEquals(42L, owner); assertEquals(12L, id); assertEquals(InteractionKind.LIKE, kind); assertTrue(enabled)
                writes++; ApiResult.Error("timeout", ErrorKind.TIMEOUT)
            })
        state.bind(42, "A"); state.hydrate(setOf(12))
        repeat(2) { state.toggle(12, InteractionKind.LIKE) }
        yield()
        assertEquals(confirmed, state.state(12)); assertEquals(2, reads); assertEquals(1, writes)
        assertFalse(state.busy)
    }

    @Test fun switchedAccountDiscardsDelayedBookmarksAndReceipt() = runBlocking {
        var cookie = "A"
        val release = CompletableDeferred<Unit>()
        val state = CommunityState(this, { cookie }, { error("stale error") },
            read = { _, _ -> ApiResult.Success(listOf(original)) },
            write = { _, _, _, _, _ -> withContext(NonCancellable) { release.await() }; ApiResult.Success(original.copy(liked = true)) },
            saved = { _, _ -> withContext(NonCancellable) { release.await() }; ApiResult.Success(ProfileCommentsResponse(
                comments = listOf(ProfileComment(12,"Alice",content = "private selection")))) })
        state.bind(1,"A"); state.hydrate(setOf(12)); state.loadActivity(); state.toggle(12,InteractionKind.LIKE)
        yield(); cookie = "B"; state.bind(2,"B"); release.complete(Unit); yield()
        assertNull(state.state(12)); assertTrue(state.activityItems.isEmpty()); assertFalse(state.busy)
    }

    @Test fun communityDraftRetryKeepsTitleTopicAndOriginalOwner() {
        var disk: String? = null
        fun open(actor: String) = BoardDraftStore({ disk },{ disk = it }).apply { useIdentity(actor) }
        val actor = "community:wiki:1"
        val first = open(actor)
        first.editPost("新手入门", "guides"); first.edit(null,"草稿",null,null)
        val pending = first.prepare(null,null,actor,"wiki:1")
        assertEquals("",open("wiki:1").get(null).content)
        assertEquals("",open("community:guest:device").get(null).content)
        val reopened = open(actor)
        assertEquals(pending, reopened.prepare(null,null,actor,"wiki:1"))
        reopened.editPost("新手入门", "team")
        assertNotEquals(pending.requestId, reopened.prepare(null,null,actor,"wiki:1").requestId)
    }

    @Test fun deletedContentIsRemovedFromQuotesAndTitle() {
        val root = ProfileComment(12,"Alice",content = "message", title = "title", likeCount = 2)
        val reply = ProfileComment(13,"Bob",content = "response",rootId = 12,replyToId = 12,replyPreview = "message")
        val after = BoardPage(listOf(reply),root).afterDelete(root)
        assertNull(after.root?.title); assertEquals(0,after.root?.likeCount); assertNull(after.comments.single().replyPreview)
    }

    @Test fun failedVerificationDiscardsCompletedPrefetchEvenForSameCookie() = runBlocking {
        var reads = 0
        val state = CommunityState(this, { "A" }, { error("unexpected failure") },
            preferences = { _, _, _, _ -> reads++; ApiResult.Success(emptySet()) })
        state.prefetchRules("A") { ApiResult.Success(CommunityRules(1, listOf(CommunityRule("block", 2)))) }
        yield()
        state.reset()
        state.bind(1, "A")
        state.loadRules()
        assertEquals(1, reads)
        assertFalse(state.blocked(2))
    }

    @Test fun prefetchRetriesTransportFailureButPropagatesRejection() = runBlocking {
        var reads = 0
        var rejected: ApiResult.Error? = null
        val state = CommunityState(this, { "A" }, { rejected = it },
            preferences = { _, _, _, _ -> reads++; ApiResult.Success(emptySet()) })
        state.prefetchRules("A") { ApiResult.Error("offline", ErrorKind.NETWORK) }
        state.bind(1, "A")
        state.loadRules()
        assertNotNull(state.rules)
        state.prefetchRules("A") { ApiResult.Error("expired", httpStatus = 401) }
        state.bind(1, "A")
        state.loadRules()
        assertEquals(1, reads)
        assertEquals(401, rejected?.httpStatus)
        assertNull(state.rules)
    }

    @Test fun prefetchedRulesEliminateSerialReadOnlyWhenOwnerAndCookieMatch() = runBlocking {
        var cookie = "A"
        var fallbackCalls = 0
        val block = CommunityRule("block", 202)
        val state = CommunityState(this, { cookie }, { error("unexpected failure") },
            preferences = { _, _, _, _ -> fallbackCalls++; ApiResult.Success(emptySet()) })
        state.prefetchRules(cookie) { ApiResult.Success(CommunityRules(101, listOf(block))) }
        state.bind(101, cookie)
        state.loadRules()
        assertEquals(0, fallbackCalls)
        assertTrue(state.blocked(202))

        // Mismatched owner ID must never be accepted; loadRules falls back to a fresh read.
        state.prefetchRules(cookie) { ApiResult.Success(CommunityRules(999, listOf(block))) }
        state.bind(101, cookie)
        state.loadRules()
        assertEquals(1, fallbackCalls)
        assertFalse(state.blocked(202))

        // Account switch discards prefetched rules for the previous cookie.
        state.prefetchRules("A") { ApiResult.Success(CommunityRules(102, listOf(block))) }
        cookie = "B"
        state.bind(102, cookie)
        state.loadRules()
        assertEquals(2, fallbackCalls)
        assertFalse(state.blocked(202))
    }
}
