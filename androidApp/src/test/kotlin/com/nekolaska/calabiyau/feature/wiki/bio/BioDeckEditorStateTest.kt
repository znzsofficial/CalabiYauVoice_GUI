package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.runtime.mutableStateOf
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.wiki.WikiWriteOwner
import com.nekolaska.calabiyau.feature.wiki.bio.api.BioDeckShareApi
import com.nekolaska.calabiyau.feature.wiki.bio.model.*
import com.nekolaska.calabiyau.feature.wiki.bio.parser.BioDeckShareCodecs
import data.ApiResult
import java.net.SocketTimeoutException
import kotlinx.coroutines.*
import kotlin.test.*

class BioDeckEditorStateTest {
    @Test fun emptyDependencyRefreshAndSameFactionReconciliationPreserveAllDraftFields() {
        val state = editor(cards()).apply { intro = "未发布介绍"; author = "作者"; shareCodeInput = "未导入文本" }
        val saved = state.savedValues()
        repeat(3) {
            state.reconcileFactions(emptyList())
            state.reconcileFactions(listOf("超弦体"))
            state.reconcileFactions(listOf("超弦体", "晶源体"))
        }
        assertEquals(saved, state.savedValues())
    }
    private fun cards() = listOf("完美" to 8, "卓越" to 11, "精致" to 11).flatMap { (q, n) ->
        (1..n).map { DeckCardOption("$q$it", "$q$it", q, false, it + when(q) { "完美" -> 0; "卓越" -> 20; else -> 40 }) }
    }
    private fun editor(options: List<DeckCardOption>) = BioDeckEditorState().apply {
        deckName = "测试卡组"; selectFaction("晶源体"); selectableIds.addAll(options.map { it.cardId })
    }

    @Test fun restoredDraftRetainsFactionAndSelectedCardsWhenSourcesBecomeAvailable() {
        val original = editor(cards()).apply { author = "作者"; intro = "介绍"; shareCodeInput = "输入" }
        val restored = assertNotNull(BioDeckEditorState.restore(original.savedValues()))
        restored.reconcileFactions(emptyList())
        restored.reconcileFactions(listOf("超弦体", "晶源体"))
        assertEquals(original.savedValues(), restored.savedValues())
        restored.selectFaction("超弦体")
        assertTrue(restored.selectableIds.isEmpty())
    }

    @Test fun aLateUnconfirmedWriteKeepsTheEditedDraftAndDoesNotReplayOnReturn() = runBlocking {
        val options = cards()
        val draft = editor(options)
        val map = mapOf(draft.selectedFaction to options)
        val started = CompletableDeferred<Unit>()
        val receipt = CompletableDeferred<ApiResult<SubmitDeckResult>>()
        var active = true
        var writes = 0
        val notices = mutableListOf<DeckNotice>()
        val session = BioDeckSession(
            draft, mutableStateOf(true), mutableStateOf(false), this,
            isDeckActive = { active }, refreshDeck = { fail("Unexpected refresh") },
            notify = { notices.add(it) },
            submission = BioDeckSubmissionState(invalidate = {}) { _, _ ->
                writes++
                started.complete(Unit)
                receipt.await()
            },
            loggedIn = { true }
        )
        session.publish(map, false)
        withTimeout(3000) { started.await() }
        session.publish(map, false)
        draft.intro = "提交后修改"
        active = false
        receipt.complete(ApiResult.Error("unknown"))
        yield()
        active = true
        session.refreshLogin()
        assertFalse(session.isSubmitting)
        assertNotNull(session.publicationError)
        assertEquals(R.string.combat_submission_status_unknown_check_the_wiki_first, notices.single().label)
        assertEquals("提交后修改", draft.intro)
        assertEquals(1, writes)
    }

    @Test fun missingShareIndexRequiresExplicitConsentAndPayloadRemainsComplete() {
        val options = cards().mapIndexed { index, c -> if (index == 0) c.copy(index = -1) else c }
        val state = editor(options)
        assertFailsWith<IllegalArgumentException> { state.payload(options, true, false) }
        val payload = state.payload(options, true, true)
        assertEquals(options.map { it.cardId }, payload.selectedCardIds)
        assertTrue(payload.allowMissingShareCode)
    }

    @Test fun removedSelectionsAndRarityUnderflowFailClosed() {
        val options = cards()
        val state = editor(options)
        assertFailsWith<IllegalArgumentException> { state.payload(options.drop(1), true, true) }
        state.selectableIds.removeAt(0)
        assertFailsWith<IllegalArgumentException> { state.payload(options, true, false) }
        assertFailsWith<IllegalArgumentException> { state.payload(options, false, true) }
    }

    @Test fun malformedImportDoesNotDestroyExistingDraftAndDefaultsCountOnce() {
        val options = cards()
        val state = editor(options)
        val before = state.selectableIds.toList()
        state.shareCodeInput = "not a code"
        assertFailsWith<IllegalArgumentException> { state.importCode(options) }
        assertEquals(before, state.selectableIds)
        val default = options.first().copy(isDefault = true)
        assertEquals(options.size, state.selection(listOf(default) + options.drop(1)).size)
        assertNull(BioDeckEditorState.restore(listOf("bad")))
    }

