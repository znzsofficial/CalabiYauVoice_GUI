package com.nekolaska.calabiyau.feature.tools

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.media.gif.AnimatedGifEncoder
import com.nekolaska.calabiyau.core.media.gif.GifDecoder
import com.nekolaska.calabiyau.core.media.gif.StandardGifDecoder
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

private enum class ExportFormat(val label: String, val extension: String) {
    JPG("JPG", "jpg"),
    PNG("PNG", "png"),
    WEBP("WEBP", "webp")
}

internal data class ToolOutput(
    val title: String,
    val message: String,
    val files: List<File> = emptyList(),
    val directory: File? = null
)

internal data class PickedInput(
    val file: File? = null,
    val uri: Uri? = null
)

internal fun List<String>.toPickedFileInputs(): List<PickedInput> = map { path ->
    PickedInput(file = File(path))
}

internal fun List<Uri>.toPickedUriInputs(): List<PickedInput> = map { uri ->
    PickedInput(uri = uri)
}

private enum class ImagePreviewMode {
    COMPRESS,
    NINE_GRID,
    CROP
}

private enum class StitchDirection(val label: Int) {
    HORIZONTAL(R.string.media_horizontal),
    VERTICAL(R.string.media_vertical)
}

private enum class GifComposeScaleMode(val label: Int) {
    STRETCH(R.string.media_stretch),
    FIT_LETTERBOX(R.string.media_fit_with_bars),
    CENTER_CROP(R.string.media_fill_and_crop)
}

private enum class UpscaleAlgorithm(val label: Int, val description: Int) {
    NEAREST(R.string.media_nearest, R.string.media_keeps_edges_sharp_for_pixel_art_and),
    FILTERED(R.string.media_bilinear, R.string.media_smooth_scaling_for_photos_and_everyday_images),
    BICUBIC(R.string.media_bicubic, R.string.media_slower_scaling_with_natural_details_and_gradients),
    LANCZOS3(R.string.media_lanczos3, R.string.media_sharper_details_with_a_risk_of_slight),
    STEPPED(R.string.media_multi_step, R.string.media_scales_gradually_for_smoother_edges_takes_longer)
}

private data class UpscalePreviewData(
    val previewBytes: ByteArray,
    val outputWidth: Int,
    val outputHeight: Int
)

private const val MinUpscaleFactor = 1.25f
private const val MaxUpscaleFactor = 4f
private const val MaxUpscalePreviewOutputSide = 1400

private val CROP_PRESETS = listOf(
    "1:1" to (1 to 1),
    "1:2" to (1 to 2),
    "16:9" to (16 to 9),
    "4:3" to (4 to 3)
)
private val CropPreviewNestedScrollBlocker = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = available

    override suspend fun onPreFling(available: Velocity): Velocity = available
}

private data class ImagePreviewSheetState(
    val mode: ImagePreviewMode,
    val items: List<PickedInput>,
    val initialIndex: Int = 0,
    val cropPreset: String = "1:1",
    val cropPreviewStates: MutableMap<Int, CropPreviewState> = mutableStateMapOf()
)

private data class CropPreviewState(
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero,
    val viewportSize: IntSize = IntSize.Zero,
    val imageSize: IntSize = IntSize.Zero
)

private data class CompressPreviewData(
    val previewBytes: ByteArray,
    val originalSizeBytes: Long?,
    val compressedSizeBytes: Int
)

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


