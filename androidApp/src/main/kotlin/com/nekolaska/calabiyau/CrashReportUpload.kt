package com.nekolaska.calabiyau

import data.SharedJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import util.awaitRequest
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val CRASH_REPORT_URL = "https://wiki.nekolaska.vip/api/app/crashes"
private const val UNSURE_IF_RECEIVED = "未收到发送确认，可稍后重试。"

@Serializable
private data class CrashUploadReceipt(val accepted: Boolean)

// Only the report page uses this client. No Wiki session, redirects, or background submissions.
private val crashUploadClient by lazy {
    OkHttpClient.Builder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
}

/** Returns a message to show on failure; null means the server acknowledged this report. */
internal suspend fun uploadCrashReport(id: String, diagnostic: CrashDiagnostic): String? = withContext(Dispatchers.IO) {
    try {
        val body = SharedJson.encodeToString(diagnostic).toRequestBody("application/json".toMediaType())
        crashUploadClient.awaitRequest(CRASH_REPORT_URL) {
            header("Idempotency-Key", id)
            post(body)
        }.use { response ->
            when (response.code) {
                200 -> {
                    val contentType = response.body.contentType()
                    val receipt = if (contentType?.type == "application" && contentType.subtype == "json") {
                        SharedJson.decodeFromString<CrashUploadReceipt>(response.peekBody(512).string())
                    } else null
                    UNSURE_IF_RECEIVED.takeUnless { receipt?.accepted == true }
                }
                429 -> "发送太频繁，请稍后重试。"
                400, 409, 413 -> "这份报告未被接收。可复制日志反馈。"
                else -> UNSURE_IF_RECEIVED
            }
        }
    } catch (_: IOException) {
        UNSURE_IF_RECEIVED
    } catch (_: SerializationException) {
        UNSURE_IF_RECEIVED
    }
}
