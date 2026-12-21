package com.nekolaska.calabiyau.core.wiki

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import data.ApiResult
import data.ErrorKind

/** Only transport failures may wake early on reconnect. */
internal class IdentityRetry(private val now: () -> Long) {
    private var failures = 0
    private var limited = false
    var at by mutableStateOf(Long.MAX_VALUE)
        private set
    var reconnectable by mutableStateOf(false)
        private set

    fun coolingDown() = limited && now() < at

    fun clear() {
        failures = 0
        disarm()
    }

    fun disarm() {
        at = Long.MAX_VALUE
        limited = false
        reconnectable = false
    }

    fun failed(error: ApiResult.Error) {
        disarm()
        val status = error.httpStatus
        if (status == 401 || error.apiCode == "login_required" || error.apiCode == "IDENTITY_CHANGED") return
        val fallback = when {
            status == 429 -> 60_000L
            status == 403 || status == 567 || error.kind == ErrorKind.CDN_BLOCKED ||
                error.apiCode == "html_response" -> 300_000L
            status == null || status == 408 || status in 500..599 -> 0L
            else -> return
        }
        val backoff = 20_000L shl failures
        failures = (failures + 1).coerceAtMost(4)
        limited = fallback > 0 || error.retryAfterMillis != null
        reconnectable = !limited && status == null &&
            (error.kind == ErrorKind.NETWORK || error.kind == ErrorKind.TIMEOUT)
        val delay = maxOf(backoff, error.retryAfterMillis ?: fallback)
        val start = now()
        at = start + minOf(delay, Long.MAX_VALUE - start.coerceAtLeast(0))
    }
}
