package com.nekolaska.calabiyau.feature.tools

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import kotlin.math.roundToInt

private val CROP_PRESETS = listOf(
    "1:1" to (1 to 1),
    "1:2" to (1 to 2),
    "16:9" to (16 to 9),
    "4:3" to (4 to 3)
)

@Composable
internal fun ImageToolsPage(
    outputPath: String,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onResult: (ToolOutput) -> Unit,
    onPickFilesFromFileManager: (
        initialPath: String?,
        title: String,
        description: String,
        allowMultiSelect: Boolean,
        onOpenSystemPicker: () -> Unit,
        onPicked: (List<String>) -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalResources.current
    val showSnack = rememberSnackbarLauncher()
    val scope = rememberCoroutineScope()
    val toolJobs = rememberToolJobCallbacks(onBusyChange, onResult, showSnack)
    val session = rememberImageEditSession()
    val batchConvertPicker = rememberImagePicker(session, ImageOperation.BatchConvert)
    val compressPicker = rememberImagePicker(session, ImageOperation.Compress)
    val cropPicker = rememberImagePicker(session, ImageOperation.Crop)
    val upscalePicker = rememberImagePicker(session, ImageOperation.Upscale)
    val stitchPicker = rememberImagePicker(session, ImageOperation.Stitch)
    val nineGridPicker = rememberImagePicker(session, ImageOperation.NineGrid)
    val gifComposePicker = rememberImagePicker(session, ImageOperation.GifCompose)
    val gifDecomposePicker = rememberImagePicker(session, ImageOperation.GifDecompose)
    val exifCleanupPicker = rememberImagePicker(session, ImageOperation.ExifCleanup)

    fun submit(operation: ImageOperation) {
        val selection = session.selection(operation) ?: return
        if (operation == ImageOperation.Stitch && selection.items.size < 2) {
            showSnack(strings.getString(R.string.media_select_at_least_two_images_to_stitch))
            return
        }
        val request = session.snapshot(operation, selection)
        val exporter = ImageExporter(context, strings, outputPath)
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(operation.errorLabel),
            onSuccess = { session.complete(operation, selection) }
        ) { exporter.export(request) }
    }

    with(session) {
        ToolPageColumn {
            ToolCard(
                title = strings.getString(R.string.media_batch_conversion),
                subtitle = strings.getString(R.string.media_convert_multiple_images_to_another_format),
                icon = Icons.Outlined.Transform
            ) {
                Text(strings.getString(R.string.media_output_format), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportFormat.entries.forEach { format ->
                        AssistChip(
                            onClick = { batchConvertFormat = format },
                            shape = smoothCapsuleShape(),
                            label = { Text(format.label) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = if (batchConvertFormat == format) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        )
                    }
                }
                Text(
                    strings.getString(R.string.media_quality, (batchConvertQuality * 100).roundToInt()),
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val batchQualityState = rememberSyncedSliderState(batchConvertQuality, 0.4f..1f)
                Slider(
                    state = batchQualityState,
                    onValueChange = { batchConvertQuality = it.coerceIn(0.4f, 1f) }
                )
                FilledTonalButton(
                    onClick = {
                        batchConvertPicker(
                            strings.getString(R.string.media_select_images_to_convert),
                            strings.getString(R.string.media_select_multiple_images_in_the_file_manager),
                            onPickFilesFromFileManager
                        )
                    },
                    enabled = !isBusy,
                    shape = smoothCornerShape(24.dp)
                ) { Text(strings.getString(R.string.media_select_images)) }
                if (batchConvertSources.isNotEmpty()) {
                    Text(strings.getString(R.string.media_images_selected, batchConvertSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ImagePreviewStrip(items = batchConvertSources)
                if (batchConvertSources.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { submit(ImageOperation.BatchConvert) },
                        enabled = !isBusy,
                        shape = smoothCornerShape(24.dp)
                    ) {
                        Text(strings.getString(R.string.media_convert))
                    }
                }
            }

            ToolCard(
                title = strings.getString(R.string.media_compress_images),
                subtitle = strings.getString(R.string.media_choose_the_format_and_compression_quality),
                icon = Icons.Outlined.Compress
            ) {
                FilledTonalButton(
                    onClick = {
                        compressPicker(
                            strings.getString(R.string.media_select_images_to_compress),
                            strings.getString(R.string.media_select_multiple_images),
                            onPickFilesFromFileManager
                        )
                    },
                    enabled = !isBusy,
                    shape = smoothCornerShape(24.dp)
                ) { Text(strings.getString(R.string.media_select_images)) }
                if (compressSources.isNotEmpty()) {
                    Text(strings.getString(R.string.media_images_selected, compressSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ImagePreviewStrip(items = compressSources, enabled = !isBusy) { index ->
                    showPreview(ImagePreviewMode.COMPRESS, compressSources, index)
                }
                if (compressSources.isNotEmpty()) {
                    FilledTonalButton(onClick = { showPreview(ImagePreviewMode.COMPRESS, compressSources) }, enabled = !isBusy, shape = smoothCornerShape(
                        24.dp
                    )
                    ) {
                        Text(strings.getString(R.string.media_preview_and_export))
                    }
                }
            }

            ToolCard(
                title = strings.getString(R.string.media_crop_to_ratio),
                subtitle = strings.getString(R.string.media_crop_images_to_a_fixed_aspect_ratio),
                icon = Icons.Outlined.ContentCut
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                ) {
                    Text(strings.getString(R.string.media_aspect_ratio, cropPreset), style = MaterialTheme.typography.bodyMedium.tacticalTabular())
                    FilledTonalButton(
                        onClick = {
                            swapCropRatio()
                        },
                        enabled = !isBusy,
                        shape = AppShapes.capsule,
                        contentPadding = PaddingValues(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(AppSizes.iconSmall))
                        Spacer(Modifier.size(AppSpacing.xSmall))
                        Text(strings.getString(R.string.media_swap_width_and_height), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = cropRatioWText,
                        textStyle = MaterialTheme.typography.bodyLarge.tacticalTabular(),
                        onValueChange = { updateCropRatioInput(isWidth = true, input = it) },
                        modifier = Modifier.weight(1f),
                        label = { Text(strings.getString(R.string.media_width)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        value = cropRatioHText,
                        textStyle = MaterialTheme.typography.bodyLarge.tacticalTabular(),
                        onValueChange = { updateCropRatioInput(isWidth = false, input = it) },
                        modifier = Modifier.weight(1f),
                        label = { Text(strings.getString(R.string.media_height)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CROP_PRESETS.forEach { [label, ratio] ->
                        AssistChip(
                            onClick = {
                                setCropRatio(ratio.first, ratio.second)
                            },
                            shape = smoothCapsuleShape(),
                            label = { Text(label, style = MaterialTheme.typography.labelLarge.tacticalTabular()) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = if (cropPreset == label) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        )
                    }
                }
                FilledTonalButton(onClick = {
                    cropPicker(
                        strings.getString(R.string.media_select_images_to_crop),
                        strings.getString(R.string.media_select_multiple_images),
                        onPickFilesFromFileManager
                    )
                }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                    Text(strings.getString(R.string.media_select_images))
                }
                if (cropSources.isNotEmpty()) {
                    Text(strings.getString(R.string.media_images_selected_ratio, cropSources.size, cropPreset), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ImagePreviewStrip(items = cropSources, enabled = !isBusy) { index ->
                    showPreview(
                        mode = ImagePreviewMode.CROP,
                        items = cropSources,
                        index = index,
                        preset = cropPreset,
                        sharedCropStates = cropPreviewStates
                    )
                }
                if (cropSources.isNotEmpty()) {
                    FilledTonalButton(onClick = { submit(ImageOperation.Crop) }, enabled = !isBusy, shape = smoothCornerShape(
                        24.dp
                    )
                    ) {
                        Text(strings.getString(R.string.media_crop_and_export))
                    }
                }
            }

            ToolCard(
                title = strings.getString(R.string.media_upscale_images),
                subtitle = strings.getString(R.string.media_enlarge_and_sharpen_images),
                icon = Icons.Outlined.AutoFixHigh
            ) {
                FilledTonalButton(onClick = {
                    upscalePicker(
                        strings.getString(R.string.media_select_images_to_upscale),
                        strings.getString(R.string.media_select_multiple_images),
                        onPickFilesFromFileManager
                    )
                }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                    Text(strings.getString(R.string.media_select_images))
                }
                if (upscaleSources.isNotEmpty()) {
                    Text(strings.getString(R.string.media_images_selected, upscaleSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ImagePreviewStrip(items = upscaleSources, enabled = !isBusy) { showUpscaleSheet = true }
                if (upscaleSources.isNotEmpty()) {
                    FilledTonalButton(onClick = { showUpscaleSheet = true }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                        Text(strings.getString(R.string.media_preview_changes))
                    }
                }
            }

            ToolCard(
                title = strings.getString(R.string.media_stitch_images),
                subtitle = strings.getString(R.string.media_join_images_horizontally_or_vertically),
                icon = Icons.Outlined.ViewAgenda
            ) {
                FilledTonalButton(onClick = {
                    stitchPicker(
                        strings.getString(R.string.media_select_images_to_stitch),
                        strings.getString(R.string.media_select_multiple_images),
                        onPickFilesFromFileManager
                    )
                }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                    Text(strings.getString(R.string.media_select_images))
                }
                if (stitchSources.isNotEmpty()) {
                    Text(
                        strings.getString(R.string.media_images_selected, stitchSources.size),
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ImagePreviewStrip(items = stitchSources, enabled = !isBusy) { showStitchSheet = true }
                if (stitchSources.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { showStitchSheet = true },
                        enabled = !isBusy,
                        shape = smoothCornerShape(24.dp)
                    ) {
                        Text(strings.getString(R.string.media_set_up_stitching))
                    }
                }
            }

            ToolCard(
                title = strings.getString(R.string.media_split_into_tiles),
                subtitle = strings.getString(R.string.media_divide_each_image_into_a_3_3),
                icon = Icons.Outlined.ImageSearch
            ) {
                FilledTonalButton(onClick = {
                    nineGridPicker(
                        strings.getString(R.string.media_select_images_to_split),
                        strings.getString(R.string.media_select_multiple_images),
                        onPickFilesFromFileManager
                    )
                }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                    Text(strings.getString(R.string.media_select_images))
                }
                if (nineGridSources.isNotEmpty()) {
                    Text(strings.getString(R.string.media_images_selected, nineGridSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ImagePreviewStrip(items = nineGridSources, enabled = !isBusy) { index ->
                    showPreview(ImagePreviewMode.NINE_GRID, nineGridSources, index)
                }
                if (nineGridSources.isNotEmpty()) {
                    FilledTonalButton(onClick = { submit(ImageOperation.NineGrid) }, enabled = !isBusy, shape = smoothCornerShape(
                        24.dp
                    )
                    ) {
                        Text(strings.getString(R.string.media_split_images))
                    }
                }
            }

            ToolCard(
                title = strings.getString(R.string.media_create_gif),
                subtitle = strings.getString(R.string.media_turn_an_image_sequence_into_a_gif),
                icon = Icons.Outlined.Animation
            ) {
                FilledTonalButton(onClick = {
                    gifComposePicker(
                        strings.getString(R.string.media_select_images_for_the_gif),
                        strings.getString(R.string.media_select_multiple_images_in_the_file_manager),
                        onPickFilesFromFileManager
                    )
                }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                    Text(strings.getString(R.string.media_select_images))
                }

                if (gifComposeSources.isNotEmpty()) {
                    Text(
                        strings.getString(R.string.media_images_selected_in_selection_order, gifComposeSources.size),
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ImagePreviewStrip(items = gifComposeSources, enabled = !isBusy) { showGifComposeSheet = true }
                if (gifComposeSources.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { showGifComposeSheet = true },
                        enabled = !isBusy,
                        shape = smoothCornerShape(24.dp)
                    ) {
                        Text(strings.getString(R.string.media_set_up_gif))
                    }
                }
            }

            ToolCard(
                title = strings.getString(R.string.media_extract_gif_frames),
                subtitle = strings.getString(R.string.media_save_each_frame_as, exportFormat.label),
                icon = Icons.Outlined.GifBox
            ) {
                FilledTonalButton(onClick = {
                    gifDecomposePicker(
                        strings.getString(R.string.media_select_gifs_to_extract),
                        strings.getString(R.string.media_select_multiple_gifs_in_the_file_manager),
                        onPickFilesFromFileManager
                    )
                }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                    Text(strings.getString(R.string.media_select_gifs))
                }
                if (gifDecomposeSources.isNotEmpty()) {
                    Text(
                        strings.getString(R.string.media_gifs_selected, gifDecomposeSources.size),
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (gifDecomposeSources.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { submit(ImageOperation.GifDecompose) },
                        enabled = !isBusy,
                        shape = smoothCornerShape(24.dp)
                    ) {
                        Text(strings.getString(R.string.media_extract_frames))
                    }
                }
            }

            ToolCard(
                title = strings.getString(R.string.media_remove_exif_data),
                subtitle = strings.getString(R.string.media_save_copies_without_private_metadata),
                icon = Icons.Outlined.NoPhotography
            ) {
                FilledTonalButton(
                    onClick = {
                        exifCleanupPicker(
                            strings.getString(R.string.media_select_images_to_clean),
                            strings.getString(R.string.media_select_multiple_images_in_the_file_manager),
                            onPickFilesFromFileManager
                        )
                    },
                    enabled = !isBusy,
                    shape = smoothCornerShape(24.dp)
                ) { Text(strings.getString(R.string.media_select_images)) }
                if (exifCleanupSources.isNotEmpty()) {
                    Text(strings.getString(R.string.media_images_selected, exifCleanupSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ImagePreviewStrip(items = exifCleanupSources)
                if (exifCleanupSources.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { submit(ImageOperation.ExifCleanup) },
                        enabled = !isBusy,
                        shape = smoothCornerShape(24.dp)
                    ) {
                        Text(strings.getString(R.string.media_remove_metadata))
                    }
                }
            }

        }

        previewSheetState?.let { sheetState ->
            ImagePreviewBottomSheet(
                state = sheetState,
                onDismiss = { if (previewSheetState === sheetState) previewSheetState = null },
                onConfirm = {
                    if (previewSheetState !== sheetState) return@ImagePreviewBottomSheet
                    when (sheetState.mode) {
                        ImagePreviewMode.COMPRESS -> submit(ImageOperation.Compress)
                        ImagePreviewMode.NINE_GRID -> submit(ImageOperation.NineGrid)
                        ImagePreviewMode.CROP -> submit(ImageOperation.Crop)
                    }
                    previewSheetState = null
                },
                compressQuality = imageQuality,
                onCompressQualityChange = { imageQuality = it.coerceIn(0.05f, 1f) },
                compressFormat = exportFormat,
                onCompressFormatChange = { exportFormat = it }
            )
        }

        if (showGifComposeSheet && gifComposeSources.isNotEmpty()) {
            GifComposeBottomSheet(
                items = gifComposeSources,
                fps = gifFps,
                onFpsChange = { gifFps = it },
                loopCount = gifLoopCount,
                onLoopCountChange = { gifLoopCount = it },
                quantizeSample = gifQuantizeSample,
                onQuantizeSampleChange = { gifQuantizeSample = it },
                ditherEnabled = gifDitherEnabled,
                onDitherEnabledChange = { gifDitherEnabled = it },
                scaleMode = gifComposeScaleMode,
                onScaleModeChange = { gifComposeScaleMode = it },
                onMove = { from, to -> moveInput(ImageOperation.GifCompose, from, to) },
                onDismiss = { showGifComposeSheet = false },
                onConfirm = {
                    submit(ImageOperation.GifCompose)
                    showGifComposeSheet = false
                },
                isBusy = isBusy
            )
        }

        if (showUpscaleSheet && upscaleSources.isNotEmpty()) {
            UpscaleBottomSheet(
                items = upscaleSources,
                factor = upscaleFactor,
                onFactorChange = { upscaleFactor = it.coerceIn(MinUpscaleFactor, MaxUpscaleFactor) },
                algorithm = upscaleAlgorithm,
                onAlgorithmChange = { upscaleAlgorithm = it },
                hardEdgeMix = upscaleHardEdgeMix,
                onHardEdgeMixChange = { upscaleHardEdgeMix = it },
                sharpenAmount = upscaleSharpenAmount,
                onSharpenAmountChange = { upscaleSharpenAmount = it },
                onDismiss = { showUpscaleSheet = false },
                onConfirm = {
                    submit(ImageOperation.Upscale)
                    showUpscaleSheet = false
                },
                isBusy = isBusy
            )
        }

        if (showStitchSheet && stitchSources.isNotEmpty()) {
            StitchBottomSheet(
                items = stitchSources,
                direction = stitchDirection,
                onDirectionChange = { stitchDirection = it },
                upscaleSmall = stitchUpscaleSmall,
                onUpscaleSmallChange = { stitchUpscaleSmall = it },
                onMove = { from, to -> moveInput(ImageOperation.Stitch, from, to) },
                onDismiss = { showStitchSheet = false },
                onConfirm = {
                    submit(ImageOperation.Stitch)
                    showStitchSheet = false
                },
                isBusy = isBusy
            )
        }
    }
}

private typealias ImageFilePicker = (String?, String, String, Boolean, () -> Unit, (List<String>) -> Unit) -> Unit

@Composable
private fun rememberImagePicker(
    session: ImageEditSession,
    operation: ImageOperation
): (String, String, ImageFilePicker) -> Unit {
    var systemToken by remember(session, operation) { mutableStateOf<Any?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        val token = systemToken ?: return@rememberLauncherForActivityResult
        systemToken = null
        session.acceptPick(operation, token, uris.toPickedUriInputs(), fromManager = false)
    }
    return { title, description, open ->
        val token = session.beginPick(operation)
        open(AppPrefs.savePath, title, description, true, {
            if (session.isPending(operation, token) && systemToken == null) {
                systemToken = token
                launcher.launch(if (operation == ImageOperation.GifDecompose) "image/gif" else "image/*")
            }
        }) { paths ->
            session.acceptPick(operation, token, paths.toPickedFileInputs(), fromManager = true)
        }
    }
}
