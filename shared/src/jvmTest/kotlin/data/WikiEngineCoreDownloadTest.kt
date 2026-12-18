package data

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import util.DownloadDirectoryFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WikiEngineCoreDownloadTest {
    @Test
    fun fileInPlaceOfDownloadDirectoryIsReportedBeforeTransferAndPreserved() = runBlocking {
        val dir = Files.createTempDirectory("wiki-directory-conflict").toFile()
        try {
            val destination = File(dir, "文件搜索").apply { writeText("keep me") }
            val failure = assertFailsWith<DownloadDirectoryFailure> {
                WikiEngineCore.downloadSpecificFiles(
                    listOf("voice.wav" to "https://example.test/voice.wav"), destination, 1, {}, { _, _, _ -> },
                    { _, _ -> error("unexpected transfer") }
                )
            }
            assertEquals(DownloadDirectoryFailure.Reason.NOT_DIRECTORY, failure.reason)
            assertEquals("keep me", destination.readText())
        } finally { dir.deleteRecursively() }
    }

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
        val root = Files.createTempDirectory("wiki-m").toFile()
        try {
            val media = File(root, "media").apply { mkdirs() }
            val record = File(root, "private/records.tsv")
            val old = File(media, ".calabiyau-downloads.tsv")
            // Older allocators applied the suffix after truncation, exceeding the current write limit.
            val oldName = "a".repeat(176) + " (2).wav"
            val text = "$oldName\thttps://example.test/voice.wav\n"
            old.writeText(text)
            File(media, oldName).writeText("unverified")
            var calls = 0
            suspend fun download() = WikiEngineCore.downloadSpecificFiles(
                listOf("different-name.wav" to "https://example.test/voice.wav"), media, 1, {}, { _, _, _ -> },
                { _, target -> calls++; target.writeText("verified") }, manifestFile = record)
            assertEquals(oldName, download().single().name)
            assertEquals(text, old.readText())
            // Once migrated, the private record remains authoritative even if the public record changes.
            old.writeText("wrong.wav\thttps://example.test/voice.wav\n")
            assertEquals(oldName, download().single().name)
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
            val cached = "cached.wav" to "https://example.test/cached"
            val good = "good.wav" to "https://example.test/good"
            val bad = "bad.wav" to "https://example.test/bad"
            val missing = "gone.wav" to "https://example.test/gone"
            val inputs = listOf(good, bad, cached, missing)
            val existing = WikiEngineCore.downloadSpecificFiles(listOf(cached), dir, 1, {}, { _, _, _ -> },
                { _, target -> target.writeText("already verified") }).single()
            val calls = mutableListOf<String>()
            val progress = mutableListOf<Triple<Int, Int, String>>()
            val failure = assertFailsWith<ResourceDownloadBatchFailure> {
                WikiEngineCore.downloadSpecificFiles(inputs, dir, 1, {}, { current, total, name ->
                    progress.add(Triple(current, total, name))
                }, { url, target ->
                    calls.add(url)
                    if (url == bad.second) throw IOException("network error")
                    if (url == missing.second) throw util.HttpStatusFailure(410)
                    target.writeText("complete")
                })
            }
            assertEquals(2, failure.failedCount)
            assertEquals(1, failure.missingCount)
            assertEquals("network error", failure.cause?.message)
            assertEquals(listOf(File(dir.canonicalFile, good.first), existing), failure.completedFiles)
            assertEquals(listOf(1 to 4, 2 to 4), progress.map { (current, total, _) -> current to total })
            assertEquals(setOf(good.first, cached.first), progress.map { it.third }.toSet())
            assertEquals(setOf(good.second, bad.second, missing.second), calls.toSet())
            calls.clear()
            WikiEngineCore.downloadSpecificFiles(inputs, dir, 1, {}, { _, _, _ -> }, { url, target ->
                calls.add(url); target.writeText("complete")
            })
            assertEquals(setOf(bad.second, missing.second), calls.toSet())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun finalRecordWriteFailureKeepsConfirmedFilesForCompleteAndPartialBatches() = runBlocking {
        for (partial in listOf(false, true)) {
            val dir = Files.createTempDirectory("wiki-final-manifest").toFile()
            try {
                val good = "good.wav" to "https://example.test/good"
                val missing = "gone.wav" to "https://example.test/gone"
                val files = if (partial) listOf(good, missing) else listOf(good)
                val logs = mutableListOf<String>()
                val record = File(dir, ".calabiyau-downloads.tsv")
                suspend fun download() = WikiEngineCore.downloadSpecificFiles(files, dir, 1, { logs.add(it) }, { _, _, _ -> },
                    { url, target ->
                        if (url == missing.second) throw util.HttpStatusFailure(410)
                        target.writeText("complete")
                        // Name reservation succeeded; only the final fingerprint write is blocked.
                        check(record.delete() && record.mkdir())
                    })

                val completed = if (partial) {
                    val failure = assertFailsWith<ResourceDownloadBatchFailure> { download() }
                    assertEquals(1, failure.missingCount)
                    assertEquals(1, failure.failedCount)
                    assertTrue(failure.suppressed.single() is IOException)
                    failure.completedFiles
                } else download()
                assertEquals("good.wav", completed.single().name)
                assertEquals("complete", completed.single().readText())
                assertTrue(logs.any { "下载校验记录未保存" in it })
            } finally { dir.deleteRecursively() }
        }
    }

    @Test
    fun namedDownloadKeepsSharedUrlAliasesAndRetriesOnlyTheMissingFile() = runBlocking {
        val dir = Files.createTempDirectory("wiki-named-alias-retry").toFile()
        try {
            val url = "https://example.test/voice.wav"
            val first = "Voice.wav" to url
            val alias = "voice.wav" to url
            val calls = mutableListOf<String>()
            val existing = WikiEngineCore.downloadSpecificFiles(listOf(first), dir, 1, {}, { _, _, _ -> },
                { _, file -> file.writeText("clip") }).single()

            suspend fun run(missing: Boolean) = WikiEngineCore.downloadSpecificFiles(
                listOf(first, alias, first), dir, 1, {}, { _, _, _ -> }, { _, file ->
                    calls.add(file.name)
                    if (missing) throw util.HttpStatusFailure(410)
                    file.writeText("clip")
                }, keepAliases = true
            )

            assertTrue(assertFailsWith<java.io.IOException> { run(missing = true) }.message.orEmpty().contains("1 个源文件已不存在"))
            val files = run(missing = false)
            assertEquals(listOf("Voice.wav", "voice (2).wav"), files.map { it.name })
            assertEquals(existing, files.first())
            assertEquals(listOf("voice (2).wav", "voice (2).wav"), calls)
            calls.clear()
            assertEquals(files, run(missing = true))
            assertTrue(calls.isEmpty())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun bothModesReuseOneRecordForTheSameInputNameEvenWhenTheOutputWasRenamed() = runBlocking {
        val root = Files.createTempDirectory("wiki-shared-mode-record").toFile()
        try {
            for (exactFirst in listOf(true, false)) {
                val dir = File(root, exactFirst.toString()).apply { mkdir() }
                val userFile = File(dir, "Song_Mix.mp3").apply { writeText("user file") }
                val url = "https://example.test/voice.mp3"
                val original = "Song:Mix.mp3" to url
                var calls = 0
                suspend fun download(files: List<Pair<String, String>>, exact: Boolean) =
                    WikiEngineCore.downloadSpecificFiles(
                        files, dir, 1, {}, { _, _, _ -> }, { _, file -> calls++; file.writeText("clip") },
                        keepAliases = exact
                    )

                val saved = download(listOf(original), exactFirst).single()
                assertEquals("Song_Mix (2).mp3", saved.name)
                assertEquals(saved, download(listOf(original), !exactFirst).single())
                assertEquals(1, calls)
                val manifest = File(dir, ".calabiyau-downloads.tsv")
                assertEquals(1, manifest.readLines().size)

                // The allocated output name can itself be a different explicit Wiki name.
                val alias = saved.name to url
                val both = download(listOf(original, alias), exact = true)
                assertEquals(saved, both.first())
                assertEquals("Song_Mix (2) (2).mp3", both.last().name)
                assertEquals(both.last(), download(listOf(alias), exact = false).single())
                assertEquals(2, calls)
                assertEquals(2, manifest.readLines().size)
                assertEquals("user file", userFile.readText())
            }
        } finally { root.deleteRecursively() }
    }

    @Test
    fun diskAndBatchReservationsFoldFinalSigmaAndCanonicalUnicodeEquivalents() = runBlocking {
        val dir = Files.createTempDirectory("wiki-unicode-reservations").toFile()
        try {
            val existing = File(dir, "σ.mp3").apply { writeText("user sigma") }
            val decomposed = File(dir, "e\u0301.mp3").apply { writeText("user accent") }
            val inputs = listOf("σ.mp3" to "first", "ς.mp3" to "second", "é.mp3" to "third")
            val files = WikiEngineCore.downloadSpecificFiles(
                inputs, dir, 3, {}, { _, _, _ -> }, { url, target ->
                    util.downloadResourceAtomically(url, target, { _, tmp -> tmp.writeText(url); true })
                }, keepAliases = true
            )
            assertEquals(listOf("σ (2).mp3", "ς (3).mp3", "é (2).mp3"), files.map { it.name })
            assertEquals(listOf("first", "second", "third"), files.map { it.readText() })
            assertEquals("user sigma", existing.readText())
            assertEquals("user accent", decomposed.readText())
            val retried = WikiEngineCore.downloadSpecificFiles(
                inputs, dir, 3, {}, { _, _, _ -> }, { _, _ -> error("Verified files must not be downloaded again") },
                keepAliases = true
            )
            assertEquals(files.map { it.canonicalFile }, retried.map { it.canonicalFile })
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun equivalentLegacyManifestNamesKeepTheOwnerVerifiedOnDisk() = runBlocking {
        val dir = Files.createTempDirectory("wiki-unicode-owners").toFile()
        try {
            val owner = "σ.mp3" to "https://example.test/owner.mp3"
            val second = "ς.mp3" to "https://example.test/second.mp3"
            val saved = WikiEngineCore.downloadSpecificFiles(listOf(owner), dir, 1, {}, { _, _, _ -> },
                { _, file -> file.writeText("clip") }).single()
            val manifest = File(dir, ".calabiyau-downloads.tsv")
            manifest.writeText("${second.first}\t${second.second}\t4\t${"0".repeat(64)}\n" + manifest.readText())

            val transferred = mutableListOf<String>()
            val files = WikiEngineCore.downloadSpecificFiles(listOf(owner, second), dir, 1, {}, { _, _, _ -> }, { url, file ->
                transferred.add(url)
                file.writeText("second clip")
            })
            assertEquals(listOf(second.second), transferred)
            assertEquals(saved, files.first())
            assertEquals("clip", saved.readText())
            assertEquals("ς (2).mp3", files.last().name)
            assertEquals("second clip", files.last().readText())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun separateVerifiedLegacyPathsAreReusedEvenWhenTheirNamesFoldTogether() = runBlocking {
        val variants = listOf("Voice.wav" to "voice.wav", "é.wav" to "e\u0301.wav")
        for ((firstName, secondName) in variants) {
            val dir = Files.createTempDirectory("wiki-folded-legacy-paths").toFile().canonicalFile
            try {
                val first = File(dir, firstName).apply { writeText("first file") }
                val second = File(dir, secondName)
                // Some filesystems cannot hold two exact spellings for this pair.
                if (!second.createNewFile()) continue
                second.writeText("second file")
                val firstUrl = "https://example.test/first"
                val secondUrl = "https://example.test/second"
                val manifest = File(dir, ".calabiyau-downloads.tsv")
                fun record(file: File, url: String): String {
                    val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
                    val sha = digest.joinToString("") { "%02x".format(it) }
                    return "${file.name}\t$url\t${file.length()}\t$sha\n"
                }
                val original = record(first, firstUrl) + record(second, secondUrl)
                manifest.writeText(original)

                val inputs = listOf(secondName to secondUrl, firstName to firstUrl)
                suspend fun retry() = WikiEngineCore.downloadSpecificFiles(inputs, dir, 1, {}, { _, _, _ -> },
                    { _, target -> error("Verified file was scheduled again: ${target.name}") })
                repeat(2) {
                    val files = retry()
                    assertEquals(listOf(secondName, firstName), files.map { it.name })
                    assertEquals(listOf("second file", "first file"), files.map { it.readText() })
                    assertEquals(original, manifest.readText())
                    assertEquals(setOf(firstName, secondName, manifest.name), dir.list()!!.toSet())
                }

                second.writeText("user file at an ambiguous old path")
                val downloads = mutableListOf<String>()
                val repaired = WikiEngineCore.downloadSpecificFiles(inputs, dir, 1, {}, { _, _, _ -> }, { url, target ->
                    downloads.add(url)
                    target.writeText("second file")
                })
                assertEquals(listOf(secondUrl), downloads)
                assertEquals(listOf("${secondName.removeSuffix(".wav")} (2).wav", firstName), repaired.map { it.name })
                assertEquals("user file at an ambiguous old path", second.readText())
                assertEquals(repaired.map { it.name }, retry().map { it.name })
            } finally { dir.deleteRecursively() }
        }
    }

    @Test
    fun extensionAndCollisionSuffixFitWithoutSplittingSupplementaryCharacters() = runBlocking {
        val dir = Files.createTempDirectory("names").toFile()
        try {
            val asciiName = "a".repeat(176) + ".mp3"
            val utf8Name = "声".repeat(82) + "🎵.mp3" // 254 bytes; the whole emoji may not fit after adding a suffix.
            val utf16Name = "b".repeat(175) + "🎵.mp3" // The pair straddles the stem's character budget.
            val fittingPair = "c".repeat(174) + "🎵X.mp3"
            File(dir, asciiName).writeText("user ASCII")
            File(dir, utf8Name).writeText("user Unicode")
            val inputs = listOf(asciiName to "ascii", utf8Name to "utf8", utf16Name to "utf16", fittingPair to "pair")
            val outputs = WikiEngineCore.downloadSpecificFiles(
                inputs, dir, 1, {}, { _, _, _ -> }, { url, target -> target.writeText(url) }, keepAliases = true
            )
            assertEquals(listOf(
                "a".repeat(172) + " (2).mp3", "声".repeat(82) + " (2).mp3", "b".repeat(175) + ".mp3",
                "c".repeat(174) + "🎵.mp3"
            ), outputs.map { it.name })
            assertTrue(outputs.all { it.name.length <= 180 && it.name.toByteArray(Charsets.UTF_8).size <= 255 })
            assertEquals("user ASCII", File(dir, asciiName).readText())
            assertEquals("user Unicode", File(dir, utf8Name).readText())
            assertEquals(outputs, WikiEngineCore.downloadSpecificFiles(
                inputs, dir, 1, {}, { _, _, _ -> }, { _, _ -> error("Verified files must not be downloaded again") },
                keepAliases = true
            ))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun aTrackedNameReplacedByASymbolicLinkIsNotADownloadDestination() = runBlocking {
        val root = Files.createTempDirectory("wiki-linked-download-target").toFile()
        try {
            val dir = File(root, "media").apply { mkdir() }
            val outside = File(root, "user.mp3").apply { writeText("user file") }
            val input = listOf("voice.mp3" to "https://example.test/voice.mp3")
            suspend fun download() = WikiEngineCore.downloadSpecificFiles(
                input, dir, 1, {}, { _, _, _ -> }, { _, file -> file.writeText("clip") }
            ).single()
            val original = download()
            assertTrue(original.delete())
            try {
                Files.createSymbolicLink(original.toPath(), outside.toPath())
            } catch (_: IOException) {
                return@runBlocking // Windows may deny symlink creation to an unprivileged caller.
            } catch (_: UnsupportedOperationException) {
                return@runBlocking
            }
            assertEquals("voice (2).mp3", download().name)
            assertTrue(Files.isSymbolicLink(original.toPath()))
            assertEquals("user file", outside.readText())

            val manifest = File(dir, ".calabiyau-downloads.tsv")
            assertTrue(manifest.delete())
            val missing = File(root, "does-not-exist.tsv")
            Files.createSymbolicLink(manifest.toPath(), missing.toPath())
            assertFailsWith<IOException> { download() }
            assertTrue(Files.isSymbolicLink(manifest.toPath()))
            assertTrue(!missing.exists())
        } finally { root.deleteRecursively() }
    }

    @Test
    fun anExplicitFilenameCannotOverwriteTheDownloadManifest() = runBlocking {
        val dir = Files.createTempDirectory("wiki-named-manifest").toFile()
        try {
            val filename = ".calabiyau-downloads.tsv"
            val file = WikiEngineCore.downloadSpecificFiles(listOf(filename to "https://example.test/file"),
                dir, 1, {}, { _, _, _ -> }, { _, target -> target.writeText("downloaded") }, keepAliases = true).single()
            assertEquals(".calabiyau-downloads (2).tsv", file.name)
            assertEquals("downloaded", file.readText())
            assertTrue(File(dir, filename).readText().startsWith("${file.name}\tnamed:"))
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
    fun cancellationFromAnIndividualTransferIsNotReportedAsBatchSuccess() = runBlocking {
        val dir = Files.createTempDirectory("wiki-cancel-transfer").toFile()
        try {
            val input = listOf("voice.wav" to "https://example.test/voice.wav")
            var progress = 0
            assertFailsWith<kotlinx.coroutines.CancellationException> {
                WikiEngineCore.downloadSpecificFiles(input, dir, 1, {}, { _, _, _ -> progress++ }, { _, file ->
                    file.writeText("unverified")
                    throw kotlinx.coroutines.CancellationException("transfer cancelled")
                })
            }
            assertEquals(0, progress)
            val retried = WikiEngineCore.downloadSpecificFiles(input, dir, 1, {}, { _, _, _ -> progress++ }, { _, target ->
                target.writeText("verified")
            }).single()
            assertEquals("voice.wav", retried.name)
            assertEquals("verified", retried.readText())
            assertEquals(1, progress)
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
