package com.nekolaska.calabiyau.feature.tools

import android.content.Context
import android.content.res.Resources
import com.nekolaska.calabiyau.R
import java.io.File

internal enum class ImageOperation(val errorLabel: Int) {
    Compress(R.string.media_image_processing_failed),
    BatchConvert(R.string.media_batch_conversion_failed),
    NineGrid(R.string.media_grid_split_failed),
    Crop(R.string.media_cropping_failed),
    Upscale(R.string.media_upscaling_failed),
    Stitch(R.string.media_stitching_failed),
    GifCompose(R.string.media_gif_creation_failed),
    ExifCleanup(R.string.media_metadata_removal_failed),
    GifDecompose(R.string.media_gif_extraction_failed)
}

internal data class ImageEncoding(val format: ExportFormat, val quality: Int)

internal sealed class ImageRequest(val inputs: List<PickedInput>) {
    class Compress(inputs: List<PickedInput>,
        val encoding: ImageEncoding
    ) : ImageRequest(inputs)

    class BatchConvert(inputs: List<PickedInput>,
        val encoding: ImageEncoding
    ) : ImageRequest(inputs)

    class NineGrid(inputs: List<PickedInput>,
        val encoding: ImageEncoding
    ) : ImageRequest(inputs)

    class Crop(inputs: List<PickedInput>,
        val cropPreset: String,
        val cropPreviewStateMap: Map<Int, CropPreviewState>,
        val encoding: ImageEncoding
    ) : ImageRequest(inputs)

    class Upscale(inputs: List<PickedInput>,
        val upscaleFactor: Float,
        val upscaleAlgorithm: UpscaleAlgorithm,
        val upscaleHardEdgeMix: Float,
        val upscaleSharpenAmount: Float
    ) : ImageRequest(inputs)

    class Stitch(inputs: List<PickedInput>,
        val stitchDirection: StitchDirection,
        val stitchUpscaleSmall: Boolean
    ) : ImageRequest(inputs)

    class GifCompose(inputs: List<PickedInput>,
        val gifFps: Int,
        val gifLoopCount: Int,
        val gifQuantizeSample: Int,
        val gifDitherEnabled: Boolean,
        val gifComposeScaleMode: GifComposeScaleMode
    ) : ImageRequest(inputs)

    class ExifCleanup(inputs: List<PickedInput>) : ImageRequest(inputs)

    class GifDecompose(inputs: List<PickedInput>,
        val encoding: ImageEncoding
    ) : ImageRequest(inputs)
}

