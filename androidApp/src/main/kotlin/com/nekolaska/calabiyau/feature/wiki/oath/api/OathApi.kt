package com.nekolaska.calabiyau.feature.wiki.oath.api

import com.nekolaska.calabiyau.feature.wiki.WikiArticleApi
import com.nekolaska.calabiyau.feature.wiki.oath.model.OathPage
import com.nekolaska.calabiyau.feature.wiki.oath.source.OathRemoteSource

internal object OathApi : WikiArticleApi<OathPage>("OathApi", OathRemoteSource.article)
