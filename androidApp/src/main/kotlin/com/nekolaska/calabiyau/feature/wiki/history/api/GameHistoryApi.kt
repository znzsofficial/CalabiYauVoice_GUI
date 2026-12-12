package com.nekolaska.calabiyau.feature.wiki.history.api

import com.nekolaska.calabiyau.feature.wiki.history.source.GameHistoryRemoteSource
import com.nekolaska.calabiyau.feature.wiki.story.api.StoryIndexApi

internal object GameHistoryApi : StoryIndexApi("GameHistoryApi", GameHistoryRemoteSource)
