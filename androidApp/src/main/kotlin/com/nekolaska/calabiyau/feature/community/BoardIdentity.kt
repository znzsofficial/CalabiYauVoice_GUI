package com.nekolaska.calabiyau.feature.community

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.wiki.WikiUserApi
import com.nekolaska.calabiyau.core.wiki.WikiCookieSession
import com.nekolaska.calabiyau.core.wiki.IdentityRetry
import data.ApiResult
import data.CommunityBootstrap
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
    private val session: WikiCookieSession,
    private val now: () -> Long,
    private val fetchSession: suspend (String) -> ApiResult<UserSession>,
    private val fetchProfile: suspend (Long) -> ApiResult<CustomUserProfile?>,
    private val onChanged: () -> Unit,
    private val bootstrap: (suspend (String) -> ApiResult<CommunityBootstrap>)? = null
) {
    var initial: CommunityBootstrap? = null
        private set
    private var legacyServer = false
    private var job: Job? = null
    private val retry = IdentityRetry(now)
    val retryAt get() = retry.at
    val waitingForNetwork get() = retry.reconnectable
    private var observedCookie by mutableStateOf<String?>(null)
    var version by mutableStateOf(-1L)
        private set
    var generation = 0L
        private set
    var user by mutableStateOf<WikiUserApi.UserInfo?>(null)
        private set
    var profile by mutableStateOf<CustomUserProfile?>(null)
        private set
    private var profileRevision = 0L

    fun acceptProfile(owner: Long, sessionVersion: Long, value: CustomUserProfile?): Boolean {
        if (!loaded || user?.id != owner || version != sessionVersion || !current()) return false
        if (value != null && value.wikiUserId != owner) return false
        profileRevision++
        profile = value
        return true
    }
    var loaded by mutableStateOf(false)
        private set
    var verifying by mutableStateOf(false)
        private set
    var failure by mutableStateOf<ApiResult.Error?>(null)
        private set

    val signedOut get() = failure?.httpStatus == 401
    val verifiedCookie get() = observedCookie.takeIf { loaded }

    fun current() = observedCookie == cookies() && version == session.version

    fun owns(token: Long) = token == generation && current()

    fun sync() {
        if (!current() || (!loaded && job?.isActive != true && now() >= retryAt)) refresh()
    }

    private fun clear(rejection: ApiResult.Error?) {
        generation++
        job?.cancel()
        retry.disarm()
        user = null
        profile = null
        initial = null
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
        if (cookie != observedCookie || version != session.version) retry.clear()
        else if (retry.coolingDown()) return
        observedCookie = cookie
        version = session.version
        clear(null)
        val token = generation
        job = scope.launch {
            try {
                if (!owns(token)) return@launch
                if (!cookie.isNullOrBlank()) {
                    val start = if (legacyServer) null else bootstrap?.invoke(cookie)
                    if (!owns(token)) return@launch
                    val result = when (start) {
                        is ApiResult.Success -> {
                            initial = start.value
                            profile = start.value.profile
                            ApiResult.Success(start.value.user)
                        }
                        is ApiResult.Error -> if (start.httpStatus == 404 && start.apiCode == null) {
                            legacyServer = true
                            fetchSession(cookie)
                        } else start
                        null -> fetchSession(cookie)
                    }
                    if (!owns(token)) return@launch
                    when (result) {
                        is ApiResult.Success -> user = WikiUserApi.UserInfo(result.value.wikiUserId, result.value.bid)
                        is ApiResult.Error -> {
                            failure = result
                            retry.failed(result)
                            onChanged()
                            return@launch
                        }
                    }
                }
                retry.clear()
                loaded = true
                verifying = false
                onChanged()
                val owner = user?.id ?: return@launch
                if (initial != null) return@launch
                val readRevision = profileRevision
                val result = fetchProfile(owner)
                if (owns(token) && readRevision == profileRevision && result is ApiResult.Success) {
                    profile = result.value?.takeIf { it.wikiUserId == null || it.wikiUserId == owner }
                }
            } finally {
                if (generation == token) {
                    verifying = false
                    // The cookie can change while a non-cancellable request is in flight.
                    if (!current()) {
                        clear(null)
                        verifying = false
                    }
                }
            }
        }
    }
}
