package util

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.InterruptedIOException
import kotlin.random.Random

/**
 * Keeps status retries in one place and never applies connection recovery to mutations.
 * With [guardImmediateReadFollowUp], disabling [retryReadStatuses] also exposes the initial
 * 408/503 and its original Retry-After to callers, while still allowing connection recovery.
 */
fun OkHttpClient.Builder.withSafeReadRetries(
    retryReadStatuses: Boolean = true,
    recoverReadConnections: Boolean = false,
    pause: (Long) -> Unit = Thread::sleep,
    jitter: () -> Long = { Random.nextLong(0, 500) },
    guardImmediateReadFollowUp: Boolean = false
): OkHttpClient.Builder =
    addInterceptor(SafeReadRetryInterceptor(retryReadStatuses, recoverReadConnections, pause, jitter))
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            when {
                !request.isSafeRead && response.isRedirect && response.header("Location") != null ->
                    response.deferFollowUpHeader("Location")
                request.isSafeRead && (retryReadStatuses || guardImmediateReadFollowUp) &&
                    response.hasImmediateStatusFollowUp(chain.retryOnConnectionFailure) ->
                    response.deferFollowUpHeader("Retry-After", replacement = "1")
                else -> response
            }
        }

private val retryableReadStatuses = setOf(403, 429, 503)
private val Request.isSafeRead: Boolean get() = method == "GET" || method == "HEAD"

private class SafeReadRetryInterceptor(
    private val retryReadStatuses: Boolean,
    private val recoverReadConnections: Boolean,
    private val pause: (Long) -> Unit,
    private val jitter: () -> Long
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.isSafeRead) {
            return chain.withRetryOnConnectionFailure(false).proceed(request.asOneShot()).restoreFollowUpHeader()
        }

        val readChain = if (recoverReadConnections) chain.withRetryOnConnectionFailure(true) else chain
        var response = readChain.proceed(request)
        var retries = 0
        while (retryReadStatuses && response.code in retryableReadStatuses && retries < 3) {
            response.close()
            var remaining = (1000L shl ++retries) + jitter()
            while (remaining > 0) {
                if (chain.call().isCanceled()) throw InterruptedIOException("Canceled")
                val step = minOf(remaining, 100L)
                pause(step)
                remaining -= step
            }
            if (chain.call().isCanceled()) throw InterruptedIOException("Canceled")
            response = readChain.proceed(request)
        }
        return response.restoreFollowUpHeader()
    }
}

/** Also covers empty DELETE bodies, including status follow-ups independent of connection recovery. */
private fun Request.asOneShot(): Request {
    val originalBody = body
    if (originalBody?.isOneShot() == true) return this
    val oneShot = object : RequestBody() {
        override fun contentType() = originalBody?.contentType()
        override fun contentLength() = originalBody?.contentLength() ?: 0L
        override fun isOneShot() = true
        override fun isDuplex() = originalBody?.isDuplex() ?: false
        override fun writeTo(sink: BufferedSink) { originalBody?.writeTo(sink) }
    }
    return newBuilder().method(method, oneShot).build()
}

private fun Response.hasImmediateStatusFollowUp(connectionRecovery: Boolean): Boolean {
    val retryAfter = header("Retry-After")
    val immediate = !retryAfter.isNullOrEmpty() && retryAfter.all { it == '0' }
    return when (code) {
        408 -> connectionRecovery && (retryAfter == null || immediate)
        503 -> immediate
        else -> false
    }
}

private data class DeferredFollowUpHeader(val name: String, val values: List<String>)

// OkHttp handles redirects and immediate status replays before application interceptors see them.
// Defer the controlling header there, keeping the original values on the corresponding wire response.
private fun Response.deferFollowUpHeader(name: String, replacement: String? = null): Response {
    val original = DeferredFollowUpHeader(name, headers(name))
    val taggedRequest = request.newBuilder().tag(DeferredFollowUpHeader::class.java, original).build()
    return newBuilder().request(taggedRequest).removeHeader(name).apply {
        if (replacement != null) header(name, replacement)
    }.build()
}

private fun Response.restoreFollowUpHeader(): Response {
    val wire = networkResponse ?: return this
    val original = wire.request.tag(DeferredFollowUpHeader::class.java) ?: return this
    val wireRequest = wire.request.newBuilder().tag(DeferredFollowUpHeader::class.java, null).build()
    val restoredWire = wire.newBuilder().request(wireRequest).restoreHeader(original).build()
    return newBuilder().networkResponse(restoredWire).restoreHeader(original).build()
}

private fun Response.Builder.restoreHeader(original: DeferredFollowUpHeader): Response.Builder =
    removeHeader(original.name).apply { original.values.forEach { addHeader(original.name, it) } }
