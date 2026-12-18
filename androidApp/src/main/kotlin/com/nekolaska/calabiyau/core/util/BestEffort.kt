package com.nekolaska.calabiyau.core.util

import java.util.concurrent.CancellationException

/** Only for optional work where failure must not interrupt the caller or later cleanup. */
internal inline fun bestEffort(action: () -> Unit) {
    try {
        action()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // A failed cleanup or optional cache operation has no result to recover.
    }
}
