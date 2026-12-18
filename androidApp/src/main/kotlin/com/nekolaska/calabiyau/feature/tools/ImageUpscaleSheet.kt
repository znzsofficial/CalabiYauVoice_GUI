package com.nekolaska.calabiyau.feature.tools

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpscaleBottomSheet(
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
    val previewResult by key(currentItem, factor, algorithm, hardEdgeMix, sharpenAmount) {
        produceState<ToolPreview<UpscalePreviewData>>(initialValue = ToolPreview(), currentItem, factor, algorithm, hardEdgeMix, sharpenAmount) {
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
                    rememberImageDisplayName(item),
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
