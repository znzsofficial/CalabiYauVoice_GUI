package com.nekolaska.calabiyau.core.navigation

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import data.ApiResult
import data.ErrorKind

// Never surface transport exception text, account identifiers or raw server bodies here.
internal fun accountFailureLabel(error: ApiResult.Error): Int = when {
    error.apiCode == "COMMUNITY_UNAVAILABLE" -> R.string.community_closed
    error.apiCode == "IDENTITY_CHANGED" -> R.string.community_changed
    error.apiCode == "FOCUS_UNAVAILABLE" || error.apiCode == "REPLY_TARGET_UNAVAILABLE" -> R.string.account_reply_missing
    error.apiCode == "IDEMPOTENT_RESULT_DELETED" || error.apiCode == "IDEMPOTENT_RESULT_HIDDEN" -> R.string.core_ui_posted_removed
    error.apiCode == "login_required" || error.httpStatus == 401 -> R.string.core_ui_login
    error.apiCode == "html_response" -> R.string.account_html
    error.httpStatus == 403 -> R.string.account_access
    error.httpStatus == 429 -> R.string.account_rate
    error.httpStatus == 404 || error.kind == ErrorKind.NOT_FOUND -> R.string.account_missing
    error.httpStatus?.let { it !in 200..299 } == true -> R.string.account_http
    error.kind == ErrorKind.TIMEOUT -> R.string.core_ui_timeout
    error.kind == ErrorKind.PARSE -> R.string.core_ui_parse
    error.kind == ErrorKind.NETWORK -> R.string.core_ui_network
    else -> R.string.account_unconfirmed
}

internal fun Resources.accountError(error: ApiResult.Error): String {
    val label = accountFailureLabel(error)
    return if (label == R.string.account_http) getString(label, error.httpStatus) else getString(label)
}

internal fun Resources.watchTypeLabel(key: String): String = when (key) {
    "edit" -> getString(R.string.account_watch_edit)
    "new" -> getString(R.string.account_watch_new)
    "log" -> getString(R.string.account_watch_log)
    "categorize" -> getString(R.string.account_watch_categorize)
    else -> key
}

internal fun Resources.groupLabel(key: String): String = when (key) {
    "sysop" -> getString(R.string.account_group_sysop)
    "bureaucrat" -> getString(R.string.account_group_bureaucrat)
    "bot" -> getString(R.string.account_group_bot)
    "autoconfirmed" -> getString(R.string.account_group_autoconfirmed)
    "patroller" -> getString(R.string.account_group_patroller)
    "rollbacker" -> getString(R.string.account_group_rollbacker)
    "confirmed" -> getString(R.string.account_group_confirmed)
    "flood" -> getString(R.string.account_group_flood)
    "suppress" -> getString(R.string.account_group_suppress)
    "interface-admin" -> getString(R.string.account_group_interface_admin)
    "autoreviewer" -> getString(R.string.account_group_autoreviewer)
    else -> key
}

internal fun Resources.boardError(error: BoardError): String = when (error) {
    is BoardError.Label -> getString(error.id)
    is BoardError.Request -> accountError(error.cause)
}
