package viewmodel

import data.CharacterGroup
import data.ResourceDownloadBatchFailure
import data.WikiEngineCore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MainViewModelDownloadTest {
    @Test
    fun cancellationKeepsBatchBusyUntilSharedManifestCleanupFinishes() = runBlocking {
        val dir = Files.createTempDirectory("desktop-download-cancel").toFile()
        try {
            withTimeout(10_000) {
                val doneUrl = "https://example.test/done.wav"
                val slowUrl = "https://example.test/slow.wav"
                val files = listOf("done.wav" to doneUrl, "slow.wav" to slowUrl)
                val slowStarted = CompletableDeferred<Unit>()
                val cleanupStarted = CompletableDeferred<Unit>()
                val finishCleanup = CompletableDeferred<Unit>()
                val retried = ConcurrentLinkedQueue<String>()
                var batches = 0
                val vm = MainViewModel(this, loadCategoryFiles = { _, _, _ -> files }, initialSavePath = dir.absolutePath) {
                    selected, _, concurrency, onLog, onProgress ->
                    val attempt = ++batches
                    WikiEngineCore.downloadSpecificFiles(
                        files = selected,
                        saveDir = dir,
                        maxConcurrency = concurrency,
                        onLog = onLog,
                        onProgress = onProgress,
                        downloadFileFn = { url, target ->
                            if (attempt == 1 && url == slowUrl) {
                                try {
                                    slowStarted.complete(Unit)
                                    awaitCancellation()
                                } finally {
                                    withContext(NonCancellable) {
                                        cleanupStarted.complete(Unit)
                                        finishCleanup.await()
                                    }
                                }
                            } else if (attempt == 1) {
                                target.writeText("complete")
                            } else {
                                retried.add(url)
                                target.writeText("retried")
                            }
                        }
                    )
                }
                vm.onSearchKeywordChange("")
                vm.setCategoryChecked("Category:语音", true)
                vm.onMaxConcurrencyChange("2")

                try {
                    vm.startDownload()
                    vm.startDownload()
                    vm.progressText.first { it == "1 / 2 : done.wav" }
                    slowStarted.await()
                    assertEquals(1, batches)

                    vm.cancelDownload()
                    vm.cancelDownload()
                    cleanupStarted.await()
                    assertTrue(vm.isDownloading.value)
                    vm.startDownload()
                    yield()
                    assertEquals(1, batches)
                    assertEquals(0.5f, vm.progress.value)
                    assertEquals("1 / 2 : done.wav", vm.progressText.value)

                    finishCleanup.complete(Unit)
                    vm.isDownloading.first { !it }
                    assertEquals(0f, vm.progress.value)
                    assertEquals("", vm.progressText.value)
                    assertEquals(1, vm.logLines.value.count { it == "下载已取消。" })
                    assertFalse("全部下载完成！" in vm.logLines.value)
                    val manifest = File(dir, ".calabiyau-downloads.tsv").readText()
                    assertTrue("done.wav\t$doneUrl\t8\t" in manifest)

                    vm.startDownload()
                    vm.isDownloading.first { !it }
                    assertEquals(2, batches)
                    assertEquals(listOf(slowUrl), retried.toList())
                    assertEquals("complete", File(dir, "done.wav").readText())
                    assertEquals("retried", File(dir, "slow.wav").readText())
                } finally {
                    finishCleanup.complete(Unit)
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun cancellationBeforeBodyStartsReleasesBatch() = runBlocking {
        withTimeout(10_000) {
            var scans = 0
            val vm = MainViewModel(this) { _, _, _ ->
                scans++
                emptyList()
            }
            vm.onSearchKeywordChange("")
            vm.setCategoryChecked("Category:语音", true)

            // Cancel before yielding to the queued download coroutine.
            vm.startDownload()
            assertTrue(vm.isDownloading.value)
            vm.cancelDownload()
            vm.isDownloading.first { !it }
            assertEquals(0, scans)
            assertEquals(1, vm.logLines.value.count { it == "下载已取消。" })

            vm.startDownload()
            vm.isDownloading.first { !it }
            assertEquals(1, scans)
        }
    }

    @Test
    fun theStartActionBlocksPendingScansAndInvalidMergeSettings() = runBlocking {
        withTimeout(5_000) {
            val category = "Category:语音"
            val group = CharacterGroup("角色甲", category, emptyList())
            val finishScan = CompletableDeferred<Unit>()
            var batches = 0
            val vm = MainViewModel(
                scope = this,
                loadCategoryFiles = { _, _, _ -> listOf("一.mp3" to "https://example.test/one.mp3") },
                scanCategoryTrees = { _, _ -> finishScan.await(); listOf(category) }
            ) { _, _, _, _, _ ->
                batches++
                emptyList()
            }
            vm.onSearchKeywordChange("")
            vm.onSelectGroup(group)
            vm.setCategoryChecked(category, true)
            vm.startOrCancelDownload()
            assertFalse(vm.isDownloading.value)
            finishScan.complete(Unit)
            vm.isScanningTree.first { !it }

            vm.onConvertAfterDownloadChange(true)
            vm.onMergeWavChange(true)
            vm.startOrCancelDownload()
            assertFalse(vm.isDownloading.value)
            assertTrue(vm.downloadIssue.value.orEmpty().contains("固定位深"))
            assertEquals(0, batches)

            vm.onTargetBitDepthIndexChange(1)
            vm.onMergeWavMaxCountStrChange("999999999999999")
            vm.startOrCancelDownload()
            assertTrue(vm.downloadIssue.value.orEmpty().contains("每组合并文件数无效"))
            assertEquals(0, batches)

            vm.onMergeWavMaxCountStrChange("0")
            vm.startOrCancelDownload()
            vm.isDownloading.first { !it }
            assertEquals(1, batches)
            assertNull(vm.downloadIssue.value)
        }
    }

    @Test
    fun categoryListingFailureDoesNotDiscardTheOtherCategoriesOrPostprocessTheirSources() = runBlocking {
        val dir = Files.createTempDirectory("desktop-partial-category").toFile()
        try {
            withTimeout(5_000) {
                val first = "Category:第一组"
                val failed = "Category:未完成"
                val last = "Category:末组"
                val source = dir.resolve("已保存.mp3").apply { writeText("original bytes") }
                val firstEntry = source.name to "https://example.test/first.mp3"
                val lastEntry = "末项.mp3" to "https://example.test/last.mp3"
                val scanned = mutableListOf<String>()
                val vm = MainViewModel(
                    scope = this,
                    loadCategoryFiles = { category, _, _ ->
                        scanned += category
                        when (category) {
                            first -> listOf(firstEntry)
                            failed -> throw IOException("offline")
                            else -> listOf(lastEntry)
                        }
                    },
                    initialSavePath = dir.absolutePath
                ) { files, _, _, _, _ ->
                    assertEquals(listOf(firstEntry, lastEntry), files)
                    listOf(source, dir.resolve(lastEntry.first).apply { writeText("last bytes") })
                }
                vm.onSearchKeywordChange("")
                listOf(first, failed, last).forEach { vm.setCategoryChecked(it, true) }
                vm.onConvertAfterDownloadChange(true)
                vm.startDownload()
                vm.isDownloading.first { !it }

                assertEquals(listOf(first, failed, last), scanned)
                val notice = vm.downloadIssue.value.orEmpty()
                assertTrue("1 个分类" in notice && "未完成" in notice)
                assertTrue("已保存 2 个文件" in notice && source.name in notice)
                assertFalse(vm.logLines.value.any { it.startsWith("[转换失败]") || it == "全部下载完成！" })
                assertEquals("original bytes", source.readText())
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun finalizedMediaFailureShowsCompletedAndMissingCountsWithoutConvertingThePartialBatch() = runBlocking {
        val dir = Files.createTempDirectory("desktop-partial-media").toFile()
        try {
            withTimeout(5_000) {
                val saved = dir.resolve("已保存.mp3").apply { writeText("downloaded bytes") }
                val entries = listOf(
                    saved.name to "https://example.test/saved.mp3",
                    "不存在.mp3" to "https://example.test/missing.mp3",
                    "未完成.mp3" to "https://example.test/failed.mp3"
                )
                val vm = MainViewModel(
                    scope = this,
                    loadCategoryFiles = { _, _, _ -> entries },
                    initialSavePath = dir.absolutePath
                ) { _, _, _, _, _ ->
                    throw ResourceDownloadBatchFailure("2 of 3 downloads failed", null, listOf(saved), 2, 1)
                }
                vm.onSearchKeywordChange("")
                vm.setCategoryChecked("Category:语音", true)
                vm.onConvertAfterDownloadChange(true)
                vm.startDownload()
                vm.isDownloading.first { !it }

                val notice = vm.downloadIssue.value.orEmpty()
                assertTrue("已保存 1 个文件" in notice && saved.name in notice)
                assertTrue("2 个未保存" in notice && "1 个源文件已不存在" in notice)
                assertFalse("downloads failed" in notice)
                assertFalse(vm.logLines.value.any { it.startsWith("[转换失败]") || it == "全部下载完成！" })
                assertEquals("downloaded bytes", saved.readText())
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
