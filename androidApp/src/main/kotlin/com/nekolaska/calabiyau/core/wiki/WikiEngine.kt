package com.nekolaska.calabiyau.core.wiki

import android.content.Context
import androidx.core.content.edit
import com.nekolaska.calabiyau.CalabiYauApplication
import com.nekolaska.calabiyau.CrashContextStore
import com.nekolaska.calabiyau.core.cache.MemoryCacheRegistry
import com.nekolaska.calabiyau.core.usage.UsageStats
import data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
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

// Only fixed categories go to Logcat. Page names, searches and file names stay out of the log.
internal fun wikiReadCategory(url: HttpUrl): String = when (url.queryParameter("action")) {
    "parse" -> {
        val template = url.queryParameter("text").orEmpty()
        when {
            template.startsWith("{{游戏地图|") -> "map-list"
            template.startsWith("{{阵营角色|") -> "character-list"
            template.isNotEmpty() -> "template"
            else -> "article"
        }
    }
    "query" -> when {
        url.queryParameter("prop") == "imageinfo" -> "image-info"
        url.queryParameter("prop") == "revisions" -> "revisions"
        url.queryParameter("list") == "search" -> "search"
        else -> "query"
    }
    "ask" -> "catalog"
    else -> "other"
}

object WikiEngine {

    private val browserProfile = WikiUserAgent.randomProfile(desktopMode = false)

    private val httpWithWikiHeaders = OkHttpClient.Builder()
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
        .build()

    val client: OkHttpClient = httpWithWikiHeaders.newBuilder().withSafeReadRetries().build()
    // Visible art and speculative image reads must not occupy the API dispatch queue.
    internal val imageClient by lazy { client.newBuilder().dispatcher(okhttp3.Dispatcher()).build() }
    // Observe actual public API responses only, never cache hits or locally rejected reads.
    private val metadataClient = httpWithWikiHeaders.newBuilder().addInterceptor { chain ->
        chain.proceed(chain.request()).also { response ->
            if (response.code == 567) {
                android.util.Log.w("WikiMetadata", "HTTP 567 category=${wikiReadCategory(response.request.url)}")
            }
        }
    }.build()
    private val jsonParser = SharedJson
    private val metadata = publicWikiMetadata(
        metadataClient, maxConcurrentReads = 2, minStartIntervalMillis = 800L,
        onEvent = UsageStats::wikiRead,
        cooldownStore = object : WikiCooldownStore {
            private fun preferences() = CalabiYauApplication.instanceOrNull
                ?.getSharedPreferences("wiki_transport", Context.MODE_PRIVATE)

            override fun readUntilMillis() = preferences()?.getLong("resumeAt", 0L) ?: 0L
            override fun saveUntilMillis(until: Long) {
                preferences()?.edit { putLong("resumeAt", until) }
            }
        }
    )

    internal fun logReadStats() {
        val stats = metadata.stats()
        if (stats.starts + stats.restrictedLocally > 0) android.util.Log.i("WikiMetadata", stats.toString())
    }
    private val nameCache = WikiEngineCore.CharacterNameCache()

    init { MemoryCacheRegistry.register("PublicWikiMetadata", metadata::clear) }

    /**
     * 安全的 JSON GET 请求。
     * - 自动检测 CDN 拦截页面（返回 HTML 而非 JSON）
     * - 保留取消，读取失败返回 null，供可回退的页面与图片查询使用
     */
    suspend fun safeGet(url: String): String? = safeGet(url, forceRefresh = true)

    internal suspend fun safeGet(url: String, forceRefresh: Boolean): String? {
        return try {
            if (url.substringBefore('?') == WikiEngineCore.API_BASE_URL) {
                // Article sources own their persistent fallback and age. A stale metadata body must not
                // masquerade as a fresh article when one of those sources is publishing to disk.
                val result = metadata.get(url, forceRefresh, WikiReadPriority.PAGE)
                if (result.stale) return null
                return result.body
            }
            val body = client.awaitSuccessfulGetString(url)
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
            recordReadFailure(url, status?.let { "HTTP $it" } ?: "exception=${e::class.java.simpleName}")
            null
        }
    }

    private fun recordReadFailure(url: String, outcome: String) {
        CalabiYauApplication.instanceOrNull?.let {
            CrashContextStore.recordWikiRequest(it, "WikiEngine.safeGet", url, outcome = outcome)
        }
    }

    // === 委托给 WikiEngineCore 的公共 API ===

    suspend fun readPublicWiki(url: String, forceRefresh: Boolean = false): String =
        readPublicWiki(url, forceRefresh, WikiReadPriority.INTERACTIVE)

    internal suspend fun readPublicWiki(url: String, forceRefresh: Boolean, priority: WikiReadPriority): String =
        metadata.read(url, forceRefresh, allowStale = false, priority = priority)

    suspend fun lookupExactFiles(input: String, forceRefresh: Boolean = false): ExactFileLookupResult =
        WikiEngineCore.lookupExactFiles(input, metadata, forceRefresh)

    suspend fun getAllCharacterNames(): List<String> = getAllCharacterNames(forceRefresh = false)

    private suspend fun getAllCharacterNames(forceRefresh: Boolean): List<String> =
        WikiEngineCore.getAllCharacterNames({ url -> readPublicWiki(url, forceRefresh) }, jsonParser)

