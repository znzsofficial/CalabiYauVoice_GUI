package com.nekolaska.calabiyau.feature.tools

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.nekolaska.calabiyau.R

internal enum class ExportFormat(val label: String, val extension: String) {
    JPG("JPG", "jpg"),
    PNG("PNG", "png"),
    WEBP("WEBP", "webp")
}

internal enum class ImagePreviewMode {
    COMPRESS,
    NINE_GRID,
    CROP
}

internal enum class StitchDirection(val label: Int) {
    HORIZONTAL(R.string.media_horizontal),
    VERTICAL(R.string.media_vertical)
}

internal enum class GifComposeScaleMode(val label: Int) {
    STRETCH(R.string.media_stretch),
    FIT_LETTERBOX(R.string.media_fit_with_bars),
    CENTER_CROP(R.string.media_fill_and_crop)
}

internal enum class UpscaleAlgorithm(val label: Int, val description: Int) {
    NEAREST(R.string.media_nearest, R.string.media_keeps_edges_sharp_for_pixel_art_and),
    FILTERED(R.string.media_bilinear, R.string.media_smooth_scaling_for_photos_and_everyday_images),
    BICUBIC(R.string.media_bicubic, R.string.media_slower_scaling_with_natural_details_and_gradients),
    LANCZOS3(R.string.media_lanczos3, R.string.media_sharper_details_with_a_risk_of_slight),
    STEPPED(R.string.media_multi_step, R.string.media_scales_gradually_for_smoother_edges_takes_longer)
}

internal class ImagePreviewSheetState(
    val mode: ImagePreviewMode,
    val items: List<PickedInput>,
    val initialIndex: Int = 0,
    val cropPreset: String = "1:1",
    val cropPreviewStates: MutableMap<Int, CropPreviewState> = mutableStateMapOf()
)

internal class ImageSelection(inputs: List<PickedInput>) {
    val items = inputs.toList()
}

internal class ImageEditSession(saved: Map<String, Any?> = emptyMap()) {
    var imageQuality by mutableFloatStateOf(saved["imageQuality"] as? Float ?: 0.82f)
    var exportFormat by mutableStateOf(saved["exportFormat"] as? ExportFormat ?: ExportFormat.JPG)
    var cropPreset by mutableStateOf(saved["cropPreset"] as? String ?: "1:1")
    var cropRatioWText by mutableStateOf(saved["cropRatioWText"] as? String ?: "1")
    var cropRatioHText by mutableStateOf(saved["cropRatioHText"] as? String ?: "1")
    var stitchDirection by mutableStateOf(saved["stitchDirection"] as? StitchDirection ?: StitchDirection.HORIZONTAL)
    var stitchUpscaleSmall by mutableStateOf(saved["stitchUpscaleSmall"] as? Boolean ?: false)
    var gifFps by mutableIntStateOf(saved["gifFps"] as? Int ?: 10)
    var gifLoopCount by mutableIntStateOf(saved["gifLoopCount"] as? Int ?: 0)
    var gifQuantizeSample by mutableIntStateOf(saved["gifQuantizeSample"] as? Int ?: 10)
    var gifDitherEnabled by mutableStateOf(saved["gifDitherEnabled"] as? Boolean ?: false)
    var gifComposeScaleMode by mutableStateOf(saved["gifComposeScaleMode"] as? GifComposeScaleMode ?: GifComposeScaleMode.FIT_LETTERBOX)
    var upscaleFactor by mutableFloatStateOf(saved["upscaleFactor"] as? Float ?: 2f)
    var upscaleAlgorithm by mutableStateOf(saved["upscaleAlgorithm"] as? UpscaleAlgorithm ?: UpscaleAlgorithm.FILTERED)
    var upscaleHardEdgeMix by mutableFloatStateOf(saved["upscaleHardEdgeMix"] as? Float ?: 0.25f)
    var upscaleSharpenAmount by mutableFloatStateOf(saved["upscaleSharpenAmount"] as? Float ?: 0.25f)
    var batchConvertFormat by mutableStateOf(saved["batchConvertFormat"] as? ExportFormat ?: ExportFormat.WEBP)
    var batchConvertQuality by mutableFloatStateOf(saved["batchConvertQuality"] as? Float ?: 0.9f)

