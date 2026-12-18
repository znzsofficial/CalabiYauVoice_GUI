package com.nekolaska.calabiyau.feature.download

import com.nekolaska.calabiyau.R
import data.ResourceDownloadBatchFailure
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import util.DownloadDirectoryFailure
import util.HttpStatusFailure
import kotlin.test.Test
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
        val warnings = mutableListOf<ResumeWarning>()
        var downloads = 0
        var clears = 0
        val cleared = runResourceDownload(request(), persist = { value ->
            if (value == null) clears++
            false
        }, download = { downloads++ }, warn = warnings::add)
        assertEquals(1, downloads)
        assertEquals(1, clears)
        assertFalse(cleared)
        assertEquals(listOf(ResumeWarning.SAVE, ResumeWarning.CLEAR), warnings)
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
    fun offlineExactDownloadKeepsOriginalRequestUntilExplicitSuccessfulRetry() = runBlocking {
        val name = "香奈美语音-角色选择BGM.mp3"
        val files = listOf(name to "https://example.test/bgm.mp3")
        val original = ResourceDownloadRequest.snapshot(DownloadTask.ExactFiles(files), "/下载/原目录", 1)
        var pending: String? = null
        val history = mutableListOf<data.DownloadRecord>()
        suspend fun attempt(request: ResourceDownloadRequest, online: Boolean) = runResourceDownload(
            request, persist = { pending = it; true }, warn = { error(it) }, download = { active ->
                val directory = File(active.savePath, FILE_SEARCH_NAME)
                val result = collectCompletedDownloads(onCompleted = { assertTrue(online) }) {
                    if (!online) throw java.net.UnknownHostException("example.test")
                    (active.task as DownloadTask.ExactFiles).files.map { File(directory, it.first) }
                }
                history += result.toRecord(EXACT_FILES_NAME, directory, history.size.toLong())
                result.failure?.let { throw it }
            }
        )
        assertFailsWith<java.net.UnknownHostException> { attempt(original, false) }
        val restored = assertNotNull(ResourceDownloadRequest.restore(pending))
        assertEquals(original, restored)
        assertEquals("error", history.single().status)
        assertTrue(attempt(restored, true))
        assertNull(pending)
        val records = data.DownloadRecord.decodeFromJson(data.DownloadRecord.encodeToJson(history))
        assertEquals(listOf("error", "success"), records.map { it.status })
        assertEquals(listOf(0, 1), records.map { it.fileCount })
        assertTrue(records.all { it.historyTitle() == "按文件名" && it.savePath == File(original.savePath, "文件搜索").absolutePath })
    }

    @Test
    fun errorDetailsKeepKnownReasonsWithoutCopyingPathsOrUrls() {
        val path = "/storage/emulated/0/Private/recording.wav"
        val url = "https://example.test/file?token=private"
        val directoryFailure = DownloadDirectoryFailure(DownloadDirectoryFailure.Reason.CREATE, path)
        val unknown = IOException("Unable to save $url to $path")
        assertEquals(R.string.transfer_create, IOException("batch", directoryFailure).downloadStorageHint())
        assertNull(IOException("Could not create download directory: $path").downloadStorageHint())
        assertNull(unknown.downloadStorageHint())
        assertEquals(LookupIssue.Unknown, unknown.lookupIssue())
        assertEquals(LookupIssue.Unknown, IOException("HTTP 567").lookupIssue())
        assertEquals(LookupIssue.Http(567), HttpStatusFailure(567).lookupIssue())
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
                else -> throw HttpStatusFailure(500)
            }
        }
        assertEquals(3, fetched)
        assertEquals(listOf("Category:已取到"), resolved.batches.map { it.category })
        assertEquals(listOf("a.wav" to "https://example.test/a"), resolved.batches.single().files)
        assertEquals(listOf("失败"), resolved.failedCategories)
        assertEquals(HttpStatusFailure(500).lookupIssue(), resolved.firstFailure?.lookupIssue())
    }

    @Test
    fun manualSelectionIsNotFetchedAndCancellationIsNotACategoryFailure() = runBlocking {
        val manual = resolveCategoryDownloads(
            listOf("Category:手动"),
            mapOf("Category:手动" to listOf("manual.wav" to "https://example.test/manual"))
        ) { error("manual category must not be fetched") }
        assertEquals(listOf("manual.wav" to "https://example.test/manual"), manual.batches.single().files)
        assertTrue(manual.failedCategories.isEmpty())

        val cancelled = assertFailsWith<CancellationException> {
            resolveCategoryDownloads(listOf("Category:取消"), emptyMap()) { throw CancellationException("stopped") }
        }
        assertEquals("stopped", cancelled.message)
    }

    @Test
    fun allCategoryFailuresStayVisibleInsteadOfLookingEmpty() = runBlocking {
        val resolved = resolveCategoryDownloads(listOf("分类:甲"), emptyMap()) { throw IOException("timeout") }
        assertTrue(resolved.batches.isEmpty())
        assertEquals(listOf("甲"), resolved.failedCategories)
        val result = downloadResolvedCategories(resolved, onCompleted = { error("No completed files") },
            onProgress = { _, _, _, _ -> error("No progress") }
        ) { _, _ -> error("No resolved categories") }
        val record = result.toRecord("角色", File("角色"), 1)
        assertEquals(listOf<DownloadIssue>(DownloadIssue.Categories(1)), result.details)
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

        assertFailsWith<ResourceDownloadBatchFailure> { run(original, complete = false) }
        assertEquals(listOf<DownloadIssue>(DownloadIssue.Files(1, 1)), assertNotNull(result).details)
        val partial = assertNotNull(result).toRecord(FILE_SEARCH_NAME, directory, 1)
        assertEquals(PARTIAL_DOWNLOAD_STATUS, partial.status)
        assertEquals(1, partial.fileCount)
        assertEquals(directory.absolutePath, partial.savePath)
        assertEquals(listOf(listOf(saved)), scanned)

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
        assertNotNull(result.failure)
        assertEquals(listOf(
            DownloadIssue.InCategory("甲", DownloadIssue.Files(1, 1)),
            DownloadIssue.InCategory("乙", DownloadIssue.Reason(R.string.ui_download_failed)),
            DownloadIssue.Categories(1)
        ), result.details)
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
