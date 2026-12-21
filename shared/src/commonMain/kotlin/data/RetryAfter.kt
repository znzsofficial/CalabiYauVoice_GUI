package data

import okhttp3.Headers

fun Headers.retryAfterMillis(wallClockMillis: () -> Long = System::currentTimeMillis): Long? {
    val value = get("Retry-After")?.trim().orEmpty()
    if (value.isEmpty()) return null
    if (value.all { it in '0'..'9' }) {
        val seconds = value.toLongOrNull() ?: return Long.MAX_VALUE
        return if (seconds > Long.MAX_VALUE / 1_000) Long.MAX_VALUE else seconds * 1_000
    }
    return getDate("Retry-After")?.let { (it.time - wallClockMillis()).coerceAtLeast(0) }
}
