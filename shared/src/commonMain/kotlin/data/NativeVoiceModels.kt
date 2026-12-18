package data

import java.security.MessageDigest
import kotlin.math.abs
import kotlinx.serialization.Serializable

@Serializable
data class NativeVoiceSection(val title: String, val lines: List<NativeVoiceLine>)

@Serializable
data class NativeVoiceLine(
    val category: String,
    val cnAudio: String,
    val cnText: String,
    val jpAudio: String,
    val jpText: String,
    val enAudio: String,
    val enText: String
)

data class NativeVoiceHit(
    val character: String,
    val sectionTitle: String,
    val line: NativeVoiceLine,
    val chapterIndex: Int = -1,
    val lineIndex: Int = -1
)

/** Compact identity for restoring a search hit without saving the subtitle text or audio names. */
data class NativeVoiceHitKey(
    val sectionTitle: String,
    val fullLineHash: String,
    val subtitleHash: String?,
    val chapterIndex: Int = -1,
    val lineIndex: Int = -1
)

fun nativeVoiceHitKey(hit: NativeVoiceHit): NativeVoiceHitKey = NativeVoiceHitKey(
    hit.sectionTitle,
    hit.line.fingerprint(),
    hit.line.subtitleFingerprint(),
    hit.chapterIndex,
    hit.lineIndex
)

/** Locate the nearest equivalent subtitle, using audio equality only to break a positional tie. */
fun locateNativeVoiceHit(sections: List<NativeVoiceSection>, hit: NativeVoiceHit): Pair<Int, Int>? {
    val hasSubtitle = hit.line.hasSubtitle()
    return nearestNativeVoiceLine(sections, hit.sectionTitle, hit.chapterIndex, hit.lineIndex) { line ->
        when {
            line == hit.line -> true
            hasSubtitle && line.hasSameSubtitle(hit.line) -> false
            else -> null
        }
    }
}

fun locateNativeVoiceHit(sections: List<NativeVoiceSection>, key: NativeVoiceHitKey): Pair<Int, Int>? =
    nearestNativeVoiceLine(sections, key.sectionTitle, key.chapterIndex, key.lineIndex) { line ->
        val subtitleHash = key.subtitleHash
        if (subtitleHash != null && line.subtitleFingerprint() != subtitleHash) return@nearestNativeVoiceLine null
        val exact = line.fingerprint() == key.fullLineHash
        if (exact || subtitleHash != null) exact else null
    }

private inline fun nearestNativeVoiceLine(
    sections: List<NativeVoiceSection>,
    sectionTitle: String,
    originalChapter: Int,
    originalLine: Int,
    match: (NativeVoiceLine) -> Boolean?
): Pair<Int, Int>? {
    var best: Pair<Int, Int>? = null
    var bestChapterDistance = Int.MAX_VALUE
    var bestLineDistance = Int.MAX_VALUE
    var bestExact = false
    for ((chapterIndex, chapter) in sections.withIndex()) {
        if (chapter.title != sectionTitle) continue
        val chapterDistance = if (originalChapter < 0) 0 else abs(chapterIndex - originalChapter)
        if (chapterDistance > bestChapterDistance) continue
        for ((lineIndex, line) in chapter.lines.withIndex()) {
            val lineDistance = if (originalLine < 0) 0 else abs(lineIndex - originalLine)
            if (chapterDistance == bestChapterDistance && lineDistance > bestLineDistance) continue
            val tied = best != null && chapterDistance == bestChapterDistance && lineDistance == bestLineDistance
            if (tied && bestExact) continue
            val exact = match(line) ?: continue
            if (tied && !exact) continue
            best = chapterIndex to lineIndex
            bestChapterDistance = chapterDistance
            bestLineDistance = lineDistance
            bestExact = exact
        }
    }
    return best
}

/** [scanned] counts verified roles; [hits] can also include last-good subtitles awaiting refresh. */
data class NativeVoiceSearchResult(
    val hits: List<NativeVoiceHit>,
    val scanned: Int,
    val total: Int,
    val message: String? = null,
    val issue: WikiLookupIssue? = message?.let { WikiLookupIssue.Reason.UNKNOWN }
)

internal fun NativeVoiceLine.hasVoiceContent(): Boolean =
    cnAudio.isNotBlank() || cnText.isNotBlank() || jpAudio.isNotBlank() || jpText.isNotBlank() ||
        enAudio.isNotBlank() || enText.isNotBlank()

private fun NativeVoiceLine.hasSubtitle(): Boolean =
    cnText.isNotBlank() || jpText.isNotBlank() || enText.isNotBlank()

private fun NativeVoiceLine.hasSameSubtitle(other: NativeVoiceLine): Boolean =
    category == other.category && cnText == other.cnText && jpText == other.jpText && enText == other.enText

private fun NativeVoiceLine.subtitleFingerprint(): String? =
    if (hasSubtitle()) copy(cnAudio = "", jpAudio = "", enAudio = "").fingerprint() else null

private fun NativeVoiceLine.fingerprint(): String {
    val encoded = SharedJson.encodeToString(NativeVoiceLine.serializer(), this)
    return MessageDigest.getInstance("SHA-256").digest(encoded.toByteArray(Charsets.UTF_8)).toHexString()
}

/** A single multilingual TXT. Audio-only rows and chapters have nothing to export. */
fun nativeVoiceSubtitles(character: String, sections: List<NativeVoiceSection>): String = buildString {
    val titledSubtitles = sections.filter { section -> section.lines.any { it.hasSubtitle() } }
    if (titledSubtitles.isEmpty()) return@buildString

    appendLine("$character · 语音字幕")
    for (section in titledSubtitles) {
        appendLine()
        appendLine("[${section.title.ifBlank { "未分组" }}]")
        for (line in section.lines) {
            if (!line.hasSubtitle()) continue
            if (line.category.isNotBlank()) appendLine("[${line.category}]")
            if (line.cnText.isNotBlank()) appendLine("中文：${line.cnText}")
            if (line.jpText.isNotBlank()) appendLine("日文：${line.jpText}")
            if (line.enText.isNotBlank()) appendLine("英文：${line.enText}")
        }
    }
}