@Composable
private fun ImagePreviewStrip(
    items: List<PickedInput>,
    onPreviewClick: (Int) -> Unit
) {
    val strings = LocalResources.current
    if (items.isEmpty()) {
        Surface(
            shape = AppShapes.compactCard,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth().height(88.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(strings.getString(R.string.media_no_images_selected), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = strings.getString(R.string.media_preview, items.size),
            style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.take(6).forEachIndexed { index, item ->
                Surface(
                    shape = AppShapes.compactCard,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    AsyncImage(
                        model = item.file ?: item.uri,
                        contentDescription = null,
                        modifier = Modifier
                            .size(88.dp)
                            .clickable { onPreviewClick(index) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImagePreviewBottomSheet(
    state: ImagePreviewSheetState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    compressQuality: Float = 0.82f,
    onCompressQualityChange: (Float) -> Unit = {},
    compressFormat: ExportFormat = ExportFormat.JPG,
    onCompressFormatChange: (ExportFormat) -> Unit = {}
) {
    val strings = LocalResources.current
    val previewHeight = 320.dp
    var currentIndex by remember(state) { mutableIntStateOf(state.initialIndex.coerceIn(0, state.items.lastIndex)) }
    val bottomSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val currentItem = state.items.getOrNull(currentIndex)
    val confirmLabel = when (state.mode) {
        ImagePreviewMode.COMPRESS -> strings.getString(R.string.media_export_images)
        ImagePreviewMode.NINE_GRID -> strings.getString(R.string.media_split_and_save)
        ImagePreviewMode.CROP -> strings.getString(R.string.media_crop_and_save)
    }
    ModalBottomSheet(
        sheetState = bottomSheetState,
        onDismissRequest = onDismiss,
        shape = smoothCornerShape(28.dp),
        sheetGesturesEnabled = false,
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.getString(R.string.media_preview_label), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = strings.getString(R.string.media_cancel))
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                currentItem?.let { item ->
                    when (state.mode) {
                        ImagePreviewMode.COMPRESS -> {
                            Surface(
                                shape = smoothCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AsyncImage(
                                    model = item.file ?: item.uri,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(previewHeight)
                                )
                            }
                            ExportOptions(
                                quality = compressQuality,
                                onQualityChange = onCompressQualityChange,
                                format = compressFormat,
                                onFormatChange = onCompressFormatChange
                            )
                            CompressRealtimePreview(
                                item = item,
                                quality = compressQuality,
                                format = compressFormat,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                            )
                        }
                        ImagePreviewMode.NINE_GRID -> {
                            OverlayImagePreview(
                                item = item,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(previewHeight),
                                overlay = { size ->
                                    NineGridOverlay(size = size)
                                }
                            )
                            ExportOptions(
                                quality = compressQuality,
                                onQualityChange = onCompressQualityChange,
                                format = compressFormat,
                                onFormatChange = onCompressFormatChange
                            )
                        }
                        ImagePreviewMode.CROP -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                InteractiveCropPreview(
                                    item = item,
                                    preset = state.cropPreset,
                                    previewState = state.cropPreviewStates[currentIndex] ?: CropPreviewState(),
                                    onPreviewStateChange = { updated ->
                                        state.cropPreviewStates[currentIndex] = updated
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(previewHeight)
                                )
                                Text(
                                    text = strings.getString(R.string.media_double_tap_to_zoom_drag_to_adjust),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                ExportOptions(
                                    quality = compressQuality,
                                    onQualityChange = onCompressQualityChange,
                                    format = compressFormat,
                                    onFormatChange = onCompressFormatChange
                                )
                            }
                        }
                    }
                    Text(
                        inputDisplayName(LocalContext.current, item) ?: strings.getString(R.string.media_untitled_image),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.items.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { currentIndex = (currentIndex - 1).coerceAtLeast(0) },
                            enabled = currentIndex > 0,
                            shape = smoothCornerShape(20.dp)
                        ) { Text(strings.getString(R.string.media_previous)) }
                        Text("${currentIndex + 1} / ${state.items.size}", style = MaterialTheme.typography.bodyLarge.tacticalTabular())
                        OutlinedButton(
                            onClick = { currentIndex = (currentIndex + 1).coerceAtMost(state.items.lastIndex) },
                            enabled = currentIndex < state.items.lastIndex,
                            shape = smoothCornerShape(20.dp)
                        ) { Text(strings.getString(R.string.media_next)) }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) { Text(strings.getString(R.string.media_cancel)) }
                FilledTonalButton(onClick = onConfirm, shape = smoothCornerShape(24.dp)) {
                    Text(confirmLabel)
                }
            }
        }
    }
}

@Composable
private fun ExportOptions(
    quality: Float,
    onQualityChange: (Float) -> Unit,
    format: ExportFormat,
    onFormatChange: (ExportFormat) -> Unit
) {
    val strings = LocalResources.current
    Text(
        strings.getString(R.string.media_export_quality, (quality * 100).toInt()),
        style = MaterialTheme.typography.bodyMedium.tacticalTabular()
    )
    val qualityState = rememberSyncedSliderState(quality, 0.05f..1f)
    Slider(
        state = qualityState,
        onValueChange = onQualityChange
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ExportFormat.entries.forEach { option ->
            AssistChip(
                onClick = { onFormatChange(option) },
                shape = smoothCapsuleShape(),
                label = { Text(option.label) },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = if (option == format) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                )
            )
        }
    }
}

@Composable
private fun CompressRealtimePreview(
    item: PickedInput,
    quality: Float,
    format: ExportFormat,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalResources.current
    val previewResult by produceState<ToolPreview<CompressPreviewData>>(initialValue = ToolPreview(), item, quality, format) {
        value = ToolPreview()
        delay(120.milliseconds)
        value = loadToolPreview {
            buildCompressPreviewData(context, item, format, quality)
        }
    }

    Surface(
        shape = smoothCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
    ) {
        when (val data = previewResult.data) {
            null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (previewResult.error != null) Text(previewResult.error!!.mediaMessage(strings), Modifier.padding(16.dp))
                    else CircularProgressIndicator(strokeWidth = 2.dp)
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.getString(R.string.media_compressed_preview),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val ratioText = data.originalSizeBytes?.takeIf { it > 0 }?.let {
                        strings.getString(R.string.media_approx_percent, (data.compressedSizeBytes * 100 / it.toFloat()).toInt())
                    } ?: ""
                    Text(
                        text = "${format.label}  ${formatFileSize(data.compressedSizeBytes.toLong())} $ratioText",
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    AsyncImage(
                        model = data.previewBytes,
                        contentDescription = strings.getString(R.string.media_compressed_preview),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayImagePreview(
    item: PickedInput,
    modifier: Modifier = Modifier,
    overlay: @Composable (IntSize) -> Unit
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    Surface(
        shape = smoothCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged { size = it }
        ) {
            AsyncImage(
                model = item.file ?: item.uri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
            if (size != IntSize.Zero) {
                overlay(size)
            }
        }
    }
}

@Composable
private fun NineGridOverlay(size: IntSize) {
    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
        val width = size.width.toFloat()
        val height = size.height.toFloat()
        val stroke = 1.5.dp.toPx()
        repeat(2) { index ->
            val x = width * (index + 1) / 3f
            val y = height * (index + 1) / 3f
            drawLine(Color.White.copy(alpha = 0.85f), Offset(x, 0f), Offset(x, height), strokeWidth = stroke)
            drawLine(Color.White.copy(alpha = 0.85f), Offset(0f, y), Offset(width, y), strokeWidth = stroke)
        }
    }
}

@Composable
private fun InteractiveCropPreview(
    item: PickedInput,
    preset: String,
    previewState: CropPreviewState,
    onPreviewStateChange: (CropPreviewState) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var imageSize by remember(item) { mutableStateOf(IntSize.Zero) }
    var interactionScale by remember(item, preset) { mutableFloatStateOf(previewState.scale.coerceAtLeast(1f)) }
    var interactionOffset by remember(item, preset) { mutableStateOf(previewState.offset) }

    LaunchedEffect(item) {
        imageSize = withContext(Dispatchers.IO) { readImageSize(context, item) ?: IntSize.Zero }
    }
    var viewportSize by remember(item, preset) { mutableStateOf(IntSize.Zero) }

    Surface(
        shape = smoothCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged { viewportSize = it }
        ) {
            if (viewportSize != IntSize.Zero) {
                val cropRect = remember(viewportSize, preset) { buildCropOverlayRect(viewportSize, preset) }
                val baseSize = calculateBaseDisplaySize(viewportSize, imageSize)
                val minScale = calculateMinScaleToCoverCrop(baseSize, cropRect)
                val currentScale = interactionScale.coerceIn(minScale, 5f)
                fun clampOffset(offset: Offset, scale: Float): Offset = clampCropOffset(
                    offset = offset,
                    scale = scale,
                    viewportSize = viewportSize,
                    imageSize = imageSize,
                    cropRect = cropRect
                )

                fun updatePreview(scale: Float, offset: Offset) {
                    onPreviewStateChange(
                        previewState.copy(
                            scale = scale,
                            offset = offset,
                            viewportSize = viewportSize,
                            imageSize = imageSize
                        )
                    )
                }

                val clampedOffset = clampOffset(interactionOffset, currentScale)

                LaunchedEffect(viewportSize, imageSize, cropRect, currentScale, clampedOffset, minScale) {
                    interactionScale = currentScale
                    interactionOffset = clampedOffset
                    val normalized = previewState.copy(
                        scale = currentScale,
                        offset = clampedOffset,
                        viewportSize = viewportSize,
                        imageSize = imageSize
                    )
                    if (normalized != previewState) {
                        onPreviewStateChange(normalized)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(CropPreviewNestedScrollBlocker)
                        .pointerInput(viewportSize, imageSize, cropRect, minScale) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                if (imageSize == IntSize.Zero) return@detectTransformGestures
                                val nextScale = (interactionScale * zoom).coerceIn(minScale, 5f)
                                val nextOffset = clampOffset(interactionOffset + pan, nextScale)
                                interactionScale = nextScale
                                interactionOffset = nextOffset
                                updatePreview(nextScale, nextOffset)
                            }
                        }
                        .pointerInput(viewportSize, imageSize, cropRect, minScale, interactionScale, interactionOffset) {
                            detectTapGestures(
                                onDoubleTap = { tapOffset ->
                                    val nextScale = if (interactionScale <= minScale + 0.06f) {
                                        (max(2f, minScale * 2f)).coerceAtMost(5f)
                                    } else {
                                        minScale
                                    }
                                    val nextOffset = if (nextScale == minScale) {
                                        Offset.Zero
                                    } else {
                                        val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                                        val scaleFactor = if (interactionScale == 0f) 1f else nextScale / interactionScale
                                        val zoomTowardTapOffset = interactionOffset + (center - tapOffset) * (scaleFactor - 1f)
                                        clampOffset(zoomTowardTapOffset, nextScale)
                                    }
                                    interactionScale = nextScale
                                    interactionOffset = nextOffset
                                    updatePreview(nextScale, nextOffset)
                                }
                            )
                        }
                ) {
                    if (baseSize != IntSize.Zero) {
                        AsyncImage(
                            model = item.file ?: item.uri,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(
                                    with(density) { baseSize.width.toDp() },
                                    with(density) { baseSize.height.toDp() }
                                )
                                .graphicsLayer {
                                    scaleX = currentScale
                                    scaleY = currentScale
                                    translationX = clampedOffset.x
                                    translationY = clampedOffset.y
                                }
                        )
                    }
                    CropOverlay(cropRect = cropRect)
                }
            }
        }
    }
}

@Composable
private fun CropOverlay(cropRect: Rect) {
    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
        val overlayColor = Color.Black.copy(alpha = 0.45f)
        val fullPath = Path().apply { addRect(Rect(Offset.Zero, size)) }
        val cutoutPath = Path().apply { addRoundRect(RoundRect(cropRect, 22.dp.toPx(), 22.dp.toPx())) }
        val maskPath = Path.combine(PathOperation.Difference, fullPath, cutoutPath)
        drawPath(maskPath, overlayColor)
        drawRoundRect(
            color = Color.White.copy(alpha = 0.95f),
            topLeft = cropRect.topLeft,
            size = cropRect.size,
            cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx()),
            style = Stroke(width = 2.dp.toPx())
        )
    }
}

private fun buildCropOverlayRect(viewportSize: IntSize, preset: String): Rect {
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

private fun calculateBaseDisplaySize(viewportSize: IntSize, imageSize: IntSize): IntSize {
    if (viewportSize == IntSize.Zero || imageSize == IntSize.Zero) return viewportSize
    val viewportRatio = viewportSize.width.toFloat() / viewportSize.height.toFloat()
    val imageRatio = imageSize.width.toFloat() / imageSize.height.toFloat()
    return if (imageRatio > viewportRatio) {
        IntSize(viewportSize.width, (viewportSize.width / imageRatio).toInt())
    } else {
        IntSize((viewportSize.height * imageRatio).toInt(), viewportSize.height)
    }
}

private fun clampCropOffset(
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

private fun calculateMinScaleToCoverCrop(baseSize: IntSize, cropRect: Rect): Float {
    if (baseSize == IntSize.Zero) return 1f
    val byWidth = if (baseSize.width == 0) 1f else cropRect.width / baseSize.width.toFloat()
    val byHeight = if (baseSize.height == 0) 1f else cropRect.height / baseSize.height.toFloat()
    return max(1f, max(byWidth, byHeight))
}

private fun presetToRatio(preset: String): Pair<Float, Float> {
    val parts = preset.split(':')
    if (parts.size != 2) return 1f to 1f
    val w = parts[0].toFloatOrNull() ?: return 1f to 1f
    val h = parts[1].toFloatOrNull() ?: return 1f to 1f
    if (w <= 0f || h <= 0f) return 1f to 1f
    return w to h
}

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
    val toolJobs = ToolJobCallbacks(
        strings = strings,
        onBusyChange = onBusyChange,
        onResult = onResult,
        showSnack = showSnack
    )
    var imageQuality by rememberSaveable { mutableFloatStateOf(0.82f) }
    var exportFormat by rememberSaveable { mutableStateOf(ExportFormat.JPG) }
    var cropPreset by rememberSaveable { mutableStateOf("1:1") }
    var cropRatioWText by rememberSaveable { mutableStateOf("1") }
    var cropRatioHText by rememberSaveable { mutableStateOf("1") }
    var stitchDirection by rememberSaveable { mutableStateOf(StitchDirection.HORIZONTAL) }
    var stitchUpscaleSmall by rememberSaveable { mutableStateOf(false) }
    var gifFps by rememberSaveable { mutableIntStateOf(10) }
    var gifLoopCount by rememberSaveable { mutableIntStateOf(0) }
    var gifQuantizeSample by rememberSaveable { mutableIntStateOf(10) }
    var gifDitherEnabled by rememberSaveable { mutableStateOf(false) }
    var gifComposeScaleMode by rememberSaveable { mutableStateOf(GifComposeScaleMode.FIT_LETTERBOX) }
    var upscaleFactor by rememberSaveable { mutableFloatStateOf(2f) }
    var upscaleAlgorithm by rememberSaveable { mutableStateOf(UpscaleAlgorithm.FILTERED) }
    var upscaleHardEdgeMix by rememberSaveable { mutableFloatStateOf(0.25f) }
    var upscaleSharpenAmount by rememberSaveable { mutableFloatStateOf(0.25f) }
    var showGifComposeSheet by remember { mutableStateOf(false) }
    var showStitchSheet by remember { mutableStateOf(false) }
    var showUpscaleSheet by remember { mutableStateOf(false) }
    var compressSources by remember { mutableStateOf<List<PickedInput>>(emptyList()) }
    var batchConvertSources by remember { mutableStateOf<List<PickedInput>>(emptyList()) }
    var batchConvertFormat by rememberSaveable { mutableStateOf(ExportFormat.WEBP) }
    var batchConvertQuality by rememberSaveable { mutableFloatStateOf(0.9f) }
    var nineGridSources by remember { mutableStateOf<List<PickedInput>>(emptyList()) }
    var cropSources by remember { mutableStateOf<List<PickedInput>>(emptyList()) }
    var upscaleSources by remember { mutableStateOf<List<PickedInput>>(emptyList()) }
    var stitchSources by remember { mutableStateOf<List<PickedInput>>(emptyList()) }
    var gifComposeSources by remember { mutableStateOf<List<PickedInput>>(emptyList()) }
    var gifDecomposeSources by remember { mutableStateOf<List<PickedInput>>(emptyList()) }
    var exifCleanupSources by remember { mutableStateOf<List<PickedInput>>(emptyList()) }
    val cropPreviewStates = remember { mutableStateMapOf<Int, CropPreviewState>() }
    var previewSheetState by remember { mutableStateOf<ImagePreviewSheetState?>(null) }

    fun isPositiveRatioText(value: String): Boolean =
        value.isNotBlank() && value.any { it != '0' }

    fun updateCropPresetFromText(width: String, height: String) {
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

    fun updatePreviewItems(
        mode: ImagePreviewMode,
        items: List<PickedInput>,
        onUpdate: (List<PickedInput>) -> Unit,
        preset: String = cropPreset
    ) {
        onUpdate(items)
        if (items.isNotEmpty()) {
            showPreview(mode, items, preset = preset)
        }
    }

    fun runCompress(inputs: List<PickedInput>) {
        if (inputs.isEmpty()) return
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_image_processing_failed),
            onSuccess = { compressSources = emptyList() }
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "图片工具/图片压缩")
            val created = inputs.mapNotNull { input ->
                val name = inputDisplayName(context, input)?.substringBeforeLast('.') ?: "image_${System.currentTimeMillis()}"
                val target = buildUniqueFile(outputDir, sanitizeFileName(name), exportFormat.extension)
                compressOrConvertImage(context, input, target, exportFormat, (imageQuality * 100).toInt())
            }
            scanMediaLibrary(context, created)
            ToolOutput(title = strings.getString(R.string.media_images_processed), message = strings.getString(R.string.media_files_saved_to, created.size, outputDir.name), files = created, directory = outputDir)
        }
    }

    fun runBatchConvert(inputs: List<PickedInput>) {
        if (inputs.isEmpty()) return
        val batchConvertFormat = batchConvertFormat
        val batchConvertQuality = batchConvertQuality
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_batch_conversion_failed),
            onSuccess = { batchConvertSources = emptyList() }
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "图片工具/批量格式转换")
            var success = 0
            var failed = 0
            val created = mutableListOf<File>()
            inputs.forEach { input ->
                val name = inputDisplayName(context, input)?.substringBeforeLast('.') ?: "image_${System.currentTimeMillis()}"
                val target = buildUniqueFile(outputDir, sanitizeFileName(name), batchConvertFormat.extension)
                val result = compressOrConvertImage(context = context, input = input, target = target, format = batchConvertFormat, quality = (batchConvertQuality * 100).toInt())
                if (result != null) { success++; created += result } else { failed++ }
            }
            scanMediaLibrary(context, created)
            ToolOutput(title = strings.getString(R.string.media_batch_conversion_complete), message = strings.getString(R.string.media_converted_failed_saved_to, success, failed, outputDir.name), files = created, directory = outputDir)
        }
    }

    fun runNineGrid(inputs: List<PickedInput>) {
        if (inputs.isEmpty()) return
        val exportFormat = exportFormat
        val imageQuality = imageQuality
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_grid_split_failed),
            onSuccess = { nineGridSources = emptyList() }
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "图片工具/九宫格")
            val created = mutableListOf<File>()
            inputs.forEach { input -> created += splitToNineGrid(context, input, outputDir, exportFormat, (imageQuality * 100).toInt()) }
            scanMediaLibrary(context, created)
            ToolOutput(title = strings.getString(R.string.media_grid_split_complete), message = strings.getString(R.string.media_tiles_exported, created.size), files = created, directory = outputDir)
        }
    }

    fun runCrop(inputs: List<PickedInput>, cropPreviewStateMap: Map<Int, CropPreviewState> = emptyMap()) {
        if (inputs.isEmpty()) return
        val cropPreset = cropPreset
        val exportFormat = exportFormat
        val imageQuality = imageQuality
        val cropPreviewStateMap = cropPreviewStateMap.toMap()
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_cropping_failed),
            onSuccess = { cropSources = emptyList(); cropPreviewStates.clear() }
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "图片工具/比例裁切")
            val created = inputs.mapIndexedNotNull { index, input ->
                cropImageWithPreset(context, input, outputDir, cropPreset, cropPreviewStateMap[index], exportFormat, (imageQuality * 100).toInt())
            }
            scanMediaLibrary(context, created)
            ToolOutput(title = strings.getString(R.string.media_cropping_complete), message = strings.getString(R.string.media_images_cropped_to, created.size, cropPreset), files = created, directory = outputDir)
        }
    }

    fun runUpscale(inputs: List<PickedInput>) {
        if (inputs.isEmpty()) return
        val upscaleFactor = upscaleFactor
        val upscaleAlgorithm = upscaleAlgorithm
        val upscaleHardEdgeMix = upscaleHardEdgeMix
        val upscaleSharpenAmount = upscaleSharpenAmount
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_upscaling_failed),
            onSuccess = { upscaleSources = emptyList() }
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "图片工具/插值放大")
            val created = inputs.mapNotNull { input ->
                val name = inputDisplayName(context, input)?.substringBeforeLast('.') ?: "image_${System.currentTimeMillis()}"
                val target = buildUniqueFile(outputDir, "${sanitizeFileName(name)}_${upscaleFactorLabel(upscaleFactor)}", "png")
                upscaleImage(context = context, input = input, target = target, factor = upscaleFactor, algorithm = upscaleAlgorithm, hardEdgeMix = upscaleHardEdgeMix, sharpenAmount = upscaleSharpenAmount)
            }
            scanMediaLibrary(context, created)
            ToolOutput(title = strings.getString(R.string.media_upscaling_complete), message = strings.getString(R.string.media_images_scaled_by, created.size, upscaleFactorLabel(upscaleFactor)), files = created, directory = outputDir)
        }
    }

    fun runStitch(inputs: List<PickedInput>) {
        if (inputs.size < 2) { showSnack(strings.getString(R.string.media_select_at_least_two_images_to_stitch)); return }
        val stitchDirection = stitchDirection
        val stitchUpscaleSmall = stitchUpscaleSmall
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_stitching_failed),
            onSuccess = { stitchSources = emptyList() }
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "图片工具/拼图")
            val merged = stitchImages(context = context, inputs = inputs, outputDir = outputDir, direction = stitchDirection, upscaleSmall = stitchUpscaleSmall) ?: throw IllegalStateException(strings.getString(R.string.media_stitching_failed))
            scanMediaLibrary(context, listOf(merged))
            ToolOutput(title = strings.getString(R.string.media_images_stitched), message = strings.getString(R.string.media_exported, merged.name), files = listOf(merged), directory = outputDir)
        }
    }

    fun runGifCompose(inputs: List<PickedInput>) {
        if (inputs.isEmpty()) { showSnack(strings.getString(R.string.media_select_images_first)); return }
        val inputs = inputs.toList()
        val gifFps = gifFps
        val gifLoopCount = gifLoopCount
        val gifQuantizeSample = gifQuantizeSample
        val gifDitherEnabled = gifDitherEnabled
        val gifComposeScaleMode = gifComposeScaleMode
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_gif_creation_failed),
            onSuccess = { gifComposeSources = emptyList() }
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "图片工具/GIF合成")
            val result = composeGifFromImages(context = context, inputs = inputs, outputDir = outputDir, fps = gifFps, loopCount = gifLoopCount, quantizeSample = gifQuantizeSample, ditherEnabled = gifDitherEnabled, scaleMode = gifComposeScaleMode) ?: throw IllegalStateException(strings.getString(R.string.media_gif_creation_failed))
            val gif = result.file
            scanMediaLibrary(context, listOf(gif))
            ToolOutput(title = strings.getString(R.string.media_gif_created), message = buildString {
                append(strings.getString(R.string.media_gif_written, gif.name, result.writtenFrames))
                if (result.skippedFrames > 0) append(strings.getString(R.string.media_gif_skipped, result.skippedFrames))
                append(strings.getString(R.string.media_gif_end))
            }, files = listOf(gif), directory = outputDir)
        }
    }

    fun runExifCleanup(inputs: List<PickedInput>) {
        if (inputs.isEmpty()) return
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_metadata_removal_failed),
            onSuccess = { exifCleanupSources = emptyList() }
        ) {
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
            scanMediaLibrary(context, created)
            ToolOutput(title = strings.getString(R.string.media_metadata_removed), message = strings.getString(R.string.media_cleaned_failed_originals_preserved, success, failed), files = created, directory = outputDir)
        }
    }

    fun runGifDecompose(inputs: List<PickedInput>) {
        if (inputs.isEmpty()) { showSnack(strings.getString(R.string.media_select_a_gif_first)); return }
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_gif_extraction_failed),
            onSuccess = { gifDecomposeSources = emptyList() }
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "图片工具/GIF分解")
            val created = inputs.flatMap { input -> decomposeGifToFrames(context, input, outputDir, exportFormat, (imageQuality * 100).toInt()) }
            if (created.isEmpty()) throw IllegalStateException(strings.getString(R.string.media_no_frames_available_to_export))
            scanMediaLibrary(context, created)
            ToolOutput(title = strings.getString(R.string.media_gif_frames_extracted), message = strings.getString(R.string.media_frames_exported, created.size), files = created, directory = outputDir)
        }
    }

    val pickImagesForCompress = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        updatePreviewItems(
            mode = ImagePreviewMode.COMPRESS,
            items = uris.toPickedUriInputs(),
            onUpdate = { compressSources = it }
        )
    }

    val pickImagesForBatchConvert = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        batchConvertSources = uris.toPickedUriInputs()
    }

    val pickImagesForNineGrid = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        updatePreviewItems(
            mode = ImagePreviewMode.NINE_GRID,
            items = uris.toPickedUriInputs(),
            onUpdate = { nineGridSources = it }
        )
    }

    val pickImagesForCrop = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        updatePreviewItems(
            mode = ImagePreviewMode.CROP,
            items = uris.toPickedUriInputs(),
            onUpdate = { cropSources = it },
            preset = cropPreset
        )
    }

    val pickImagesForUpscale = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        upscaleSources = uris.toPickedUriInputs()
    }

    val pickImagesForStitch = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        stitchSources = uris.toPickedUriInputs()
    }

    val pickImagesForGifCompose = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        gifComposeSources = uris.toPickedUriInputs()
    }

    val pickGifsForDecompose = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        gifDecomposeSources = uris.toPickedUriInputs()
    }

    val pickImagesForExifCleanup = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        exifCleanupSources = uris.toPickedUriInputs()
    }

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
                    onPickFilesFromFileManager(
                        AppPrefs.savePath,
                        strings.getString(R.string.media_select_images_to_convert),
                        strings.getString(R.string.media_select_multiple_images_in_the_file_manager),
                        true,
                        { pickImagesForBatchConvert.launch("image/*") }
                    ) { paths ->
                        batchConvertSources = paths.toPickedFileInputs()
                    }
                },
                enabled = !isBusy,
                shape = smoothCornerShape(24.dp)
            ) { Text(strings.getString(R.string.media_select_images)) }
            if (batchConvertSources.isNotEmpty()) {
                Text(strings.getString(R.string.media_images_selected, batchConvertSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ImagePreviewStrip(items = batchConvertSources) { }
            if (batchConvertSources.isNotEmpty()) {
                FilledTonalButton(
                    onClick = { runBatchConvert(batchConvertSources) },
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
                    onPickFilesFromFileManager(
                        AppPrefs.savePath,
                        strings.getString(R.string.media_select_images_to_compress),
                        strings.getString(R.string.media_select_multiple_images),
                        true,
                        { pickImagesForCompress.launch("image/*") }
                    ) { paths ->
                        updatePreviewItems(
                            mode = ImagePreviewMode.COMPRESS,
                            items = paths.toPickedFileInputs(),
                            onUpdate = { compressSources = it }
                        )
                    }
                },
                enabled = !isBusy,
                shape = smoothCornerShape(24.dp)
            ) { Text(strings.getString(R.string.media_select_images)) }
            if (compressSources.isNotEmpty()) {
                Text(strings.getString(R.string.media_images_selected, compressSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ImagePreviewStrip(items = compressSources) { index ->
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
                        val oldWidth = cropRatioWText
                        cropRatioWText = cropRatioHText
                        cropRatioHText = oldWidth
                        updateCropPresetFromText(cropRatioWText, cropRatioHText)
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
                onPickFilesFromFileManager(
                    AppPrefs.savePath,
                    strings.getString(R.string.media_select_images_to_crop),
                    strings.getString(R.string.media_select_multiple_images),
                    true,
                    { pickImagesForCrop.launch("image/*") }
                ) { paths ->
                    cropPreviewStates.clear()
                    updatePreviewItems(
                        mode = ImagePreviewMode.CROP,
                        items = paths.toPickedFileInputs(),
                        onUpdate = { cropSources = it },
                        preset = cropPreset
                    )
                }
            }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                Text(strings.getString(R.string.media_select_images))
            }
            if (cropSources.isNotEmpty()) {
                Text(strings.getString(R.string.media_images_selected_ratio, cropSources.size, cropPreset), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ImagePreviewStrip(items = cropSources) { index ->
                showPreview(
                    mode = ImagePreviewMode.CROP,
                    items = cropSources,
                    index = index,
                    preset = cropPreset,
                    sharedCropStates = cropPreviewStates
                )
            }
            if (cropSources.isNotEmpty()) {
                FilledTonalButton(onClick = { runCrop(cropSources, cropPreviewStates) }, enabled = !isBusy, shape = smoothCornerShape(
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
                onPickFilesFromFileManager(
                    AppPrefs.savePath,
                    strings.getString(R.string.media_select_images_to_upscale),
                    strings.getString(R.string.media_select_multiple_images),
                    true,
                    { pickImagesForUpscale.launch("image/*") }
                ) { paths ->
                    upscaleSources = paths.toPickedFileInputs()
                    if (upscaleSources.isNotEmpty()) {
                        showUpscaleSheet = true
                    }
                }
            }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                Text(strings.getString(R.string.media_select_images))
            }
            if (upscaleSources.isNotEmpty()) {
                Text(strings.getString(R.string.media_images_selected, upscaleSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ImagePreviewStrip(items = upscaleSources) { showUpscaleSheet = true }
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
                onPickFilesFromFileManager(
                    AppPrefs.savePath,
                    strings.getString(R.string.media_select_images_to_stitch),
                    strings.getString(R.string.media_select_multiple_images),
                    true,
                    { pickImagesForStitch.launch("image/*") }
                ) { paths ->
                    stitchSources = paths.toPickedFileInputs()
                    if (stitchSources.isNotEmpty()) {
                        showStitchSheet = true
                    }
                }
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
            ImagePreviewStrip(items = stitchSources) { showStitchSheet = true }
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
                onPickFilesFromFileManager(
                    AppPrefs.savePath,
                    strings.getString(R.string.media_select_images_to_split),
                    strings.getString(R.string.media_select_multiple_images),
                    true,
                    { pickImagesForNineGrid.launch("image/*") }
                ) { paths ->
                    updatePreviewItems(
                        mode = ImagePreviewMode.NINE_GRID,
                        items = paths.toPickedFileInputs(),
                        onUpdate = { nineGridSources = it }
                    )
                }
            }, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                Text(strings.getString(R.string.media_select_images))
            }
            if (nineGridSources.isNotEmpty()) {
                Text(strings.getString(R.string.media_images_selected, nineGridSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ImagePreviewStrip(items = nineGridSources) { index ->
                showPreview(ImagePreviewMode.NINE_GRID, nineGridSources, index)
            }
            if (nineGridSources.isNotEmpty()) {
                FilledTonalButton(onClick = { runNineGrid(nineGridSources) }, enabled = !isBusy, shape = smoothCornerShape(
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
                onPickFilesFromFileManager(
                    AppPrefs.savePath,
                    strings.getString(R.string.media_select_images_for_the_gif),
                    strings.getString(R.string.media_select_multiple_images_in_the_file_manager),
                    true,
                    { pickImagesForGifCompose.launch("image/*") }
                ) { paths ->
                    gifComposeSources = paths.toPickedFileInputs()
                    if (gifComposeSources.isNotEmpty()) {
                        showGifComposeSheet = true
                    }
                }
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
            ImagePreviewStrip(items = gifComposeSources) { showGifComposeSheet = true }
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
                onPickFilesFromFileManager(
                    AppPrefs.savePath,
                    strings.getString(R.string.media_select_gifs_to_extract),
                    strings.getString(R.string.media_select_multiple_gifs_in_the_file_manager),
                    true,
                    { pickGifsForDecompose.launch("image/gif") }
                ) { paths ->
                    gifDecomposeSources = paths.toPickedFileInputs()
                }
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
                    onClick = { runGifDecompose(gifDecomposeSources) },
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
                    onPickFilesFromFileManager(
                        AppPrefs.savePath,
                        strings.getString(R.string.media_select_images_to_clean),
                        strings.getString(R.string.media_select_multiple_images_in_the_file_manager),
                        true,
                        { pickImagesForExifCleanup.launch("image/*") }
                    ) { paths ->
                        exifCleanupSources = paths.toPickedFileInputs()
                    }
                },
                enabled = !isBusy,
                shape = smoothCornerShape(24.dp)
            ) { Text(strings.getString(R.string.media_select_images)) }
            if (exifCleanupSources.isNotEmpty()) {
                Text(strings.getString(R.string.media_images_selected, exifCleanupSources.size), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ImagePreviewStrip(items = exifCleanupSources) { }
            if (exifCleanupSources.isNotEmpty()) {
                FilledTonalButton(
                    onClick = { runExifCleanup(exifCleanupSources) },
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
            onDismiss = { previewSheetState = null },
            onConfirm = {
                when (sheetState.mode) {
                    ImagePreviewMode.COMPRESS -> runCompress(sheetState.items)
                    ImagePreviewMode.NINE_GRID -> runNineGrid(sheetState.items)
                    ImagePreviewMode.CROP -> runCrop(sheetState.items, sheetState.cropPreviewStates)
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
            onMove = { from, to -> gifComposeSources = gifComposeSources.move(from, to) },
            onDismiss = { showGifComposeSheet = false },
            onConfirm = {
                runGifCompose(gifComposeSources)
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
                runUpscale(upscaleSources)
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
            onMove = { from, to -> stitchSources = stitchSources.move(from, to) },
            onDismiss = { showStitchSheet = false },
            onConfirm = {
                runStitch(stitchSources)
                showStitchSheet = false
            },
            isBusy = isBusy
        )
    }

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpscaleBottomSheet(
    items: List<PickedInput>,
    factor: Float,
    onFactorChange: (Float) -> Unit,
    algorithm: UpscaleAlgorithm,
    onAlgorithmChange: (UpscaleAlgorithm) -> Unit,
    hardEdgeMix: Float,
    onHardEdgeMixChange: (Float) -> Unit,
    sharpenAmount: Float,
    onSharpenAmountChange: (Float) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    isBusy: Boolean
) {
    val context = LocalContext.current
    val strings = LocalResources.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var currentIndex by remember(items) { mutableIntStateOf(0) }
    val currentItem = items.getOrNull(currentIndex)
    val previewResult by produceState<ToolPreview<UpscalePreviewData>>(initialValue = ToolPreview(), currentItem, factor, algorithm, hardEdgeMix, sharpenAmount) {
        value = ToolPreview()
        delay(180.milliseconds)
        value = loadToolPreview {
            currentItem?.let { item ->
                buildUpscalePreviewData(
                    context = context,
                    input = item,
                    factor = factor,
                    algorithm = algorithm,
                    hardEdgeMix = hardEdgeMix,
                    sharpenAmount = sharpenAmount
                )
            }
        }
    }
    val preview = previewResult.data

    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismiss,
        sheetGesturesEnabled = false,
        dragHandle = null,
        shape = smoothCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.getString(R.string.media_upscale_preview), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = strings.getString(R.string.media_cancel))
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            Surface(
                shape = smoothCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth().height(320.dp)
            ) {
                when (val data = preview) {
                    null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (previewResult.error != null) Text(previewResult.error!!.mediaMessage(strings), Modifier.padding(16.dp))
                        else CircularProgressIndicator(strokeWidth = 2.dp)
                    }
                    else -> AsyncImage(
                        model = data.previewBytes,
                        contentDescription = strings.getString(R.string.media_enlarged_preview),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            currentItem?.let { item ->
                Text(
                    inputDisplayName(context, item) ?: strings.getString(R.string.media_untitled_image),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            preview?.let { data ->
                Text(
                    strings.getString(R.string.media_output, data.outputWidth, data.outputHeight, upscaleFactorLabel(factor)),
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (items.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { currentIndex = (currentIndex - 1).coerceAtLeast(0) },
                        enabled = currentIndex > 0,
                        shape = smoothCornerShape(20.dp)
                    ) { Text(strings.getString(R.string.media_previous)) }
                    Text("${currentIndex + 1} / ${items.size}", style = MaterialTheme.typography.bodyLarge.tacticalTabular())
                    OutlinedButton(
                        onClick = { currentIndex = (currentIndex + 1).coerceAtMost(items.lastIndex) },
                        enabled = currentIndex < items.lastIndex,
                        shape = smoothCornerShape(20.dp)
                    ) { Text(strings.getString(R.string.media_next)) }
                }
            }

            Surface(
                shape = smoothCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(strings.getString(R.string.media_upscale_settings), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(strings.getString(R.string.media_choose_a_method_then_adjust_edges_and), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Surface(shape = smoothCapsuleShape(), color = MaterialTheme.colorScheme.primaryContainer) {
                            Text(
                                upscaleFactorLabel(factor),
                                style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    val factorState = rememberSyncedSliderState(factor, MinUpscaleFactor..MaxUpscaleFactor, steps = 10)
                    Slider(
                        state = factorState,
                        onValueChange = { onFactorChange(it.coerceIn(MinUpscaleFactor, MaxUpscaleFactor)) }
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strings.getString(R.string.media_scaling_method), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            UpscaleAlgorithm.entries.forEach { option ->
                                FilterChip(
                                    selected = algorithm == option,
                                    onClick = { onAlgorithmChange(option) },
                                    label = { Text(strings.getString(option.label)) },
                                    shape = smoothCapsuleShape()
                                )
                            }
                        }
                        Text(strings.getString(algorithm.description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    UpscaleSliderRow(
                        label = strings.getString(R.string.media_edge_retention),
                        valueText = "${(hardEdgeMix * 100).roundToInt()}%",
                        value = hardEdgeMix,
                        onValueChange = { onHardEdgeMixChange(it.coerceIn(0f, 1f)) }
                    )
                    UpscaleSliderRow(
                        label = strings.getString(R.string.media_sharpness),
                        valueText = "${(sharpenAmount * 100).roundToInt()}%",
                        value = sharpenAmount,
                        onValueChange = { onSharpenAmountChange(it.coerceIn(0f, 1f)) }
                    )
                }
            }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) { Text(strings.getString(R.string.media_cancel)) }
                FilledTonalButton(onClick = onConfirm, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                    Text(strings.getString(R.string.media_save_locally))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StitchBottomSheet(
    items: List<PickedInput>,
    direction: StitchDirection,
    onDirectionChange: (StitchDirection) -> Unit,
    upscaleSmall: Boolean,
    onUpscaleSmallChange: (Boolean) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    isBusy: Boolean
) {
    val strings = LocalResources.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismiss,
        sheetGesturesEnabled = false,
        dragHandle = null,
        shape = smoothCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.getString(R.string.media_stitch_settings), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = strings.getString(R.string.media_cancel))
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StitchDirection.entries.forEach { mode ->
                    AssistChip(
                        onClick = { onDirectionChange(mode) },
                        shape = smoothCapsuleShape(),
                        label = { Text(strings.getString(mode.label)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (direction == mode) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.getString(R.string.media_enlarge_small_images_to_fill_gaps))
                Switch(checked = upscaleSmall, onCheckedChange = onUpscaleSmallChange)
            }

            GifComposeOrderEditor(
                items = items,
                onMove = onMove,
                tip = strings.getString(R.string.media_drag_to_reorder_images),
                indexLabel = strings.getString(R.string.media_image)
            )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) { Text(strings.getString(R.string.media_cancel)) }
                FilledTonalButton(onClick = onConfirm, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                    Text(strings.getString(R.string.media_stitch))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GifComposeBottomSheet(
    items: List<PickedInput>,
    fps: Int,
    onFpsChange: (Int) -> Unit,
    loopCount: Int,
    onLoopCountChange: (Int) -> Unit,
    quantizeSample: Int,
    onQuantizeSampleChange: (Int) -> Unit,
    ditherEnabled: Boolean,
    onDitherEnabledChange: (Boolean) -> Unit,
    scaleMode: GifComposeScaleMode,
    onScaleModeChange: (GifComposeScaleMode) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    isBusy: Boolean
) {
    val strings = LocalResources.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismiss,
        sheetGesturesEnabled = false,
        dragHandle = null,
        shape = smoothCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.getString(R.string.media_gif_settings), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = strings.getString(R.string.media_cancel))
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            Text(strings.getString(R.string.media_frame_rate_fps, fps), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val fpsState = rememberSyncedSliderState(fps.toFloat(), 1f..60f, steps = 58)
            Slider(
                state = fpsState,
                onValueChange = { onFpsChange(it.roundToInt().coerceIn(1, 60)) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.getString(R.string.media_loops_0_infinite, loopCount), style = MaterialTheme.typography.bodyLarge.tacticalTabular())
            }
            val loopState = rememberSyncedSliderState(loopCount.toFloat(), 0f..20f, steps = 19)
            Slider(
                state = loopState,
                onValueChange = { onLoopCountChange(it.roundToInt().coerceIn(0, 20)) }
            )

            Text(strings.getString(R.string.media_color_sampling, quantizeSample), style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val quantizeState = rememberSyncedSliderState(quantizeSample.toFloat(), 1f..30f, steps = 28)
            Slider(
                state = quantizeState,
                onValueChange = { onQuantizeSampleChange(it.roundToInt().coerceIn(1, 30)) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.getString(R.string.media_smooth_colors_with_dithering))
                Switch(checked = ditherEnabled, onCheckedChange = onDitherEnabledChange)
            }

            Text(strings.getString(R.string.media_frame_scaling), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GifComposeScaleMode.entries.forEach { mode ->
                    AssistChip(
                        onClick = { onScaleModeChange(mode) },
                        shape = smoothCapsuleShape(),
                        label = { Text(strings.getString(mode.label)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (scaleMode == mode) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    )
                }
            }

            GifComposeOrderEditor(items = items, onMove = onMove)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) { Text(strings.getString(R.string.media_cancel)) }
                FilledTonalButton(onClick = onConfirm, enabled = !isBusy, shape = smoothCornerShape(24.dp)) {
                    Text(strings.getString(R.string.media_combine))
                }
            }
        }
    }
}


private fun openBitmap(context: Context, input: PickedInput): Bitmap? {
    checkToolCancellation()
    val size = readImageSize(context, input) ?: return null
    requireImageBudget(size.width, size.height)
    input.file?.let { return BitmapFactory.decodeFile(it.absolutePath) }
    return input.uri?.let { uri ->
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    }
}

private fun inputDisplayName(context: Context, input: PickedInput): String? {
    return input.file?.name ?: input.uri?.let(context::queryDisplayName)
}

private fun readBytesFromInput(context: Context, input: PickedInput): ByteArray? {
    val limit = StandardGifDecoder.inputByteBudget()
    require((input.file?.length() ?: 0L) <= limit) { context.getString(R.string.media_gif_is_too_large) }
    val stream = input.file?.inputStream() ?: input.uri?.let(context.contentResolver::openInputStream) ?: return null
    return stream.use { source -> java.io.ByteArrayOutputStream().also { source.copyToolBytes(it, limit) }.toByteArray() }
}

private fun copyInputToFile(context: Context, input: PickedInput, target: File) {
    val stream = input.file?.inputStream() ?: input.uri?.let(context.contentResolver::openInputStream)
        ?: error(context.getString(R.string.media_cannot_read_image))
    stream.use { source -> target.outputStream().use { source.copyToolBytes(it) } }
}

private fun compressOrConvertImage(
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

private fun upscaleImage(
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

private fun buildUpscalePreviewData(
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
        output.compress(Bitmap.CompressFormat.PNG, 100, stream)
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

private fun upscaleFactorLabel(factor: Float): String {
    val rounded = (factor.coerceIn(MinUpscaleFactor, MaxUpscaleFactor) * 10f).roundToInt() / 10f
    val text = if (rounded % 1f == 0f) rounded.roundToInt().toString() else "%.1f".format(rounded)
    return "${text}×"
}

@Composable
private fun UpscaleSliderRow(
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valueText, style = MaterialTheme.typography.labelMedium.tacticalTabular(), fontWeight = FontWeight.SemiBold)
        }
        val valueState = rememberSyncedSliderState(value, 0f..1f)
        Slider(state = valueState, onValueChange = onValueChange)
    }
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

private fun buildCompressPreviewData(
    context: Context,
    input: PickedInput,
    format: ExportFormat,
    quality: Float
): CompressPreviewData? {
    val bitmap = openBitmap(context, input) ?: return null
    try {
    val output = ByteArrayOutputStream()
    bitmap.compress(resolveCompressFormat(format), (quality * 100).toInt().coerceIn(1, 100), output)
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

private fun splitToNineGrid(
    context: Context,
    input: PickedInput,
    outputDir: File,
    format: ExportFormat,
    quality: Int
): List<File> {
    val bitmap = openBitmap(context, input) ?: return emptyList()
    val baseName = sanitizeFileName(inputDisplayName(context, input)?.substringBeforeLast('.') ?: "grid")
    val cellWidth = max(1, bitmap.width / 3)
    val cellHeight = max(1, bitmap.height / 3)
    val outputs = mutableListOf<File>()
    try {
        repeat(3) { row ->
            repeat(3) { col ->
                val x = min(bitmap.width - cellWidth, col * cellWidth)
                val y = min(bitmap.height - cellHeight, row * cellHeight)
                val piece = Bitmap.createBitmap(bitmap, x, y, min(cellWidth, bitmap.width - x), min(cellHeight, bitmap.height - y))
                try {
                    val target = File(outputDir, "${baseName}_${row + 1}_${col + 1}.${format.extension}")
                    outputs += writeBitmapToFile(piece, target, format, quality)
                } finally {
                    piece.recycle()
                }
            }
        }
    } catch (error: Throwable) {
        outputs.forEach { it.delete() }
        throw error
    } finally {
        bitmap.recycle()
    }
    return outputs
}

private fun stitchImages(
    context: Context,
    inputs: List<PickedInput>,
    outputDir: File,
    direction: StitchDirection,
    upscaleSmall: Boolean
): File? {
    checkToolCancellation()
    val sizes = inputs.map { readImageSize(context, it) ?: throw IllegalArgumentException(context.getString(R.string.media_failed_to_read_image)) }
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
        val bmp = openBitmap(context, input) ?: throw IllegalArgumentException(context.getString(R.string.media_failed_to_read_image))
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

private data class GifComposeResult(
    val file: File,
    val writtenFrames: Int,
    val skippedFrames: Int
)

private fun composeGifFromImages(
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
            val firstBitmap = openBitmap(context, inputs.first()) ?: throw IllegalStateException(context.getString(R.string.media_cannot_read_first_frame))
            try {
                val baseWidth = firstBitmap.width.coerceAtLeast(1)
                val baseHeight = firstBitmap.height.coerceAtLeast(1)
                encoder.setSize(baseWidth, baseHeight)
                val started = encoder.start(temporary.absolutePath)
                if (!started) throw IllegalStateException(context.getString(R.string.media_cannot_start_gif_encoder))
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
                        if (!ok) throw IllegalStateException(context.getString(R.string.media_cannot_write_frame))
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

                if (writtenFrames <= 0) throw IllegalStateException(context.getString(R.string.media_no_frames_written))
                if (!encoder.finish()) throw IllegalStateException(context.getString(R.string.media_cannot_finish_writing_gif))
            } finally {
                if (!firstBitmap.isRecycled) firstBitmap.recycle()
                encoder.close()
            }
        }
        GifComposeResult(published, writtenFrames, skippedFrames)
    }
}

private fun inferImageExtension(context: Context, input: PickedInput, sourceName: String): String {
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

private fun <T> List<T>.move(fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex == toIndex || fromIndex !in indices || toIndex !in indices) return this
    val mutable = toMutableList()
    val item = mutable.removeAt(fromIndex)
    mutable.add(toIndex, item)
    return mutable
}

@Composable
private fun GifComposeOrderEditor(
    items: List<PickedInput>,
    onMove: (from: Int, to: Int) -> Unit,
    tip: String = LocalResources.current.getString(R.string.media_drag_to_reorder),
    indexLabel: String = LocalResources.current.getString(R.string.media_frame)
) {
    val strings = LocalResources.current
    if (items.size < 2) return

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val autoScrollEdgePx = with(density) { 84.dp.toPx() }
    val swapThresholdPx = with(density) { 10.dp.toPx() }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var draggingOffsetY by remember { mutableFloatStateOf(0f) }
    var lastSwapAt by remember { mutableLongStateOf(0L) }

    Text(
        tip,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Surface(
        shape = smoothCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.nestedScroll(CropPreviewNestedScrollBlocker)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp),
            state = listState,
            userScrollEnabled = draggingIndex == null,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(8.dp)
        ) {
            itemsIndexed(
                items,
                key = { _, item -> item.file?.absolutePath ?: item.uri?.toString() ?: item.hashCode() }
            ) { index, item ->
                val isDragging = draggingIndex == index
                Surface(
                    shape = smoothCornerShape(12.dp),
                    color = if (isDragging) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                    tonalElevation = if (isDragging) 4.dp else 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { translationY = if (isDragging) draggingOffsetY else 0f }
                        .pointerInput(items, index) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingIndex = index
                                    draggingOffsetY = 0f
                                },
                                onDragCancel = {
                                    draggingIndex = null
                                    draggingOffsetY = 0f
                                },
                                onDragEnd = {
                                    draggingIndex = null
                                    draggingOffsetY = 0f
                                }
                            ) { change, dragAmount ->
                                change.consume()
                                val from = draggingIndex ?: return@detectDragGesturesAfterLongPress
                                draggingOffsetY += dragAmount.y

                                val viewportHeight = listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset
                                if (viewportHeight > 0) {
                                    val y = change.position.y
                                    val autoScrollDelta = when {
                                        y < autoScrollEdgePx -> ((y - autoScrollEdgePx) / autoScrollEdgePx) * 14f
                                        y > (viewportHeight - autoScrollEdgePx) -> ((y - (viewportHeight - autoScrollEdgePx)) / autoScrollEdgePx) * 14f
                                        else -> 0f
                                    }
                                    if (autoScrollDelta != 0f) {
                                        scope.launch {
                                            listState.scrollBy(autoScrollDelta)
                                        }
                                        draggingOffsetY += autoScrollDelta
                                    }
                                }

                                val currentInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == from }
                                    ?: return@detectDragGesturesAfterLongPress
                                val currentCenter = currentInfo.offset + (currentInfo.size / 2f) + draggingOffsetY
                                val targetInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                    if (info.index == from) return@firstOrNull false
                                    val targetCenter = info.offset + (info.size / 2f)
                                    if (info.index > from) {
                                        currentCenter > (targetCenter + swapThresholdPx)
                                    } else {
                                        currentCenter < (targetCenter - swapThresholdPx)
                                    }
                                }
                                if (targetInfo != null) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastSwapAt < 42L) return@detectDragGesturesAfterLongPress
                                    lastSwapAt = now
                                    onMove(from, targetInfo.index)
                                    draggingIndex = targetInfo.index
                                    draggingOffsetY += (currentInfo.offset - targetInfo.offset)
                                }
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AsyncImage(
                            model = item.file ?: item.uri,
                            contentDescription = null,
                            modifier = Modifier.size(46.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = inputDisplayName(LocalContext.current, item) ?: strings.getString(R.string.media_untitled_image),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = strings.getString(R.string.media_item_number, index + 1, indexLabel),
                                style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.DragIndicator,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun decomposeGifToFrames(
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
    val outputs = mutableListOf<File>()
    try {
        val status = decoder.read(bytes)
        check(status == GifDecoder.STATUS_OK) { context.getString(R.string.media_invalid_or_incomplete_gif) }
        val frameCount = decoder.frameCount
        if (frameCount <= 0) return emptyList()

        val baseName = sanitizeFileName(
            inputDisplayName(context, input)?.substringBeforeLast('.') ?: "gif"
        )
        val frameDir = File(outputDir, "${baseName}_frames_${System.currentTimeMillis()}").apply { mkdirs() }
            for (index in 0 until frameCount) {
                checkToolCancellation()
                decoder.advance()
                val frame = decoder.nextFrame ?: error(context.getString(R.string.media_cannot_read_gif_frame))
                try {
                    check(decoder.status == GifDecoder.STATUS_OK) { context.getString(R.string.media_incomplete_gif_frame) }
                    val file = File(frameDir, "${baseName}_${(index + 1).toString().padStart(3, '0')}.${format.extension}")
                    outputs += writeBitmapToFile(frame, file, format, quality)
                } finally {
                    frame.recycle()
                }
            }
        return outputs
    } catch (e: Throwable) {
        outputs.forEach { it.delete() }
        throw e
    } finally { decoder.clear() }
}

private fun cropImageWithPreset(
    context: Context,
    input: PickedInput,
    outputDir: File,
    preset: String,
    previewState: CropPreviewState? = null,
    format: ExportFormat,
    quality: Int
): File? {
    val bitmap = openBitmap(context, input) ?: return null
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
            val cropped = Bitmap.createBitmap(bitmap, srcLeft, srcTop, srcRight - srcLeft, srcBottom - srcTop)
            val baseName = sanitizeFileName(inputDisplayName(context, input)?.substringBeforeLast('.') ?: "crop")
            val target = File(outputDir, "${baseName}_${preset.replace(':', 'x')}.${format.extension}")
            try {
                return writeBitmapToFile(cropped, target, format, quality)
            } finally {
                cropped.recycle()
                bitmap.recycle()
            }
        }
    }
    val [ratioW, ratioH] = presetToRatio(preset)
    val srcRatio = bitmap.width.toFloat() / bitmap.height.toFloat()
    val targetRatio = ratioW / ratioH
    val cropWidth: Int
    val cropHeight: Int
    if (srcRatio > targetRatio) {
        cropHeight = bitmap.height
        cropWidth = (cropHeight * targetRatio).toInt()
    } else {
        cropWidth = bitmap.width
        cropHeight = (cropWidth / targetRatio).toInt()
    }
    val x = max(0, (bitmap.width - cropWidth) / 2)
    val y = max(0, (bitmap.height - cropHeight) / 2)
    val cropped = Bitmap.createBitmap(bitmap, x, y, cropWidth, cropHeight)
    val baseName = sanitizeFileName(inputDisplayName(context, input)?.substringBeforeLast('.') ?: "crop")
    val target = File(outputDir, "${baseName}_${preset.replace(':', 'x')}.${format.extension}")
    try {
        return writeBitmapToFile(cropped, target, format, quality)
    } finally {
        cropped.recycle()
        bitmap.recycle()
    }
}

private fun writeBitmapToFile(bitmap: Bitmap, target: File, format: ExportFormat, quality: Int): File {
    target.parentFile?.mkdirs()
    val outputBitmap = if (format == ExportFormat.JPG && bitmap.hasAlpha()) bitmap.withWhiteBackground() else bitmap
    try {
        return publishEncodedImage(target) { out ->
            outputBitmap.compress(resolveCompressFormat(format), quality.coerceIn(1, 100), out)
        }
    } finally {
        if (outputBitmap !== bitmap) outputBitmap.recycle()
    }
}

private fun Bitmap.withWhiteBackground(): Bitmap {
    val out = createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(android.graphics.Color.WHITE)
    canvas.drawBitmap(this, 0f, 0f, null)
    return out
}

private fun readImageSize(context: Context, input: PickedInput): IntSize? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    when {
        input.file != null -> BitmapFactory.decodeFile(input.file.absolutePath, options)
        input.uri != null -> context.contentResolver.openInputStream(input.uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        else -> return null
    }
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    return IntSize(options.outWidth, options.outHeight)
}

internal fun buildUniqueFile(directory: File, baseName: String, extension: String): File {
    directory.mkdirs()
    val ext = extension.trimStart('.')
    var candidate = File(directory, "$baseName.$ext")
    var index = 1
    while (candidate.exists()) {
        candidate = File(directory, "${baseName}_$index.$ext")
        index++
    }
    return candidate
}

internal fun sanitizeFileName(name: String): String {
    return name
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { "untitled" }
}

