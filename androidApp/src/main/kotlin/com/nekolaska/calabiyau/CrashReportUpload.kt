package com.nekolaska.calabiyau

import data.SharedJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import util.awaitResponseText
import util.withSafeReadRetries
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val CRASH_REPORT_URL = "https://wiki.nekolaska.vip/api/app/crashes"
internal const val CRASH_REPORT_UNCONFIRMED = "未收到发送确认，可稍后重试。"

@Serializable
private data class CrashUploadReceipt(val accepted: Boolean)

// Only the report page uses this client. No Wiki session, redirects, or background submissions.
private val crashUploadClient by lazy {
    OkHttpClient.Builder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .withSafeReadRetries(retryReadStatuses = false)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
}

/** Returns a message to show on failure; null means the server acknowledged this report. */
internal suspend fun uploadCrashReport(id: String, diagnostic: CrashDiagnostic): String? = withContext(Dispatchers.IO) {
    try {
        val body = SharedJson.encodeToString(diagnostic).toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(CRASH_REPORT_URL).header("Idempotency-Key", id).post(body).build()
        val response = crashUploadClient.newCall(request).awaitResponseText(maxBodyBytes = 512) { status, headers ->
            val contentType = headers["Content-Type"]?.substringBefore(';')?.trim()
            status != 200 || !contentType.equals("application/json", ignoreCase = true)
        }
        when (response.code) {
            200 -> CRASH_REPORT_UNCONFIRMED.takeUnless {
                response.body.isNotBlank() && SharedJson.decodeFromString<CrashUploadReceipt>(response.body).accepted
            }
            429 -> "发送太频繁，请稍后重试。"
            400, 409, 413 -> "这份报告未被接收。可复制日志反馈。"
            else -> CRASH_REPORT_UNCONFIRMED
        }
    } catch (_: IOException) {
        CRASH_REPORT_UNCONFIRMED
    } catch (_: SerializationException) {
        CRASH_REPORT_UNCONFIRMED
    }
}
