package com.nekolaska.calabiyau.core.wiki

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** Store reads are serialized by WikiAuthHelper. Subscribers only receive invalidations. */
internal class WikiCookieSession(
    private val now: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    private val revision = MutableStateFlow(0L)
    private var observed: String? = null

    fun observe(cookie: String?) {
        if (observed == cookie) return
        observed = cookie
        revision.value++
    }

    /** One initial sync per foreground visit. Only failed lookups schedule a wake-up. */
    suspend fun watch(retryAt: () -> Long, sync: () -> Unit): Unit = coroutineScope {
        launch {
            snapshotFlow(retryAt).collectLatest { deadline ->
                if (deadline != Long.MAX_VALUE) {
                    while (true) {
                        val remaining = deadline - now()
                        if (remaining <= 0) break
                        delay(remaining)
                    }
                    sync()
                }
            }
        }
        revision.collect {
            // A CookieManager callback may run on Main while holding the cookie-store lock.
            yield()
            sync()
        }
    }
}
