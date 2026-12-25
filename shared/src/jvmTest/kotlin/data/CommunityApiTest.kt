package data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.*
import util.withSafeReadRetries

class CommunityApiTest {
    private fun <T> ApiResult<T>.value(): T = assertIs<ApiResult.Success<T>>(this, (this as? ApiResult.Error)?.toString()).value

    @Test fun localWorkerRoundTrip() {
        // Android-only checkouts need not install the website toolchain.
        val site = File("../downloadPage")
        org.junit.Assume.assumeTrue(site.resolve("node_modules/miniflare").isDirectory)
        val process = ProcessBuilder("node", "tests/community-fixture.mjs").directory(site)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        try {
            val origin = requireNotNull(process.inputStream.bufferedReader().readLine())
            require(origin.matches(Regex("http://127[.]0[.]0[.]1:[0-9]+")))
            // Local workerd doesn't have the edge's visitor-IP header for anonymous rate limits.
            val client = OkHttpClient.Builder().followRedirects(false).withSafeReadRetries(false)
                .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("CF-Connecting-IP", "192.0.2.10").build()) }
                .build()
            val api = CommunityApi(client, origin)
            runBlocking {
                assertTrue(api.posts().value().comments.isEmpty())
                suspend fun post() = api.publish("入口与回防", "守点 + 100%", CommunityTopic.GUIDES, null,
                    "local-community-post", "Alice", 101, "", null)
                val root = post().value()
                assertEquals(root.id, post().value().id)
                assertEquals(root, api.posts(CommunityTopic.GUIDES, "+ 100%").value().comments.single())
                assertTrue(api.posts(CommunityTopic.TEAM).value().comments.isEmpty())
                val reply = api.publish("谢谢", null, null, root.id, "local-community-reply", "Bob", 102, "", null).value()
                val start = api.bootstrap("Alice").value()
                assertEquals(101L, start.owner)
                assertEquals(1, start.unreadCount)
                assertTrue(api.posts(before = "${root.createdAt}:${root.id}").value().compact)
                assertTrue(api.posts(rootId = root.id, before = "${reply.createdAt}:${reply.id}").value().compact)
                assertEquals(root.content, api.posts(rootId = root.id).value().comments.single().replyPreview)
                val mismatch = api.setInteraction("Bob", 101, reply.id, InteractionKind.LIKE, true)
                assertEquals("IDENTITY_CHANGED", assertIs<ApiResult.Error>(mismatch).apiCode)
                assertTrue(api.setInteraction("Alice",101,reply.id,InteractionKind.LIKE,true).value()!!.liked)
                assertEquals(root.id, api.activity("Alice", CommunityActivity.MINE).value().comments.single().id)
                val liked = api.activity("Bob",CommunityActivity.LIKES).value().comments.single()
                assertEquals(reply.id,liked.id); assertEquals(1,liked.receivedLikes)
                assertTrue(api.activity("Alice",CommunityActivity.LIKES).value().comments.isEmpty())
                val block = CommunityRule("block",101)
                assertEquals(setOf(block),api.rules("Bob",102,block,root.id).value())
                assertEquals(listOf(block), api.bootstrap("Bob").value().rules)
                assertTrue(api.activity("Bob",CommunityActivity.LIKES).value().comments.isEmpty())
                assertTrue(api.rules("Alice",101).value().isEmpty())
                assertTrue(api.rules("Bob",102,block).value().isEmpty())
                api.report("Alice",101,reply.id,ReportReason.SPAM).value()
                assertTrue(api.setInteraction("Bob",102,root.id,InteractionKind.BOOKMARK,true).value()!!.bookmarked)
                assertTrue(api.bookmarks("Alice").value().comments.isEmpty())
                assertEquals(root.id, api.bookmarks("Bob").value().comments.single().id)
                val rows = api.interactions("Bob", setOf(root.id, reply.id)).value().associateBy { it.commentId }
                assertFalse(rows.getValue(reply.id).liked)
                assertEquals(1, rows.getValue(reply.id).likeCount)
                assertFalse(api.setInteraction("Bob",102,root.id,InteractionKind.BOOKMARK,false).value()!!.bookmarked)
                assertTrue(api.bookmarks("Bob").value().comments.isEmpty())
                assertTrue(api.publish("匿名内容", "访客发帖", CommunityTopic.GENERAL, null, "guest-post-key", null,
                    null, "00000000-0000-4000-8000-000000000001", "访客").value().isGuest)
            }
        } finally {
            process.outputStream.close()
            if (!process.waitFor(5,TimeUnit.SECONDS)) process.destroyForcibly()
        }
    }
}
