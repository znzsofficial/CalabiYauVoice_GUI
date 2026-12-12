package com.nekolaska.calabiyau.feature.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TimelineImportTest {
    @Test fun invalidAssTimesCannotReplaceTheTimeline() {
        val invalid = listOf(
            "bad,bad", "bad,0:00:01.00", "0:00:00.00,0:60:00.00", "0:00:60.00,0:02:00.00",
            "0:00:01.00,0:00:01.00", "0:00:02.00,0:00:01.00", "0:00:00.xx,0:00:03.00"
        ).joinToString("\n") { "Dialogue: 0,$it,Default,,0,0,0,,无效" }
        for (ext in listOf("ass", "ssa", "")) {
            assertFailsWith<IllegalStateException> { parseTimeline(ext, 5L) { invalid.reader().buffered() } }
        }
        val mixed = "$invalid\nDialogue: 0,0:00:00.00,0:00:01.25,Default,,0,0,0,,有效"
        assertEquals(listOf(TimelineClip(5L, 0L, 1250L, "有效")),
            parseTimeline("ass", 5L) { mixed.reader().buffered() }.clips)
    }

    @Test fun unreadableOrUnrecognizedInputCannotReplaceTheTimeline() {
        assertFailsWith<IllegalStateException> { parseTimeline("srt", 7L) { null } }
        for ((extension, content) in listOf("srt" to "", "lrc" to "[ti:只有标题]", "txt" to "普通文本")) {
            assertFailsWith<IllegalStateException> {
                parseTimeline(extension, 7L) { content.reader().buffered() }
            }
        }
    }

    @Test fun extensionlessLyricsStillImportAfterTryingSubtitleFormat() {
        val parsed = parseTimeline("", 7L) { "[00:01.25]第一句\n[00:03.50]第二句".reader().buffered() }
        assertEquals(listOf(7L, 8L), parsed.clips.map { it.id })
        assertEquals(TimelineClip(7L, 1250L, 3500L, "第一句"), parsed.clips.first())
    }
}
