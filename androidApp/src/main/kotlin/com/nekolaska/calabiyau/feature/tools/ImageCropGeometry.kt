package com.nekolaska.calabiyau.feature.tools

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlin.math.max

internal data class CropPreviewState(
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero,
    val viewportSize: IntSize = IntSize.Zero,
    val imageSize: IntSize = IntSize.Zero
)

internal fun buildCropOverlayRect(viewportSize: IntSize, preset: String): Rect {
    val [ratioW, ratioH] = presetToRatio(preset)
    val maxWidth = viewportSize.width * 0.84f
    val maxHeight = viewportSize.height * 0.72f
    val targetRatio = ratioW / ratioH
    val width: Float
    val height: Float
    if (maxWidth / maxHeight > targetRatio) {
        height = maxHeight
        width = height * targetRatio
    } else {
        width = maxWidth
        height = width / targetRatio
    }
    val left = (viewportSize.width - width) / 2f
    val top = (viewportSize.height - height) / 2f
    return Rect(left, top, left + width, top + height)
}

internal fun calculateBaseDisplaySize(viewportSize: IntSize, imageSize: IntSize): IntSize {
    if (viewportSize == IntSize.Zero || imageSize == IntSize.Zero) return viewportSize
    val viewportRatio = viewportSize.width.toFloat() / viewportSize.height.toFloat()
    val imageRatio = imageSize.width.toFloat() / imageSize.height.toFloat()
    return if (imageRatio > viewportRatio) {
        IntSize(viewportSize.width, (viewportSize.width / imageRatio).toInt().coerceAtLeast(1))
    } else {
        IntSize((viewportSize.height * imageRatio).toInt().coerceAtLeast(1), viewportSize.height)
    }
}

internal fun clampCropOffset(
    offset: Offset,
    scale: Float,
    viewportSize: IntSize,
    imageSize: IntSize,
    cropRect: Rect
): Offset {
    if (viewportSize == IntSize.Zero || imageSize == IntSize.Zero) return offset
    val baseSize = calculateBaseDisplaySize(viewportSize, imageSize)
    val scaledWidth = baseSize.width * scale
    val scaledHeight = baseSize.height * scale
    val horizontalSlack = ((scaledWidth - cropRect.width) / 2f).coerceAtLeast(0f)
    val verticalSlack = ((scaledHeight - cropRect.height) / 2f).coerceAtLeast(0f)
    return Offset(
        x = offset.x.coerceIn(-horizontalSlack, horizontalSlack),
        y = offset.y.coerceIn(-verticalSlack, verticalSlack)
    )
}

internal fun calculateMinScaleToCoverCrop(baseSize: IntSize, cropRect: Rect): Float {
    if (baseSize == IntSize.Zero) return 1f
    val byWidth = if (baseSize.width == 0) 1f else cropRect.width / baseSize.width.toFloat()
    val byHeight = if (baseSize.height == 0) 1f else cropRect.height / baseSize.height.toFloat()
    return max(1f, max(byWidth, byHeight))
}

internal fun presetToRatio(preset: String): Pair<Float, Float> {
    val parts = preset.split(':')
    if (parts.size != 2) return 1f to 1f
    val w = parts[0].toFloatOrNull() ?: return 1f to 1f
    val h = parts[1].toFloatOrNull() ?: return 1f to 1f
    if (!w.isFinite() || !h.isFinite() || w <= 0f || h <= 0f) return 1f to 1f
    return w to h
}


internal data class CropBounds(val x: Int, val y: Int, val width: Int, val height: Int)

internal fun cropBounds(bitmap: IntSize, preset: String, previewState: CropPreviewState?): CropBounds {
    if (previewState != null && previewState.viewportSize != IntSize.Zero && previewState.imageSize != IntSize.Zero) {
        val cropRect = buildCropOverlayRect(previewState.viewportSize, preset)
        val baseSize = calculateBaseDisplaySize(previewState.viewportSize, previewState.imageSize)
        val displayWidth = baseSize.width * previewState.scale
        val displayHeight = baseSize.height * previewState.scale
        if (displayWidth > 0f && displayHeight > 0f) {
            val imageLeft = (previewState.viewportSize.width - displayWidth) / 2f + previewState.offset.x
            val imageTop = (previewState.viewportSize.height - displayHeight) / 2f + previewState.offset.y
            val srcLeft = ((cropRect.left - imageLeft) / displayWidth * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
            val srcTop = ((cropRect.top - imageTop) / displayHeight * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
            val srcRight = ((cropRect.right - imageLeft) / displayWidth * bitmap.width).toInt().coerceIn(srcLeft + 1, bitmap.width)
            val srcBottom = ((cropRect.bottom - imageTop) / displayHeight * bitmap.height).toInt().coerceIn(srcTop + 1, bitmap.height)
            return CropBounds(srcLeft, srcTop, srcRight - srcLeft, srcBottom - srcTop)
        }
    }
    val [ratioW, ratioH] = presetToRatio(preset)
    val srcRatio = bitmap.width.toFloat() / bitmap.height.toFloat()
    val targetRatio = ratioW / ratioH
    val cropWidth: Int
    val cropHeight: Int
    if (srcRatio > targetRatio) {
        cropHeight = bitmap.height
        cropWidth = (cropHeight * targetRatio).toInt().coerceAtLeast(1)
    } else {
        cropWidth = bitmap.width
        cropHeight = (cropWidth / targetRatio).toInt().coerceAtLeast(1)
    }
    val x = max(0, (bitmap.width - cropWidth) / 2)
    val y = max(0, (bitmap.height - cropHeight) / 2)
    return CropBounds(x, y, cropWidth, cropHeight)
}

/** Integer edges partition the original without dropping the rightmost or bottom pixels. */
internal fun gridEdge(length: Int, edge: Int): Int = (length.toLong() * edge / 3).toInt()

internal fun gridCell(image: IntSize, row: Int, column: Int): CropBounds {
    val x = gridEdge(image.width, column)
    val y = gridEdge(image.height, row)
    return CropBounds(x, y, max(1, gridEdge(image.width, column + 1) - x),
        max(1, gridEdge(image.height, row + 1) - y))
}

/** The guide uses the fitted image rectangle, excluding the preview's empty margins. */
internal fun fittedImageRect(viewport: IntSize, image: IntSize): Rect {
    val fitted = calculateBaseDisplaySize(viewport, image)
    val x = (viewport.width - fitted.width) / 2f
    val y = (viewport.height - fitted.height) / 2f
    return Rect(x, y, x + fitted.width, y + fitted.height)
}
