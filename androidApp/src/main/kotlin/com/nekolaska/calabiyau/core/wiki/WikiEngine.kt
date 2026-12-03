package com.nekolaska.calabiyau.core.wiki

import com.nekolaska.calabiyau.CalabiYauApplication
import com.nekolaska.calabiyau.CrashContextStore
import data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonObject
import util.HttpStatusFailure
import util.awaitGetToFile
import util.awaitSuccessfulGetString
import util.downloadResourceAtomically
import util.withSafeReadRetries

object WikiEngine {

    private val browserProfile = WikiUserAgent.randomProfile(desktopMode = false)

    val client: OkHttpClient = OkHttpClient.Builder()
        // Mutations share this client; transport recovery must not silently replay them.
        .retryOnConnectionFailure(false)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val original = chain.request()
            val req = original.newBuilder()
                .apply {
                    if (original.header("User-Agent") == null) header("User-Agent", browserProfile.userAgent)
                    if (original.header("Accept") == null) header("Accept", browserProfile.accept)
                    if (original.header("Accept-Language") == null) header("Accept-Language", browserProfile.acceptLanguage)
                    if (original.header("Referer") == null) header("Referer", "https://wiki.biligame.com/klbq/")
                    if (original.header("Sec-Fetch-Dest") == null) header("Sec-Fetch-Dest", "empty")
                    if (original.header("Sec-Fetch-Mode") == null) header("Sec-Fetch-Mode", "cors")
                    if (original.header("Sec-Fetch-Site") == null) header("Sec-Fetch-Site", "same-origin")
                }
                .apply {
                    if (browserProfile.secChUa != null) {
                        if (original.header("Sec-CH-UA") == null) header("Sec-CH-UA", browserProfile.secChUa)
                        if (original.header("Sec-CH-UA-Mobile") == null) header("Sec-CH-UA-Mobile", browserProfile.secChUaMobile)
                        if (original.header("Sec-CH-UA-Platform") == null) header("Sec-CH-UA-Platform", browserProfile.secChUaPlatform)
                    }
                }
                .build()
            chain.proceed(req)
        }
        .withSafeReadRetries()
        .build()

    private val jsonParser = SharedJson
    // Only body-less GETs use this client. OkHttp can recover a stale pooled connection or try
    // another route without enabling transport retries for voting, deck publishing or other writes.
    private val publicReadClient = client.newBuilder().retryOnConnectionFailure(true).build()
    private val nameCache = WikiEngineCore.CharacterNameCache()

    /**
     * 安全的 JSON GET 请求。
     * - 自动检测 CDN 拦截页面（返回 HTML 而非 JSON）
     * - 保留取消，读取失败返回 null，供可回退的页面与图片查询使用
     */
    suspend fun safeGet(url: String): String? {
        return try {
            val body = fetchString(url)
            val root = runCatching { jsonParser.parseToJsonElement(body) as? JsonObject }.getOrNull()
            if (root == null || root["error"] != null) {
                val outcome = when {
                    body.trimStart().trimStart('\uFEFF').trimStart().startsWith("<") -> "HTML response"
                    root != null -> "MediaWiki API error"
                    else -> "non-JSON response"
                }
                recordReadFailure(url, outcome)
                return null
            }
            body
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val status = (e as? HttpStatusFailure)?.status
            recordReadFailure(url, if (status != null) "HTTP $status" else "exception=${e::class.java.simpleName}")
            null
        }
    }

    private fun recordReadFailure(url: String, outcome: String) {
        CalabiYauApplication.instanceOrNull?.let {
            CrashContextStore.recordWikiRequest(it, "WikiEngine.safeGet", url, outcome = outcome)
        }
    }

    // === 委托给 WikiEngineCore 的公共 API ===

    suspend fun getAllCharacterNames(): List<String> =
        WikiEngineCore.getAllCharacterNames(::fetchString, jsonParser)

    suspend fun searchAndGroupCharacters(keyword: String, voiceOnly: Boolean = true): List<CharacterGroup> =
        WikiEngineCore.searchAndGroupCharacters(keyword, voiceOnly, ::fetchString, jsonParser, nameCache)

    suspend fun scanCategoryTree(rootCategory: String): List<String> =
        WikiEngineCore.scanCategoryTree(rootCategory, ::fetchString, jsonParser)

    suspend fun scanCategoryTrees(roots: List<String>): List<String> =
        WikiEngineCore.scanCategoryTrees(roots, ::fetchString, jsonParser)

    suspend fun fetchFilesInCategory(category: String, audioOnly: Boolean = true): List<Pair<String, String>> =
        WikiEngineCore.fetchFilesInCategory(category, audioOnly, ::fetchString, jsonParser)

    suspend fun downloadSpecificFiles(
        files: List<Pair<String, String>>,
        saveDir: File,
        maxConcurrency: Int,
        onLog: (String) -> Unit,
        onProgress: (Int, Int, String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val app = checkNotNull(CalabiYauApplication.instanceOrNull) { "Application is not initialized" }
        val staging = util.ResourceDownloadStaging(File(app.filesDir, "download_staging"), saveDir)
        WikiEngineCore.downloadSpecificFiles(files, saveDir, maxConcurrency, onLog, onProgress, { url, target ->
            downloadResourceAtomically(url, target, fetch = { source, tmp -> client.awaitGetToFile(source, tmp) }, staging = staging)
        }, manifestFile = privateDownloadManifestFile(app.filesDir, saveDir), staging = staging)
    }

    // === Android 专有功能 ===

    /**
     * Android 专有：带日志回调的文件搜索。
     */
    suspend fun searchFiles(
        keyword: String,
        audioOnly: Boolean,
        onLog: ((String) -> Unit)? = null
    ): List<Pair<String, String>> = try {
        WikiEngineCore.searchFiles(keyword, audioOnly, ::fetchString, jsonParser)
    } catch (e: IOException) {
        onLog?.invoke("[文件搜索] ${e.message}")
        throw e
    }

    /**
     * 通用：批量获取文件名→图片 URL 映射。
     * @param fileNames 不含 "文件:" 前缀的文件名列表（如 "壁纸1.png"）
     * @return Map<fileName, url>
     */
    suspend fun fetchImageUrls(fileNames: List<String>): Map<String, String> {
        return fetchBatchImageUrls(fileNames, fetchJson = ::safeGet)
    }

    /**
     * Android 专有：批量获取角色头像 URL（基于 fetchImageUrls）。
     */
    suspend fun fetchCharacterAvatars(characterNames: List<String>): Map<String, String> {
        if (characterNames.isEmpty()) return emptyMap()
        val fileNames = characterNames.map { "${it}头像.png" }
        val urlMap = fetchImageUrls(fileNames)
        // 将 "xxx头像.png" → url 映射回 "xxx" → url
        return urlMap.mapKeys { (k, _) -> k.removeSuffix("头像.png") }
    }

    private suspend fun fetchString(url: String): String = publicReadClient.awaitSuccessfulGetString(url)
}