    // Only small option values survive recreation. File handles, gestures and running jobs do not.
    fun savedOptions(): Map<String, Any> = mapOf(
        "imageQuality" to imageQuality,
        "exportFormat" to exportFormat,
        "cropPreset" to cropPreset,
        "cropRatioWText" to cropRatioWText,
        "cropRatioHText" to cropRatioHText,
        "stitchDirection" to stitchDirection,
        "stitchUpscaleSmall" to stitchUpscaleSmall,
        "gifFps" to gifFps,
        "gifLoopCount" to gifLoopCount,
        "gifQuantizeSample" to gifQuantizeSample,
        "gifDitherEnabled" to gifDitherEnabled,
        "gifComposeScaleMode" to gifComposeScaleMode,
        "upscaleFactor" to upscaleFactor,
        "upscaleAlgorithm" to upscaleAlgorithm,
        "upscaleHardEdgeMix" to upscaleHardEdgeMix,
        "upscaleSharpenAmount" to upscaleSharpenAmount,
        "batchConvertFormat" to batchConvertFormat,
        "batchConvertQuality" to batchConvertQuality,
    )

    var showGifComposeSheet by mutableStateOf(false)
    var showStitchSheet by mutableStateOf(false)
    var showUpscaleSheet by mutableStateOf(false)
    var cropPreviewStates by mutableStateOf(mutableStateMapOf<Int, CropPreviewState>(), referentialEqualityPolicy())
        private set
    var previewSheetState by mutableStateOf<ImagePreviewSheetState?>(null)

    private val selections = mutableStateMapOf<ImageOperation, ImageSelection>()
    private val pending = mutableMapOf<ImageOperation, Any>()

    fun beginPick(operation: ImageOperation): Any = Any().also { pending[operation] = it }

    fun isPending(operation: ImageOperation, token: Any) = pending[operation] === token

    fun swapCropRatio() {
        val oldWidth = cropRatioWText
        cropRatioWText = cropRatioHText
        cropRatioHText = oldWidth
        updateCropPresetFromText(cropRatioWText, cropRatioHText)
    }

    fun acceptPick(operation: ImageOperation, token: Any, inputs: List<PickedInput>, fromManager: Boolean) {
        if (pending[operation] !== token) return
        pending.remove(operation)
        if (inputs.isEmpty()) return
        val selection = ImageSelection(inputs)
        selections[operation] = selection
        when (operation) {
            ImageOperation.Crop -> {
                cropPreviewStates = mutableStateMapOf()
                showPreview(ImagePreviewMode.CROP, selection.items)
            }
            ImageOperation.NineGrid -> showPreview(ImagePreviewMode.NINE_GRID, selection.items)
            ImageOperation.Compress -> showPreview(ImagePreviewMode.COMPRESS, selection.items)
            ImageOperation.GifCompose -> showGifComposeSheet = fromManager
            ImageOperation.Stitch -> showStitchSheet = fromManager
            ImageOperation.Upscale -> showUpscaleSheet = fromManager
            else -> Unit
        }
    }

    fun moveInput(operation: ImageOperation, from: Int, to: Int) {
        val current = selections[operation] ?: return
        val moved = current.items.move(from, to)
        if (moved !== current.items) selections[operation] = ImageSelection(moved)
    }

    fun selection(operation: ImageOperation) = selections[operation]

    fun complete(operation: ImageOperation, submitted: ImageSelection) {
        if (selections[operation] !== submitted) return
        selections.remove(operation)
        if (operation == ImageOperation.Crop) cropPreviewStates.clear()
        if (previewSheetState?.items === submitted.items) previewSheetState = null
    }

