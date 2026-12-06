package ui.screens

import data.NativeVoiceHit
import data.NativeVoiceLine
import data.NativeVoiceSection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.HttpUrl.Companion.toHttpUrl
import ui.components.AudioPreviewPlayback
import ui.components.audioDecoderFileName
import java.nio.file.Files
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativeVoiceWindowTest {
    private val line = NativeVoiceLine("战斗", "一.flac", "来了！", "二.flac", "来た！", "", "")

    @Test
    fun locateUsesTheSectionAndFullLineAfterReordering() {
        val similar = line.copy(jpText = "違う！")
        val target = NativeVoiceHit("香奈美", "战斗台词", line.copy())
        val sections = listOf(
            NativeVoiceSection("其他章节", listOf(line)),
            NativeVoiceSection(target.sectionTitle, listOf(similar, line))
        )
        assertEquals(4, findVoiceLineIndex(sections, target))
        assertEquals(2, findVoiceLineIndex(sections.reversed(), target))
        assertNull(findVoiceLineIndex(sections.take(1), target))
    }

    @Test
    fun previewDecoderPrefersTheResolvedAudioExtension() {
        val mp3 = "https://example.invalid/audio/take%2EMP3?file=alias.flac".toHttpUrl()
        val flac = "https://example.invalid/audio/take.flac#alias.mp3".toHttpUrl()
        assertEquals("take.MP3", audioDecoderFileName(mp3, "alias.flac"))
        assertEquals("take.flac", audioDecoderFileName(flac, "alias.mp3"))
    }

    @Test
    fun previewDecoderUsesAliasWhenTheResolvedPathHasNoKnownExtension() {
        val extensionless = "https://example.invalid/audio/download?name=other.mp3".toHttpUrl()
        val unknownExtension = "https://example.invalid/audio/take.bin".toHttpUrl()
        assertEquals("alias.flac", audioDecoderFileName(extensionless, "alias.flac"))
        assertEquals("alias.mp3", audioDecoderFileName(unknownExtension, "alias.mp3"))
        assertNull(audioDecoderFileName(unknownExtension, null))
    }

    @Test
    fun latestClickWinsEvenWhenTheOlderVoiceLookupFinishesAfterPlayback() = runBlocking {
        withTimeout(5_000) {
            val lateLookup = CompletableDeferred<Continuation<String>>()
            val started = mutableListOf<String>()
            val latestFinished = CompletableDeferred<(String?) -> Unit>()
            val player = AudioPreviewPlayback { _, name, onPlaying, onFinished ->
                started += name
                onPlaying()
                latestFinished.complete(onFinished)
                val stop: () -> Unit = {}
                stop
            }
            val voice = player.Owner(this)
            val ordinary = player.Owner(this)
            voice.toggle("slow.flac", "slow.flac") { suspendCoroutine { lateLookup.complete(it) } }
            assertTrue(voice.state.value.isLoading)
            val oldResponse = lateLookup.await()
            try {
                ordinary.toggle("fast.wav", "fast.wav") { "https://example.test/fast.wav" }
                val finish = latestFinished.await()
                assertNull(voice.state.value.key)
                assertEquals("fast.wav", ordinary.state.value.key)
                finish(null)
                assertNull(ordinary.state.value.key)
            } finally {
                oldResponse.resume("https://example.test/slow.flac")
            }
            yield()
            assertEquals(listOf("fast.wav"), started)
        }
    }

    @Test
    fun closingAnOlderOwnerCannotStopOrClearTheSameUrlInAnotherView() = runBlocking {
        val ended = mutableListOf<(String?) -> Unit>()
        val stopped = mutableListOf<String>()
        val player = AudioPreviewPlayback { _, name, onPlaying, onFinished ->
            ended += onFinished
            onPlaying()
            val stop: () -> Unit = { stopped += name }
            stop
        }
        val url = "https://example.test/shared.wav"
        val category = player.Owner(this)
        val ordinary = player.Owner(this)
        category.toggle(url, "Category.wav") { url }
        yield()
        ordinary.toggle(url, "Ordinary.wav") { url }
        yield()
        category.close()
        ended.first()("late old error")
        assertEquals(listOf("Category.wav"), stopped)
        assertEquals("Ordinary.wav", ordinary.state.value.fileName)
        assertFalse(ordinary.state.value.isLoading)
        assertNull(ordinary.state.value.error)

        ordinary.clear()
        assertEquals(listOf("Category.wav", "Ordinary.wav"), stopped)
        assertNull(ordinary.state.value.key)
    }

    @Test
    fun exportSavesOnlyUtf8SubtitlesAndPreservesTheExistingFile() = runBlocking {
        val dir = Files.createTempDirectory("desktop-voice-export").toFile()
        try {
            val original = dir.resolve("香奈美-台词.txt").apply { writeText("existing") }
            val exported = exportVoiceSubtitles(dir, "香奈美", listOf(NativeVoiceSection("战斗台词", listOf(line))))
            val text = exported.readText(Charsets.UTF_8)
            assertEquals("香奈美-台词 (2).txt", exported.name)
            assertEquals("existing", original.readText())
            assertTrue("中文：来了！" in text)
            assertTrue("日文：来た！" in text)
            assertFalse(".flac" in text)
            assertEquals(setOf(original.name, exported.name), dir.list().orEmpty().toSet())
        } finally {
            dir.deleteRecursively()
        }
    }
}
