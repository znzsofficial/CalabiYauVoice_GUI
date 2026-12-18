package com.nekolaska.calabiyau.feature.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import com.nekolaska.calabiyau.R
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

internal fun splitToNineGrid(
    context: Context,
    input: PickedInput,
    outputDir: File,
    format: ExportFormat,
    quality: Int
): List<File> {
    val bitmap = openBitmap(context, input) ?: return emptyList()
    try {
        val baseName = sanitizeFileName(inputDisplayName(context, input)?.substringBeforeLast('.') ?: "grid")
        val image = IntSize(bitmap.width, bitmap.height)
        return ToolOutputBatch().use { batch ->
            repeat(3) { row ->
                repeat(3) { col ->
                    checkToolCancellation()
                    val cell = gridCell(image, row, col)
                    val piece = Bitmap.createBitmap(bitmap, cell.x, cell.y, cell.width, cell.height)
                    try {
                        val target = File(outputDir, "${baseName}_${row + 1}_${col + 1}.${format.extension}")
                        batch.stageBitmap(piece, target, format, quality)
                    } finally {
                        if (piece !== bitmap) piece.recycle()
                    }
                }
            }
            batch.commit()
        }
    } finally {
        bitmap.recycle()
    }
}

internal fun stitchImages(
    context: Context,
    inputs: List<PickedInput>,
    outputDir: File,
    direction: StitchDirection,
    upscaleSmall: Boolean
): File? {
    checkToolCancellation()
    val sizes = inputs.map { readImageSize(context, it) ?: invalidMedia(R.string.media_failed_to_read_image) }
    if (sizes.size < 2) return null

    val targetCross = when (direction) {
        StitchDirection.HORIZONTAL -> {
            val values = sizes.map { it.height }
            if (upscaleSmall) values.maxOrNull() ?: 0 else values.minOrNull() ?: 0
        }
        StitchDirection.VERTICAL -> {
            val values = sizes.map { it.width }
            if (upscaleSmall) values.maxOrNull() ?: 0 else values.minOrNull() ?: 0
        }
    }.coerceAtLeast(1)

    val scaledSizes = sizes.map { bitmap ->
        when (direction) {
            StitchDirection.HORIZONTAL -> {
                val scale = targetCross.toFloat() / bitmap.height.toFloat()
                val targetW = max(1, (bitmap.width * scale).roundToInt())
                val targetH = targetCross
                IntSize(targetW, targetH)
            }
            StitchDirection.VERTICAL -> {
                val scale = targetCross.toFloat() / bitmap.width.toFloat()
                val targetW = targetCross
                val targetH = max(1, (bitmap.height * scale).roundToInt())
                IntSize(targetW, targetH)
            }
        }
    }

    val [outputWidth, outputHeight] = when (direction) {
        StitchDirection.HORIZONTAL -> scaledSizes.sumOf { it.width.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() to targetCross
        StitchDirection.VERTICAL -> targetCross to scaledSizes.sumOf { it.height.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
    requireImageBudget(outputWidth, outputHeight)
    val merged = createBitmap(outputWidth, outputHeight)
    try {
        val canvas = Canvas(merged)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        var cursor = 0f
        inputs.forEachIndexed { index, input ->
            checkToolCancellation()
            val bmp = openBitmap(context, input) ?: invalidMedia(R.string.media_failed_to_read_image)
            val size = scaledSizes[index]
            try {
                when (direction) {
                    StitchDirection.HORIZONTAL -> {
                        canvas.drawBitmap(bmp, null, android.graphics.RectF(cursor, 0f, cursor + size.width, size.height.toFloat()), paint)
                        cursor += size.width
                    }
                    StitchDirection.VERTICAL -> {
                        canvas.drawBitmap(bmp, null, android.graphics.RectF(0f, cursor, size.width.toFloat(), cursor + size.height), paint)
                        cursor += size.height
                    }
                }
            } finally { bmp.recycle() }
        }

        outputDir.mkdirs()
        val target = File(outputDir, "拼图_${if (direction == StitchDirection.HORIZONTAL) "横向" else "纵向"}_${System.currentTimeMillis()}.jpg")
        return writeBitmapToFile(merged, target, ExportFormat.JPG, 94)
    } finally { merged.recycle() }
}

internal fun cropImageWithPreset(
    context: Context,
    input: PickedInput,
    outputDir: File,
    preset: String,
    previewState: CropPreviewState? = null,
    format: ExportFormat,
    quality: Int
): File? {
    val bitmap = openBitmap(context, input) ?: return null
    try {
        val bounds = cropBounds(IntSize(bitmap.width, bitmap.height), preset, previewState)
        val baseName = sanitizeFileName(inputDisplayName(context, input)?.substringBeforeLast('.') ?: "crop")
        val target = File(outputDir, "${baseName}_${preset.replace(':', 'x')}.${format.extension}")
        val cropped = Bitmap.createBitmap(bitmap, bounds.x, bounds.y, bounds.width, bounds.height)
        try {
            return writeBitmapToFile(cropped, target, format, quality)
        } finally {
            if (cropped !== bitmap) cropped.recycle()
        }
    } finally {
        bitmap.recycle()
    }
}
