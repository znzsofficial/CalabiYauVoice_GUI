package data

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WikiEngineCoreDownloadTest {
    @Test
    fun manifestPublicationPreservesAnExistingFileAtTheOldTempName() = runBlocking {
        val dir = Files.createTempDirectory("wiki-manifest-owned-temp").toFile()
        try {
            val oldTemp = File(dir, ".calabiyau-downloads.tsv.tmp").apply { writeText("user data") }
            val downloaded = WikiEngineCore.downloadSpecificFiles(
                listOf("voice.wav" to "https://example.test/voice.wav"), dir, 1, {}, { _, _, _ -> },
                { _, target -> target.writeText("complete") }
            ).single()

            assertEquals("user data", oldTemp.readText())
            assertEquals("complete", downloaded.readText())
            assertEquals(setOf(oldTemp.name, downloaded.name, ".calabiyau-downloads.tsv"), dir.list()!!.toSet())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun failedManifestPublicationCleansUpOnlyItsOwnTempFile() = runBlocking {
        val dir = Files.createTempDirectory("wiki-manifest-cleanup").toFile()
        try {
            val manifest = File(dir, ".calabiyau-downloads.tsv").apply { mkdir() }
            val keep = File(manifest, "keep").apply { writeText("existing directory") }
            val oldTemp = File(dir, "${manifest.name}.tmp").apply { writeText("user data") }
            assertFailsWith<java.io.IOException> {
                WikiEngineCore.downloadSpecificFiles(
                    listOf("voice.wav" to "https://example.test/voice.wav"), dir, 1, {}, { _, _, _ -> },
                    { _, _ -> error("manifest must be published before download starts") }
                )
            }

            assertEquals("user data", oldTemp.readText())
            assertEquals("existing directory", keep.readText())
            assertEquals(setOf(oldTemp.name, manifest.name), dir.list()!!.toSet())
        } finally { dir.deleteRecursively() }
    }

    @Test fun absentReservedNameAndOldConflictingRecordsKeepVerifiedOwner() = runBlocking {
        val root = Files.createTempDirectory("download-owners").toFile()
        try {
            val record = File(root, "records")
            suspend fun run(url: String, fail: Boolean = false) = WikiEngineCore.downloadSpecificFiles(
                listOf("voice.wav" to url), root, 1, {}, { _, _, _ -> }, { _, f ->
                    if (fail) throw java.io.IOException("interrupted") else f.writeText(url)
                }, record).single()
            assertFailsWith<java.io.IOException> { run("A", true) }
            val b = run("B")
            val a = run("A")
            assertTrue(a != b); assertEquals("B", b.readText()); assertEquals("A", a.readText())
            assertEquals(a, run("A", true)); assertEquals(b, run("B", true))
            record.appendText("${b.name}\tC\n")
            val c = run("C")
            assertTrue(c != b); assertEquals("B", b.readText()); assertEquals(b, run("B", true))
        } finally { root.deleteRecursively() }
    }
    @Test
    fun privateRecordsAvoidBrokenPublicManifestAndKeepRetriesStable() = runBlocking {
        val root = Files.createTempDirectory("wiki-private-records").toFile()
        try {
            val media = File(root, "media").apply { mkdirs() }
            val record = File(root, "private/records.tsv")
            // This public name cannot be atomically replaced. Android must not try to publish here at all.
            val blockedSidecar = File(media, ".calabiyau-downloads.tsv").apply { mkdirs() }
            File(blockedSidecar, "keep").writeText("untouched")
            File(media, "voice.wav").writeText("user file")
            var calls = 0
            suspend fun download() = WikiEngineCore.downloadSpecificFiles(
                listOf("voice.wav" to "https://example.test/voice.wav"), media, 1, {}, { _, _, _ -> },
                { _, target -> calls++; target.writeText("complete") }, manifestFile = record)
            val downloaded = download().single()
            assertEquals("voice (2).wav", downloaded.name)
            download()
            assertEquals(1, calls)
            downloaded.writeText("damaged!")
            download()
            assertEquals(2, calls); assertEquals("complete", downloaded.readText())
            assertTrue(record.isFile)
            assertEquals("user file", File(media, "voice.wav").readText())
            assertEquals("untouched", File(blockedSidecar, "keep").readText())
            assertTrue(!File(media, ".calabiyau-downloads.tsv.tmp").exists())
        } finally { root.deleteRecursively() }
    }

    @Test
    fun privateRecordsImportOldManifestWithoutRewritingIt() = runBlocking {
        val root = Files.createTempDirectory("wiki-manifest-migration").toFile()
        try {
            val media = File(root, "media").apply { mkdirs() }
            val record = File(root, "private/records.tsv")
            val old = File(media, ".calabiyau-downloads.tsv")
            val text = "old-name.wav\thttps://example.test/voice.wav\n"
            old.writeText(text)
            File(media, "old-name.wav").writeText("unverified")
            var calls = 0
            suspend fun download() = WikiEngineCore.downloadSpecificFiles(
                listOf("different-name.wav" to "https://example.test/voice.wav"), media, 1, {}, { _, _, _ -> },
                { _, target -> calls++; target.writeText("verified") }, manifestFile = record)
            assertEquals("old-name.wav", download().single().name)
            assertEquals(text, old.readText())
            // Once migrated, the private record remains authoritative even if the public record changes.
            old.writeText("wrong.wav\thttps://example.test/voice.wav\n")
            assertEquals("old-name.wav", download().single().name)
            assertEquals(1, calls)
        } finally { root.deleteRecursively() }
    }

    @Test
    fun failedReplacementKeepsTheExistingFile() = runBlocking {
        val dir = Files.createTempDirectory("wiki-keep-existing").toFile()
        try {
            val input = listOf("voice.wav" to "https://example.test/voice.wav")
            val file = WikiEngineCore.downloadSpecificFiles(input, dir, 1, {}, { _, _, _ -> },
                { _, target -> target.writeText("keep") }).single()
            file.writeText("damaged")
            val failure = assertFailsWith<java.io.IOException> {
                WikiEngineCore.downloadSpecificFiles(input, dir, 1, {}, { _, _, _ -> },
                    { _, _ -> throw java.net.UnknownHostException("network down") })
            }
            // A dispatcher boundary may wrap the aggregate IOException in a recovered copy.
            val causes = generateSequence<Throwable>(failure) { it.cause }.take(12).toList()
            assertTrue(causes.any { it is java.net.UnknownHostException }, causes.joinToString(" -> "))
            assertEquals("damaged", file.readText())
            assertFailsWith<java.io.IOException> {
                WikiEngineCore.downloadSpecificFiles(input, dir, 1, {}, { _, _, _ -> }, { url, target ->
                    util.downloadResourceAtomically(url, target, { _, _ -> throw java.io.IOException("fetch failed") })
                })
            }
            assertEquals("damaged", file.readText())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun verifiedRetryDoesNotRepublishTheManifest() = runBlocking {
        val dir = Files.createTempDirectory("wiki-manifest-skip-write").toFile()
        try {
            val input = listOf("a.wav" to "https://example.test/a", "b.wav" to "https://example.test/b")
            WikiEngineCore.downloadSpecificFiles(input, dir, 2, {}, { _, _, _ -> },
                { _, target -> target.writeText("complete") })
            val manifest = File(dir, ".calabiyau-downloads.tsv")
            val before = manifest.readText()
            assertTrue(manifest.setLastModified(1_577_836_800_000L))
            val stored = manifest.lastModified()
            var calls = 0
            WikiEngineCore.downloadSpecificFiles(input, dir, 2, {}, { _, _, _ -> }, { _, _ -> calls++ })
            assertEquals(0, calls)
            assertEquals(before, manifest.readText())
            assertEquals(stored, manifest.lastModified())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun productionAdapterRepairsCorruptionAndLegacyZeroFileThroughTheWholePipeline() = runBlocking {
        val dir = Files.createTempDirectory("wiki-production-adapter").toFile()
        try {
            val files = listOf("voice.wav" to "https://example.test/voice.wav")
            var requests = 0
            suspend fun download(): List<File> = WikiEngineCore.downloadSpecificFiles(files, dir, 1, {}, { _, _, _ -> },
                { url, target -> util.downloadResourceAtomically(url, target, { _, tmp ->
                    requests++; tmp.writeText("correct"); true
                }) })
            val target = download().single()
            target.writeText("broken!")
            download(); assertEquals(2, requests); assertEquals("correct", target.readText())
            download(); assertEquals(2, requests)
            target.writeText("")
            download(); assertEquals(3, requests); assertEquals("correct", target.readText())
            assertEquals("voice.wav", target.name)
        } finally { dir.deleteRecursively() }
    }
    @Test
    fun repairsNonzeroAndSameLengthCorruptionButKeepsValidFiles() = runBlocking {
        val dir = Files.createTempDirectory("wiki-integrity").toFile()
        try {
            val input = listOf("voice.wav" to "https://example.test/voice.wav")
            var calls = 0
            suspend fun download(): List<File> = WikiEngineCore.downloadSpecificFiles(input, dir, 1, {}, { _, _, _ -> },
                { _, file -> calls++; file.writeText("complete") })
            val file = download().single()
            download(); assertEquals(1, calls)
            file.writeText("damaged!") // Same length; size-only checks must not accept it.
            download(); assertEquals(2, calls); assertEquals("complete", file.readText())
            file.writeText("short")
            download(); assertEquals(3, calls)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun legacyManifestRetainsItsFilenameButRevalidatesUnverifiedFilesOnce() = runBlocking {
        val dir = Files.createTempDirectory("wiki-legacy-manifest").toFile()
        try {
            File(dir, "voice.wav").writeText("old unverified")
            File(dir, ".calabiyau-downloads.tsv").writeText("voice.wav\thttps://example.test/voice.wav\n")
            val file = WikiEngineCore.downloadSpecificFiles(listOf("voice.wav" to "https://example.test/voice.wav"), dir, 1,
                {}, { _, _, _ -> }, { _, target -> target.writeText("verified") }).single()
            assertEquals("voice.wav", file.name)
            assertEquals("verified", file.readText())
            assertEquals(4, File(dir, ".calabiyau-downloads.tsv").readLines().single().split('\t').size)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun partialFailureSavesSuccessfulChecksumsForOriginalTaskRetry() = runBlocking {
        val dir = Files.createTempDirectory("wiki-partial-retry").toFile()
        try {
            val inputs = listOf("good.wav" to "https://example.test/good", "bad.wav" to "https://example.test/bad")
            val calls = mutableListOf<String>()
            assertFailsWith<java.io.IOException> {
                WikiEngineCore.downloadSpecificFiles(inputs, dir, 1, {}, { _, _, _ -> }, { url, target ->
                    calls.add(url)
                    if (url.endsWith("bad")) throw java.io.IOException("network error")
                    target.writeText("complete")
                })
            }
            calls.clear()
            WikiEngineCore.downloadSpecificFiles(inputs, dir, 1, {}, { _, _, _ -> }, { url, target ->
                calls.add(url); target.writeText("complete")
            })
            assertEquals(listOf("https://example.test/bad"), calls)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun missingOutputCannotBeReportedAsSuccessful() = runBlocking {
        val dir = Files.createTempDirectory("wiki-empty-output").toFile()
        try {
            assertFailsWith<java.io.IOException> {
                WikiEngineCore.downloadSpecificFiles(listOf("file.wav" to "https://example.test/file"), dir, 1,
                    {}, { _, _, _ -> }, { _, _ -> })
            }
        } finally { dir.deleteRecursively() }
        Unit
    }

    @Test
    fun cancellationReleasesDirectoryLockAndNeverCertifiesUnfinishedFile() = runBlocking {
        val dir = Files.createTempDirectory("wiki-cancel").toFile()
        try {
            val started = kotlinx.coroutines.CompletableDeferred<Unit>()
            val input = listOf("voice.wav" to "https://example.test/voice.wav")
            val job = async {
                WikiEngineCore.downloadSpecificFiles(input, dir, 1, {}, { _, _, _ -> }, { _, file ->
                    file.writeText("unfinished"); started.complete(Unit); kotlinx.coroutines.awaitCancellation()
                })
            }
            started.await(); job.cancel(); job.join()
            var calls = 0
            val file = WikiEngineCore.downloadSpecificFiles(input, dir, 1, {}, { _, _, _ -> }, { _, target ->
                calls++; target.writeText("repaired")
            }).single()
            assertEquals(1, calls); assertEquals("repaired", file.readText())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun cancellationKeepsVerifiedSiblingAndRetriesOnlyTheUnfinishedFile() = runBlocking {
        val dir = Files.createTempDirectory("wiki-cancel-sibling").toFile()
        try {
            val slowStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
            val doneReported = kotlinx.coroutines.CompletableDeferred<Unit>()
            val input = listOf(
                "done.wav" to "https://example.test/done",
                "slow.wav" to "https://example.test/slow"
            )
            val job = async {
                WikiEngineCore.downloadSpecificFiles(input, dir, 2, {}, { _, _, name ->
                    if (name == "done.wav") doneReported.complete(Unit)
                }, { url, file ->
                    if (url.endsWith("slow")) {
                        slowStarted.complete(Unit)
                        kotlinx.coroutines.awaitCancellation()
                    } else file.writeText("complete")
                })
            }
            slowStarted.await()
            doneReported.await()
            job.cancel()
            job.join()
            val calls = mutableListOf<String>()
            WikiEngineCore.downloadSpecificFiles(input, dir, 1, {}, { _, _, _ -> }, { url, target ->
                calls += url
                target.writeText("retried")
            })
            assertEquals(listOf("https://example.test/slow"), calls)
            assertEquals("complete", File(dir, "done.wav").readText())
            assertEquals("retried", File(dir, "slow.wav").readText())
            assertTrue(File(dir, "done (2).wav").exists().not())
        } finally { dir.deleteRecursively() }
    }


    @Test
    fun sanitizesDotSegmentsAndWindowsDeviceNames() {
        assertEquals("_", sanitizeFileName(".."))
        assertEquals("_", sanitizeFileName("."))
        assertEquals("_CON", sanitizeFileName("CON"))
        assertEquals("name", sanitizeFileName("name...  "))
    }

    @Test
    fun rejectsNonPositiveConcurrencyBeforeEmptyListReturn() {
        assertFailsWith<IllegalArgumentException> {
            runBlocking {
                WikiEngineCore.downloadSpecificFiles(
                    files = emptyList(),
                    saveDir = File("unused"),
                    maxConcurrency = 0,
                    onLog = {},
                    onProgress = { _, _, _ -> },
                    downloadFileFn = { _, _ -> }
                )
            }
        }
    }

    @Test
    fun assignsDeterministicUniqueNamesBeforeConcurrentDownloads() = runBlocking {
        val saveDir = Files.createTempDirectory("wiki-download-test").toFile()
        val targetsByUrl = ConcurrentHashMap<String, String>()
        try {
            val downloadedFiles = WikiEngineCore.downloadSpecificFiles(
                files = listOf(
                    "voice/a.wav" to "https://example.test/1.wav",
                    "voice:a.wav" to "https://example.test/2.wav",
                    "VOICE_A.WAV" to "https://example.test/3.wav"
                ),
                saveDir = saveDir,
                maxConcurrency = 3,
                onLog = {},
                onProgress = { _, _, _ -> },
                downloadFileFn = { url, target -> targetsByUrl[url] = target.name; target.writeText(url) }
            )

            assertEquals("voice_a.wav", targetsByUrl["https://example.test/1.wav"])
            assertEquals("voice_a (2).wav", targetsByUrl["https://example.test/2.wav"])
            assertEquals("VOICE_A (3).WAV", targetsByUrl["https://example.test/3.wav"])
            assertEquals(
                listOf("voice_a.wav", "voice_a (2).wav", "VOICE_A (3).WAV"),
                downloadedFiles.map(File::getName)
            )
        } finally {
            saveDir.deleteRecursively()
        }
    }

    @Test
    fun duplicateUrlsUseDeduplicatedProgressTotal() = runBlocking {
        val saveDir = Files.createTempDirectory("wiki-download-duplicate-test").toFile()
        val progress = mutableListOf<Pair<Int, Int>>()
        try {
            val results = WikiEngineCore.downloadSpecificFiles(
                files = listOf(
                    "first.wav" to "https://example.test/voice.wav",
                    "duplicate.wav" to "https://example.test/voice.wav"
                ),
                saveDir = saveDir,
                maxConcurrency = 1,
                onLog = {},
                onProgress = { current, total, _ -> progress += current to total },
                downloadFileFn = { _, target -> target.writeText("complete") }
            )

            assertEquals(1, results.size)
            assertEquals(listOf(1 to 1), progress)
        } finally {
            saveDir.deleteRecursively()
        }
    }

    @Test
    fun preservesUntrackedFileAndReusesTrackedTargetOnRetry() = runBlocking {
        val saveDir = Files.createTempDirectory("wiki-download-existing-test").toFile()
        val existing = File(saveDir, "voice.wav").apply { writeText("existing") }
        try {
            val firstDownload = WikiEngineCore.downloadSpecificFiles(
                files = listOf("voice.wav" to "https://example.test/new.wav"),
                saveDir = saveDir,
                maxConcurrency = 1,
                onLog = {},
                onProgress = { _, _, _ -> },
                downloadFileFn = { _, target -> target.writeText("new") }
            )

            assertEquals("existing", existing.readText())
            assertEquals("voice (2).wav", firstDownload.single().name)
            assertEquals("new", firstDownload.single().readText())

            val retry = WikiEngineCore.downloadSpecificFiles(
                files = listOf("voice.wav" to "https://example.test/new.wav"),
                saveDir = saveDir,
                maxConcurrency = 1,
                onLog = {},
                onProgress = { _, _, _ -> },
                downloadFileFn = { _, _ -> error("tracked target must not be downloaded again") }
            )
            assertEquals(firstDownload.single().canonicalFile, retry.single().canonicalFile)
        } finally {
            saveDir.deleteRecursively()
        }
    }

    @Test
    fun reportsIndividualFailuresAndFailsTheBatch() {
        val saveDir = Files.createTempDirectory("wiki-download-failure-test").toFile()
        val logs = ConcurrentHashMap.newKeySet<String>()
        try {
            val error = assertFailsWith<java.io.IOException> {
                runBlocking {
                    WikiEngineCore.downloadSpecificFiles(
                        files = listOf("broken.wav" to "https://example.test/broken.wav"),
                        saveDir = saveDir,
                        maxConcurrency = 1,
                        onLog = logs::add,
                        onProgress = { _, _, _ -> },
                        downloadFileFn = { _, _ -> throw java.io.IOException("HTTP 404") }
                    )
                }
            }

            assertEquals("1 of 1 downloads failed", error.message)
            assertTrue(logs.any { it.contains("broken.wav") && it.contains("HTTP 404") })
        } finally {
            saveDir.deleteRecursively()
        }
    }

    @Test
    fun repairsTrackedZeroByteTargetOnRetry() = runBlocking {
        val saveDir = Files.createTempDirectory("wiki-download-zero-byte-test").toFile()
        try {
            val url = "https://example.test/voice.wav"
            val first = WikiEngineCore.downloadSpecificFiles(
                files = listOf("voice.wav" to url),
                saveDir = saveDir,
                maxConcurrency = 1,
                onLog = {},
                onProgress = { _, _, _ -> },
                downloadFileFn = { _, target -> target.writeText("complete") }
            ).single()
            first.writeBytes(byteArrayOf())

            var downloads = 0
            val repaired = WikiEngineCore.downloadSpecificFiles(
                files = listOf("voice.wav" to url),
                saveDir = saveDir,
                maxConcurrency = 1,
                onLog = {},
                onProgress = { _, _, _ -> },
                downloadFileFn = { _, target ->
                    downloads++
                    target.writeText("repaired")
                }
            ).single()

            assertEquals(first.canonicalFile, repaired.canonicalFile)
            assertEquals(1, downloads)
            assertEquals("repaired", repaired.readText())
        } finally {
            saveDir.deleteRecursively()
        }
    }

    @Test
    fun looksLikeHtmlFileDetectsDoctypePrefix() {
        val file = Files.createTempFile("wiki-html-detect", ".wav").toFile()
        try {
            file.writeText("<!DOCTYPE html><html><body>blocked</body></html>")
            assertTrue(util.looksLikeHtmlFile(file))
            file.writeText("RIFF")
            assertTrue(!util.looksLikeHtmlFile(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun serializesConcurrentBatchesTargetingSameDirectory() = runBlocking {
        val saveDir = Files.createTempDirectory("wiki-download-concurrent-test").toFile()
        try {
            val results = listOf(
                async {
                    WikiEngineCore.downloadSpecificFiles(
                        files = listOf("voice.wav" to "https://example.test/a.wav"),
                        saveDir = saveDir,
                        maxConcurrency = 1,
                        onLog = {},
                        onProgress = { _, _, _ -> },
                        downloadFileFn = { url, target -> target.writeText(url) }
                    ).single()
                },
                async {
                    WikiEngineCore.downloadSpecificFiles(
                        files = listOf("voice.wav" to "https://example.test/b.wav"),
                        saveDir = saveDir,
                        maxConcurrency = 1,
                        onLog = {},
                        onProgress = { _, _, _ -> },
                        downloadFileFn = { url, target -> target.writeText(url) }
                    ).single()
                }
            ).awaitAll()

            assertEquals(2, results.map { it.name.lowercase() }.toSet().size)
            assertEquals(
                setOf("https://example.test/a.wav", "https://example.test/b.wav"),
                results.map { it.readText() }.toSet()
            )
        } finally {
            saveDir.deleteRecursively()
        }
    }
}
