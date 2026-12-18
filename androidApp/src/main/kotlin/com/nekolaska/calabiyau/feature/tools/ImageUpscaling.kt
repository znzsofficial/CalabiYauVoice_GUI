package com.nekolaska.calabiyau.feature.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.nekolaska.calabiyau.R
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class UpscalePreviewData(
    val previewBytes: ByteArray,
    val outputWidth: Int,
    val outputHeight: Int
)

internal const val MinUpscaleFactor = 1.25f
internal const val MaxUpscaleFactor = 4f
private const val MaxUpscalePreviewOutputSide = 1400

internal fun upscaleImage(
    context: Context,
    input: PickedInput,
    target: File,
    factor: Float,
    algorithm: UpscaleAlgorithm,
    hardEdgeMix: Float,
    sharpenAmount: Float
): File? {
    val source = openBitmap(context, input) ?: return null
    var scaled: Bitmap? = null
    return try {
        requireImageBudget(upscaleTargetSize(source.width, factor), upscaleTargetSize(source.height, factor))
        scaled = upscaleBitmap(source, factor, algorithm, hardEdgeMix, sharpenAmount)
        writeBitmapToFile(scaled, target, ExportFormat.PNG, 100)
    } finally {
        scaled?.takeIf { it !== source }?.recycle()
        source.recycle()
    }
}

internal fun buildUpscalePreviewData(
    context: Context,
    input: PickedInput,
    factor: Float,
    algorithm: UpscaleAlgorithm,
    hardEdgeMix: Float,
    sharpenAmount: Float
): UpscalePreviewData? {
    val source = openBitmap(context, input) ?: return null
    var previewSource = source
    var output: Bitmap? = null
    try {
    val safeFactor = factor.coerceIn(MinUpscaleFactor, MaxUpscaleFactor)
    val maxPreviewSide = max(1, (MaxUpscalePreviewOutputSide / safeFactor).roundToInt())
    val sourceMaxSide = max(source.width, source.height)
    previewSource = if (sourceMaxSide > maxPreviewSide) {
        val scale = maxPreviewSide.toFloat() / sourceMaxSide.toFloat()
        source.scale(max(1, (source.width * scale).roundToInt()), max(1, (source.height * scale).roundToInt()))
    } else source
    output = upscaleBitmap(previewSource, safeFactor, algorithm, hardEdgeMix, sharpenAmount)
    val bytes = ByteArrayOutputStream().use { stream ->
        mediaCheck(output.compress(Bitmap.CompressFormat.PNG, 100, stream), R.string.media_image_processing_failed)
        stream.toByteArray()
    }
    val outputWidth = upscaleTargetSize(source.width, factor)
    val outputHeight = upscaleTargetSize(source.height, factor)
    return UpscalePreviewData(bytes, outputWidth, outputHeight)
    } finally {
        output?.takeIf { it !== source && it !== previewSource }?.recycle()
        if (previewSource !== source) previewSource.recycle()
        source.recycle()
    }
}

private fun upscaleBitmap(
    source: Bitmap,
    factor: Float,
    algorithm: UpscaleAlgorithm,
    hardEdgeMix: Float,
    sharpenAmount: Float
): Bitmap {
    val safeFactor = factor.coerceIn(MinUpscaleFactor, MaxUpscaleFactor)
    val targetWidth = upscaleTargetSize(source.width, safeFactor)
    val targetHeight = upscaleTargetSize(source.height, safeFactor)
    requireImageBudget(targetWidth, targetHeight)
    checkToolCancellation()
    val scaled = scaleBitmap(source, targetWidth, targetHeight, algorithm)
    var mixed = scaled
    var output: Bitmap? = null
    try {
        mixed = if (hardEdgeMix > 0f) blendWithHardEdge(source, scaled, safeFactor, hardEdgeMix) else scaled
        checkToolCancellation()
        output = if (sharpenAmount > 0f) sharpenBitmap(mixed, sharpenAmount) else mixed
        return output
    } finally {
        if (mixed !== output && mixed !== source) mixed.recycle()
        if (scaled !== output && scaled !== mixed && scaled !== source) scaled.recycle()
    }
}