    fun snapshot(operation: ImageOperation, selection: ImageSelection): ImageRequest {
        val inputs = selection.items
        return when (operation) {
            ImageOperation.Compress -> ImageRequest.Compress(inputs, ImageEncoding(exportFormat, (imageQuality * 100).toInt()))
            ImageOperation.BatchConvert -> ImageRequest.BatchConvert(inputs, ImageEncoding(batchConvertFormat, (batchConvertQuality * 100).toInt()))
            ImageOperation.NineGrid -> ImageRequest.NineGrid(inputs, ImageEncoding(exportFormat, (imageQuality * 100).toInt()))
            ImageOperation.Crop -> ImageRequest.Crop(inputs, cropPreset, cropPreviewStates.toMap(), ImageEncoding(exportFormat, (imageQuality * 100).toInt()))
            ImageOperation.Upscale -> ImageRequest.Upscale(inputs, upscaleFactor, upscaleAlgorithm, upscaleHardEdgeMix, upscaleSharpenAmount)
            ImageOperation.Stitch -> ImageRequest.Stitch(inputs, stitchDirection, stitchUpscaleSmall)
            ImageOperation.GifCompose -> ImageRequest.GifCompose(inputs, gifFps, gifLoopCount, gifQuantizeSample, gifDitherEnabled, gifComposeScaleMode)
            ImageOperation.ExifCleanup -> ImageRequest.ExifCleanup(inputs)
            ImageOperation.GifDecompose -> ImageRequest.GifDecompose(inputs, ImageEncoding(exportFormat, (imageQuality * 100).toInt()))
        }
    }

    val compressSources get() = selections[ImageOperation.Compress]?.items.orEmpty()
    val batchConvertSources get() = selections[ImageOperation.BatchConvert]?.items.orEmpty()
    val nineGridSources get() = selections[ImageOperation.NineGrid]?.items.orEmpty()
    val cropSources get() = selections[ImageOperation.Crop]?.items.orEmpty()
    val upscaleSources get() = selections[ImageOperation.Upscale]?.items.orEmpty()
    val stitchSources get() = selections[ImageOperation.Stitch]?.items.orEmpty()
    val gifComposeSources get() = selections[ImageOperation.GifCompose]?.items.orEmpty()
    val exifCleanupSources get() = selections[ImageOperation.ExifCleanup]?.items.orEmpty()
    val gifDecomposeSources get() = selections[ImageOperation.GifDecompose]?.items.orEmpty()

    private fun isPositiveRatioText(value: String): Boolean =
        value.isNotBlank() && value.any { it != '0' }

    private fun updateCropPresetFromText(width: String, height: String) {
        if (!isPositiveRatioText(width) || !isPositiveRatioText(height)) return
        cropPreset = "$width:$height"
        cropPreviewStates.clear()
    }

    fun setCropRatio(width: Int, height: Int) {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        cropRatioWText = safeW.toString()
        cropRatioHText = safeH.toString()
        updateCropPresetFromText(cropRatioWText, cropRatioHText)
    }

    fun updateCropRatioInput(isWidth: Boolean, input: String) {
        val filtered = input.filter(Char::isDigit)
        if (isWidth) cropRatioWText = filtered else cropRatioHText = filtered
        if (isWidth) {
            updateCropPresetFromText(filtered, cropRatioHText)
        } else {
            updateCropPresetFromText(cropRatioWText, filtered)
        }
    }

    fun showPreview(
        mode: ImagePreviewMode,
        items: List<PickedInput>,
        index: Int = 0,
        preset: String = cropPreset,
        sharedCropStates: MutableMap<Int, CropPreviewState> = cropPreviewStates
    ) {
        if (items.isNotEmpty()) {
            previewSheetState = ImagePreviewSheetState(
                mode = mode,
                items = items,
                initialIndex = index,
                cropPreset = preset,
                cropPreviewStates = sharedCropStates
            )
        }
    }

}

private fun <T> List<T>.move(fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex == toIndex || fromIndex !in indices || toIndex !in indices) return this
    val mutable = toMutableList()
    val item = mutable.removeAt(fromIndex)
    mutable.add(toIndex, item)
    return mutable
}

private val ImageSessionSaver = mapSaver(save = { it.savedOptions() }, restore = ::ImageEditSession)

@Composable
internal fun rememberImageEditSession(): ImageEditSession =
    rememberSaveable(saver = ImageSessionSaver) { ImageEditSession() }
