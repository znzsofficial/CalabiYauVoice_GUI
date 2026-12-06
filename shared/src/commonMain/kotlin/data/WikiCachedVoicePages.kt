package data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import util.HttpStatusFailure
import util.awaitResponseText
import util.buildWikiUrl
import util.withSafeReadRetries
import java.util.concurrent.TimeUnit

/** The site's endpoint reads its own edge cache only. It never calls the upstream Wiki. */
internal object WikiCachedVoicePages {
    const val BATCH_SIZE = 10
    private const val URL = "https://wiki.nekolaska.vip/api/voice/cached"
    private const val MAX_BODY_BYTES = 6 * 1024 * 1024

    private val client by lazy {
        OkHttpClient.Builder()
            .callTimeout(2500, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .withSafeReadRetries(retryReadStatuses = false, guardImmediateReadFollowUp = true)
            .build()
    }

    suspend fun read(titles: List<String>): Map<String, String> {
        require(titles.size in 1..BATCH_SIZE)
        val url = buildWikiUrl(URL, *titles.map { "title" to it }.toTypedArray())
        val response = client.newCall(Request.Builder().url(url).build()).awaitResponseText(maxBodyBytes = MAX_BODY_BYTES)
        if (!response.isSuccessful) throw HttpStatusFailure(response.code)

        return withContext(Dispatchers.Default) { parsePages(response.body, titles) }
    }

    private fun parsePages(body: String, titles: List<String>): Map<String, String> {
        val root = SharedJson.parseToJsonElement(body) as? JsonObject
        val pages = root?.get("pages") as? JsonArray
        if (root?.get("schemaVersion") != JsonPrimitive(1) || pages == null || pages.size > BATCH_SIZE) {
            throw WikiQueryFailure("站点台词缓存响应无效")
        }
        return buildMap {
            for (entry in pages) {
                val row = entry as? JsonArray ?: continue
                if (row.size != 2) continue
                val title = row[0].nativeVoiceString() ?: continue
                val tree = row[1].nativeVoiceString() ?: continue
                if (title in titles) putIfAbsent(title, tree)
            }
        }
    }
}
