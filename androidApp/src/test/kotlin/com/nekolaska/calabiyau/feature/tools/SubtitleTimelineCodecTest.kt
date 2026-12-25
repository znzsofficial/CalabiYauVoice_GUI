package com.nekolaska.calabiyau.feature.tools

import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SubtitleTimelineCodecTest {
    @Test fun parsesAndRoundTripsSrtAndVtt() {
        val rawSrt = """
            1
            00:00:01,250 --> 00:00:03,500
            第一行台词
            第二行台词

            2
            00:01:05.050 --> 00:01:08.000
            Second line
        """.trimIndent()
        val parsed = parseTimeline("srt", 10L) { StringReader(rawSrt).buffered() }
        assertFalse(parsed.truncated)
        assertEquals(2, parsed.clips.size)
        assertEquals(TimelineClip(10L, 1_250L, 3_500L, "第一行台词\n第二行台词"), parsed.clips[0])
        assertEquals(TimelineClip(11L, 65_050L, 68_000L, "Second line"), parsed.clips[1])

        val vtt = toVtt(parsed.clips)
        assertTrue(vtt.startsWith("WEBVTT"))
        val reparsed = parseTimeline("vtt", 1L) { StringReader(vtt).buffered() }
        assertEquals(parsed.clips.map { it.copy(id = 0) }, reparsed.clips.map { it.copy(id = 0) })
    }

    @Test fun parsesLrcMultiTimestampAndAssOverrideTags() {
        val lrc = """
            [00:10.50][00:02.00]副歌重复
            [00:05.25]中间句
        """.trimIndent()
        val parsedLrc = parseTimeline("lrc", 1L) { StringReader(lrc).buffered() }
        assertEquals(listOf(2_000L, 5_250L, 10_500L), parsedLrc.clips.map { it.startMs })
        assertEquals(listOf(5_250L, 10_500L, 12_500L), parsedLrc.clips.map { it.endMs })
        assertEquals("副歌重复", parsedLrc.clips[0].text)

        val ass = """
            [Events]
            Dialogue: 0,0:00:01.20,0:00:04.50,Default,,0,0,0,,{\i1}你好\N世界{\i0}
        """.trimIndent()
        val parsedAss = parseTimeline("ass", 1L) { StringReader(ass).buffered() }
        assertEquals(1, parsedAss.clips.size)
        assertEquals(1_200L, parsedAss.clips[0].startMs)
        assertEquals(4_500L, parsedAss.clips[0].endMs)
        assertEquals("你好\n世界", parsedAss.clips[0].text)

        val exportedAss = toAss(parsedAss.clips)
        assertTrue(exportedAss.contains("Dialogue: 0,0:00:01.20,0:00:04.50,Default,,0,0,0,,你好\\N世界"))
        assertTrue(toSsa(parsedAss.clips).contains("Dialogue: Marked=0,0:00:01.20,0:00:04.50"))
    }

    @Test fun chooseGridStepScalesWithViewportDuration() {
        assertEquals(100L, chooseGridStepMs(3_000L))
        assertEquals(500L, chooseGridStepMs(15_000L))
        assertEquals(1_000L, chooseGridStepMs(45_000L))
        assertEquals(5_000L, chooseGridStepMs(300_000L))
    }
}
