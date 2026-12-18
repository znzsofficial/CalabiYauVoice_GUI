package com.nekolaska.calabiyau.feature.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import kotlin.math.max
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

internal val CropPreviewNestedScrollBlocker = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = available

    override suspend fun onPreFling(available: Velocity): Velocity = available
}

@Composable
internal fun ImagePreviewStrip(
    items: List<PickedInput>,
    enabled: Boolean = true,
    onPreviewClick: ((Int) -> Unit)? = null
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
                        contentDescription = onPreviewClick?.let { strings.getString(R.string.media_preview_image, index + 1) },
                        modifier = Modifier.size(88.dp).then(
                            if (onPreviewClick != null) Modifier.clickable(enabled = enabled) { onPreviewClick(index) }
                            else Modifier
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImagePreviewBottomSheet(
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
                            NineGridPreview(item, Modifier.fillMaxWidth().height(previewHeight))
                            ExportOptions(
                                quality = compressQuality,
                                onQualityChange = onCompressQualityChange,
                                format = compressFormat,
                                onFormatChange = onCompressFormatChange
                            )
                        }
                        ImagePreviewMode.CROP -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val index = currentIndex
                                key(index, item, state.cropPreset) {
                                    InteractiveCropPreview(
                                        item = item,
                                        preset = state.cropPreset,
                                        previewState = state.cropPreviewStates[index] ?: CropPreviewState(),
                                        onPreviewStateChange = { updated ->
                                            state.cropPreviewStates[index] = updated
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(previewHeight)
                                    )
                                }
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
                        rememberImageDisplayName(item),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.items.size > 1) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically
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
            FlowRow(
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
    val previewResult by key(item, quality, format) {
        produceState<ToolPreview<CompressPreviewData>>(initialValue = ToolPreview(), item, quality, format) {
            delay(120.milliseconds)
            value = loadToolPreview {
                buildCompressPreviewData(context, item, format, quality)
            }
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
private fun NineGridPreview(item: PickedInput, modifier: Modifier) {
    val context = LocalContext.current
    val source by key(item) {
        produceState<IntSize?>(initialValue = null) {
            value = loadToolPreview { readImageSize(context, item) }.data
        }
    }
    Surface(
        shape = smoothCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = item.file ?: item.uri,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            val image = source ?: return@Box
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val frame = fittedImageRect(IntSize(size.width.toInt(), size.height.toInt()), image)
                val guide = Color.White.copy(alpha = 0.85f)
                for (edge in 1..2) {
                    val x = frame.left + frame.width * gridEdge(image.width, edge) / image.width
                    val y = frame.top + frame.height * gridEdge(image.height, edge) / image.height
                    drawLine(guide, Offset(x, frame.top), Offset(x, frame.bottom), strokeWidth = 1.5.dp.toPx())
                    drawLine(guide, Offset(frame.left, y), Offset(frame.right, y), strokeWidth = 1.5.dp.toPx())
                }
            }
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
        imageSize = loadToolPreview { readImageSize(context, item) }.data ?: IntSize.Zero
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
                val currentScale = interactionScale.coerceIn(minScale, max(5f, minScale))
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
                                val nextScale = (interactionScale * zoom).coerceIn(minScale, max(5f, minScale))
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
                                        (max(2f, minScale * 2f)).coerceAtMost(max(5f, minScale))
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

@Composable
internal fun rememberImageDisplayName(item: PickedInput): String {
    item.file?.let { return it.name }
    val context = LocalContext.current
    val name by key(item) {
        produceState<String?>(initialValue = null) {
            value = loadToolPreview { inputDisplayName(context, item) }.data
        }
    }
    return name ?: LocalResources.current.getString(R.string.media_untitled_image)
}
