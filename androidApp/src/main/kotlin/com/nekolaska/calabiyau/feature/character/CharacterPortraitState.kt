package com.nekolaska.calabiyau.feature.character

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.wiki.wikiPortraitUrl

/** The image request, preview and detail navigation must agree on the active candidate. */
internal class CharacterPortraitState(preferred: String?, alternate: String?) {
    private val urls = listOf(preferred, alternate).mapNotNull(::wikiPortraitUrl).distinct()
    private var index by mutableIntStateOf(0)
    val current: String? get() = urls.getOrNull(index)

    fun failed(attempt: String) {
        if (attempt == current) index++
    }

    fun retryIfExhausted() {
        if (current == null) index = 0
    }
}

@Composable
internal fun rememberCharacterPortrait(preferred: String?, alternate: String?, refreshId: Int = 0): CharacterPortraitState {
    val portrait = remember(preferred, alternate) { CharacterPortraitState(preferred, alternate) }
    if (refreshId != 0) LaunchedEffect(portrait, refreshId) { portrait.retryIfExhausted() }
    return portrait
}
