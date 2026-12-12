package com.nekolaska.calabiyau.feature.character

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CharacterPortraitStateTest {
    @Test fun refreshingRetriesExhaustedCandidatesWithoutReplacingTheVisibleFallback() {
        val main = "https://example.org/main.png"
        val backup = "https://example.org/alternate.png"
        val portrait = CharacterPortraitState(main, backup)
        portrait.failed(main)
        portrait.retryIfExhausted()
        assertEquals(backup, portrait.current)
        portrait.failed(backup)
        assertNull(portrait.current)
        portrait.retryIfExhausted()
        assertEquals(main, portrait.current)
        portrait.failed(main)
        assertEquals(backup, portrait.current)
    }

    @Test fun lateFailureDoesNotDiscardThePortraitPassedToDetails() {
        val main = "https://example.org/main.png"
        val backup = "https://example.org/alternate.png"
        val card = CharacterPortraitState(main, backup)
        card.failed(main)
        card.failed(main)
        assertEquals(backup, card.current)
        val header = CharacterPortraitState(main, card.current)
        header.failed(main)
        assertEquals(backup, header.current)
        card.failed(backup)
        assertNull(card.current)
    }

    @Test fun equivalentAddressesAreNotRetried() {
        val original = "https://patchwiki.biligame.com/images/klbq/1/13/art.png"
        val card = CharacterPortraitState("//patchwiki.biligame.com/images/klbq/thumb/1/13/art.png/200px-art.png", original)
        assertEquals(original, card.current)
        card.failed(original)
        assertNull(card.current)
    }
}
