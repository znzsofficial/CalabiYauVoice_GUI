package viewmodel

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
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
                val vm = MainViewModel(this, loadCategoryFiles = { _, _ -> files }) {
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
            val vm = MainViewModel(this) { _, _ ->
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
}
