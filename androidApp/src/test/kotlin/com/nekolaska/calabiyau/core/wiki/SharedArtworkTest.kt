package com.nekolaska.calabiyau.core.wiki

import coil3.memory.MemoryCache
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

class SharedArtworkTest {
    @Test fun onlyTheExactSourceGetsItsDecodedKeyIncludingExtras() {
        val artwork = SharedArtwork()
        val key = MemoryCache.Key("image", mapOf("size" to "360x640"))
        artwork.record("portrait", key)
        assertSame(key, artwork["portrait"])
        assertNull(artwork["other"])
        assertNull(SharedArtwork()["portrait"])
        artwork.record("portrait", null)
        assertNull(artwork["portrait"])
    }
}
