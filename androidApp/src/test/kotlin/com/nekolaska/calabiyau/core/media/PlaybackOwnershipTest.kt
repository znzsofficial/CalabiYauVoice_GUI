package com.nekolaska.calabiyau.core.media

import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

class PlaybackOwnershipTest {
    @Test
    fun disposingAnOldPreviewCannotStopAnotherPreviewOfTheSameSource() {
        data class Preview(val source: String)

        val first = Preview("https://example.test/voice.ogg")
        val next = first.copy()
        val ownership = PlaybackOwnership()
        ownership.claim(first)
        ownership.claim(next)

        ownership.releaseIfOwned(first) { error("The old list no longer owns playback") }
        assertSame(next, ownership.current)
        ownership.releaseIfOwned(next) { ownership.claim(null) }
        assertNull(ownership.current)
    }
}
