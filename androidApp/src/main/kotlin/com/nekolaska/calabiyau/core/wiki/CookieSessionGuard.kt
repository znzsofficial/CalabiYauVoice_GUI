package com.nekolaska.calabiyau.core.wiki

import java.security.MessageDigest

/** Caller serializes cookie-store reads/writes. Explicit logout invalidates even an identical-cookie ABA. */
internal class CookieSessionGuard(private val onChange: (Long) -> Unit = {}) {
    class Ticket internal constructor(internal val revision: Long, internal val cookies: String)
    private var revision = 0L
    private var initialized = false
    private var observed: String? = null

    fun observe(current: String?) {
        if (!initialized || current != observed) {
            observed = current
            initialized = true
            onChange(++revision)
        }
    }
    fun capture(requestCookies: String, currentCookies: String?): Ticket {
        observe(currentCookies)
        return Ticket(revision, requestCookies)
    }
    fun isCurrent(ticket: Ticket, currentCookies: String?): Boolean {
        observe(currentCookies)
        return ticket.revision == revision && ticket.cookies == currentCookies
    }
    fun applyIfCurrent(ticket: Ticket, readCookies: () -> String?, write: () -> Unit): Boolean {
        if (!isCurrent(ticket, readCookies())) return false
        write()
        return true
    }
    fun invalidate() {
        initialized = false
        observed = null
        onChange(++revision)
    }
}

/** Bilibili login, not the whole WebView header. The Wiki username is independently asserted by the server. */
internal fun voteLoginKey(cookies: String?): String? {
    val fields = cookies.orEmpty().split(';').map { it.trim() }
    val uid = fields.singleOrNull { it.startsWith("DedeUserID=") }?.substringAfter('=')
        ?.takeIf { (it.toLongOrNull() ?: 0L) > 0 } ?: return null
    val session = fields.singleOrNull { it.startsWith("SESSDATA=") }?.substringAfter('=').orEmpty()
    return "$uid:$session"
}

internal fun csrfSessionCacheKey(apiUrl: String, cookies: String): String = "$apiUrl#" +
    MessageDigest.getInstance("SHA-256").digest(cookies.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
