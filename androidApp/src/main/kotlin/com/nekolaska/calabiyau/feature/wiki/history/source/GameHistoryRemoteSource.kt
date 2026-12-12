package com.nekolaska.calabiyau.feature.wiki.history.source

import com.nekolaska.calabiyau.feature.wiki.history.model.GAME_HISTORY_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.history.parser.GameHistoryParsers
import com.nekolaska.calabiyau.feature.wiki.story.source.StoryIndexSource

internal object GameHistoryRemoteSource : StoryIndexSource(
    GAME_HISTORY_PAGE_NAME, "game_history", GameHistoryParsers::parseSections
)
