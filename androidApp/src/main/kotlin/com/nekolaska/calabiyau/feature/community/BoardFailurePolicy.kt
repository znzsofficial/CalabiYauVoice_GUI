package com.nekolaska.calabiyau.feature.community

import android.content.res.Resources
import com.nekolaska.calabiyau.core.wiki.accountError
import data.ApiResult

internal fun Resources.boardError(error: BoardError): String = when (error) {
    is BoardError.Label -> getString(error.id)
    is BoardError.Request -> accountError(error.cause)
}

/** Only authoritative resource/auth failures invalidate cached data. Transport errors do not. */
internal fun ApiResult.Error.invalidatesDiscussion(): Boolean = apiCode == "DISCUSSION_UNAVAILABLE"
internal fun ApiResult.Error.invalidatesNotificationSession(): Boolean = httpStatus == 401
