package com.nekolaska.calabiyau.feature.wiki.voting

import androidx.core.content.ContextCompat
import com.nekolaska.calabiyau.CalabiYauApplication
import com.nekolaska.calabiyau.R
import androidx.compose.runtime.*
import com.nekolaska.calabiyau.feature.wiki.hub.hasWikiLoginCookie
import com.nekolaska.calabiyau.feature.wiki.voting.api.VotingApi
import com.nekolaska.calabiyau.feature.wiki.voting.model.*
import data.ApiResult
import com.nekolaska.calabiyau.core.usage.Outcome
import com.nekolaska.calabiyau.core.usage.VoteFailure
import com.nekolaska.calabiyau.core.usage.UsageStats
import com.nekolaska.calabiyau.core.usage.usageOutcome
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Writes are explicit, single-flight and never retried; reads reconcile even partial write failures. */
internal class VotingScreenState(
    private val loggedIn: () -> Boolean = ::hasWikiLoginCookie,
    private val fetchConfig: suspend () -> ApiResult<PollConfig> = VotingApi::fetchPollConfig,
    private val fetchVotes: suspend (PollConfig) -> ApiResult<VoteState> = VotingApi::fetchVoteData,
    private val writeVotes: suspend (VoteState, Set<String>) -> ApiResult<Unit> = VotingApi::submitVotes,
    private val record: (Outcome, VoteFailure?) -> Unit = UsageStats::voteResult
) {
    var isLoadingConfig by mutableStateOf(true)
        private set
    var isLoadingData by mutableStateOf(false)
        private set
    var isSubmitting by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var config by mutableStateOf<PollConfig?>(null)
        private set
    var votes by mutableStateOf<VoteState?>(null)
        private set
    var selectedNames by mutableStateOf<Set<String>>(emptySet())
        private set
    var isLoggedIn by mutableStateOf(false)
        private set
    private var version = 0L

    fun toggle(name: String) {
        if (isSubmitting || isLoadingConfig || isLoadingData || config?.candidates?.none { it.name == name } != false) return
        val limit = config?.voteLimit ?: return
        if (limit > 0 && selectedNames.size >= limit && name !in selectedNames) return
        selectedNames = if (name in selectedNames) selectedNames - name else selectedNames + name
    }

    suspend fun load() {
        if (isSubmitting) return
        val ticket = ++version
        isLoadingConfig = true
        isLoadingData = false
        isLoggedIn = loggedIn()
        errorMessage = null
        config = null
        votes = null
        selectedNames = emptySet()
        try {
            val response = fetchConfig()
            currentCoroutineContext().ensureActive()
            if (ticket != version) return
            when (response) {
                is ApiResult.Error -> errorMessage = response.message
                is ApiResult.Success -> {
                    config = response.value
                    if (isLoggedIn) {
                        isLoadingData = true
                        val data = fetchVotes(response.value)
                        currentCoroutineContext().ensureActive()
                        if (ticket != version) return
                        when (data) {
                            is ApiResult.Success -> accept(data.value)
                            is ApiResult.Error -> errorMessage = data.message
                        }
                    }
                }
            }
        } finally {
            if (ticket == version) { isLoadingConfig = false; isLoadingData = false }
        }
    }

    suspend fun submit(): String? {
        val before = votes ?: return null
        if (isSubmitting || isLoadingConfig || isLoadingData) return null
        if (!loggedIn()) {
            record(Outcome.OTHER, VoteFailure.VERIFY)
            return voteText(R.string.extras_v_expired, "投票未提交，Wiki 登录已失效")
        }
        val submitted = selectedNames.toSet()
        isSubmitting = true
        ++version // Any earlier read may no longer publish over this mutation.
        try {
            val result = writeVotes(before, submitted)
            currentCoroutineContext().ensureActive()
            if (result is ApiResult.Error) {
                val reason = when (result.apiCode) {
                    VotingApi.VERIFY_FAILED -> VoteFailure.VERIFY
                    VotingApi.NOT_SENT -> VoteFailure.NOT_SENT
                    else -> null
                }
                if (reason != null) {
                    record(result.usageOutcome(), reason)
                    return result.message
                }
            }
            if (result is ApiResult.Success) votes = before.withSelectedNames(submitted)
            isLoadingData = true
            val refreshed = fetchVotes(before.config)
            currentCoroutineContext().ensureActive()
            if (refreshed is ApiResult.Error) {
                record(result.usageOutcome(), if (result is ApiResult.Success) null else VoteFailure.UNCONFIRMED)
                return if (result is ApiResult.Success) voteText(R.string.extras_v_refresh, "投票已提交，暂时无法刷新票数") else voteText(R.string.extras_v_unconfirmed, "暂时无法确认投票结果")
            }
            val server = (refreshed as ApiResult.Success).value
            if (!loggedIn() || !before.sameBallot(server) || before.session?.let { it.request() == null } == true) {
                record(Outcome.OTHER, VoteFailure.CHANGED)
                votes = null
                selectedNames = emptySet()
                errorMessage = voteText(R.string.extras_v_changed, "账号或投票已变更，暂时无法确认投票结果")
                return errorMessage
            }
            accept(server)
            // Compare the user's choices, not global counts that can change while submitting.
            val reason = when {
                !hasVoteChanges(server, submitted) -> null
                selectedNames == submitted -> VoteFailure.PARTICIPATION
                selectedNames == before.votedNames() -> VoteFailure.UNCHANGED
                else -> VoteFailure.PARTIAL
            }
            record(when {
                reason == null -> Outcome.OK
                result is ApiResult.Error -> result.usageOutcome()
                else -> Outcome.DATA
            }, reason)
            return when {
                reason == null -> if (submitted.isEmpty()) voteText(R.string.extras_v_retract, "已取消投票") else voteText(R.string.extras_v_success, "投票成功")
                reason == VoteFailure.PARTICIPATION && submitted.isEmpty() -> voteText(R.string.extras_v_retract_pending, "已取消投票，参与人数尚未同步")
                reason == VoteFailure.PARTICIPATION -> voteText(R.string.extras_v_pending, "投票成功，参与人数尚未同步")
                reason == VoteFailure.UNCHANGED -> voteText(R.string.extras_v_failed, "投票未生效")
                else -> voteText(R.string.extras_v_partial, "部分选票未生效，已显示实际投票结果")
            }
        } finally {
            isLoadingData = false
            isSubmitting = false
        }
    }

    private fun accept(state: VoteState) {
        votes = state
        selectedNames = state.votedNames()
    }
}


internal fun voteText(id: Int, fallback: String): String =
    CalabiYauApplication.instanceOrNull?.let { ContextCompat.getString(it, id) } ?: fallback