private fun scaleBitmap(source: Bitmap, targetWidth: Int, targetHeight: Int, algorithm: UpscaleAlgorithm): Bitmap {
    return when (algorithm) {
        UpscaleAlgorithm.NEAREST -> gpuScaleBitmap(source, targetWidth, targetHeight, filter = false)
            ?: source.scale(targetWidth.coerceAtLeast(1), targetHeight.coerceAtLeast(1), filter = false)
        UpscaleAlgorithm.FILTERED -> gpuScaleBitmap(source, targetWidth, targetHeight, filter = true)
            ?: fastFilteredScale(source, targetWidth, targetHeight)
        UpscaleAlgorithm.BICUBIC -> bicubicScale(source, targetWidth, targetHeight)
        UpscaleAlgorithm.LANCZOS3 -> lanczosScale(source, targetWidth, targetHeight)
        UpscaleAlgorithm.STEPPED -> steppedFilteredScale(source, targetWidth, targetHeight)
    }
}

private fun upscaleTargetSize(size: Int, factor: Float): Int = max(1, (size * factor.coerceIn(MinUpscaleFactor, MaxUpscaleFactor)).roundToInt())

internal fun upscaleFactorLabel(factor: Float): String {
    val rounded = (factor.coerceIn(MinUpscaleFactor, MaxUpscaleFactor) * 10f).roundToInt() / 10f
    val text = if (rounded % 1f == 0f) rounded.roundToInt().toString() else "%.1f".format(rounded)
    return "${text}×"
}

private fun fastFilteredScale(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
    val out = createBitmap(targetWidth.coerceAtLeast(1), targetHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    canvas.drawBitmap(source, null, android.graphics.Rect(0, 0, out.width, out.height), paint)
    return out
}

private fun gpuScaleBitmap(source: Bitmap, targetWidth: Int, targetHeight: Int, filter: Boolean): Bitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val outWidth = targetWidth.coerceAtLeast(1)
    val outHeight = targetHeight.coerceAtLeast(1)
    return runCatching {
        ImageReader.newInstance(outWidth, outHeight, PixelFormat.RGBA_8888, 1).use { reader ->
            val renderer = HardwareRenderer()
            val renderNode = RenderNode("image-upscale")
            renderNode.setPosition(0, 0, outWidth, outHeight)
            val canvas = renderNode.beginRecording(outWidth, outHeight)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                isFilterBitmap = filter
            }
            canvas.drawBitmap(source, null, android.graphics.Rect(0, 0, outWidth, outHeight), paint)
            renderNode.endRecording()
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(renderNode)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            renderer.destroy()
            reader.acquireNextImage()?.use { image ->
                val plane = image.planes.firstOrNull() ?: return@use null
                val buffer = plane.buffer
                val rowStride = plane.rowStride
                val pixelStride = plane.pixelStride
                val rowBytes = outWidth * 4
                val pixels = ByteArray(rowBytes * outHeight)
                for (y in 0 until outHeight) {
                    buffer.position(y * rowStride)
                    if (pixelStride == 4) {
                        buffer.get(pixels, y * rowBytes, rowBytes)
                    } else {
                        copyPixelsWithStride(buffer, pixels, y * rowBytes, outWidth, pixelStride)
                    }
                }
                val output = createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
                output.copyPixelsFromBuffer(ByteBuffer.wrap(pixels))
                output
            }
        }
    }.getOrNull()
}

private fun copyPixelsWithStride(buffer: ByteBuffer, output: ByteArray, outputOffset: Int, width: Int, pixelStride: Int) {
    for (x in 0 until width) {
        val sourceOffset = buffer.position() + x * pixelStride
        val targetOffset = outputOffset + x * 4
        output[targetOffset] = buffer.get(sourceOffset)
        output[targetOffset + 1] = buffer.get(sourceOffset + 1)
        output[targetOffset + 2] = buffer.get(sourceOffset + 2)
        output[targetOffset + 3] = buffer.get(sourceOffset + 3)
    }
}