    @Test fun importFailuresPreserveEveryDraftFieldAndReportTheActionableCause() {
        val options = cards()
        val state = editor(options).apply { author = "作者"; intro = "草稿" }
        fun failure(code: String): DeckNotice {
            state.shareCodeInput = "提示｜其他名称｜$code"
            val before = state.savedValues()
            val error = assertFailsWith<DeckValidation> { state.importCode(options) }
            assertEquals(before, state.savedValues())
            return error.notice
        }
        assertEquals(DeckNotice(R.string.combat_deck_invalid_code), failure("not a code"))
        assertEquals(DeckNotice(R.string.combat_deck_empty_code), failure("MDAwQnwwMDAzfDA=**"))
        val wrongFaction = BioDeckShareCodecs.encodeShareCode(listOf(1), "超弦体")
        assertEquals(DeckNotice(R.string.combat_deck_wrong_faction, factions = listOf("超弦体", "晶源体")), failure(wrongFaction))
        val partial = BioDeckShareCodecs.encodeShareCode(listOf(1, 221), "晶源体")
        assertEquals(DeckNotice(R.string.combat_deck_unknown_index, 221), failure(partial))
    }

    @Test fun importAndPublicationRejectAnAmbiguousFactionWithoutChangingTheDraft() {
        val options = cards()
        val state = editor(options).apply {
            shareCodeInput = BioDeckShareCodecs.encodeShareCode(listOf(options.first().index), "晶源体")
        }
        val before = state.savedValues()
        for (ambiguous in listOf(
            options + options.first().copy(cardId = "other"),
            options + options.first().copy(index = -1),
            options + options.first().copy(cardId = "other", index = 4096)
        )) {
            val importFailure = assertFailsWith<DeckValidation> { state.importCode(ambiguous) }
            val publish = assertFailsWith<DeckValidation> { state.payload(ambiguous, true, true) }
            assertEquals(DeckNotice(R.string.combat_deck_refresh_cards), importFailure.notice)
            assertEquals(importFailure.notice, publish.notice)
            assertEquals(before, state.savedValues())
        }
        state.importCode(options + options.first().copy(cardId = "unindexed-pc-card", index = -1))
        assertEquals(listOf(options.first().cardId), state.selectableIds.toList())
    }

    @Test fun submissionIsSingleFlightAndCancellationReleasesTheGuard() = runBlocking {
        val pending = CompletableDeferred<ApiResult<SubmitDeckResult>>()
        var writes = 0
        val submission = BioDeckSubmissionState(invalidate = {}) { _, _ -> writes++; pending.await() }
        val payload = editor(cards()).payload(cards(), true, false)
        val job = async(start = CoroutineStart.UNDISPATCHED) { submission.publish(payload, emptyMap()) }
        assertNull(submission.publish(payload, emptyMap()))
        assertEquals(1, writes)
        job.cancelAndJoin()
        assertFalse(submission.isSubmitting)
    }

    @Test fun selectionLimitDefaultsAndUnknownCardsCannotBeBypassedByToggle() {
        val options = (1..21).map { DeckCardOption("卡$it", "id$it", "精致", it == 1, it) }
        val state = BioDeckEditorState().apply { selectFaction("晶源体") }
        assertEquals(DeckNotice(R.string.deck_unavailable), state.toggle(options.first(), options))
        options.drop(1).take(19).forEach { assertNull(state.toggle(it, options)) }
        assertEquals(20, state.rarityCounts(options)["精致"])
        assertNotNull(state.toggle(options.last(), options))
        assertEquals(19, state.selectableIds.size)
        assertEquals(DeckNotice(R.string.deck_unavailable), state.toggle(options.last().copy(cardId = "unknown"), options))
    }

    @Test fun failedPublicationIsReturnedOnceAndDoesNotLeaveEditorBusy() = runBlocking {
        var writes = 0
        var invalidations = 0
        val state = BioDeckSubmissionState(invalidate = { invalidations++ }) { _, _ -> writes++; ApiResult.Error("network uncertain") }
        val payload = editor(cards()).payload(cards(), true, false)
        assertIs<ApiResult.Error>(state.publish(payload, emptyMap()))
        assertEquals(1, writes)
        assertFalse(state.isSubmitting)
        assertEquals(2, invalidations)
    }

    @Test fun publicationUsesWikiCodesEvenWhenTheMessageIsUnrelated() {
        fun label(code: String) = deckPublicationLabel(ApiResult.Error("diagnostic", apiCode = code))
        assertEquals(R.string.combat_deck_rename, label("articleexists"))
        assertEquals(R.string.combat_deck_sign_in_again, label("assertuserfailed"))
        assertEquals(R.string.combat_the_wiki_declined_this_submission, label("protectedpage"))
    }

    @Test fun aChangedSessionBeforeTheEditIsDistinctFromAnUnconfirmedEdit() = runBlocking {
        val options = cards()
        val payload = editor(options).payload(options, true, false)
        val cardMap = mapOf(payload.faction to options)
        suspend fun publish(changeSession: Boolean): ApiResult<SubmitDeckResult> {
            var currentSession = true
            return BioDeckShareApi.submit(
                payload, cardMap,
                getCookies = { "test" },
                capture = { WikiWriteOwner { currentSession } },
                getToken = {
                    currentSession = !changeSession
                    "test-token"
                },
                send = {
                    assertFalse(changeSession, "A changed session cannot start the edit")
                    throw SocketTimeoutException("No edit receipt")
                }
            )
        }

        val notSent = assertIs<ApiResult.Error>(publish(changeSession = true))
        assertEquals(BioDeckShareApi.EDIT_NOT_SENT, notSent.apiCode)
        assertEquals(R.string.combat_deck_not_sent_retry, deckPublicationLabel(notSent))
        val unconfirmed = assertIs<ApiResult.Error>(publish(changeSession = false))
        assertNull(unconfirmed.apiCode)
        assertEquals(R.string.combat_submission_status_unknown_check_the_wiki_first, deckPublicationLabel(unconfirmed))
        assertEquals("No edit receipt", unconfirmed.message)
    }
}
