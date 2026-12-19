package com.nekolaska.calabiyau.feature.wiki.playerlevel.api

import com.nekolaska.calabiyau.feature.wiki.WikiArticleApi
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelPage
import com.nekolaska.calabiyau.feature.wiki.playerlevel.source.PlayerLevelRemoteSource

internal object PlayerLevelApi : WikiArticleApi<PlayerLevelPage>("PlayerLevelApi", PlayerLevelRemoteSource.article)
