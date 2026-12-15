package data

import okhttp3.CookieJar
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import util.awaitResponseText
import util.withSafeReadRetries
import java.util.concurrent.TimeUnit

private val backoffStatuses = setOf(403, 429, 567)
private const val MAX_METADATA_BYTES = 16 * 1024 * 1024

internal fun Headers.isWikiChallenge(): Boolean = get("CF-Mitigated").equals("challenge", ignoreCase = true)

/** Use the platform's public Wiki headers, without its session or media retry policy. */
fun publicWikiMetadata(
    baseClient: OkHttpClient,
    maxConcurrentReads: Int = 4,
    minStartIntervalMillis: Long = 0L,
    cooldownStore: WikiCooldownStore? = null,
    onEvent: (WikiReadEvent) -> Unit = {}
): PublicWikiMetadata {
    val client = baseClient.newBuilder()
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS)
        .withSafeReadRetries(retryReadStatuses = false, recoverReadConnections = true, guardImmediateReadFollowUp = true)
        .build()
    return PublicWikiMetadata(transport = { url ->
        require(url.substringBefore('?') == WikiEngineCore.API_BASE_URL) { "Expected the public Wiki API URL" }
        client.newCall(Request.Builder().url(url).build()).awaitResponseText(maxBodyBytes = MAX_METADATA_BYTES) { status, headers ->
            status in backoffStatuses || headers.isWikiChallenge()
        }
    }, maxConcurrentReads = maxConcurrentReads, minStartIntervalMillis = minStartIntervalMillis,
        cooldownStore = cooldownStore, onEvent = onEvent)
}
