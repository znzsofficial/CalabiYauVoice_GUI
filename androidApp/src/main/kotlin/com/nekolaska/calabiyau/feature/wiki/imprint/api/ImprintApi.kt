package com.nekolaska.calabiyau.feature.wiki.imprint.api

import com.nekolaska.calabiyau.feature.wiki.WikiArticleApi
import com.nekolaska.calabiyau.feature.wiki.imprint.model.ImprintPage
import com.nekolaska.calabiyau.feature.wiki.imprint.source.ImprintRemoteSource

internal object ImprintApi : WikiArticleApi<ImprintPage>("ImprintApi", ImprintRemoteSource.article)
