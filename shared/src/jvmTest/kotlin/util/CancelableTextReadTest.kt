package util

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import data.ApiResult
import data.CustomUserApi
import data.deleteReceipt
import data.ErrorKind
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.*

class CancelableTextReadTest {
    @Test fun callerCanClassifyStructuredErrorsAndInspectResponseHeaders() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(409).message("Conflict").header("X-Test-Revision", "42")
                .body("{\"errorCode\":\"CONFLICT\"}".toResponseBody()).build()
        }.build()
        try {
            val text = client.newCall(okhttp3.Request.Builder().url("https://test.invalid/").build()).awaitResponseText()
            assertEquals(409, text.code); assertFalse(text.isSuccessful)
            assertEquals("42", text.headers["X-Test-Revision"]); assertTrue("CONFLICT" in text.body)
        } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }
    @Test fun cancellationAfterHeadersClosesBodySocket() = verifyDisconnect { client, origin -> client.awaitSuccessfulGetString(origin) }

    @Test fun knownRateLimitReturnsItsHeadersWithoutWaitingForAnErrorBody() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val release = CountDownLatch(1)
        server.createContext("/") { exchange ->
            exchange.responseHeaders.set("Retry-After", "4")
            exchange.sendResponseHeaders(429, 16)
            try { release.await(5, TimeUnit.SECONDS) } finally { exchange.close() }
        }
        val client = OkHttpClient()
        server.start()
        try {
            val request = okhttp3.Request.Builder().url("http://127.0.0.1:${server.address.port}/").build()
            val result = withTimeout(3_000) { client.newCall(request).awaitResponseText { status, _ -> status == 429 } }
            assertEquals(429, result.code)
            assertEquals("4", result.headers["Retry-After"])
            assertEquals("", result.body)
        } finally {
            release.countDown()
            server.stop(0)
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    @Test fun boundedTextReadAcceptsTheExactByteLimitAndRejectsAnOversizedChunkedBody() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val text = if (exchange.requestURI.path == "/fits") "台词" else "台词！"
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }
        val client = OkHttpClient()
        server.start()
        try {
            suspend fun read(path: String): HttpTextResponse {
                val url = "http://127.0.0.1:${server.address.port}/$path"
                return client.newCall(okhttp3.Request.Builder().url(url).build()).awaitResponseText(maxBodyBytes = 6)
            }
            assertEquals("台词", read("fits").body)
            assertFailsWith<IOException> { read("oversized") }
        } finally {
            server.stop(0)
            client.dispatcher.executorService.shutdownNow()
            client.connectionPool.evictAll()
        }
        Unit
    }

    @Test fun leavingDiscussionCancelsTheActualRepliesBody() = verifyDisconnect { client, origin ->
        CustomUserApi.fetchCommentsFrom(client, origin, "__public__", 1, 20, null, 17, null)
    }

    @Test fun deletionKeepsSessionFailureAndRequiresAnAcknowledgement() {
        fun result(code: Int, body: String) = HttpTextResponse(code, body, okhttp3.Headers.Builder().build()).deleteReceipt()
        val expired = assertIs<ApiResult.Error>(result(401, """{"error":"expired","errorCode":"login_required"}"""))
        assertEquals(ApiResult.Error("expired", ErrorKind.NETWORK, 401, "login_required"), expired)
        assertEquals(401, assertIs<ApiResult.Error>(result(401, "<html>sign in</html>")).httpStatus)
        for (body in listOf("{}", "<html>redirect</html>", """{"success":true,"deleted":false}""")) {
            assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(result(200, body)).kind)
        }
        assertEquals(ApiResult.Success(Unit), result(200, """{"success":true}"""))
        assertEquals(ApiResult.Success(Unit), result(200, """{"success":true,"deleted":true,"changed":false}"""))
    }

    @Test fun commentErrorsKeepWorkerCodeAndHttpStatus() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(409).message("Conflict")
                .body("""{"error":"冲突","errorCode":"CONFLICT"}""".toResponseBody()).build()
        }.build()
        try {
            val result = CustomUserApi.fetchCommentsFrom(
                client, "https://test.invalid", "__public__", 1, 20, null, 17, null
            )
            assertEquals(
                ApiResult.Error(message = "冲突", kind = ErrorKind.NETWORK, httpStatus = 409, apiCode = "CONFLICT"),
                result
            )
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    private fun verifyDisconnect(request: suspend (OkHttpClient, String) -> Unit) = runBlocking {
        val server = ServerSocket(0)
        val headers = CountDownLatch(1)
        val disconnected = CountDownLatch(1)
        val peer = thread(isDaemon = true) {
            server.use {
                it.accept().use { socket ->
                    socket.soTimeout = 5000
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) { }
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Length: 100000\r\n\r\n{".toByteArray())
                        flush()
                    }
                    headers.countDown()
                    if (socket.getInputStream().read() == -1) disconnected.countDown()
                }
            }
        }
        val client = OkHttpClient()
        try {
            val read = async(Dispatchers.IO) { request(client, "http://127.0.0.1:${server.localPort}") }
            assertTrue(withContext(Dispatchers.IO) { headers.await(5, TimeUnit.SECONDS) })
            read.cancelAndJoin()
            assertTrue(withContext(Dispatchers.IO) { disconnected.await(5, TimeUnit.SECONDS) }, "Body socket must close on cancellation")
        } finally { server.close(); client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll(); peer.join(5000) }
    }
}
