package com.nekolaska.calabiyau.core.wiki

import data.ApiResult
import data.CustomUserProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikiAccountStateTest {
    @Test fun conflictedDrawerSnapshotCannotBeReopenedAfterFailedReload() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var reads = 0
            val account = WikiAccountState(scope, { "A" }, {
                ApiResult.Success(WikiUserApi.UserInfo(1, "A"))
            }, {
                if (++reads == 2) ApiResult.Error("offline")
                else ApiResult.Success(CustomUserProfile("A", updatedAt = reads.toLong()))
            })
            account.syncAccount()
            assertTrue(account.profileLoaded)
            account.refreshProfile(discardStale = true)
            assertFalse(account.profileLoaded)
            account.refreshProfile()
            assertTrue(account.profileLoaded)
            assertEquals(3L, account.profile?.updatedAt)
        } finally { scope.cancel() }
    }

    @Test fun expiredLoginInvalidatesTheDrawerWithoutClearingTheNextSession() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val session = WikiCookieSession()
            session.guard.observe("A")
            val original = session.version
            var checks = 0
            val account = WikiAccountState(scope, { "A" }, {
                checks++
                ApiResult.Success(WikiUserApi.UserInfo(1, "A"))
            }, { ApiResult.Success(null) }, session = session)
            account.syncAccount()
            account.sessionExpired(original)
            account.syncAccount()
            assertNull(account.userInfo)
            assertEquals(1, checks)
            session.guard.observe("B")
            session.guard.observe("A")
            account.syncAccount()
            account.sessionExpired(original)
            assertEquals("A", account.userInfo?.name)
            assertEquals(2, checks)
        } finally { scope.cancel() }
    }

    @Test
    fun anonymousIdentityWaitsForExplicitLoginOrCookieChange() {
        for (initial in listOf(null, WikiUserApi.UserInfo(id = 0, name = "anon"))) {
            val scope = CoroutineScope(Dispatchers.Unconfined + Job())
            try {
                var time = 0L; var calls = 0
                val state = WikiAccountState(scope, { "unchanged" }, {
                    calls++
                    ApiResult.Success(if (calls == 1) initial else WikiUserApi.UserInfo(1, "A"))
                }, { ApiResult.Success(null) }, { time })
                state.syncAccount(); assertNull(state.userInfo)
                time = 19_999; state.syncAccount(); assertEquals(1, calls)
                time = 600_000; state.syncAccount(); state.reconnect()
                assertEquals(1, calls)
                assertEquals(Long.MAX_VALUE, state.nextRetryAt)
                state.beginLogin()
                assertEquals(2, calls)
                assertEquals(1L, state.userInfo?.id)
            } finally { scope.cancel() }
        }
    }

    @Test
    fun reconnectIsForNetworkFailuresOnlyAndCannotBypassRateLimits() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var now = 0L
            var calls = 0
            val account = WikiAccountState(scope, { "A" }, {
                when (++calls) {
                    1 -> ApiResult.Error("offline", data.ErrorKind.NETWORK)
                    2 -> ApiResult.Error("limited", httpStatus = 567, retryAfterMillis = 95_000)
                    else -> ApiResult.Success(WikiUserApi.UserInfo(1, "A"))
                }
            }, { ApiResult.Success(null) }, { now })
            account.syncAccount()
            assertTrue(account.waitingForNetwork)
            account.reconnect()
            assertFalse(account.waitingForNetwork)
            account.reconnect()
            account.beginLogin()
            now = 94_999
            account.syncAccount()
            assertEquals(2, calls)
            now++
            account.syncAccount()
            assertEquals("A", account.userInfo?.name)
        } finally { scope.cancel() }
    }

    @Test
    fun temporaryIdentityFailureCanRetryWithoutChangingCookiesAndRespectsBackoff() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var time = 0L
            var calls = 0
            val state = WikiAccountState(scope, { "same-cookie" }, {
                if (++calls == 1) ApiResult.Error("offline") else ApiResult.Success(WikiUserApi.UserInfo(1, "A"))
            }, { ApiResult.Success(null) }, { time })
            state.syncAccount(); assertFalse(state.loading)
            time = 19_999; state.syncAccount(); assertEquals(1, calls)
            time = 20_000; state.syncAccount(); assertEquals(2, calls)
            assertEquals(1L, state.userInfo!!.id); assertTrue(state.profileLoaded)
        } finally { scope.cancel() }
    }

    @Test
    fun failedProfileLoadIsNotMistakenForANewUserWithEmptyProfile() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var calls = 0
            val state = WikiAccountState(scope, { "A" }, { ApiResult.Success(WikiUserApi.UserInfo(1, "A")) }, {
                if (++calls == 1) ApiResult.Error("offline") else ApiResult.Success(CustomUserProfile("A", wikiUserId = 1, customName = "kept"))
            })
            state.syncAccount()
            assertFalse(state.profileLoaded)
            state.refreshProfile()
            assertTrue(state.profileLoaded); assertEquals("kept", state.profile!!.customName)
        } finally { scope.cancel() }
    }

    @Test
    fun switchedAccountImmediatelyClearsOldUserAndRejectsAnUncancellableResponse() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var cookie: String? = "A"
            val a = CompletableDeferred<ApiResult<WikiUserApi.UserInfo?>>()
            val b = CompletableDeferred<ApiResult<WikiUserApi.UserInfo?>>()
            val state = WikiAccountState(scope, { cookie }, { value ->
                withContext(NonCancellable) { if (value == "A") a.await() else b.await() }
            }, { ApiResult.Success(CustomUserProfile("B", wikiUserId = it)) })
            state.syncAccount()
            cookie = "B"; state.syncAccount()
            a.complete(ApiResult.Success(WikiUserApi.UserInfo(1, "A")))
            assertNull(state.userInfo); assertTrue(state.loading)
            b.complete(ApiResult.Success(WikiUserApi.UserInfo(2, "B")))
            assertEquals(2L, state.userInfo!!.id); assertEquals(2L, state.profile!!.wikiUserId)
            assertFalse(state.acceptSavedProfile(CustomUserProfile("A", wikiUserId = 1)))
            assertEquals(2L, state.profile!!.wikiUserId)
            cookie = null; state.syncAccount()
            assertNull(state.userInfo); assertNull(state.profile); assertFalse(state.loading)
        } finally { scope.cancel() }
    }

    @Test
    fun aLateProfileRefreshCannotOverwriteServerConfirmedSavedData() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val late = CompletableDeferred<ApiResult<CustomUserProfile?>>()
            var calls = 0
            val state = WikiAccountState(scope, { "A" }, { ApiResult.Success(WikiUserApi.UserInfo(1, "A")) }, {
                if (++calls == 1) ApiResult.Success(CustomUserProfile("A", wikiUserId = 1, customName = "old"))
                else late.await()
            })
            state.syncAccount(); state.refreshProfile()
            assertTrue(state.acceptSavedProfile(CustomUserProfile("A", wikiUserId = 1, customName = "saved")))
            late.complete(ApiResult.Success(CustomUserProfile("A", wikiUserId = 1, customName = "old")))
            assertEquals("saved", state.profile!!.customName)
        } finally { scope.cancel() }
    }
}
