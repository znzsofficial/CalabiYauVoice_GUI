package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import com.nekolaska.calabiyau.core.wiki.portraitPrefetchIndices
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi

@Composable
internal fun HomePortraitPrefetch(
    characters: List<CharacterListApi.CharacterInfo>,
    portraitsVisible: () -> Boolean,
    listState: LazyListState,
    rowState: LazyListState,
    prefetchEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?
) {
    HubPortraitPrefetch(prefetchEnabled, sharedTransitionScope, animatedVisibilityScope) {
        if (!canPrefetchHomePortraits(portraitsVisible(), listState.isScrollInProgress, rowState.isScrollInProgress)) {
            return@HubPortraitPrefetch emptyList()
        }

        val layout = rowState.layoutInfo
        val visible = layout.visibleItemsInfo.mapNotNull { item ->
            item.index.takeIf {
                characters.getOrNull(it)?.name == item.key &&
                    item.offset + item.size > layout.viewportStartOffset && item.offset < layout.viewportEndOffset
            }
        }
        portraitPrefetchIndices(characters.size, visible).map { index ->
            characters[index].let { it.portraitUrl ?: it.imageUrl }
        }
    }
}

internal fun canPrefetchHomePortraits(rowVisible: Boolean, pageScrolling: Boolean, rowScrolling: Boolean) =
    rowVisible && !pageScrolling && !rowScrolling
