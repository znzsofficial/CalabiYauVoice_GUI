package com.nekolaska.calabiyau.feature.wiki.voting

import com.nekolaska.calabiyau.feature.wiki.voting.model.*
import com.nekolaska.calabiyau.core.usage.Outcome
import com.nekolaska.calabiyau.core.usage.VoteFailure
import com.nekolaska.calabiyau.core.wiki.WikiWriteOwner
import com.nekolaska.calabiyau.feature.wiki.voting.api.VotingApi
import com.nekolaska.calabiyau.feature.wiki.voting.source.VoteSubmitResult
import data.ApiResult
import kotlinx.coroutines.*
import kotlin.test.*

class VotingScreenStateTest {
    private val config = PollConfig("test", 0, "", listOf(PollCandidate("甲", ""), PollCandidate("乙", "")))
    private fun votes(selected: String? = null) = VoteState(config, 2, "total", selected != null,
        config.candidates.associate { it.name to PollData(it.name, 1, it.name == selected) })

    @Test fun guestsLoadConfigurationWithoutAuthenticatedReadsOrWrites() = runBlocking {
        val state = VotingScreenState(loggedIn = { false }, fetchConfig = { ApiResult.Success(config) },
            fetchVotes = { error("guest read") }, writeVotes = { _, _ -> error("guest write") })
        state.load()
        assertEquals(config, state.config)
        assertNull(state.submit())
    }

    @Test fun duplicateSubmissionAndRefreshCannotStartAnotherMutation() = runBlocking {
        val pending = CompletableDeferred<ApiResult<Unit>>()
        var writes = 0
        var reads = 0
        val state = VotingScreenState(loggedIn = { true }, fetchConfig = { ApiResult.Success(config) },
            fetchVotes = { reads++; ApiResult.Success(votes(if (reads > 1) "甲" else null)) },
            writeVotes = { _, chosen -> writes++; assertEquals(setOf("甲"), chosen); pending.await() })
        state.load()
        state.toggle("甲")
        val job = async(start = CoroutineStart.UNDISPATCHED) { state.submit() }
        state.toggle("乙")
        assertNull(state.submit())
        state.load()
        assertEquals(1, writes)
        pending.complete(ApiResult.Success(Unit))
        assertEquals("投票成功", job.await())
        assertEquals(setOf("甲"), state.selectedNames)
        assertFalse(state.isSubmitting)
        assertEquals(2, reads)
    }

    @Test fun failedWriteIsNeverRetriedAndReconcilesAuthoritativePartialSuccess() = runBlocking {
        var reads = 0
        var writes = 0
        val state = VotingScreenState(loggedIn = { true }, fetchConfig = { ApiResult.Success(config) },
            fetchVotes = { reads++; ApiResult.Success(votes(if (reads > 1) "乙" else null)) },
            writeVotes = { _, _ -> writes++; ApiResult.Error("partial") },
            record = { _, reason -> assertEquals(VoteFailure.PARTIAL, reason) })
        state.load()
        state.toggle("甲")
        state.toggle("乙")
        assertEquals("部分选票未生效，已显示实际投票结果", state.submit())
        assertEquals(1, writes)
        assertEquals(setOf("乙"), state.selectedNames)
    }

    @Test fun cancellationPropagatesAndAlwaysReleasesSubmitGuard() = runBlocking {
        val state = VotingScreenState(loggedIn = { true }, fetchConfig = { ApiResult.Success(config) },
            fetchVotes = { ApiResult.Success(votes()) }, writeVotes = { _, _ -> throw CancellationException("closed") })
        state.load()
        assertFailsWith<CancellationException> { state.submit() }
        assertFalse(state.isSubmitting)
        assertFalse(state.isLoadingData)
    }

    @Test fun successfulWriteWithFailedRefreshRetainsOptimisticServerSelectionAndNeverRewrites() = runBlocking {
        var reads = 0
        var writes = 0
        val state = VotingScreenState(loggedIn = { true }, fetchConfig = { ApiResult.Success(config) },
            fetchVotes = { reads++; if (reads == 1) ApiResult.Success(votes()) else ApiResult.Error("offline") },
            writeVotes = { _, _ -> writes++; ApiResult.Success(Unit) })
        state.load()
        state.toggle("甲")
        assertEquals("投票已提交，暂时无法刷新票数", state.submit())
        assertTrue(state.votes?.pollDataMap?.get("甲")?.userVoted == true)
        assertEquals(1, writes)
    }

