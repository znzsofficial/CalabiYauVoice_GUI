package com.nekolaska.calabiyau.feature.wiki.submission.api

import com.nekolaska.calabiyau.feature.wiki.WikiArticleApi
import com.nekolaska.calabiyau.feature.wiki.submission.model.SubmissionPage
import com.nekolaska.calabiyau.feature.wiki.submission.source.SubmissionRemoteSource

internal object SubmissionApi : WikiArticleApi<SubmissionPage>("SubmissionApi", SubmissionRemoteSource.article)
