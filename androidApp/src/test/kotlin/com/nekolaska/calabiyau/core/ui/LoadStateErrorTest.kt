package com.nekolaska.calabiyau.core.ui

import androidx.compose.runtime.mutableStateOf
import data.ApiResult
import data.ErrorKind
import java.net.SocketTimeoutException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoadStateErrorTest {
    @Test
    fun errorDetailKeepsLineBreaksAndBoundsRemoteTextForDisplayAndCopy() {
        assertEquals("HTTP 567\n武器：甲", boundedErrorDetail("HTTP 567\r\n武器：\u202E甲\u0000"))
        val detail = boundedErrorDetail("x".repeat(500_000))
        assertTrue(detail.length < 10_000)
        assertTrue(detail.endsWith("\n…"))
    }

    @Test
    fun aCancelledOwnerCannotPublishAReadThatFinishesAfterCancellation() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val read = CompletableDeferred<ApiResult<List<String>>>()
        try {
            val state = LoadState(
                initial = listOf("current"),
                scope = scope,
                fetchRef = mutableStateOf<suspend (Boolean) -> ApiResult<List<String>>>({
                    withContext(NonCancellable) { read.await() }
                })
            )
            state.reload()
            scope.cancel()
            read.complete(ApiResult.Success(listOf("late")))

            assertEquals(listOf("current"), state.data)
            assertFalse(state.isLoading)
            assertNull(state.error)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun partialReadIsRetryableAndTheNextCompleteReadClearsIt() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val state = LoadState(
                initial = emptyList<String>(), scope = scope,
                fetchRef = mutableStateOf<suspend (Boolean) -> ApiResult<List<String>>>({ force ->
                    if (force) ApiResult.Success(listOf("A", "B"))
                    else ApiResult.Success(listOf("A"), isPartial = true)
                })
            )
            state.reload()
            assertTrue(state.isPartial)
            assertFalse(state.isOffline)
            assertEquals(listOf("A"), state.data)
            state.reload(forceRefresh = true)
            assertFalse(state.isPartial)
            assertEquals(listOf("A", "B"), state.data)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun thrownTimeoutKeepsItsCategoryAndPreviouslyLoadedData() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val state = LoadState(
                initial = listOf("上次加载的资料"),
                scope = scope,
                fetchRef = mutableStateOf<suspend (Boolean) -> ApiResult<List<String>>>({
                    throw SocketTimeoutException("Read timed out")
                }),
                startLoading = false
            )

            state.reload(forceRefresh = true)

            assertEquals(ApiResult.Error("Read timed out", ErrorKind.TIMEOUT), state.error)
            assertEquals(listOf("上次加载的资料"), state.data)
            assertFalse(state.isLoading)
        } finally {
            scope.cancel()
        }
    }
}