    @Test fun unavailableVerificationDoesNotSubmitRefreshOrDiscardDraft() = runBlocking {
        for (failure in listOf(false, true)) {
            val outcomes = mutableListOf<Outcome>()
            var reads = 0
            val state = VotingScreenState({ true }, { ApiResult.Success(config) },
                { reads++; ApiResult.Success(votes()) },
                { before, selected -> VotingApi.submit(before, selected, WikiWriteOwner { true },
                    { if (failure) throw java.net.SocketTimeoutException() else null },
                    { _, _ -> error("Unexpected write") }) }, { outcome, reason ->
                    assertEquals(VoteFailure.VERIFY, reason)
                    outcomes += outcome
                })
            state.load()
            state.toggle("甲")
            assertEquals("投票未提交，暂时无法验证登录状态", state.submit())
            assertEquals(1, reads)
            assertEquals(setOf("甲"), state.selectedNames)
            assertTrue(hasVoteChanges(state.votes, state.selectedNames))
            assertNotEquals(Outcome.OK, outcomes.single())
        }
    }

    @Test fun ambiguousHttp200UsesAccountSelectionsNotVoteCountsAndNeverReplays() = runBlocking {
        for (cancel in listOf(false, true)) {
            val outcomes = mutableListOf<Outcome>()
            val before = votes(if (cancel) "甲" else null)
            val after = votes(if (cancel) null else "甲").copy(totalParticipants = 300)
            var reads = 0
            var writes = 0
            val state = VotingScreenState({ true }, { ApiResult.Success(config) },
                { ApiResult.Success(if (reads++ == 0) before else after) },
                { current, names -> VotingApi.submit(current, names, WikiWriteOwner { true },
                    { "fixture" }, { _, _ -> writes++; VoteSubmitResult(false, 200) }) },
                { outcome, reason -> assertNull(reason); outcomes += outcome })
            state.load()
            state.toggle("甲")
            assertEquals(if (cancel) "已取消投票" else "投票成功", state.submit())
            assertEquals(listOf(Outcome.OK), outcomes)
            assertEquals(1, writes)
            assertEquals(2, reads)
            assertEquals(after, state.votes)
        }
    }

    @Test fun unconfirmedSelectionAndMissingParticipationAreDistinct() = runBlocking {
        for (selected in listOf(false, true)) {
            var reads = 0
            val state = VotingScreenState({ true }, { ApiResult.Success(config) },
                { ApiResult.Success(if (reads++ == 0 || !selected) votes() else votes("甲").copy(userVotedTotal = false)) },
                { _, _ -> ApiResult.Error("HTTP 200") }, { _, reason ->
                    assertEquals(if (selected) VoteFailure.PARTICIPATION else VoteFailure.UNCHANGED, reason)
                })
            state.load()
            state.toggle("甲")
            assertEquals(if (selected) "投票成功，参与人数尚未同步" else "投票未生效", state.submit())
            assertEquals(selected, hasVoteChanges(state.votes, state.selectedNames))
        }
    }

    @Test fun changedBallotCannotConfirmAnotherSubmission() = runBlocking {
        var reads = 0
        val results = mutableListOf<Outcome>()
        val state = VotingScreenState({ true }, { ApiResult.Success(config) },
            { ApiResult.Success(if (reads++ == 0) votes() else votes("甲").copy(totalPollId = "different")) },
            { _, _ -> ApiResult.Success(Unit) }, { outcome, reason ->
                assertEquals(VoteFailure.CHANGED, reason)
                results += outcome
            })
        state.load()
        state.toggle("甲")
        assertTrue(state.submit().orEmpty().contains("无法确认"))
        assertNull(state.votes)
        assertNotEquals(Outcome.OK, results.single())
    }

    @Test fun noReceiptAndFailedReadAreDistinctFromAnUnsentVote() = runBlocking {
        for (sent in listOf(false, true)) {
            var reads = 0
            val reasons = mutableListOf<VoteFailure?>()
            val state = VotingScreenState({ true }, { ApiResult.Success(config) },
                { if (++reads == 1) ApiResult.Success(votes()) else ApiResult.Error("offline") },
                { _, _ -> ApiResult.Error("error", apiCode = if (sent) null else VotingApi.NOT_SENT) },
                { _, reason -> reasons += reason })
            state.load()
            state.toggle("甲")
            state.submit()
            assertEquals(if (sent) VoteFailure.UNCONFIRMED else VoteFailure.NOT_SENT, reasons.single())
            assertEquals(if (sent) 2 else 1, reads)
        }
    }
}
