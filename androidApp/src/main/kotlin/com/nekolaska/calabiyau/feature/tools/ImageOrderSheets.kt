package com.nekolaska.calabiyau.feature.tools

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StitchBottomSheet(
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

            ToolSwitchRow(strings.getString(R.string.media_enlarge_small_images_to_fill_gaps), upscaleSmall, onUpscaleSmallChange)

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
internal fun GifComposeBottomSheet(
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

            ToolSwitchRow(strings.getString(R.string.media_smooth_colors_with_dithering), ditherEnabled, onDitherEnabledChange)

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
                                text = rememberImageDisplayName(item),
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
