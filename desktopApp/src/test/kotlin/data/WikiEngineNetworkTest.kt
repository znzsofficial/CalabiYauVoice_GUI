package data

import com.sun.net.httpserver.HttpServer
import okhttp3.FormBody
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiEngineNetworkTest {
    @Test
    fun readsKeepConnectionRecoveryAndRedirectsWhileMutationsMakeOneRequest() {
        val requests = ConcurrentLinkedQueue<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val content = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            requests.add("${exchange.requestMethod} $path $content")
            val status = when (path) {
                "/unavailable" -> 503.also { exchange.responseHeaders.set("Retry-After", "0") }
                "/redirect" -> 307.also { exchange.responseHeaders.set("Location", "/result") }
                "/see-other" -> 303.also { exchange.responseHeaders.set("Location", "/result") }
                else -> 200
            }
            exchange.sendResponseHeaders(status, -1)
            exchange.close()
        }
        val client = WikiEngine.client.newBuilder().proxy(Proxy.NO_PROXY)
            .addInterceptor { chain ->
                val isRead = chain.request().method == "GET"
                assertEquals(isRead, chain.retryOnConnectionFailure)
                if (!isRead) assertTrue(chain.request().body?.isOneShot() == true)
                chain.proceed(chain.request())
            }.build()
        server.start()
        try {
            val origin = "http://127.0.0.1:${server.address.port}"
            val cases = mapOf("/unavailable" to 503, "/redirect" to 307, "/see-other" to 303)
            for (method in listOf("POST", "PUT", "DELETE")) {
                val body = if (method == "DELETE") null else FormBody.Builder().add("action", "edit").build()
                for ((path, status) in cases) {
                    requests.clear()
                    val request = Request.Builder().url(origin + path).method(method, body).build()
                    client.newCall(request).execute().use {
                        assertEquals(status, it.code)
                        if (status == 503) assertEquals("0", it.header("Retry-After"))
                        else assertEquals("/result", it.header("Location"))
                    }
                    val expectedBody = if (body == null) "" else "action=edit"
                    assertEquals(listOf("$method $path $expectedBody"), requests.toList())
                }
            }

            requests.clear()
            client.newCall(Request.Builder().url("$origin/redirect").build()).execute().use {
                assertEquals(200, it.code)
            }
            assertEquals(listOf("GET /redirect ", "GET /result "), requests.toList())
        } finally { server.stop(0) }
    }
}
