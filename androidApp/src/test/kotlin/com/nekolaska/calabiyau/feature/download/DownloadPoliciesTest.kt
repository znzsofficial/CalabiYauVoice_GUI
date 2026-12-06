package com.nekolaska.calabiyau.feature.download

import data.ResourceDownloadBatchFailure
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import util.HttpStatusFailure
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadPoliciesTest {
    private fun request() = ResourceDownloadRequest(
        DownloadTask.FileSearch(listOf("a.wav" to "https://example.test/a")),
        "/voice",
        2,
        "fixed"
    )

    @Test
    fun resumeRecordFailureDoesNotBlockOrFailAFinishedDownload() = runBlocking {
        val warnings = mutableListOf<String>()
        var downloads = 0
        var clears = 0
        val cleared = runResourceDownload(request(), persist = { value ->
            if (value == null) clears++
            false
        }, download = { downloads++ }, warn = warnings::add)
        assertEquals(1, downloads)
        assertEquals(1, clears)
        assertFalse(cleared)
        assertEquals(listOf(RESUME_RECORD_SAVE_WARNING, RESUME_RECORD_CLEAR_WARNING), warnings)
        assertEquals(
            "$RESUME_RECORD_SAVE_WARNING\n下载失败: socket closed",
            downloadFailureMessage(listOf(RESUME_RECORD_SAVE_WARNING), "socket closed")
        )
        assertEquals("下载失败: socket closed", downloadFailureMessage(emptyList(), "socket closed"))
    }

    @Test
    fun downloadFailureKeepsTheResumeRecord() = runBlocking {
        val persisted = mutableListOf<String?>()
        assertFailsWith<IOException> {
            runResourceDownload(request(), persist = { persisted += it; true }, download = {
                throw IOException("socket closed")
            }, warn = { error("bookkeeping warning is not a download failure") })
        }
        assertEquals(request().encode(), persisted.single())
    }

    @Test
    fun errorDetailsKeepKnownReasonsWithoutCopyingPathsOrUrls() {
        val path = "/storage/emulated/0/Private/recording.wav"
        val url = "https://example.test/file?token=private"
        val directoryFailure = IOException("Could not create download directory: $path")
        val unknown = IOException("Unable to save $url to $path")
        assertEquals("无法创建保存目录", directoryFailure.downloadStorageHint())
        assertNull(unknown.downloadStorageHint())
        assertEquals("", wikiReadFailureDetails(unknown.message.orEmpty()))
        assertEquals("", wikiReadFailureDetails("Wiki 文件查询接口错误：$url"))
        assertEquals("HTTP 567", wikiReadFailureDetails("分类扫描失败：HTTP 567"))
        assertEquals("Wiki 暂时限制访问，请稍后重试（60 秒）", wikiReadFailureDetails("Wiki 暂时限制访问，请稍后重试（60 秒）；1 个文件沿用上次结果"))
    }

    @Test
    fun failedCategoryDoesNotDiscardFilesAlreadyResolved() = runBlocking {
        var fetched = 0
        val resolved = resolveCategoryDownloads(
            listOf("Category:已取到", "Category:失败", "Category:空", "Category:已取到"),
            emptyMap()
        ) { category ->
            fetched++
            when (category) {
                "Category:已取到" -> listOf("a.wav" to "https://example.test/a", "a-again.wav" to "https://example.test/a")
                "Category:空" -> emptyList()
                else -> throw IOException("HTTP 500")
            }
        }
        assertEquals(3, fetched)
        assertEquals(listOf("Category:已取到"), resolved.batches.map { it.category })
        assertEquals(listOf("a.wav" to "https://example.test/a"), resolved.batches.single().files)
        assertEquals(listOf("失败: HTTP 500"), resolved.failures)
        assertEquals("HTTP 500；1 个分类获取失败: 失败: HTTP 500", incompleteDownloadMessage("HTTP 500", resolved.failures))
    }

    @Test
    fun manualSelectionIsNotFetchedAndCancellationIsNotACategoryFailure() = runBlocking {
        val manual = resolveCategoryDownloads(
            listOf("Category:手动"),
            mapOf("Category:手动" to listOf("manual.wav" to "https://example.test/manual"))
        ) { error("manual category must not be fetched") }
        assertEquals(listOf("manual.wav" to "https://example.test/manual"), manual.batches.single().files)
        assertTrue(manual.failures.isEmpty())

        val cancelled = assertFailsWith<CancellationException> {
            resolveCategoryDownloads(listOf("Category:取消"), emptyMap()) { throw CancellationException("stopped") }
        }
        assertEquals("stopped", cancelled.message)
    }

    @Test
    fun allCategoryFailuresStayVisibleInsteadOfLookingEmpty() = runBlocking {
        val resolved = resolveCategoryDownloads(listOf("分类:甲"), emptyMap()) { throw IOException("timeout") }
        assertTrue(resolved.batches.isEmpty())
        assertEquals(listOf("甲: timeout"), resolved.failures)
        assertEquals("1 个分类获取失败: 甲: timeout", incompleteDownloadMessage(null, resolved.failures))
        val result = downloadResolvedCategories(resolved, onCompleted = { error("No completed files") },
            onProgress = { _, _, _, _ -> error("No progress") }
        ) { _, _ -> error("No resolved categories") }
        val record = result.toRecord("角色", File("角色"), 1)
        assertEquals("error", record.status)
        assertEquals(0, record.fileCount)
    }

    @Test
    fun partialBatchScansConfirmedFilesAndRetainsTheOriginalRequest() = runBlocking {
        val selected = mutableListOf("saved.png" to "saved", "missing.png" to "missing")
        val original = ResourceDownloadRequest.snapshot(DownloadTask.FileSearch(selected), "downloads", 1)
        selected.clear()
        val directory = File(original.savePath, FILE_SEARCH_NAME)
        val saved = File(directory, "saved.png")
        val missing = File(directory, "missing.png")
        var pending: String? = null
        var result: ResourceDownloadResult? = null
        val scanned = mutableListOf<List<File>>()

        // The shared JVM suite exercises the real manifest. This tests the Android result handler
        // and restored request without calling android.system.Os on a host JVM.
        suspend fun run(request: ResourceDownloadRequest, complete: Boolean) = runResourceDownload(
            request,
            persist = { pending = it; true },
            download = { active ->
                assertEquals(original, active)
                val downloaded = collectCompletedDownloads(onCompleted = { scanned += it }) {
                    if (!complete) throw ResourceDownloadBatchFailure("missing", HttpStatusFailure(410), listOf(saved), 1, 1)
                    listOf(saved, missing)
                }
                result = downloaded
                downloaded.failure?.let { throw it }
            },
            warn = { error(it) }
        )

        val failure = assertFailsWith<IOException> { run(original, complete = false) }
        assertContains(failure.message.orEmpty(), "其中 1 个源文件已不存在")
        val partial = assertNotNull(result).toRecord(FILE_SEARCH_NAME, directory, 1)
        assertEquals(PARTIAL_DOWNLOAD_STATUS, partial.status)
        assertEquals(1, partial.fileCount)
        assertEquals(directory.absolutePath, partial.savePath)
        assertEquals(listOf(listOf(saved)), scanned)
        assertContains(downloadFailureMessage(emptyList(), failure.message.orEmpty(), partial.fileCount), "已保存 1 个文件")

        val restored = assertNotNull(ResourceDownloadRequest.restore(pending))
        assertTrue(run(restored, complete = true))
        assertNull(pending)
        assertEquals(listOf(saved, missing), scanned.last())
        assertEquals("success", assertNotNull(result).toRecord(FILE_SEARCH_NAME, directory, 2).status)
    }

    @Test
    fun failuresInEarlierCategoriesDoNotInflateProgressOrPreventTheLaterCategory() = runBlocking {
        val resolution = resolveCategoryDownloads(listOf("Category:甲", "Category:乙", "分类:丙", "分类:无法解析"), emptyMap()) {
            when (it) {
                "Category:甲" -> listOf("a.png" to "a", "lost.png" to "lost")
                "Category:乙" -> listOf("b.png" to "b")
                "分类:丙" -> listOf("c.png" to "c")
                else -> throw IOException("timeout")
            }
        }
        val dir = File("character")
        val a = File(dir, "甲/a.png")
        val c = File(dir, "丙/c.png")
        val visited = mutableListOf<String>()
        val scanned = mutableListOf<File>()
        val progress = mutableListOf<Pair<Int, Int>>()
        val result = downloadResolvedCategories(resolution, onCompleted = { scanned += it },
            onProgress = { _, current, total, _ -> progress += current to total }
        ) { batch, report ->
            visited += batch.category
            when (batch.category) {
                "Category:甲" -> {
                    report(1, 2, a.name)
                    throw ResourceDownloadBatchFailure("missing", HttpStatusFailure(404), listOf(a), 1, 1)
                }
                "Category:乙" -> throw IOException("无法打开保存目录: /storage/emulated/0/Private")
                else -> {
                    report(1, 1, c.name)
                    listOf(c)
                }
            }
        }
        assertEquals(listOf("Category:甲", "Category:乙", "分类:丙"), visited)
        assertEquals(listOf(a, c), scanned)
        assertEquals(listOf(1 to 4, 2 to 4), progress)
        val message = assertNotNull(result.failure).message.orEmpty()
        assertContains(message, "甲: 1 个文件下载失败")
        assertContains(message, "乙: 无法打开保存目录")
        assertContains(message, "无法解析: timeout")
        val summary = assertNotNull(result.failureSummary)
        assertContains(summary, "甲：1 个文件下载失败")
        assertContains(summary, "乙：未能下载")
        assertContains(summary, "1 个分类获取失败")
        assertFalse("/storage" in summary)
        val record = result.toRecord("角色", dir, 1)
        assertEquals(PARTIAL_DOWNLOAD_STATUS, record.status)
        assertEquals(2, record.fileCount)
        assertEquals(dir.absolutePath, record.savePath)
    }

    @Test
    fun cancellingACategoryDoesNotVisitFurtherBatchesOrClearTheOriginalRequest() = runBlocking {
        val visited = mutableListOf<String>()
        val scanned = mutableListOf<File>()
        val resolved = resolveCategoryDownloads(listOf("甲", "乙", "丙"), emptyMap()) { listOf("image.png" to it) }
        val saved = File("甲", "image.png")
        val persisted = mutableListOf<String?>()
        val original = request()
        assertFailsWith<CancellationException> {
            runResourceDownload(original, persist = { persisted += it; true }, download = {
                downloadResolvedCategories(resolved, onCompleted = { scanned += it }, onProgress = { _, _, _, _ -> }) { batch, _ ->
                    visited += batch.category
                    if (batch.category == "甲") listOf(saved) else throw CancellationException("stopped")
                }
            }, warn = { error(it) })
        }
        assertEquals(listOf("甲", "乙"), visited)
        assertEquals(listOf(saved), scanned)
        assertEquals(original, ResourceDownloadRequest.restore(persisted.single()))
    }
}