    internal suspend fun searchPortraitCharacters(keyword: String, forceRefresh: Boolean): List<String> {
        if (!forceRefresh) return PortraitRepository.searchCharacters(keyword)
        return PortraitRepositoryCore.searchCharacters(
            keyword,
            fetchFilesInCategory = { category, audioOnly -> fetchFilesInCategory(category, audioOnly, forceRefresh = true) },
            searchFilesFn = { name, audioOnly -> searchFiles(name, audioOnly, forceRefresh = true) },
            getAllCharacterNames = { getAllCharacterNames(forceRefresh = true) }
        )
    }

    suspend fun searchAndGroupCharacters(
        keyword: String, voiceOnly: Boolean = true, forceRefresh: Boolean = false
    ): List<CharacterGroup> = WikiEngineCore.searchAndGroupCharacters(
        keyword, voiceOnly, { url -> readPublicWiki(url, forceRefresh) }, jsonParser, nameCache
    )

    suspend fun scanCategoryTree(rootCategory: String): List<String> =
        WikiEngineCore.scanCategoryTree(rootCategory, ::fetchString, jsonParser)

    suspend fun scanCategoryTrees(roots: List<String>): List<String> = scanCategoryTrees(roots, forceRefresh = false)

    internal suspend fun scanCategoryTrees(roots: List<String>, forceRefresh: Boolean): List<String> =
        WikiEngineCore.scanCategoryTrees(roots, { url -> readPublicWiki(url, forceRefresh) }, jsonParser)

    suspend fun fetchFilesInCategory(category: String, audioOnly: Boolean = true): List<Pair<String, String>> =
        fetchFilesInCategory(category, audioOnly, forceRefresh = false)

    internal suspend fun fetchFilesInCategory(
        category: String, audioOnly: Boolean, forceRefresh: Boolean
    ): List<Pair<String, String>> = WikiEngineCore.fetchFilesInCategory(
        category, audioOnly, { url -> readPublicWiki(url, forceRefresh) }, jsonParser
    )

    suspend fun downloadSpecificFiles(
        files: List<Pair<String, String>>,
        saveDir: File,
        maxConcurrency: Int,
        onLog: (String) -> Unit,
        onProgress: (Int, Int, String) -> Unit
    ): List<File> = downloadBatch(files, saveDir, maxConcurrency, onLog, onProgress, keepAliases = false)

    suspend fun downloadExactFiles(
        files: List<Pair<String, String>>,
        saveDir: File,
        maxConcurrency: Int,
        onLog: (String) -> Unit,
        onProgress: (Int, Int, String) -> Unit
    ): List<File> = downloadBatch(files, saveDir, maxConcurrency, onLog, onProgress, keepAliases = true)

    private suspend fun downloadBatch(
        files: List<Pair<String, String>>,
        saveDir: File,
        maxConcurrency: Int,
        onLog: (String) -> Unit,
        onProgress: (Int, Int, String) -> Unit,
        keepAliases: Boolean
    ): List<File> = withContext(Dispatchers.IO) {
        val app = checkNotNull(CalabiYauApplication.instanceOrNull) { "Application is not initialized" }
        val staging = util.ResourceDownloadStaging(File(app.filesDir, "download_staging"), saveDir)
        WikiEngineCore.downloadSpecificFiles(files, saveDir, maxConcurrency, onLog, onProgress, { url, target ->
            downloadResourceAtomically(url, target, fetch = { source, tmp ->
                client.awaitGetToFile(source, tmp, requireSuccess = true)
            }, staging = staging)
        }, manifestFile = privateDownloadManifestFile(app.filesDir, saveDir), staging = staging, keepAliases = keepAliases)
    }

    // === Android 专有功能 ===

    /**
     * Android 专有：带日志回调的文件搜索。
     */
    suspend fun searchFiles(
        keyword: String,
        audioOnly: Boolean,
        onLog: ((String) -> Unit)? = null,
        forceRefresh: Boolean = false
    ): List<Pair<String, String>> = try {
        WikiEngineCore.searchFiles(keyword, audioOnly, { url -> readPublicWiki(url, forceRefresh) }, jsonParser)
    } catch (e: IOException) {
        onLog?.invoke("[文件搜索] ${e.message}")
        throw e
    }

    /**
     * 通用：批量获取文件名→图片 URL 映射。
     * @param fileNames 不含 "文件:" 前缀的文件名列表（如 "壁纸1.png"）
     * @return Map<fileName, url>
     */
    suspend fun fetchImageUrls(fileNames: List<String>): Map<String, String> = readImageUrls(fileNames).urls

    internal suspend fun readImageUrls(fileNames: List<String>, forceRefresh: Boolean = false): ImageUrlBatch =
        readImageUrlBatch(fileNames) { url -> readImageMetadata(url, forceRefresh) }

    // OfflineCache owns the durable copy and its age. A network attempt must bypass the short TTL.
    internal suspend fun readImageMetadata(
        url: String, forceRefresh: Boolean = true, source: PublicWikiMetadata = metadata
    ): String? = try {
        source.readSupplemental(url, forceRefresh)
    } catch (error: IOException) {
        recordReadFailure(url, error.message.orEmpty())
        null
    }

    /**
     * Android 专有：批量获取角色头像 URL（基于 fetchImageUrls）。
     */
    suspend fun fetchCharacterAvatars(characterNames: List<String>): Map<String, String> =
        readCharacterAvatars(characterNames).urls

    internal suspend fun readCharacterAvatars(characterNames: List<String>, forceRefresh: Boolean = false): ImageUrlBatch {
        val batch = readImageUrls(characterNames.map { "${it}头像.png" }, forceRefresh)
        return batch.copy(urls = characterNames.mapNotNull { name ->
            batch.urls["${name}头像.png"]?.let { name to it }
        }.toMap())
    }

    private suspend fun fetchString(url: String): String = readPublicWiki(url)
}
