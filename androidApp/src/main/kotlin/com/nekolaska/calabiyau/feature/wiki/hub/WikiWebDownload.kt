package com.nekolaska.calabiyau.feature.wiki.hub

import android.content.Context
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI

internal const val MAX_IN_MEMORY_DOWNLOAD_BYTES = 64L * 1024 * 1024

internal fun ensureWikiSaveDirectory(): File {
    return File(AppPrefs.savePath).apply { mkdirs() }
}

internal fun wikiImageDisplayName(url: String): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", true) && !uri.scheme.equals("http", true)) return null
    val name = uri.path?.substringAfterLast('/') ?: return null
    return normalizeWikiDownloadFileName(name)?.take(60)
}

internal fun normalizeWikiDownloadFileName(fileName: String): String? = fileName
    .replace('\\', '/')
    .substringAfterLast('/')
    .replace(Regex("[\\u0000-\\u001F\\u007F]"), "_")
    .trim()
    .takeIf { it.isNotBlank() && it != "." && it != ".." }

internal fun reserveUniqueDownloadFile(directory: File, fileName: String): Pair<File, String>? {
    val safeFileName = normalizeWikiDownloadFileName(fileName)
        ?: "download_${System.currentTimeMillis()}"
    val canonicalDirectory = runCatching {
        if (!directory.exists() && !directory.mkdirs()) return null
        directory.canonicalFile
    }.getOrNull() ?: return null
    val extensionIndex = safeFileName.lastIndexOf('.').takeIf { it > 0 } ?: safeFileName.length
    val stem = safeFileName.substring(0, extensionIndex)
    val extension = safeFileName.substring(extensionIndex)

    repeat(1_000) { index ->
        val candidateName = if (index == 0) safeFileName else "$stem ($index)$extension"
        val candidate = runCatching { File(canonicalDirectory, candidateName).canonicalFile }.getOrNull()
            ?: return@repeat
        if (candidate.parentFile == canonicalDirectory && runCatching { candidate.createNewFile() }.getOrDefault(false)) {
            return candidate to candidateName
        }
    }
    return null
}

// Never interpolate exception messages: they may contain signed URLs or local paths.
internal fun Context.wikiDownloadFailure(error: Exception, image: Boolean = false): String = when (error) {
    is SecurityException -> getString(R.string.web_permission)
    is IllegalArgumentException -> getString(R.string.web_unsupported)
    else -> getString(
        if (image) R.string.web_image_failed else R.string.web_download_failed,
        getString(R.string.wiki_browser_download_hint)
    )
}

internal fun Context.wikiSaveMessage(fileName: String, data: ByteArray): String {
    if (data.isEmpty()) return getString(R.string.web_empty)
    if (data.size.toLong() > MAX_IN_MEMORY_DOWNLOAD_BYTES) return getString(R.string.web_large)
    val saved = try {
        saveWikiDownloadBytes(fileName, data)
    } catch (_: SecurityException) {
        return getString(R.string.web_permission)
    } catch (_: Exception) {
        return getString(R.string.web_save_failed, getString(R.string.wiki_browser_save_hint))
    }
    return if (saved == null) getString(R.string.web_create_failed) else getString(R.string.web_file_saved, saved)
}

private fun saveWikiDownloadBytes(fileName: String, data: ByteArray): String? {
    val [file, safeFileName] = reserveUniqueDownloadFile(ensureWikiSaveDirectory(), fileName) ?: return null
    return try {
        file.outputStream().use { it.write(data) }
        safeFileName
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

internal fun maxBase64EncodedLength(): Long =
    ((MAX_IN_MEMORY_DOWNLOAD_BYTES + 2L) / 3L) * 4L

internal fun decodePercentEncodedDataUrl(
    value: String,
    maxBytes: Long,
    startIndex: Int = 0
): ByteArray? {
    if (maxBytes < 0 || startIndex !in 0..value.length) return null
    val output = ByteArrayOutputStream(minOf(value.length - startIndex, 8192))

    fun writeByte(value: Int): Boolean {
        if (output.size().toLong() >= maxBytes) return false
        output.write(value)
        return true
    }

    var index = startIndex
    while (index < value.length) {
        val char = value[index]
        if (char == '%' && index + 2 < value.length) {
            val high = value[index + 1].digitToIntOrNull(16)
            val low = value[index + 2].digitToIntOrNull(16)
            if (high != null && low != null) {
                if (!writeByte((high shl 4) or low)) return null
                index += 3
                continue
            }
        }

        val codePoint = when {
            char.isHighSurrogate() && index + 1 < value.length && value[index + 1].isLowSurrogate() -> {
                val value = Character.toCodePoint(char, value[index + 1])
                index += 2
                value
            }
            char.isSurrogate() -> {
                index++
                0xFFFD
            }
            else -> {
                index++
                char.code
            }
        }
        val written = when {
            codePoint <= 0x7F -> writeByte(codePoint)
            codePoint <= 0x7FF ->
                writeByte(0xC0 or (codePoint shr 6)) &&
                    writeByte(0x80 or (codePoint and 0x3F))
            codePoint <= 0xFFFF ->
                writeByte(0xE0 or (codePoint shr 12)) &&
                    writeByte(0x80 or ((codePoint shr 6) and 0x3F)) &&
                    writeByte(0x80 or (codePoint and 0x3F))
            else ->
                writeByte(0xF0 or (codePoint shr 18)) &&
                    writeByte(0x80 or ((codePoint shr 12) and 0x3F)) &&
                    writeByte(0x80 or ((codePoint shr 6) and 0x3F)) &&
                    writeByte(0x80 or (codePoint and 0x3F))
        }
        if (!written) return null
    }
    return output.toByteArray()
}
