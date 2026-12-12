package com.nekolaska.calabiyau.core.ui

import androidx.compose.runtime.mutableStateOf
import com.nekolaska.calabiyau.core.network.NetworkMonitor.Route
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiReadRecoveryTest {
    @Test fun cachedCooldownAndWrongPageDoNotRetryOnReconnectButATimeoutDoes() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val calls = mutableListOf<Boolean>()
            var failure = ErrorKind.CDN_BLOCKED
            val state = LoadState("", scope, mutableStateOf<suspend (Boolean) -> ApiResult<String>>({ force ->
                calls += force
                if (force) ApiResult.Success("new") else ApiResult.Success("old", true, 123L, failure)
            }))
            for (kind in listOf(ErrorKind.CDN_BLOCKED, ErrorKind.PARSE, ErrorKind.NOT_FOUND)) {
                failure = kind
                state.reload()
                state.retryReadIfNeeded()
                assertEquals("old", state.data)
                assertEquals(123L, state.cacheAgeMs)
            }
            failure = ErrorKind.TIMEOUT
            state.reload()
            state.retryReadIfNeeded()
            state.retryReadIfNeeded()
            assertEquals(listOf(false, false, false, false, true), calls)
            assertEquals("new", state.data)
        } finally {
            scope.cancel()
        }
    }

    @Test fun validationRecoveryOnSameWifiRetriesOncePerOutage() = runBlocking {
        val gate = WikiReconnectGate()
        val attempts = mutableListOf<Route>()
        suspend fun send(route: Route) = gate.observe(route) { attempts += route }
        send(Route.VALIDATED)
        send(Route.UNVALIDATED)
        send(Route.UNVALIDATED)
        assertTrue(attempts.isEmpty())
        send(Route.VALIDATED)
        send(Route.VALIDATED)
        assertEquals(listOf(Route.VALIDATED), attempts)
        send(Route.UNVALIDATED)
        send(Route.NONE)
        send(Route.UNVALIDATED)
        send(Route.UNVALIDATED)
        send(Route.VALIDATED)
        assertEquals(listOf(Route.VALIDATED, Route.UNVALIDATED), attempts)
    }

    @Test fun startingOnUnvalidatedWifiWaitsForValidationWithoutDuplicatingFirstRead() = runBlocking {
        val gate = WikiReconnectGate()
        var retries = 0
        gate.observe(Route.UNVALIDATED) { retries++ }
        assertEquals(0, retries)
        gate.observe(Route.VALIDATED) { retries++ }
        gate.observe(Route.VALIDATED) { retries++ }
        assertEquals(1, retries)
    }

    @Test fun refocusResumesInterruptedRecoveryOnceAndOtherPagesStartClean() = runBlocking {
        val gate = WikiReconnectGate()
        var retries = 0
        gate.observe(Route.VALIDATED) { retries++ }
        gate.observe(Route.NONE) { retries++ }
        gate.observe(Route.NONE) { retries++ }
        val pending = CompletableDeferred<Unit>()
        val observer = launch(start = CoroutineStart.UNDISPATCHED) {
            gate.observe(Route.UNVALIDATED) { pending.await(); retries++ }
        }
        assertTrue(observer.isActive)
        observer.cancelAndJoin()
        WikiReconnectGate().observe(Route.VALIDATED) { retries++ }
        assertEquals(0, retries)
        gate.observe(Route.UNVALIDATED) { retries++ }
        gate.observe(Route.VALIDATED) { retries++ }
        assertEquals(1, retries)
    }

    @Test fun retryOnlyInterruptedReadsAndOfflineArticlesWithoutCancellingAnActiveRead() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            for (result in listOf(ApiResult.Success("online"), ApiResult.Success("cached", isOffline = true),
                ApiResult.Error("timeout", ErrorKind.TIMEOUT), ApiResult.Error("network", ErrorKind.NETWORK),
                ApiResult.Error("cooldown", ErrorKind.CDN_BLOCKED), ApiResult.Error("parse", ErrorKind.PARSE))) {
                val first = CompletableDeferred<ApiResult<String>>()
                val calls = mutableListOf<Boolean>()
                val state = LoadState("", scope, mutableStateOf<suspend (Boolean) -> ApiResult<String>>({ force ->
                    calls += force
                    if (force) ApiResult.Success("recovered") else first.await()
                }))
                state.reload()
                state.retryReadIfNeeded()
                assertEquals(listOf(false), calls)
                first.complete(result)
                state.retryReadIfNeeded()
                val expected = when (result) {
                    is ApiResult.Success -> result.isOffline
                    is ApiResult.Error -> result.kind in setOf(ErrorKind.NETWORK, ErrorKind.TIMEOUT)
                }
                assertEquals(if (expected) listOf(false, true) else listOf(false), calls, result.toString())
                if (expected) assertEquals("recovered", state.data)
            }
        } finally {
            scope.cancel()
        }
    }
}
