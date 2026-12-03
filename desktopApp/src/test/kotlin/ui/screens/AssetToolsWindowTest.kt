package ui.screens

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AssetToolsWindowTest {
    @Test
    fun gifKeepsSortedFrameOrderAndFirstImageCanvas() = withTempDir { dir ->
        val first = writePng(dir, "A.png", 16, 8, Color.RED)
        val second = writePng(dir, "b.png", 8, 8, Color.BLUE)
        val existing = File(dir, "composed_1.gif").apply { writeText("keep") }
        val output = uniqueOutputFile(dir, "composed_1", "gif")

        composeGif(listOf(second, first), output, fps = 10) {}

        assertEquals("composed_1 (2).gif", output.name)
        assertEquals("keep", existing.readText())
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        try {
            ImageIO.createImageInputStream(output).use { input ->
                reader.input = input
                assertEquals(2, reader.getNumImages(true))
                val firstFrame = reader.read(0)
                val secondFrame = reader.read(1)
                assertEquals(16 to 8, firstFrame.width to firstFrame.height)
                assertEquals(16 to 8, secondFrame.width to secondFrame.height)
                val red = Color(firstFrame.getRGB(8, 4))
                val blue = Color(secondFrame.getRGB(8, 4))
                assertTrue(red.red > red.blue)
                assertTrue(blue.blue > blue.red)
            }
        } finally {
            reader.dispose()
        }
    }

    @Test
    fun gifLaterFrameFailureRemovesStagingAndPublishesNothing() = withTempDir { dir ->
        val first = writePng(dir, "a.png", 8, 8, Color.RED)
        val broken = File(dir, "b.png").apply { writeText("not an image") }
        val output = File(dir, "composed.gif")

        assertFailsWith<IllegalStateException> { composeGif(listOf(first, broken), output, fps = 10) {} }

        assertEquals(setOf(first.name, broken.name), dir.list().orEmpty().toSet())
    }

    @Test
    fun gifCancellationBeforePublicationRemovesCompletedStaging() = withTempDir { dir ->
        val frame = writePng(dir, "frame.png", 8, 8, Color.RED)
        val outputDir = File(dir, "output").apply { mkdir() }
        val output = File(outputDir, "composed.gif")
        val cancellation = CancellationException("closed during GIF composition")

        val error = assertFailsWith<CancellationException> {
            composeGif(listOf(frame), output, fps = 10) {
                // This one small frame fits in the encoder's buffer; bytes reach disk at finish().
                if (outputDir.listFiles().orEmpty().any { it.length() > 0L }) throw cancellation
            }
        }

        assertSame(cancellation, error)
        assertTrue(outputDir.list().orEmpty().isEmpty())
    }

    @Test
    fun gifDoesNotReplaceAnExistingTarget() = withTempDir { dir ->
        val frame = writePng(dir, "frame.png", 8, 8, Color.RED)
        val output = File(dir, "composed.gif").apply { writeText("keep") }

        assertFailsWith<FileAlreadyExistsException> { composeGif(listOf(frame), output, fps = 10) {} }

        assertEquals("keep", output.readText())
        assertEquals(setOf(frame.name, output.name), dir.list().orEmpty().toSet())
    }

    @Test
    fun webVttAcceptsShortAndLongTimesWithCueSettings() = withTempDir { dir ->
        val file = File(dir, "cues.vtt").apply {
            writeText(
                """
                WEBVTT

                NOTE Editor: previous cue --> next cue

                short-cue
                00:01.250 --> 00:03.500 line:20% align:start
                First line
                Second line

                01:00:00.100 --> 01:00:03.200 position:25%
                Long time

                00:07.000 --> 00:07.000
                Empty interval
                """.trimIndent()
            )
        }

        val result = parseTimelineFile(file)
        assertEquals(
            listOf(
                TimelineClip(1, 1250, 3500, "First line\nSecond line"),
                TimelineClip(2, 3_600_100, 3_603_200, "Long time")
            ),
            result.clips
        )
        assertEquals(1, result.invalidTimingCount)
    }

    @Test
    fun srtAndAssKeepLegitimateZeroAndSkipMalformedTimes() = withTempDir { dir ->
        val srt = File(dir, "cues.srt").apply {
            writeText(
                "\uFEFF" + """
                00:00:00,000 --> 00:00:00,75 X1:10 X2:20
                From zero

                2
                00:00:00,000oops --> 00:00:02,000
                Trailing junk

                3
                9999999999999999999:00:00,000 --> 00:00:02,000
                Overflow
                """.trimIndent()
            )
        }
        val ass = File(dir, "cues.ass").apply {
            writeText(
                "[Events]\n" +
                    "Dialogue: 0,0:00:00.00,0:00:02.25,Default,,0,0,0,,Valid, cue\\Nnew line\n" +
                    "Dialogue: 0,0:61:00.00,0:00:02.25,Default,,0,0,0,,Invalid minute\n"
            )
        }

        val srtResult = parseTimelineFile(srt)
        assertEquals(listOf(TimelineClip(1, 0, 750, "From zero")), srtResult.clips)
        assertEquals(2, srtResult.invalidTimingCount)
        val assResult = parseTimelineFile(ass)
        assertEquals(listOf(TimelineClip(1, 0, 2250, "Valid, cue\nnew line")), assResult.clips)
        assertEquals(1, assResult.invalidTimingCount)
    }

    @Test
    fun lrcAcceptsAnOmittedFractionAndSkipsAnInvalidSecondField() = withTempDir { dir ->
        val file = File(dir, "cues.lrc").apply { writeText("[00:00]From zero\n[00:60.2]Invalid\n") }

        val result = parseTimelineFile(file)

        assertEquals(listOf(TimelineClip(1, 0, 2000, "From zero")), result.clips)
        assertEquals(1, result.invalidTimingCount)
    }

    @Test
    fun timelineExportsRetainTheExistingTextForAllFormats() {
        val clips = listOf(TimelineClip(1, 1250, 2570, "First, line\nSecond line"))
        val expected = mapOf(
            TimelineExportFormat.SRT to "1\n00:00:01,250 --> 00:00:02,570\nFirst, line\nSecond line\n\n",
            TimelineExportFormat.LRC to "[00:01.25]First, line Second line\n",
            TimelineExportFormat.VTT to "WEBVTT\n\n00:00:01.250 --> 00:00:02.570\nFirst, line\nSecond line\n\n",
            TimelineExportFormat.ASS to "[Script Info]\nScriptType: v4.00+\n[Events]\n" +
                "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" +
                "Dialogue: 0,0:00:01.25,0:00:02.57,Default,,0,0,0,,First, line Second line\n",
            TimelineExportFormat.SSA to "[Script Info]\nScriptType: v4.00\n[Events]\n" +
                "Format: Marked, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" +
                "Dialogue: Marked=0,0:00:01.25,0:00:02.57,Default,,0,0,0,,First, line Second line\n"
        )

        for ((format, text) in expected) {
            assertEquals(text, serializeTimeline(clips, format), format.name)
        }
    }

    private fun writePng(dir: File, name: String, width: Int, height: Int, color: Color): File {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        try {
            graphics.color = color
            graphics.fillRect(0, 0, width, height)
        } finally {
            graphics.dispose()
        }
        return File(dir, name).also { check(ImageIO.write(image, "png", it)) }
    }

    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("asset-tools-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}
