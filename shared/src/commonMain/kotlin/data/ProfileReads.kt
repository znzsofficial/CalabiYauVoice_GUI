package data

import util.ReadSingleFlight

/** Only public, confirmed profiles are retained. Changing the generation detaches old requests too. */
internal class ProfileReads(
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val read: suspend (String) -> ApiResult<CustomUserProfile?>
) {
    private data class Key(val query: String, val generation: Long)
    private data class Entry(val profile: CustomUserProfile, val saved: Long)
    private val entries = LinkedHashMap<String, Entry>(64, 0.75f, true)
    private val requests = ReadSingleFlight<Key, ApiResult<CustomUserProfile?>>()
    private var generation = 0L

    fun invalidate() = synchronized(entries) {
        generation++
        entries.clear()
    }

    suspend fun get(query: String): ApiResult<CustomUserProfile?> {
        val key = synchronized(entries) { Key(query, generation) }
        return requests.run(key) {
            val cached = synchronized(entries) {
                val time = now()
                entries.entries.removeAll { time - it.value.saved !in 0L until 60_000L }
                entries[query]
            }
            if (cached != null) return@run ApiResult.Success(cached.profile)
            val result = read(query)
            if (result is ApiResult.Success && result.value != null) synchronized(entries) {
                if (generation == key.generation) {
                    entries[query] = Entry(result.value, now())
                    if (entries.size > 64) entries.remove(entries.keys.first())
                }
            }
            result
        }
    }
}
