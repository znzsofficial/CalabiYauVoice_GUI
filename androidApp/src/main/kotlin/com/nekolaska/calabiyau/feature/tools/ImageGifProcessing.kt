package com.nekolaska.calabiyau.feature.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.media.gif.AnimatedGifEncoder
import com.nekolaska.calabiyau.core.media.gif.GifDecoder
import com.nekolaska.calabiyau.core.media.gif.StandardGifDecoder
import java.io.File
import kotlin.math.max
import kotlin.math.min

private object DefaultGifBitmapProvider : GifDecoder.BitmapProvider {
    override fun obtain(width: Int, height: Int, config: Bitmap.Config): Bitmap =
        createBitmap(width, height, config)

    override fun release(bitmap: Bitmap) {
        if (!bitmap.isRecycled) bitmap.recycle()
    }

    override fun obtainByteArray(size: Int): ByteArray = ByteArray(size)

    override fun release(bytes: ByteArray) = Unit

    override fun obtainIntArray(size: Int): IntArray = IntArray(size)

    override fun release(array: IntArray) = Unit
}


private fun readBytesFromInput(context: Context, input: PickedInput): ByteArray? {
    val limit = StandardGifDecoder.inputByteBudget()
    mediaRequire((input.file?.length() ?: 0L) <= limit, R.string.media_gif_is_too_large)
    val stream = input.file?.inputStream() ?: input.uri?.let(context.contentResolver::openInputStream) ?: return null
    return stream.use { source -> java.io.ByteArrayOutputStream().also { source.copyToolBytes(it, limit) }.toByteArray() }
}

internal data class GifComposeResult(
    val file: File,
    val writtenFrames: Int,
    val skippedFrames: Int
)

