package com.nekolaska.calabiyau.core.wiki

import data.ErrorKind

data class WikiHtmlPageSourceResult(
    val html: String,
    val isFromCache: Boolean,
    val ageMs: Long,
    val fallbackKind: ErrorKind? = null
)
