package com.nekolaska.calabiyau.feature.wiki.submission.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.submission.model.SUBMISSION_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.submission.parser.SubmissionParsers

internal object SubmissionRemoteSource {
    val article = ReadableWikiArticle(
        SUBMISSION_PAGE_NAME, OfflineCache.Type.SUBMISSIONS, "submission_page", prop = "text"
    ) { html, _ -> SubmissionParsers.parseChecked(html) }
}
