package com.nekolaska.calabiyau.core.wiki

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiCookieSessionTest {
    @Test fun foregroundSyncsOnceAndIgnoresUnchangedCookies() = runBlocking {
        val session = WikiCookieSession()
        val events = Channel<Int>(Channel.UNLIMITED)
        var count = 0
        fun attach() = launch { session.watch({ Long.MAX_VALUE }) { events.trySend(++count) } }
        withTimeout(3_000L) {
            val first = attach()
            assertEquals(1, events.receive())
            session.observe("A")
            assertEquals(2, events.receive())
            session.observe("A")
            kotlinx.coroutines.yield()
            assertTrue(events.tryReceive().isFailure)
            session.observe(null)
            assertEquals(3, events.receive())
            first.cancelAndJoin()
            session.observe("B")
            assertTrue(events.tryReceive().isFailure)
            val second = attach()
            assertEquals(4, events.receive())
            second.cancelAndJoin()
        }
    }

    @Test fun overdueRetryWakesWithoutAnotherCookieChange() = runBlocking {
        val session = WikiCookieSession { 200L }
        val events = Channel<Unit>(Channel.UNLIMITED)
        val watcher = launch { session.watch({ 190L }) { events.trySend(Unit) } }
        withTimeout(3_000L) {
            events.receive()
            events.receive()
        }
        watcher.cancelAndJoin()
    }
}
