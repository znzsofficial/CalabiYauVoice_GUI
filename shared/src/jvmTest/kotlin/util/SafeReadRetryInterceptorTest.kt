package util

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

class SafeReadRetryInterceptorTest {
    @Test
    fun guardShowsInitialStatusAndPreservesRetryAfterWithConnectionRecovery() = runBlocking {
        val requests = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val cases = listOf(503 to "0", 408 to "0", 408 to null)
        server.createContext("/") { exchange ->
            requests.incrementAndGet()
            val (status, retryAfter) = cases[exchange.requestURI.path.substring(1).toInt()]
            if (retryAfter != null) exchange.responseHeaders.set("Retry-After", retryAfter)
            exchange.sendResponseHeaders(status, -1)
            exchange.close()
        }
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .retryOnConnectionFailure(false)
            .withSafeReadRetries(
                retryReadStatuses = false,
                recoverReadConnections = true,
                guardImmediateReadFollowUp = true
            )
            .build()
        server.start()
        try {
            for ((index, expected) in cases.withIndex()) {
                val request = Request.Builder().url("http://127.0.0.1:${server.address.port}/$index").build()
                val response = client.newCall(request).awaitResponseText()
                assertEquals(expected.first, response.code)
                assertEquals(expected.second, response.headers["Retry-After"])
                assertEquals(index + 1, requests.get())
            }
        } finally {
            client.dispatcher.executorService.shutdownNow()
            client.connectionPool.evictAll()
            server.stop(0)
        }
    }
}
