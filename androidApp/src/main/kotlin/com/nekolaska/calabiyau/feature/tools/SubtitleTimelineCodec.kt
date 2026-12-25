package com.nekolaska.calabiyau.feature.tools

import android.content.Context
import com.nekolaska.calabiyau.R
import java.io.BufferedReader
import kotlin.math.max

internal enum class TimelineExportFormat(val label: String, val ext: String) {
    SRT("SRT", "srt"),
    LRC("LRC", "lrc"),
    VTT("VTT", "vtt"),
    ASS("ASS", "ass"),
    SSA("SSA", "ssa")
}

internal data class TimelineClip(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

internal data class ParsedTimeline(
    val clips: List<TimelineClip>,
    val truncated: Boolean
)

internal const val MIN_CLIP_MS = 100L
internal const val MAX_CLIPS = 8000

internal fun chooseGridStepMs(viewportDurationMs: Long): Long {
    return when {
        viewportDurationMs <= 5_000L -> 100L
        viewportDurationMs <= 10_000L -> 200L
        viewportDurationMs <= 20_000L -> 500L
        viewportDurationMs <= 60_000L -> 1_000L
        viewportDurationMs <= 180_000L -> 2_000L
        else -> 5_000L
    }
}

internal fun parseTimelineFromInput(context: Context, input: PickedInput, startId: Long): ParsedTimeline {
    val ext = detectExt(context, input)

    return parseTimeline(ext, startId) {
        input.file?.takeIf { it.isFile }?.bufferedReader()
            ?: input.uri?.let { context.contentResolver.openInputStream(it)?.bufferedReader() }
    }
}

internal fun parseTimeline(ext: String, startId: Long, reader: () -> BufferedReader?): ParsedTimeline {
    fun openReader() = reader() ?: mediaError(R.string.media_cannot_read_selected_file)
    val [clips, truncated] = when (ext) {
        "srt", "vtt" -> parseSrtStream(openReader(), startId)
        "lrc" -> parseLrcStream(openReader(), startId)
        "ass", "ssa" -> parseAssStream(openReader(), startId)
        else -> {
            val srtTry = parseSrtStream(openReader(), startId)
            if (srtTry.first.isNotEmpty()) srtTry else {
                val lrcTry = parseLrcStream(openReader(), startId)
                if (lrcTry.first.isNotEmpty()) lrcTry else parseAssStream(openReader(), startId)
            }
        }
    }
    mediaCheck(clips.isNotEmpty(), R.string.media_no_valid_subtitle_timeline_found)
    return ParsedTimeline(clips, truncated)
}

private fun detectExt(context: Context, input: PickedInput): String {
    val byFile = input.file?.extension?.lowercase()?.takeIf { it.isNotBlank() }
    if (byFile != null) return byFile
    val byName = input.uri?.let(context::queryDisplayName)?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotBlank() }
    if (byName != null) return byName
    return ""
}

