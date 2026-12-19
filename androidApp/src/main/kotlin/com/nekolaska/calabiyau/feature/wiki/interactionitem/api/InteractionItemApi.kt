package com.nekolaska.calabiyau.feature.wiki.interactionitem.api

import com.nekolaska.calabiyau.feature.wiki.WikiArticleApi
import com.nekolaska.calabiyau.feature.wiki.interactionitem.model.InteractionItemInfo
import com.nekolaska.calabiyau.feature.wiki.interactionitem.source.InteractionItemRemoteSource

internal object InteractionItemApi : WikiArticleApi<List<InteractionItemInfo>>("InteractionItemApi", InteractionItemRemoteSource.article)
