package data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ProfileReadsTest {
    @Test fun saveDetachesOutstandingReadersAndPreventsStaleRefill() = runBlocking {
        var calls = 0
        val release = CompletableDeferred<Unit>()
        val reads = ProfileReads { query ->
            val old = ++calls == 1
            if (old) release.await()
            ApiResult.Success(CustomUserProfile(query, customName = if (old) "old" else "new"))
        }
        val first = async(start = CoroutineStart.UNDISPATCHED) { reads.get("id") }
        val second = async(start = CoroutineStart.UNDISPATCHED) { reads.get("id") }
        assertEquals(1, calls)
        reads.invalidate()
        val fresh = reads.get("id")
        release.complete(Unit)
        assertSame(first.await(), second.await())
        assertEquals(ApiResult.Success(CustomUserProfile("id", customName = "new")), fresh)
        assertEquals(fresh, reads.get("id"))
        assertEquals(2, calls)
    }

    @Test fun cacheExpiresAndEvictsTheLeastRecentlyReadProfile() = runBlocking {
        var time = 0L
        var calls = 0
        val reads = ProfileReads({ time }) { calls++; ApiResult.Success(CustomUserProfile(it)) }
        repeat(64) { reads.get(it.toString()) }
        reads.get("0")
        reads.get("64")
        reads.get("0")
        assertEquals(65, calls)
        reads.get("1")
        assertEquals(66, calls)
        time = 60_000
        reads.get("0")
        assertEquals(67, calls)
    }

    @Test fun absentAndFailedProfilesAreNotCached() = runBlocking {
        var calls = 0
        val reads = ProfileReads {
            if (++calls == 1) ApiResult.Error("offline") else ApiResult.Success(null)
        }
        repeat(3) { reads.get("id") }
        assertEquals(3, calls)
    }
}
