package com.nekolaska.calabiyau.core.navigation

import com.nekolaska.calabiyau.R
import data.ApiResult
import data.ErrorKind
import kotlin.test.Test
import kotlin.test.assertEquals

class AccountLabelsTest {
    @Test fun responseFailuresPreferSpecificCausesOverStatusOrUntrustedText() {
        val failure = ApiResult.Error("private server detail", ErrorKind.PARSE, 200)
        assertEquals(R.string.core_ui_parse, accountFailureLabel(failure))
        assertEquals(R.string.account_html, accountFailureLabel(failure.copy(apiCode = "html_response")))
        assertEquals(R.string.core_ui_login, accountFailureLabel(failure.copy(httpStatus = 401)))
        assertEquals(R.string.account_rate, accountFailureLabel(failure.copy(httpStatus = 429)))
        assertEquals(R.string.account_reply_missing, accountFailureLabel(failure.copy(httpStatus = 404, apiCode = "FOCUS_UNAVAILABLE")))
        assertEquals(R.string.core_ui_posted_removed, accountFailureLabel(failure.copy(httpStatus = 409, apiCode = "IDEMPOTENT_RESULT_HIDDEN")))
    }
}