internal fun composeGifFromImages(
    context: Context,
    inputs: List<PickedInput>,
    outputDir: File,
    fps: Int,
    loopCount: Int,
    quantizeSample: Int,
    ditherEnabled: Boolean,
    scaleMode: GifComposeScaleMode
): GifComposeResult? {
    if (inputs.isEmpty()) return null
    outputDir.mkdirs()
    val target = buildUniqueFile(outputDir, "gif_compose_${System.currentTimeMillis()}", "gif")
    val encoder = AnimatedGifEncoder(::checkToolCancellation)
    return encoder.use { encoder ->
        var writtenFrames = 0
        var skippedFrames = 0
        val published = publishToolOutput(target) { temporary ->
            val firstBitmap = openBitmap(context, inputs.first()) ?: mediaError(R.string.media_cannot_read_first_frame)
            try {
                val baseWidth = firstBitmap.width.coerceAtLeast(1)
                val baseHeight = firstBitmap.height.coerceAtLeast(1)
                encoder.setSize(baseWidth, baseHeight)
                val started = encoder.start(temporary.absolutePath)
                if (!started) mediaError(R.string.media_cannot_start_gif_encoder)
                encoder.setFrameRate(fps.coerceIn(1, 60).toFloat())
                encoder.setRepeat(loopCount.coerceAtLeast(0))
                encoder.setQuality(quantizeSample.coerceIn(1, 30))

                fun writeFrame(bitmap: Bitmap) {
                    checkToolCancellation()
                    val normalized = normalizeGifFrame(bitmap, baseWidth, baseHeight, scaleMode)
                    var prepared = normalized
                    try {
                        prepared = if (ditherEnabled) applyOrderedDither(normalized) else normalized
                        val framePixels = IntArray(prepared.width * prepared.height)
                        prepared.getPixels(framePixels, 0, prepared.width, 0, 0, prepared.width, prepared.height)
                        val ok = encoder.addFrame(framePixels, prepared.width, prepared.height)
                        if (!ok) mediaError(R.string.media_cannot_write_frame)
                        writtenFrames++
                    } finally {
                        if (prepared !== normalized && !prepared.isRecycled) prepared.recycle()
                        if (normalized !== bitmap && !normalized.isRecycled) normalized.recycle()
                    }
                }

                try {
                    writeFrame(firstBitmap)
                } finally {
                    if (!firstBitmap.isRecycled) firstBitmap.recycle()
                }

                inputs.drop(1).forEach { input ->
                    val bitmap = openBitmap(context, input)
                    if (bitmap == null) {
                        skippedFrames++
                        return@forEach
                    }
                    try {
                        writeFrame(bitmap)
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }

                if (writtenFrames <= 0) mediaError(R.string.media_no_frames_written)
                if (!encoder.finish()) mediaError(R.string.media_cannot_finish_writing_gif)
            } finally {
                if (!firstBitmap.isRecycled) firstBitmap.recycle()
                encoder.close()
            }
        }
        GifComposeResult(published, writtenFrames, skippedFrames)
    }
}

private fun applyOrderedDither(source: Bitmap): Bitmap {
    val width = source.width
    val height = source.height
    val matrix = arrayOf(
        intArrayOf(0, 8, 2, 10),
        intArrayOf(12, 4, 14, 6),
        intArrayOf(3, 11, 1, 9),
        intArrayOf(15, 7, 13, 5)
    )
    val srcPixels = IntArray(width * height)
    val outPixels = IntArray(width * height)
    source.getPixels(srcPixels, 0, width, 0, 0, width, height)
    for (y in 0 until height) {
        checkToolCancellation()
        for (x in 0 until width) {
            val index = y * width + x
            val color = srcPixels[index]
            val r = android.graphics.Color.red(color)
            val g = android.graphics.Color.green(color)
            val b = android.graphics.Color.blue(color)
            val a = android.graphics.Color.alpha(color)
            val threshold = matrix[y and 3][x and 3] - 8
            val nr = (r + threshold * 2).coerceIn(0, 255)
            val ng = (g + threshold * 2).coerceIn(0, 255)
            val nb = (b + threshold * 2).coerceIn(0, 255)
            outPixels[index] = android.graphics.Color.argb(a, nr, ng, nb)
        }
    }
    val out = createBitmap(width, height)
    try {
        out.setPixels(outPixels, 0, width, 0, 0, width, height)
    } catch (e: Throwable) { out.recycle(); throw e }
    return out
}

private fun normalizeGifFrame(
    source: Bitmap,
    targetWidth: Int,
    targetHeight: Int,
    mode: GifComposeScaleMode
): Bitmap {
    if (source.width == targetWidth && source.height == targetHeight) return source
    checkToolCancellation()
    requireImageBudget(targetWidth, targetHeight)
    val out = createBitmap(targetWidth, targetHeight)
    try {
        val canvas = Canvas(out)
        val scaleX = targetWidth.toFloat() / source.width
        val scaleY = targetHeight.toFloat() / source.height
        val scale = if (mode == GifComposeScaleMode.CENTER_CROP) max(scaleX, scaleY) else min(scaleX, scaleY)
        val drawW = if (mode == GifComposeScaleMode.STRETCH) targetWidth.toFloat() else source.width * scale
        val drawH = if (mode == GifComposeScaleMode.STRETCH) targetHeight.toFloat() else source.height * scale
        if (mode == GifComposeScaleMode.FIT_LETTERBOX) canvas.drawColor(android.graphics.Color.BLACK)
        val left = (targetWidth - drawW) / 2f
        val top = (targetHeight - drawH) / 2f
        // Canvas clips to the target: no huge intermediate bitmap for extreme aspect ratios.
        canvas.drawBitmap(source, null, android.graphics.RectF(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    } catch (e: Throwable) { out.recycle(); throw e }
}

internal fun decomposeGifToFrames(
    context: Context,
    input: PickedInput,
    outputDir: File,
    format: ExportFormat,
    quality: Int
): List<File> {
    checkToolCancellation()
    readImageSize(context, input)?.let { requireImageBudget(it.width, it.height) }
    val bytes = readBytesFromInput(context, input) ?: return emptyList()
    val decoder = StandardGifDecoder(DefaultGifBitmapProvider)
    try {
        val status = decoder.read(bytes)
        mediaCheck(status == GifDecoder.STATUS_OK, R.string.media_invalid_or_incomplete_gif)
        val frameCount = decoder.frameCount
        if (frameCount <= 0) return emptyList()

        val baseName = sanitizeFileName(
            inputDisplayName(context, input)?.substringBeforeLast('.') ?: "gif"
        )
        val frameDir = File(outputDir, "${baseName}_frames_${System.currentTimeMillis()}")
        val createdDirectory = frameDir.mkdir()
        try {
            return ToolOutputBatch().use { batch ->
                for (index in 0 until frameCount) {
                    checkToolCancellation()
                    decoder.advance()
                    val frame = decoder.nextFrame ?: mediaError(R.string.media_cannot_read_gif_frame)
                    try {
                        mediaCheck(decoder.status == GifDecoder.STATUS_OK, R.string.media_incomplete_gif_frame)
                        val file = File(frameDir, "${baseName}_${(index + 1).toString().padStart(3, '0')}.${format.extension}")
                        batch.stageBitmap(frame, file, format, quality)
                    } finally {
                        frame.recycle()
                    }
                }
                batch.commit()
            }
        } finally {
            // File.delete removes only an empty directory owned by this attempt.
            if (createdDirectory) frameDir.deleteTempQuietly()
        }
    } finally { decoder.clear() }
}