private val srtTimeRange = Regex("""(\d{2}:\d{2}:\d{2}[,.]\d{1,3})\s*-->\s*(\d{2}:\d{2}:\d{2}[,.]\d{1,3})""")
private val lrcTimestamp = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]""")
private val assDialogue = Regex("""^Dialogue:\s*[^,]*,([^,]+),([^,]+),([^,]*),([^,]*),([^,]*),([^,]*),([^,]*),([^,]*),(.*)$""")
private val assOverride = Regex("""\{[^}]*\}""")

private fun parseSrtStream(reader: BufferedReader, startId: Long): Pair<List<TimelineClip>, Boolean> {
    reader.use {
        val out = mutableListOf<TimelineClip>()
        var id = startId
        var truncated = false

        var currentStart = -1L
        var currentEnd = -1L
        val textLines = mutableListOf<String>()

        fun flush() {
            if (currentStart in 0 until currentEnd && textLines.isNotEmpty()) {
                if (out.size >= MAX_CLIPS) {
                    truncated = true
                } else {
                    out += TimelineClip(id++, currentStart, currentEnd, textLines.joinToString("\n"))
                }
            }
            currentStart = -1L
            currentEnd = -1L
            textLines.clear()
        }

        it.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isBlank()) {
                flush()
                return@forEach
            }
            val match = srtTimeRange.find(line)
            if (match != null) {
                flush()
                val s = parseSrtTime(match.groupValues[1])
                val e = parseSrtTime(match.groupValues[2])
                currentStart = s
                currentEnd = max(s + MIN_CLIP_MS, e)
            } else {
                if (currentStart >= 0) textLines += line
            }
        }
        flush()
        return out to truncated
    }
}

private fun parseLrcStream(reader: BufferedReader, startId: Long): Pair<List<TimelineClip>, Boolean> {
    reader.use {
        val points = mutableListOf<Pair<Long, String>>()

        it.lineSequence().forEach { raw ->
            val matches = lrcTimestamp.findAll(raw).toList()
            if (matches.isEmpty()) return@forEach
            val content = raw.replace(lrcTimestamp, "").trim()
            matches.forEach { m ->
                val mm = m.groupValues[1].toLongOrNull() ?: 0L
                val ss = m.groupValues[2].toLongOrNull() ?: 0L
                val frac = m.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLongOrNull()?.times(100) ?: 0L
                    2 -> frac.toLongOrNull()?.times(10) ?: 0L
                    else -> frac.take(3).toLongOrNull() ?: 0L
                }
                points += ((mm * 60_000) + (ss * 1_000) + ms) to content
            }
        }

        val sorted = points.sortedBy { it.first }
        val out = mutableListOf<TimelineClip>()
        var id = startId
        var truncated = false
        for (i in sorted.indices) {
            if (out.size >= MAX_CLIPS) {
                truncated = true
                break
            }
            val s = sorted[i].first
            val e = if (i + 1 < sorted.size) sorted[i + 1].first else s + 2_000L
            out += TimelineClip(id++, s, max(s + MIN_CLIP_MS, e), sorted[i].second)
        }
        return out to truncated
    }
}

private fun parseSrtTime(value: String): Long {
    val normalized = value.replace(',', '.')
    val parts = normalized.split(':')
    if (parts.size != 3) return 0L
    val hh = parts[0].toLongOrNull() ?: 0L
    val mm = parts[1].toLongOrNull() ?: 0L
    val secParts = parts[2].split('.')
    val ss = secParts.getOrNull(0)?.toLongOrNull() ?: 0L
    val rawMs = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLongOrNull() ?: 0L
    return hh * 3_600_000 + mm * 60_000 + ss * 1_000 + rawMs
}

private val assTime = Regex("""([0-9]{1,2}):([0-5][0-9]):([0-5][0-9])(?:\.([0-9]{1,3}))?""")

private fun parseAssTime(value: String): Long? {
    val [hours, minutes, seconds, fraction] = assTime.matchEntire(value.trim())?.destructured ?: return null
    return hours.toLong() * 3_600_000 + minutes.toLong() * 60_000 + seconds.toLong() * 1_000 +
        fraction.padEnd(3, '0').toLong()
}

private fun parseAssStream(reader: BufferedReader, startId: Long): Pair<List<TimelineClip>, Boolean> {
    reader.use {
        val out = mutableListOf<TimelineClip>()
        var id = startId
        var truncated = false

        it.lineSequence().forEach { line ->
            val match = assDialogue.find(line.trim())
            if (match != null) {
                val sMs = parseAssTime(match.groupValues[1]) ?: return@forEach
                val eMs = parseAssTime(match.groupValues[2]) ?: return@forEach
                if (eMs <= sMs) return@forEach
                if (out.size >= MAX_CLIPS) {
                    truncated = true
                    return@forEach
                }
                val text = match.groupValues[9].replace("\\N", "\n").replace("\\n", "\n")
                val cleanText = text.replace(assOverride, "")
                out += TimelineClip(id++, sMs, max(sMs + MIN_CLIP_MS, eMs), cleanText)
            }
        }
        return out to truncated
    }
}

internal fun formatSrt(ms: Long): String {
    val safe = max(0L, ms)
    val hh = safe / 3_600_000
    val mm = (safe % 3_600_000) / 60_000
    val ss = (safe % 60_000) / 1_000
    val ms3 = safe % 1_000
    return "%02d:%02d:%02d,%03d".format(hh, mm, ss, ms3)
}

internal fun lrcTime(ms: Long): String {
    val safe = max(0L, ms)
    val mm = safe / 60_000
    val ss = (safe % 60_000) / 1_000
    val cs = (safe % 1_000) / 10
    return "%02d:%02d.%02d".format(mm, ss, cs)
}

internal fun toSrt(clips: List<TimelineClip>): String = buildString {
    clips.forEachIndexed { idx, c ->
        appendLine(idx + 1)
        appendLine("${formatSrt(c.startMs)} --> ${formatSrt(c.endMs)}")
        appendLine(c.text)
        appendLine()
    }
}

internal fun toLrc(clips: List<TimelineClip>): String = buildString {
    clips.forEach { c ->
        append("[")
        append(lrcTime(c.startMs))
        append("]")
        appendLine(c.text)
    }
}

private fun formatAssTime(ms: Long): String {
    val safe = max(0L, ms)
    val hh = safe / 3_600_000
    val mm = (safe % 3_600_000) / 60_000
    val ss = (safe % 60_000) / 1_000
    val cs = (safe % 1_000) / 10
    return "%d:%02d:%02d.%02d".format(hh, mm, ss, cs)
}

private fun formatVttTime(ms: Long): String {
    val safe = max(0L, ms)
    val hh = safe / 3_600_000
    val mm = (safe % 3_600_000) / 60_000
    val ss = (safe % 60_000) / 1_000
    val ms3 = safe % 1_000
    return "%02d:%02d:%02d.%03d".format(hh, mm, ss, ms3)
}

internal fun toVtt(clips: List<TimelineClip>): String = buildString {
    appendLine("WEBVTT")
    appendLine()
    clips.forEachIndexed { idx, c ->
        appendLine(idx + 1)
        appendLine("${formatVttTime(c.startMs)} --> ${formatVttTime(c.endMs)}")
        appendLine(c.text)
        appendLine()
    }
}

internal fun toAss(clips: List<TimelineClip>): String = buildString {
    appendLine("[Script Info]")
    appendLine("ScriptType: v4.00+")
    appendLine("WrapStyle: 0")
    appendLine()
    appendLine("[V4+ Styles]")
    appendLine("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding")
    appendLine("Style: Default,Arial,20,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,1,0,2,10,10,10,1")
    appendLine()
    appendLine("[Events]")
    appendLine("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")
    clips.forEach { c ->
        val text = c.text.replace("\n", "\\N")
        appendLine("Dialogue: 0,${formatAssTime(c.startMs)},${formatAssTime(c.endMs)},Default,,0,0,0,,${text}")
    }
}

internal fun toSsa(clips: List<TimelineClip>): String = buildString {
    appendLine("[Script Info]")
    appendLine("ScriptType: v4.00")
    appendLine()
    appendLine("[V4 Styles]")
    appendLine("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, TertiaryColour, BackColour, Bold, Italic, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, AlphaLevel, Encoding")
    appendLine("Style: Default,Arial,20,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,1,1,0,2,10,10,10,0,1")
    appendLine()
    appendLine("[Events]")
    appendLine("Format: Marked, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")
    clips.forEach { c ->
        val text = c.text.replace("\n", "\\N")
        appendLine("Dialogue: Marked=0,${formatAssTime(c.startMs)},${formatAssTime(c.endMs)},Default,,0,0,0,,${text}")
    }
}
