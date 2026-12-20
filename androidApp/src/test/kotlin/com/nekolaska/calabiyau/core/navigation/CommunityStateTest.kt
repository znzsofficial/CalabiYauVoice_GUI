package com.nekolaska.calabiyau.core.navigation

import data.*
import kotlinx.coroutines.*
import kotlin.test.*

class CommunityStateTest {
    private val original = CommentInteraction(12, false, false, 0)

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

    @Test fun automaticDiscoveryRequiresLiveResponseAndProtectsExistingDrafts() = runBlocking {
        for (hasDraft in listOf(false,true)) {
            val prefs = TestBoardPreferences()
            if (hasDraft) BoardDraftStore({ null }, { prefs.draftsJson = it }).apply {
                useIdentity("guest:${prefs.guestId}"); edit(null,"pending legacy",null,null)
            }
            val response = CompletableDeferred<ApiResult<ProfileCommentsResponse>>()
            val board = MessageBoardState(this, readListCache = { null },reserveListWrite = { { error("community snapshot cached") } },
                preferences = prefs,cookies = { null },fetchPage = { _,_,_ -> response.await() })
            yield(); assertNull(board.community)
            response.complete(ApiResult.Success(ProfileCommentsResponse(communityEnabled = true)))
            yield()
            assertEquals(!hasDraft,board.community != null)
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
        fun screen() = MessageBoardState(this, readListCache = { error("legacy cache") },
            reserveListWrite = { error("legacy write") }, preferences = prefs, cookies = { null },
            fetchPage = { _,_,_ -> error("legacy page") }, post = { _,_,_,_ -> error("legacy post") }, source = source)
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
}
