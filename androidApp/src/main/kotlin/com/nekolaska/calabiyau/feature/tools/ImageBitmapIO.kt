package com.nekolaska.calabiyau.feature.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import com.nekolaska.calabiyau.R
import java.io.ByteArrayOutputStream
import java.io.File

internal data class CompressPreviewData(
    val previewBytes: ByteArray,
    val originalSizeBytes: Long?,
    val compressedSizeBytes: Int
)

internal fun openBitmap(context: Context, input: PickedInput): Bitmap? {
    checkToolCancellation()
    val size = readImageSize(context, input) ?: return null
    requireImageBudget(size.width, size.height)
    input.file?.let { return BitmapFactory.decodeFile(it.absolutePath) }
    return input.uri?.let { uri ->
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    }
}

internal fun inputDisplayName(context: Context, input: PickedInput): String? {
    return input.file?.name ?: input.uri?.let(context::queryDisplayName)
}

internal fun copyInputToFile(context: Context, input: PickedInput, target: File) {
    val stream = input.file?.inputStream() ?: input.uri?.let(context.contentResolver::openInputStream)
        ?: mediaError(R.string.media_cannot_read_image)
    stream.use { source -> target.outputStream().use { source.copyToolBytes(it) } }
}

internal fun compressOrConvertImage(
    context: Context,
    input: PickedInput,
    target: File,
    format: ExportFormat,
    quality: Int
): File? {
    val bitmap = openBitmap(context, input) ?: return null
    return try {
        writeBitmapToFile(bitmap, target, format, quality.coerceIn(1, 100))
    } finally {
        bitmap.recycle()
    }
}

private fun resolveCompressFormat(format: ExportFormat): Bitmap.CompressFormat {
    return when (format) {
        ExportFormat.JPG -> Bitmap.CompressFormat.JPEG
        ExportFormat.PNG -> Bitmap.CompressFormat.PNG
        ExportFormat.WEBP -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }
    }
}

internal fun inferImageExtension(context: Context, input: PickedInput, sourceName: String): String {
    val fileExt = input.file?.extension?.lowercase()?.takeIf { it.isNotBlank() }
    if (fileExt != null) return fileExt

    val mimeExt = input.uri?.let { uri ->
        context.contentResolver.getType(uri)
            ?.substringAfter('/')
            ?.substringBefore(';')
            ?.lowercase()
            ?.let { raw ->
                when (raw) {
                    "jpeg" -> "jpg"
                    "heic", "heif", "png", "webp", "bmp", "gif", "jpg" -> raw
                    else -> MimeTypeMap.getSingleton().getExtensionFromMimeType("image/$raw")?.lowercase()
                }
            }
    }
    if (!mimeExt.isNullOrBlank()) return mimeExt

    val nameExt = sourceName.substringAfterLast('.', "").lowercase().takeIf { it.isNotBlank() }
    return nameExt ?: "jpg"
}

internal fun readImageSize(context: Context, input: PickedInput): IntSize? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    when {
        input.file != null -> BitmapFactory.decodeFile(input.file.absolutePath, options)
        input.uri != null -> context.contentResolver.openInputStream(input.uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        else -> return null
    }
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    return IntSize(options.outWidth, options.outHeight)
}


internal fun writeBitmapToFile(bitmap: Bitmap, target: File, format: ExportFormat, quality: Int): File =
    publishEncodedImage(target) { bitmap.encodeImage(format, quality, it) }

internal fun ToolOutputBatch.stageBitmap(bitmap: Bitmap, target: File, format: ExportFormat, quality: Int) {
    stage(target) { temporary ->
        val encoded = temporary.outputStream().use { bitmap.encodeImage(format, quality, it) }
        mediaCheck(encoded, R.string.media_cannot_write_image, target.name)
    }
}

private fun Bitmap.encodeImage(format: ExportFormat, quality: Int, out: java.io.OutputStream): Boolean {
    checkToolCancellation()
    val output = if (format == ExportFormat.JPG && hasAlpha()) withWhiteBackground() else this
    return try {
        output.compress(resolveCompressFormat(format), quality.coerceIn(1, 100), out)
    } finally {
        if (output !== this) output.recycle()
    }
}

private fun Bitmap.withWhiteBackground(): Bitmap {
    val out = createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(android.graphics.Color.WHITE)
    canvas.drawBitmap(this, 0f, 0f, null)
    return out
}

internal fun buildCompressPreviewData(
    context: Context,
    input: PickedInput,
    format: ExportFormat,
    quality: Float
): CompressPreviewData? {
    val bitmap = openBitmap(context, input) ?: return null
    try {
        val output = ByteArrayOutputStream()
        mediaCheck(bitmap.encodeImage(format, (quality * 100).toInt(), output), R.string.media_image_processing_failed)
        val previewBytes = output.toByteArray()
        output.close()
        val originalSize = when {
            input.file != null -> input.file.length().takeIf { it > 0 }
            input.uri != null -> runCatching {
                context.contentResolver.openAssetFileDescriptor(input.uri, "r")?.use { fd ->
                    fd.length.takeIf { it > 0 }
                }
            }.getOrNull()
            else -> null
        }
        return CompressPreviewData(
            previewBytes = previewBytes,
            originalSizeBytes = originalSize,
            compressedSizeBytes = previewBytes.size
        )
    } finally { bitmap.recycle() }
}