private fun steppedFilteredScale(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
    var current = source
    var currentWidth = source.width
    var currentHeight = source.height
    val finalWidth = targetWidth.coerceAtLeast(1)
    val finalHeight = targetHeight.coerceAtLeast(1)

    while (currentWidth * 2 < finalWidth || currentHeight * 2 < finalHeight) {
        currentWidth = min(finalWidth, currentWidth * 2)
        currentHeight = min(finalHeight, currentHeight * 2)
        val next = fastFilteredScale(current, currentWidth, currentHeight)
        if (current !== source && !current.isRecycled) current.recycle()
        current = next
    }

    if (currentWidth == finalWidth && currentHeight == finalHeight && current !== source) return current
    val out = fastFilteredScale(current, finalWidth, finalHeight)
    if (current !== source && !current.isRecycled) current.recycle()
    return out
}

private fun bicubicScale(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
    val srcWidth = source.width
    val srcHeight = source.height
    val outWidth = targetWidth.coerceAtLeast(1)
    val outHeight = targetHeight.coerceAtLeast(1)
    val srcPixels = IntArray(srcWidth * srcHeight)
    val outPixels = IntArray(outWidth * outHeight)
    source.getPixels(srcPixels, 0, srcWidth, 0, 0, srcWidth, srcHeight)

    fun pixel(x: Int, y: Int): Int {
        val safeX = x.coerceIn(0, srcWidth - 1)
        val safeY = y.coerceIn(0, srcHeight - 1)
        return srcPixels[safeY * srcWidth + safeX]
    }

    for (y in 0 until outHeight) {
        checkToolCancellation()
        val srcY = (y + 0.5f) * srcHeight / outHeight - 0.5f
        val yBase = floor(srcY).toInt()
        val yT = srcY - yBase
        for (x in 0 until outWidth) {
            val srcX = (x + 0.5f) * srcWidth / outWidth - 0.5f
            val xBase = floor(srcX).toInt()
            val xT = srcX - xBase

            val samplesA = FloatArray(4)
            val samplesR = FloatArray(4)
            val samplesG = FloatArray(4)
            val samplesB = FloatArray(4)
            for (row in -1..2) {
                val a = FloatArray(4)
                val r = FloatArray(4)
                val g = FloatArray(4)
                val b = FloatArray(4)
                for (col in -1..2) {
                    val color = pixel(xBase + col, yBase + row)
                    val index = col + 1
                    a[index] = android.graphics.Color.alpha(color).toFloat()
                    r[index] = android.graphics.Color.red(color).toFloat()
                    g[index] = android.graphics.Color.green(color).toFloat()
                    b[index] = android.graphics.Color.blue(color).toFloat()
                }
                val rowIndex = row + 1
                samplesA[rowIndex] = cubicInterpolate(a[0], a[1], a[2], a[3], xT)
                samplesR[rowIndex] = cubicInterpolate(r[0], r[1], r[2], r[3], xT)
                samplesG[rowIndex] = cubicInterpolate(g[0], g[1], g[2], g[3], xT)
                samplesB[rowIndex] = cubicInterpolate(b[0], b[1], b[2], b[3], xT)
            }

            outPixels[y * outWidth + x] = android.graphics.Color.argb(
                cubicInterpolate(samplesA[0], samplesA[1], samplesA[2], samplesA[3], yT).roundToInt().coerceIn(0, 255),
                cubicInterpolate(samplesR[0], samplesR[1], samplesR[2], samplesR[3], yT).roundToInt().coerceIn(0, 255),
                cubicInterpolate(samplesG[0], samplesG[1], samplesG[2], samplesG[3], yT).roundToInt().coerceIn(0, 255),
                cubicInterpolate(samplesB[0], samplesB[1], samplesB[2], samplesB[3], yT).roundToInt().coerceIn(0, 255)
            )
        }
    }

    return Bitmap.createBitmap(outPixels, outWidth, outHeight, Bitmap.Config.ARGB_8888)
}