internal class ImageExporter(
    private val context: Context,
    private val strings: Resources,
    private val outputPath: String
) {
    fun export(request: ImageRequest): ToolOutput = when (request) {
        is ImageRequest.Compress -> request.exportCompress()
        is ImageRequest.BatchConvert -> request.exportBatchConvert()
        is ImageRequest.NineGrid -> request.exportNineGrid()
        is ImageRequest.Crop -> request.exportCrop()
        is ImageRequest.Upscale -> request.exportUpscale()
        is ImageRequest.Stitch -> request.exportStitch()
        is ImageRequest.GifCompose -> request.exportGifCompose()
        is ImageRequest.ExifCleanup -> request.exportExifCleanup()
        is ImageRequest.GifDecompose -> request.exportGifDecompose()
    }

    private fun ImageRequest.Compress.exportCompress(): ToolOutput {
        val outputDir = resolveOutputDirectory(outputPath, "图片工具/图片压缩")
        val created = inputs.mapNotNull { input ->
            val name = inputDisplayName(context, input)?.substringBeforeLast('.') ?: "image_${System.currentTimeMillis()}"
            val target = buildUniqueFile(outputDir, sanitizeFileName(name), encoding.format.extension)
            compressOrConvertImage(context, input, target, encoding.format, encoding.quality)
        }
        mediaCheck(created.isNotEmpty(), R.string.media_cannot_read_image)
        scanMediaLibrary(context, created)
        return ToolOutput(title = strings.getString(R.string.media_images_processed), message = strings.getString(R.string.media_files_saved_to, created.size, outputDir.name), files = created, directory = outputDir)
    }

    private fun ImageRequest.BatchConvert.exportBatchConvert(): ToolOutput {
        val outputDir = resolveOutputDirectory(outputPath, "图片工具/批量格式转换")
        var success = 0
        var failed = 0
        val created = mutableListOf<File>()
        inputs.forEach { input ->
            val name = inputDisplayName(context, input)?.substringBeforeLast('.') ?: "image_${System.currentTimeMillis()}"
            val target = buildUniqueFile(outputDir, sanitizeFileName(name), encoding.format.extension)
            val result = compressOrConvertImage(context = context, input = input, target = target, format = encoding.format, quality = encoding.quality)
            if (result != null) { success++; created += result } else { failed++ }
        }
        mediaCheck(created.isNotEmpty(), R.string.media_cannot_read_image)
        scanMediaLibrary(context, created)
        return ToolOutput(title = strings.getString(R.string.media_batch_conversion_complete), message = strings.getString(R.string.media_converted_failed_saved_to, success, failed, outputDir.name), files = created, directory = outputDir)
    }

    private fun ImageRequest.NineGrid.exportNineGrid(): ToolOutput {
        val outputDir = resolveOutputDirectory(outputPath, "图片工具/九宫格")
        val created = mutableListOf<File>()
        inputs.forEach { input -> created += splitToNineGrid(context, input, outputDir, encoding.format, encoding.quality) }
        mediaCheck(created.isNotEmpty(), R.string.media_cannot_read_image)
        scanMediaLibrary(context, created)
        return ToolOutput(title = strings.getString(R.string.media_grid_split_complete), message = strings.getString(R.string.media_tiles_exported, created.size), files = created, directory = outputDir)
    }

    private fun ImageRequest.Crop.exportCrop(): ToolOutput {
        val outputDir = resolveOutputDirectory(outputPath, "图片工具/比例裁切")
        val created = inputs.mapIndexedNotNull { index, input ->
            cropImageWithPreset(context, input, outputDir, cropPreset, cropPreviewStateMap[index], encoding.format, encoding.quality)
        }
        mediaCheck(created.isNotEmpty(), R.string.media_cannot_read_image)
        scanMediaLibrary(context, created)
        return ToolOutput(title = strings.getString(R.string.media_cropping_complete), message = strings.getString(R.string.media_images_cropped_to, created.size, cropPreset), files = created, directory = outputDir)
    }

    private fun ImageRequest.Upscale.exportUpscale(): ToolOutput {
        val outputDir = resolveOutputDirectory(outputPath, "图片工具/插值放大")
        val created = inputs.mapNotNull { input ->
            val name = inputDisplayName(context, input)?.substringBeforeLast('.') ?: "image_${System.currentTimeMillis()}"
            val target = buildUniqueFile(outputDir, "${sanitizeFileName(name)}_${upscaleFactorLabel(upscaleFactor)}", "png")
            upscaleImage(context = context, input = input, target = target, factor = upscaleFactor, algorithm = upscaleAlgorithm, hardEdgeMix = upscaleHardEdgeMix, sharpenAmount = upscaleSharpenAmount)
        }
        mediaCheck(created.isNotEmpty(), R.string.media_cannot_read_image)
        scanMediaLibrary(context, created)
        return ToolOutput(title = strings.getString(R.string.media_upscaling_complete), message = strings.getString(R.string.media_images_scaled_by, created.size, upscaleFactorLabel(upscaleFactor)), files = created, directory = outputDir)
    }

    private fun ImageRequest.Stitch.exportStitch(): ToolOutput {
        val outputDir = resolveOutputDirectory(outputPath, "图片工具/拼图")
        val merged = stitchImages(context = context, inputs = inputs, outputDir = outputDir, direction = stitchDirection, upscaleSmall = stitchUpscaleSmall) ?: mediaError(R.string.media_stitching_failed)
        scanMediaLibrary(context, listOf(merged))
        return ToolOutput(title = strings.getString(R.string.media_images_stitched), message = strings.getString(R.string.media_exported, merged.name), files = listOf(merged), directory = outputDir)
    }

    private fun ImageRequest.GifCompose.exportGifCompose(): ToolOutput {
        val outputDir = resolveOutputDirectory(outputPath, "图片工具/GIF合成")
        val result = composeGifFromImages(context = context, inputs = inputs, outputDir = outputDir, fps = gifFps, loopCount = gifLoopCount, quantizeSample = gifQuantizeSample, ditherEnabled = gifDitherEnabled, scaleMode = gifComposeScaleMode) ?: mediaError(R.string.media_gif_creation_failed)
        val gif = result.file
        scanMediaLibrary(context, listOf(gif))
        return ToolOutput(title = strings.getString(R.string.media_gif_created), message = buildString {
            append(strings.getString(R.string.media_gif_written, gif.name, result.writtenFrames))
            if (result.skippedFrames > 0) append(strings.getString(R.string.media_gif_skipped, result.skippedFrames))
            append(strings.getString(R.string.media_gif_end))
        }, files = listOf(gif), directory = outputDir)
    }

    private fun ImageRequest.ExifCleanup.exportExifCleanup(): ToolOutput {
        val outputDir = resolveOutputDirectory(outputPath, "图片工具/元数据清理")
        var success = 0
        var failed = 0
        val created = mutableListOf<File>()
        inputs.forEach { input ->
            val sourceName = inputDisplayName(context, input) ?: "image_${System.currentTimeMillis()}.jpg"
            val ext = inferImageExtension(context, input, sourceName)
            val base = sanitizeFileName(sourceName.substringBeforeLast('.'))
            val target = buildUniqueFile(outputDir, "${base}_clean", ext)
            try {
                created += publishSanitizedCopy(context.cacheDir, target,
                    copy = { copyInputToFile(context, input, it) }, clean = ExifCleaner::cleanPrivacyFields)
                success++
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { failed++ }
        }
        mediaCheck(created.isNotEmpty(), R.string.media_output_file_is_empty)
        scanMediaLibrary(context, created)
        return ToolOutput(title = strings.getString(R.string.media_metadata_removed), message = strings.getString(R.string.media_cleaned_failed_originals_preserved, success, failed), files = created, directory = outputDir)
    }

    private fun ImageRequest.GifDecompose.exportGifDecompose(): ToolOutput {
        val outputDir = resolveOutputDirectory(outputPath, "图片工具/GIF分解")
        val created = inputs.flatMap { input -> decomposeGifToFrames(context, input, outputDir, encoding.format, encoding.quality) }
        if (created.isEmpty()) mediaError(R.string.media_no_frames_available_to_export)
        scanMediaLibrary(context, created)
        return ToolOutput(title = strings.getString(R.string.media_gif_frames_extracted), message = strings.getString(R.string.media_frames_exported, created.size), files = created, directory = outputDir)
    }
}
