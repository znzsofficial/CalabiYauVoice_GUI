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
            session.guard.observe("A")
            assertEquals(2, events.receive())
            session.guard.observe("A")
            kotlinx.coroutines.yield()
            assertTrue(events.tryReceive().isFailure)
            session.guard.observe(null)
            assertEquals(3, events.receive())
            first.cancelAndJoin()
            session.guard.observe("B")
            assertTrue(events.tryReceive().isFailure)
            val second = attach()
            assertEquals(4, events.receive())
            second.cancelAndJoin()
        }
    }

    @Test fun retryArmsAfterInitialSyncAndDisarmsOnRecovery() = runBlocking {
        val session = WikiCookieSession()
        val deadline = androidx.compose.runtime.mutableStateOf(Long.MAX_VALUE)
        val events = Channel<Unit>(Channel.UNLIMITED)
        val watcher = launch { session.watch({ deadline.value }) { events.trySend(Unit) } }
        withTimeout(3_000L) {
            events.receive()
            deadline.value = System.nanoTime() / 1_000_000 + 30
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            events.receive()
            assertTrue(System.nanoTime() / 1_000_000 >= deadline.value)
            deadline.value = Long.MAX_VALUE
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            kotlinx.coroutines.yield()
            assertTrue(events.tryReceive().isFailure)
        }
        watcher.cancelAndJoin()
    }
}