private fun lanczosScale(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
    val srcWidth = source.width
    val srcHeight = source.height
    val outWidth = targetWidth.coerceAtLeast(1)
    val outHeight = targetHeight.coerceAtLeast(1)
    val srcPixels = IntArray(srcWidth * srcHeight)
    val outPixels = IntArray(outWidth * outHeight)
    source.getPixels(srcPixels, 0, srcWidth, 0, 0, srcWidth, srcHeight)

    fun pixel(x: Int, y: Int): Int {
        val safeX = x.coerceIn(0, srcWidth - 1)
        val safeY = y.coerceIn(0, srcHeight - 1)
        return srcPixels[safeY * srcWidth + safeX]
    }

    val radius = 3
    for (y in 0 until outHeight) {
        checkToolCancellation()
        val srcY = (y + 0.5f) * srcHeight / outHeight - 0.5f
        val yStart = floor(srcY).toInt() - radius + 1
        for (x in 0 until outWidth) {
            val srcX = (x + 0.5f) * srcWidth / outWidth - 0.5f
            val xStart = floor(srcX).toInt() - radius + 1
            var weightSum = 0f
            var a = 0f
            var r = 0f
            var g = 0f
            var b = 0f

            for (sampleY in yStart until yStart + radius * 2) {
                val wy = lanczosWeight(srcY - sampleY, radius)
                if (wy == 0f) continue
                for (sampleX in xStart until xStart + radius * 2) {
                    val wx = lanczosWeight(srcX - sampleX, radius)
                    val weight = wx * wy
                    if (weight == 0f) continue
                    val color = pixel(sampleX, sampleY)
                    weightSum += weight
                    a += android.graphics.Color.alpha(color) * weight
                    r += android.graphics.Color.red(color) * weight
                    g += android.graphics.Color.green(color) * weight
                    b += android.graphics.Color.blue(color) * weight
                }
            }

            val normalized = if (weightSum == 0f) 1f else weightSum
            outPixels[y * outWidth + x] = android.graphics.Color.argb(
                (a / normalized).roundToInt().coerceIn(0, 255),
                (r / normalized).roundToInt().coerceIn(0, 255),
                (g / normalized).roundToInt().coerceIn(0, 255),
                (b / normalized).roundToInt().coerceIn(0, 255)
            )
        }
    }

    return Bitmap.createBitmap(outPixels, outWidth, outHeight, Bitmap.Config.ARGB_8888)
}

private fun lanczosWeight(distance: Float, radius: Int): Float {
    val x = abs(distance)
    if (x < 1e-4f) return 1f
    if (x >= radius) return 0f
    return sinc(x) * sinc(x / radius)
}

private fun sinc(x: Float): Float {
    val value = Math.PI.toFloat() * x
    return sin(value) / value
}

private fun cubicInterpolate(v0: Float, v1: Float, v2: Float, v3: Float, t: Float): Float {
    val a0 = -0.5f * v0 + 1.5f * v1 - 1.5f * v2 + 0.5f * v3
    val a1 = v0 - 2.5f * v1 + 2f * v2 - 0.5f * v3
    val a2 = -0.5f * v0 + 0.5f * v2
    return ((a0 * t + a1) * t + a2) * t + v1
}

