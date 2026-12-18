package com.nekolaska.calabiyau.feature.tools

import java.io.File
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.*

class AudioEditingTransactionTest {
    @Test fun queuedGainUsesClickedValuesAndOnlyHistorySurvivesWorkspaceCleanup() = runBlocking {
        val cache = Files.createTempDirectory("audio-edit").toFile()
        try {
            val borrowed = File(cache, "voice.wav")
            val pcm = byteArrayOf(0, 8, 0, -8, 0, 0)
            writePcmWav(borrowed, pcm, 1, 8000, 16)
            val history = AudioHistoryController(File(cache, "history"))
            val meta = AudioMeta(borrowed.name, "audio/wav", 0, null, null, null, borrowed.length())
            val source = history.append("import", borrowed, meta).wav!!
            val options = AudioEditOptions().apply {
                volumeMode = WavVolumeMode.GAIN
                gainPercent = "200"
            }
            val request = options.volume()
            options.gainPercent = "50"
            options.volumeMode = WavVolumeMode.NORMALIZE
            val edited = withAudioWorkspace(cache) { dir ->
                val result = withToolIo { request.process(source.file, dir, history.sourceName) }
                val output = assertNotNull(result.file)
                assertEquals(dir, output.parentFile)
                assertEquals("voice_gain_200pct.wav", output.name)
                history.append("gain", output, meta.copy(name = output.name)).wav!!
            }
            assertContentEquals(byteArrayOf(0, 16, 0, -16, 0, 0), readPcmWav(edited.file)!!.pcmData)
            assertContentEquals(pcm, history.select(0)!!.second.wav!!.data.pcmData)
            assertContentEquals(edited.data.pcmData, history.select(1)!!.second.wav!!.data.pcmData)
            withAudioWorkspace(cache) { work ->
                val operation = AudioEdit.Channels(WavChannelMode.MONO_TO_STEREO)
                val stereo = assertNotNull(operation.process(edited.file, work, history.sourceName).file)
                assertEquals("voice_stereo.wav", stereo.name)
                assertEquals(2, readPcmWav(stereo)!!.channels)
            }
            history.cleanup()
            assertEquals(listOf(borrowed), cache.listFiles()?.toList())
            assertContentEquals(pcm, readPcmWav(borrowed)!!.pcmData)
        } finally { cache.deleteRecursively() }
    }

    @Test fun failedSelectionAndMetadataOnlyReplacementKeepEditableSourceAndBranch() = runBlocking {
        val cache = Files.createTempDirectory("audio-session").toFile()
        try {
            val source = File(cache, "source.wav")
            writePcmWav(source, byteArrayOf(1, 2, 3, 4), 1, 8000, 8)
            val history = AudioHistoryController(File(cache, "history"))
            val meta = AudioMeta(source.name, "audio/wav", 0, null, null, null, source.length())
            val metadataOnly = AudioImport(meta, null)
            assertNull(history.replaceSource("metadata", metadataOnly).wav)
            history.append("first", source, meta)
            val redo = history.append("second", source, meta).wav!!.file
            val selected = history.select(0)!!.second
            redo.writeText("corrupt")
            assertFailsWith<IllegalStateException> { history.select(1) }
            assertFailsWith<IllegalStateException> { history.replaceSource("metadata", metadataOnly) }
            assertSame(selected, history.current)
            assertEquals(0, history.currentIndex)
            assertTrue(redo.exists())
            history.append("branch", source, meta)
            assertFalse(redo.exists())
            assertEquals(listOf("first", "branch"), history.steps.map { it.label })
            history.cleanup()
            assertFailsWith<CancellationException> { history.append("late", source, meta) }
            assertNull(history.current)
            assertEquals(listOf(source), cache.listFiles()?.toList())
        } finally { cache.deleteRecursively() }
    }

    @Test fun oddAndEvenMonoWavDataRoundTripAndRiffSizeIncludesPadding() {
        val target = Files.createTempFile("wav-roundtrip", ".wav").toFile()
        try {
            for (bits in listOf(8, 24)) for (frames in 3..4) {
                val pcm = ByteArray(frames * (bits / 8)) { it.toByte() }
                writePcmWav(target, pcm, 1, 8000, bits)
                val bytes = target.readBytes()
                assertEquals(44 + pcm.size + (pcm.size and 1), bytes.size)
                assertEquals(bytes.size - 8, bytes[4].toInt())
                assertEquals(pcm.size, bytes[40].toInt())
                assertContentEquals(pcm, assertNotNull(readPcmWav(target)).pcmData)
            }
        } finally { target.delete() }
    }

    @Test fun failedReplacementAndBranchCreationPreserveBothOldNodesAndExport() = runBlocking {
        val dir = Files.createTempDirectory("wav-history").toFile()
        try {
            val history = AudioHistoryController(File(dir, "history"))
            val input = File(dir, "borrowed.wav")
            writePcmWav(input, byteArrayOf(0, 1, 2), 1, 8000, 8)
            val meta = AudioMeta("original.wav", "audio/wav", 0, null, null, null, input.length())
            val imported = AudioImport(meta, input)
            history.replaceSource("one", imported)
            history.append("two", input, meta)
            history.select(0)
            val nodes = history.steps.toList()
            val expected = input.readBytes()
            input.delete() // candidate copy fails
            assertFailsWith<java.io.IOException> { history.replaceSource("replace", imported) }
            input.writeText("bad") // write succeeds, candidate readback fails
            assertFailsWith<IllegalStateException> { history.replaceSource("replace", imported) }
            assertFailsWith<IllegalStateException> { history.append("branch", input, meta) }
            assertEquals(nodes, history.steps.toList()); assertEquals(0, history.currentIndex)
            assertEquals(2, File(dir, "history").listFiles()!!.size)
            val redo = assertNotNull(history.select(1)).second.wav!!
            val exported = File(dir, "export.wav"); redo.file.copyToolFile(exported)
            assertContentEquals(expected, exported.readBytes())
        } finally { dir.deleteRecursively() }
    }

    @Test fun workspacesRemoveOnlyOwnedCopiesOnSuccessFailureAndCancellation() = runBlocking {
        val cache = Files.createTempDirectory("audio-work").toFile()
        try {
            val keep = File(cache, "same.wav").apply { writeText("borrowed") }
            withAudioWorkspace(cache) { a ->
                File(a, keep.name).writeText("first")
                assertFailsWith<IllegalStateException> { withAudioWorkspace(cache) { b ->
                    File(b, keep.name).writeText("second"); error("readback failed")
                } }
                assertEquals("first", File(a, keep.name).readText())
            }
            val started = CompletableDeferred<Unit>()
            val task = launch { withAudioWorkspace(cache) { dir ->
                File(dir, "decoded.wav").writeText("partial"); started.complete(Unit); awaitCancellation()
            } }
            started.await(); task.cancelAndJoin()
            assertEquals(listOf(keep), cache.listFiles()?.toList()); assertEquals("borrowed", keep.readText())
        } finally { cache.deleteRecursively() }
    }
}
