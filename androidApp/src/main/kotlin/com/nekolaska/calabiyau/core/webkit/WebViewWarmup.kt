package com.nekolaska.calabiyau.core.webkit

import android.content.Context
import android.util.Log
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

object WebViewWarmup {
    private const val TAG = "WebViewWarmup"

    private val started = AtomicBoolean(false)
    private val startup = CompletableDeferred<Unit>()

    suspend fun awaitStartup() {
        // A broken WebView provider must not permanently block the drawer account.
        withTimeoutOrNull(5_000L) { startup.await() }
    }

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return

        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "webview-startup").apply { isDaemon = true }
        }
        val config = WebViewStartUpConfig.Builder(executor)
            .setShouldRunUiThreadStartUpTasks(true)
            .build()

        fun finish() {
            executor.shutdown()
            startup.complete(Unit)
        }

        try {
            WebViewCompat.startUpWebView(
                context.applicationContext,
                config,
                object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
                    override fun onResult(result: WebViewStartUpResult) {
                        finish()
                    }

                    override fun onError(error: WebViewStartupException) {
                        Log.w(TAG, "WebView startup failed", error)
                        finish()
                    }
                }
            )
        } catch (e: Throwable) {
            Log.w(TAG, "WebView startup unavailable", e)
            finish()
        }
    }
}
