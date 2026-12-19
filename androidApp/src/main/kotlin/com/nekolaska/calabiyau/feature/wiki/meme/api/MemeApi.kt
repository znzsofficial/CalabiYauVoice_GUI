package com.nekolaska.calabiyau.feature.wiki.meme.api

import com.nekolaska.calabiyau.feature.wiki.WikiArticleApi
import com.nekolaska.calabiyau.feature.wiki.meme.model.MemePage
import com.nekolaska.calabiyau.feature.wiki.meme.source.MemeRemoteSource

internal object MemeApi : WikiArticleApi<MemePage>("MemeApi", MemeRemoteSource.article)
