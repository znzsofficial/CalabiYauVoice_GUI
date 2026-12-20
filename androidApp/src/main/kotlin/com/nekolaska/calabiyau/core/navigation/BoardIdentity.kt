package com.nekolaska.calabiyau.core.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.wiki.WikiUserApi
import data.ApiResult
import data.CustomUserProfile
import data.UserSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun ApiResult.Error.sessionRejected() = invalidatesNotificationSession() || apiCode == "IDENTITY_CHANGED"

/** Account verification and profile reads share a generation, independent of public pagination.
 * A missing cookie is a guest session. An expired cookie requires an explicit guest choice.
 */
internal class BoardIdentity(
    private val scope: CoroutineScope,
    private val cookies: () -> String?,
    private val now: () -> Long,
    private val fetchSession: suspend (String) -> ApiResult<UserSession>,
    private val fetchProfile: suspend (Long) -> ApiResult<CustomUserProfile?>,
    private val onChanged: () -> Unit
) {
    private var job: Job? = null
    private var retryAt = Long.MAX_VALUE
    private var observedCookie by mutableStateOf<String?>(null)
    var generation = 0L
        private set
    var user by mutableStateOf<WikiUserApi.UserInfo?>(null)
        private set
    var profile by mutableStateOf<CustomUserProfile?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    var verifying by mutableStateOf(false)
        private set
    var failure by mutableStateOf<ApiResult.Error?>(null)
        private set

    val signedOut get() = failure?.httpStatus == 401
    val hasCookie get() = !observedCookie.isNullOrBlank()
    val verifiedCookie get() = observedCookie.takeIf { loaded }

    fun owns(token: Long) = token == generation && observedCookie == cookies()

    fun sync() {
        if (observedCookie != cookies() || (!loaded && job?.isActive != true && now() >= retryAt)) refresh()
    }

    private fun clear(rejection: ApiResult.Error?) {
        generation++
        job?.cancel()
        retryAt = Long.MAX_VALUE
        user = null
        profile = null
        loaded = false
        verifying = rejection == null
        failure = rejection
        onChanged()
    }

    fun reject(error: ApiResult.Error) {
        if (error.sessionRejected()) clear(error)
    }

    fun refresh() {
        val cookie = cookies()
        observedCookie = cookie
        clear(null)
        val token = generation
        job = scope.launch {
            try {
                if (!owns(token)) return@launch
                if (!cookie.isNullOrBlank()) {
                    val result = fetchSession(cookie)
                    if (!owns(token)) return@launch
                    when (result) {
                        is ApiResult.Success -> user = WikiUserApi.UserInfo(result.value.wikiUserId, result.value.bid)
                        is ApiResult.Error -> {
                            failure = result
                            if (!result.sessionRejected()) retryAt = now() + 20_000
                            onChanged()
                            return@launch
                        }
                    }
                }
                loaded = true
                verifying = false
                onChanged()
                val owner = user?.id ?: return@launch
                val result = fetchProfile(owner)
                if (owns(token) && result is ApiResult.Success) {
                    profile = result.value?.takeIf { it.wikiUserId == null || it.wikiUserId == owner }
                }
            } finally {
                if (generation == token) {
                    verifying = false
                    // The cookie can change while a non-cancellable request is in flight.
                    // The next lifecycle poll verifies the new owner, even on an A-B-A switch.
                    if (observedCookie != cookies()) {
                        clear(null)
                        verifying = false
                        retryAt = Long.MIN_VALUE
                    }
                }
            }
        }
    }
}
