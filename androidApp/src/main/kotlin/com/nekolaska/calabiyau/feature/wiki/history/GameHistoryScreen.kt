package com.nekolaska.calabiyau.feature.wiki.history

import androidx.compose.runtime.Composable
import com.nekolaska.calabiyau.feature.wiki.history.api.GameHistoryApi
import com.nekolaska.calabiyau.feature.wiki.history.model.GAME_HISTORY_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.story.StoryIndexScreen

@Composable
fun GameHistoryScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    StoryIndexScreen(
        api = GameHistoryApi,
        wikiUrl = GAME_HISTORY_PAGE_URL,
        history = true,
        onBack = onBack,
        onOpenWikiUrl = onOpenWikiUrl,
        loading = { GameHistorySkeleton(it) }
    )
}
