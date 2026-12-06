package com.nekolaska.calabiyau.core.wiki

import data.SharedJson
import data.WikiEngineCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import util.buildWikiUrl

internal data class ImageUrlBatch(val urls: Map<String, String>, val complete: Boolean)

/**
 * 批量获取文件名 → CDN URL 映射。
 *
 * @param fileNames 不含 "文件:" 前缀的文件名列表（如 "壁纸1.png"）
 * @param api MediaWiki API 地址
 * @param fetchJson 获取 JSON 响应的函数，接受 URL 返回 JSON 字符串
 * @return Map<fileName, cdnUrl>
 */
suspend fun fetchBatchImageUrls(
    fileNames: List<String>,
    api: String = WikiEngineCore.API_BASE_URL,
    fetchJson: suspend (String) -> String?
): Map<String, String> = readImageUrlBatch(fileNames, api, formatVersion = null, fetchJson = fetchJson).urls

internal suspend fun readImageUrlBatch(
    fileNames: List<String>,
    api: String = WikiEngineCore.API_BASE_URL,
    fetchJson: suspend (String) -> String?
): ImageUrlBatch = readImageUrlBatch(fileNames, api, formatVersion = "2", fetchJson = fetchJson)

private suspend fun readImageUrlBatch(
    fileNames: List<String>,
    api: String,
    formatVersion: String?,
    fetchJson: suspend (String) -> String?
): ImageUrlBatch = withContext(Dispatchers.IO) {
    val distinctNames = fileNames.filter { it.isNotBlank() }.distinct()
    val batches = distinctNames.chunked(50).map { chunk ->
        async { readImageUrlChunk(chunk, api, formatVersion, fetchJson) }
    }.awaitAll()
    val urls = buildMap { for (batch in batches) putAll(batch.urls) }
    ImageUrlBatch(urls, batches.all { it.complete })
}

private const val MAX_IMAGEINFO_PAGES = 64
private val imageNamespaces = setOf("file", "文件", "档案", "檔案", "image", "图像", "圖像")
private val imageCursorKeys = setOf("continue", "iicontinue")

private suspend fun readImageUrlChunk(
    fileNames: List<String>, api: String, formatVersion: String?, fetchJson: suspend (String) -> String?
): ImageUrlBatch {
    val titles = fileNames.joinToString("|") { "文件:$it" }
    val urls = mutableMapOf<String, String>()
    val aliases = mutableMapOf<String, String>()
    val seenCursors = mutableSetOf<String>()
    var cursor: JsonObject? = null
    var reachedEnd = false
    var malformed = false
    var remainingPages = MAX_IMAGEINFO_PAGES

    try {
        while (remainingPages-- > 0) {
            val url = buildWikiUrl(
                api, "action" to "query", "titles" to titles,
                "prop" to "imageinfo", "iiprop" to "url", "redirects" to "1", "format" to "json", "formatversion" to formatVersion,
                "continue" to cursor?.get("continue").nonBlankString(),
                "iicontinue" to cursor?.get("iicontinue").nonBlankString()
            )
            val json = fetchJson(url) ?: break
            currentCoroutineContext().ensureActive()
            val root = SharedJson.parseToJsonElement(json) as? JsonObject ?: break
            val errors = root["errors"]
            if ("error" in root || "errorCode" in root || (errors != null && (errors !is JsonArray || errors.isNotEmpty()))) break
            val query = root["query"] as? JsonObject ?: break
            val rows = when (val pages = query["pages"]) {
                is JsonArray -> pages
                is JsonObject -> pages.values
                else -> break
            }

            for (row in rows) {
                val page = row as? JsonObject
                val title = page?.get("title").nonBlankString()
                val ns = page?.get("ns")
                val namespace = (ns as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toIntOrNull()
                if (page == null || title == null || (ns != null && namespace == null)) {
                    malformed = true
                    continue
                }
                if (namespace != null && namespace != 6) continue
                if (page["missing"].isWikiMarker() || page["invalid"].isWikiMarker()) continue
                if ("missing" in page || "invalid" in page) {
                    malformed = true
                    continue
                }
                val name = title.withoutFileNamespace()
                val images = page["imageinfo"] ?: continue // May be supplied on a later page.
                if (name == null || images !is JsonArray) {
                    malformed = true
                    continue
                }
                val first = images.firstOrNull() ?: continue
                val imageUrl = (first as? JsonObject)?.get("url").nonBlankString()?.trim()
                    ?.let { if (it.startsWith("//")) "https:$it" else it }
                    ?.takeIf { it.toHttpUrlOrNull() != null }
                if (imageUrl == null) malformed = true else urls.putIfAbsent(name, imageUrl)
            }
            for (key in listOf("normalized", "redirects")) {
                val mappings = query[key] ?: continue
                if (mappings !is JsonArray) {
                    malformed = true
                    continue
                }
                for (mapping in mappings) {
                    val from = (mapping as? JsonObject)?.get("from").nonBlankString()
                    val to = (mapping as? JsonObject)?.get("to").nonBlankString()
                    if (from == null || to == null) {
                        malformed = true
                        continue
                    }
                    val source = from.withoutFileNamespace() ?: continue
                    val target = to.withoutFileNamespace() ?: continue
                    if (source != target) aliases.putIfAbsent(source, target)
                }
            }

            val next = root["continue"]
            if (next == null) {
                reachedEnd = true
                break
            }
            val nextCursor = next as? JsonObject ?: break
            val imageCursor = nextCursor["iicontinue"].nonBlankString() ?: break
            if (nextCursor.any { (name, value) ->
                    name !in imageCursorKeys || value.nonBlankString()?.let { token ->
                        token.length <= 4096 && token.none { it.isISOControl() }
                    } != true
                } || !seenCursors.add(imageCursor)) break
            cursor = nextCursor
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        // A failed page must not discard images confirmed by earlier pages or other chunks.
    }

    val result = urls.toMutableMap()
    for (name in aliases.keys) {
        val visited = mutableSetOf<String>()
        val target = generateSequence(name, aliases::get).takeWhile(visited::add).firstNotNullOfOrNull(urls::get)
        if (target != null) result.putIfAbsent(name, target)
    }
    return ImageUrlBatch(result, reachedEnd && !malformed)
}

private fun JsonElement?.nonBlankString(): String? =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)

private fun JsonElement?.isWikiMarker(): Boolean = this == JsonPrimitive(true) || this == JsonPrimitive("")

private fun String.withoutFileNamespace(): String? {
    val colon = indexOf(':')
    if (colon <= 0 || substring(0, colon).lowercase() !in imageNamespaces) return null
    return substring(colon + 1).trimStart(' ').takeIf(String::isNotBlank)
}