private fun blendWithHardEdge(source: Bitmap, base: Bitmap, factor: Float, amount: Float): Bitmap {
    val width = base.width
    val height = base.height
    val hard = source.scale(width, height, filter = false)
    try {
    val hardPixels = IntArray(width * height)
    val basePixels = IntArray(width * height)
    val output = IntArray(width * height)
    hard.getPixels(hardPixels, 0, width, 0, 0, width, height)
    base.getPixels(basePixels, 0, width, 0, 0, width, height)
    basePixels.copyInto(output)

    val yBuffer = FloatArray(width * height)
    val aBuffer = IntArray(width * height)
    hardPixels.forEachIndexed { index, color ->
        val r = android.graphics.Color.red(color)
        val g = android.graphics.Color.green(color)
        val b = android.graphics.Color.blue(color)
        yBuffer[index] = 0.299f * r + 0.587f * g + 0.114f * b
        aBuffer[index] = android.graphics.Color.alpha(color)
    }

    val directions = arrayOf(
        1 to -1,
        1 to 0,
        1 to 1,
        0 to 1,
        -1 to 1,
        -1 to 0,
        -1 to -1,
        0 to -1
    )
    val baseThreshold = 12f
    val safeFactor = max(2, factor.roundToInt())
    val safeAmount = amount.coerceIn(0f, 1f)

    for (y in 0 until height) {
        checkToolCancellation()
        for (x in 0 until width) {
            if (x % safeFactor != 0 || y % safeFactor != 0) continue
            val index = y * width + x
            val adaptiveThreshold = baseThreshold + localStdDev(yBuffer, x, y, width, height, radius = 1) * 0.4f
            directions.forEach { [dx, dy] ->
                val nx = x + dx * safeFactor
                val ny = y + dy * safeFactor
                if (nx !in 0 until width || ny !in 0 until height) return@forEach
                val neighborIndex = ny * width + nx
                val yDiff = abs(yBuffer[index] - yBuffer[neighborIndex])
                val aDiff = abs(aBuffer[index] - aBuffer[neighborIndex]).toFloat()
                val diff = max(yDiff, aDiff * 0.6f)
                if (diff <= adaptiveThreshold) return@forEach
                val c1 = hardPixels[index]
                val c2 = hardPixels[neighborIndex]
                for (step in 1 until safeFactor) {
                    val t = step.toFloat() / safeFactor.toFloat()
                    val px = x + dx * step
                    val py = y + dy * step
                    if (px in 0 until width && py in 0 until height) {
                        val outIndex = py * width + px
                        val edgeColor = mixColor(c1, c2, t * 0.45f)
                        output[outIndex] = mixColor(basePixels[outIndex], edgeColor, safeAmount)
                    }
                }
            }
        }
    }

    val result = createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try { result.setPixels(output, 0, width, 0, 0, width, height) }
    catch (e: Throwable) { result.recycle(); throw e }
    return result
    } finally { if (hard !== source) hard.recycle() }
}

private fun localStdDev(
    buffer: FloatArray,
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    radius: Int
): Float {
    var sum = 0f
    var sumSq = 0f
    var count = 0
    for (ky in -radius..radius) {
        for (kx in -radius..radius) {
            val px = x + kx
            val py = y + ky
            if (px in 0 until width && py in 0 until height) {
                val value = buffer[py * width + px]
                sum += value
                sumSq += value * value
                count++
            }
        }
    }
    if (count == 0) return 0f
    val mean = sum / count
    val variance = sumSq / count - mean * mean
    return kotlin.math.sqrt(max(0f, variance))
}

private fun mixColor(c1: Int, c2: Int, t: Float): Int {
    val safeT = t.coerceIn(0f, 1f)
    fun channel(extract: (Int) -> Int): Int {
        return (extract(c1) * (1f - safeT) + extract(c2) * safeT).roundToInt().coerceIn(0, 255)
    }
    return android.graphics.Color.argb(
        channel(android.graphics.Color::alpha),
        channel(android.graphics.Color::red),
        channel(android.graphics.Color::green),
        channel(android.graphics.Color::blue)
    )
}

private fun sharpenBitmap(source: Bitmap, amount: Float): Bitmap {
    val width = source.width
    val height = source.height
    val srcPixels = IntArray(width * height)
    val outPixels = IntArray(width * height)
    source.getPixels(srcPixels, 0, width, 0, 0, width, height)
    val safeAmount = amount.coerceIn(0f, 1f)
    for (y in 0 until height) {
        checkToolCancellation()
        for (x in 0 until width) {
            val center = srcPixels[y * width + x]
            if (x == 0 || y == 0 || x == width - 1 || y == height - 1) {
                outPixels[y * width + x] = center
                continue
            }
            val left = srcPixels[y * width + x - 1]
            val right = srcPixels[y * width + x + 1]
            val top = srcPixels[(y - 1) * width + x]
            val bottom = srcPixels[(y + 1) * width + x]
            fun channel(extract: (Int) -> Int): Int {
                val sharp = extract(center) * 5 - extract(left) - extract(right) - extract(top) - extract(bottom)
                val mixed = extract(center) * (1f - safeAmount) + sharp * safeAmount
                return mixed.roundToInt().coerceIn(0, 255)
            }
            outPixels[y * width + x] = android.graphics.Color.argb(
                android.graphics.Color.alpha(center),
                channel(android.graphics.Color::red),
                channel(android.graphics.Color::green),
                channel(android.graphics.Color::blue)
            )
        }
    }
    val out = createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try { out.setPixels(outPixels, 0, width, 0, 0, width, height) }
    catch (e: Throwable) { out.recycle(); throw e }
    return out
}
