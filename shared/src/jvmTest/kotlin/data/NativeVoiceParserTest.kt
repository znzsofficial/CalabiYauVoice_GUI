package data

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativeVoiceParserTest {
    @Test
    fun mediaWikiChaptersAndSparseLanguageSlotsMatchTheWebParser() = runBlocking {
        val prelude = voiceTemplate(voicePart(1, "过场"), voicePart(3, "前言"))
        val chinese = voiceTemplate(voicePart(1, "登场"), voicePart(2, "文件： 登场.mp3"),
            voicePart(3, "&lt;u&gt;你好&lt;/u&gt;&lt;br /&gt;！&amp;nbsp;&amp;lt;弦&amp;gt;"))
        val japanese = voiceTemplate("<part><name>ja</name><value>1</value></part>",
            voicePart(1, "互动"), voicePart(5, "こんにちは"), voicePart(6, "招呼"), voicePart(10, "さようなら"))
        val english = voiceTemplate("<part><name>en</name><value>1</value></part>",
            voicePart(1, "反击"), voicePart(4, "fIlE:jp.mp3"), voicePart(7, "Hello &amp; goodbye"))
        val tree = """
            <root>$prelude
              <h level="2">== 对白 ==</h>$chinese
              <h level="3">=== 不是章节边界 ===</h>$japanese
              <ext><template><title>语音台词</title>${voicePart(3, "嵌套模板")}</template></ext>
              <h level="2">== 招式与<ignore>故事</ignore> ==</h>$english
              <template><title>别的模板</title>${voicePart(3, "无关字段")}</template>
              <h level="2">== 空章节 ==</h>
            </root>
        """.trimIndent()

        assertEquals(
            listOf(
                NativeVoiceSection("", listOf(line("过场", cnText = "前言"))),
                NativeVoiceSection("对白", listOf(
                    line("登场", cnAudio = "登场.mp3", cnText = "你好！ <弦>"),
                    line("互动", jpText = "こんにちは"),
                    line("招呼", jpText = "さようなら")
                )),
                NativeVoiceSection("招式与故事", listOf(line("反击", jpAudio = "jp.mp3", enText = "Hello & goodbye"))),
                NativeVoiceSection("空章节", emptyList())
            ),
            parseNativeVoiceTree(tree)
        )
    }

    @Test
    fun xmlRejectsDtdsMalformedTreesAndNonMediaWikiRoots() = runBlocking {
        for (tree in listOf(
            "<!DOCTYPE root SYSTEM \"file:///native-voice/forbidden.dtd\"><root/>",
            "<!DOCTYPE root><root/>",
            "<root><template></root>",
            "<html><root/></html>"
        )) {
            assertFailsWith<WikiQueryFailure> { parseNativeVoiceTree(tree) }
        }
    }

    @Test
    fun subtitleTxtContainsOnlyTextAndPreservesSectionsAndLanguages() {
        val sections = listOf(
            NativeVoiceSection("音乐", listOf(line("BGM", cnAudio = "music.mp3"))),
            NativeVoiceSection("互动", listOf(line("问候", cnText = "你好", jpText = "こんにちは", enText = "Hello"))),
            NativeVoiceSection("", listOf(line("过场", cnText = "开始")))
        )
        val text = nativeVoiceSubtitles("香奈美", sections)
        assertTrue(text.startsWith("香奈美 · 语音字幕\n"))
        assertTrue(text.contains("[互动]\n[问候]\n中文：你好\n日文：こんにちは\n英文：Hello\n"))
        assertTrue(text.contains("[未分组]\n[过场]\n中文：开始\n"))
        assertFalse("音乐" in text || "music.mp3" in text)
        assertEquals("", nativeVoiceSubtitles("香奈美", sections.take(1)))
    }

    @Test
    fun locateSavedSubtitlePrefersTheCloserDuplicateAfterItsAudioRenames() {
        val old = line("问候", cnAudio = "old.mp3", cnText = "你好")
        val renamed = old.copy(cnAudio = "new.mp3")
        val hit = NativeVoiceHit("香奈美", "对白", old, chapterIndex = 1, lineIndex = 1)
        val chapters = listOf(
            NativeVoiceSection("对白", listOf(old, old)),
            NativeVoiceSection("对白", listOf(old, renamed))
        )
        val key = nativeVoiceHitKey(hit)
        assertEquals(1 to 1, locateNativeVoiceHit(chapters, hit))
        assertEquals(1 to 1, locateNativeVoiceHit(chapters, key))
        assertEquals(0 to 0, locateNativeVoiceHit(listOf(
            NativeVoiceSection("对白", listOf(old, old.copy(cnText = "再见"), renamed))
        ), key))

        val audioOnly = old.copy(cnText = "")
        val audioKey = nativeVoiceHitKey(hit.copy(line = audioOnly))
        assertNull(audioKey.subtitleHash)
        assertNull(locateNativeVoiceHit(listOf(NativeVoiceSection("对白", listOf(audioOnly.copy(cnAudio = "unrelated.mp3")))), audioKey))
    }

    private fun line(
        category: String,
        cnAudio: String = "",
        cnText: String = "",
        jpAudio: String = "",
        jpText: String = "",
        enText: String = ""
    ) = NativeVoiceLine(category, cnAudio, cnText, jpAudio, jpText, "", enText)
}

internal fun voicePart(index: Int, value: String): String =
    """<part><name index="$index"/><value>$value</value></part>"""

internal fun voiceTemplate(vararg parts: String): String =
    "<template><title>语音台词</title>${parts.joinToString("")}</template>"
