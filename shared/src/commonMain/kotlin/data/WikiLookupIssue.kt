package data

import util.HttpStatusFailure
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Safe to keep with partial results; desktop diagnostics stay in message/error. */
sealed interface WikiLookupIssue {
    enum class Reason : WikiLookupIssue {
        UNKNOWN, TIMEOUT, NETWORK, PREVIOUS, API, HTML, JSON, MISSING, VERIFY, TOKEN, STALE,
        FILES, AGENTS, PAGE, VOICE_INVALID, LINES, NAME, FILE, ADDRESS, LIMITED, PAUSED
    }
    data class Http(val status: Int) : WikiLookupIssue
    data class Cooldown(val seconds: Long) : WikiLookupIssue
    data class Incomplete(val agents: Int) : WikiLookupIssue
}

fun Throwable.wikiLookupIssue(): WikiLookupIssue = when (this) {
    is WikiQueryFailure -> issue
    is WikiMetadataCooldown -> WikiLookupIssue.Cooldown(retryAfterSeconds)
    is WikiProbePending -> WikiLookupIssue.Cooldown(retryAfterSeconds)
    is WikiMetadataApiFailure -> WikiLookupIssue.Reason.API
    is HttpStatusFailure -> if (status in 100..599) WikiLookupIssue.Http(status) else WikiLookupIssue.Reason.UNKNOWN
    is SocketTimeoutException -> WikiLookupIssue.Reason.TIMEOUT
    is SocketException, is UnknownHostException -> WikiLookupIssue.Reason.NETWORK
    else -> WikiLookupIssue.Reason.UNKNOWN
}
