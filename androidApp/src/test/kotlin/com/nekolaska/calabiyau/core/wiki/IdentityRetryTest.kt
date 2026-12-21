package com.nekolaska.calabiyau.core.wiki

import data.ApiResult
import data.ErrorKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class IdentityRetryTest {
    @Test fun transportBackoffIsBoundedAndResetsForANewIdentity() {
        val retry = IdentityRetry { 100L }
        for (delay in listOf(20, 40, 80, 160, 320, 320)) {
            retry.failed(ApiResult.Error("offline", ErrorKind.TIMEOUT))
            assertEquals(100L + delay * 1000, retry.at)
            retry.disarm()
        }
        retry.clear()
        retry.failed(ApiResult.Error("offline", ErrorKind.NETWORK))
        assertEquals(20_100L, retry.at)
    }

    @Test fun rejectionDoesNotArmATimerAndLimitsUseConservativeFallbacks() {
        val retry = IdentityRetry { 42L }
        for ((code, delay) in listOf(401 to Long.MAX_VALUE, 403 to 300_042L, 429 to 60_042L, 567 to 300_042L)) {
            retry.clear()
            retry.failed(ApiResult.Error("error", ErrorKind.NETWORK, code))
            assertEquals(delay, retry.at)
            assertFalse(retry.reconnectable)
        }
        retry.failed(ApiResult.Error("limited", httpStatus = 429, retryAfterMillis = Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE, retry.at)
    }
}
