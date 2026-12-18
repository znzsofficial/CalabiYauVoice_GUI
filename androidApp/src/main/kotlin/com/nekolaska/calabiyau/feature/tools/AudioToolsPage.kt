package com.nekolaska.calabiyau.feature.tools

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import java.util.*

@Composable
internal fun AudioToolsPage(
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
    val strings = LocalResources.current
    val callbacks = rememberToolJobCallbacks(onBusyChange, onResult, rememberSnackbarLauncher())
    val controller = rememberAudioToolsController(callbacks)
    val audioHistory = controller.history
    val audio = audioHistory.current
    val options = controller.options
    val preview = controller.preview
    val settings = preview.settings
    val latestController by rememberUpdatedState(controller)

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { latestController.loadInput(PickedInput(uri = it)) }
    }

    ToolPageColumn {
        Surface(
            shape = AppShapes.card,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(AppSpacing.cardContent),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap)
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Icon(
                            Icons.Outlined.AudioFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(modifier = Modifier.widthIn(min = 144.dp).weight(1f)) {
                        Text(strings.getString(R.string.media_audio_preview), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (audio == null) Text(strings.getString(R.string.media_import_audio_to_see_its_waveform_and), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Surface(shape = AppShapes.capsule, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Text(
                            text = if (audio == null) strings.getString(R.string.media_empty) else strings.getString(R.string.media_imported_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                AudioActionButton(
                    text = strings.getString(R.string.media_import_audio),
                    icon = Icons.Outlined.AudioFile,
                    enabled = !isBusy
                ) {
                    onPickFilesFromFileManager(
                        AppPrefs.savePath,
                        strings.getString(R.string.media_select_audio_file),
                        strings.getString(R.string.media_choose_audio_in_the_file_manager_or),
                        false,
                        { audioPicker.launch("audio/*") }
                    ) { paths ->
                        paths.toPickedFileInputs().firstOrNull()?.let(latestController::loadInput)
                    }
                }
                AudioActionButton(
                    text = strings.getString(R.string.media_export_audio),
                    icon = Icons.Outlined.FileDownload,
                    enabled = !isBusy && audio?.wav != null
                ) { controller.export(outputPath) }

                if (audio == null) {
                    EmptyAudioPreview()
                } else {
                    AudioSummary(audio)
                    val wav = preview.wav
                    if (wav != null) {
                        val playheadMs = preview.playheadMs
                        val playing = preview.isPreviewPlaying()
                        AudioTimelineViewport(
                            audio = wav,
                            playheadMs = playheadMs,
                            viewportStartMs = preview.viewportStartMs,
                            viewportDurationMs = preview.viewportDurationMs,
                            onPlayheadChange = preview::seek,
                            onPanViewport = preview::pan,
                            onZoomViewport = preview::zoom
                        )
                        Surface(
                            shape = smoothCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        FilledIconButton(
                                            onClick = { preview.togglePlayback() },
                                            enabled = !isBusy,
                                            shape = CircleShape,
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                contentDescription = strings.getString(if (playing) R.string.media_pause else R.string.ui_play),
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = strings.getString(if (playing) R.string.media_playing else R.string.media_paused),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "${formatDuration(playheadMs)} / ${formatDuration(wav.durationMs)}",
                                                style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    FilledTonalIconButton(
                                        onClick = { preview.seek(0L) },
                                        enabled = !isBusy
                                    ) {
                                        Icon(Icons.Outlined.SkipPrevious, contentDescription = strings.getString(R.string.media_back_to_start))
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { (playheadMs.toFloat() / wav.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                    strokeCap = StrokeCap.Round,
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            }
                        }
                        Text(
                            if (wav.spectrogramBitmap == null && preview.rendering) {
                                strings.getString(R.string.media_generating_spectrogram_you_can_still_pan_and)
                            } else {
                                strings.getString(R.string.media_drag_to_pan_pinch_to_zoom_tap)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Surface(shape = smoothCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)) {
                            Text(
                                text = strings.getString(R.string.media_waveform_unavailable_showing_metadata_only),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(14.dp)
                            )
                        }
                    }
                    AudioHistoryTimeline(
                        steps = audioHistory.steps,
                        currentIndex = audioHistory.currentIndex,
                        isBusy = isBusy,
                        onUndo = { controller.select(audioHistory.nextIndex(-1)) },
                        onRedo = { controller.select(audioHistory.nextIndex(1)) },
                        onSelect = controller::select
                    )
                }

            }
        }

        ToolCard(
            title = strings.getString(R.string.media_trim_silence),
            subtitle = strings.getString(R.string.media_remove_silence_from_the_start_or_end),
            icon = Icons.Outlined.SpaceBar
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AudioFields {
                    OutlinedTextField(
                        value = options.trimThresholdPercent,
                        onValueChange = { options.trimThresholdPercent = it },
                        label = { Text(strings.getString(R.string.media_threshold)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = options.minimumSilenceMs,
                        onValueChange = { options.minimumSilenceMs = it },
                        label = { Text(strings.getString(R.string.media_min_silence_ms)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                ModeChips(WavTrimMode.entries, options.trimMode, { options.trimMode = it }, Icons.Outlined.SpaceBar) { strings.getString(it.label) }
                AudioActionButton(strings.getString(R.string.media_trim), Icons.Outlined.SpaceBar, !isBusy && audio?.wav != null) {
                    controller.edit(options.trim())
                }
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_audio_repair),
            subtitle = strings.getString(R.string.media_noise_gate_fades_dc_offset_and_phase),
            icon = Icons.Outlined.Healing
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AudioModuleHeader(strings.getString(R.string.media_noise_gate), strings.getString(R.string.media_reduce_background_noise_in_quiet_passages), Icons.Outlined.Healing)
                AudioFields {
                    OutlinedTextField(
                        value = options.gateThresholdPercent,
                        onValueChange = { options.gateThresholdPercent = it },
                        label = { Text(strings.getString(R.string.media_gate)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = options.gateReductionDb,
                        onValueChange = { options.gateReductionDb = it },
                        label = { Text(strings.getString(R.string.media_reduction_db)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                AudioActionButton(strings.getString(R.string.media_apply_noise_gate), Icons.Outlined.Healing, !isBusy && audio?.wav != null) {
                    controller.edit(options.gate())
                }
                AudioModuleHeader(strings.getString(R.string.media_fade), strings.getString(R.string.media_reduce_clicks_at_both_ends_and_correct), Icons.Outlined.Tune)
                AudioFields {
                    OutlinedTextField(
                        value = options.fadeInMs,
                        onValueChange = { options.fadeInMs = it.filter(Char::isDigit) },
                        label = { Text(strings.getString(R.string.media_fade_in_ms)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = options.fadeOutMs,
                        onValueChange = { options.fadeOutMs = it.filter(Char::isDigit) },
                        label = { Text(strings.getString(R.string.media_fade_out_ms)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                AudioActionButton(strings.getString(R.string.media_apply_fades), Icons.Outlined.Tune, !isBusy && audio?.wav != null) {
                    controller.edit(options.fade())
                }
                AudioActionButton(strings.getString(R.string.media_remove_dc_offset), Icons.Outlined.CenterFocusStrong, !isBusy && audio?.wav != null) {
                    controller.edit(AudioEdit.RemoveDc)
                }
                AudioModuleHeader(strings.getString(R.string.media_phase), strings.getString(R.string.media_invert_polarity_or_swap_stereo_channels), Icons.Outlined.SwapHoriz)
                ModeChips(WavPhaseMode.entries, options.phaseMode, { options.phaseMode = it }, Icons.Outlined.SwapHoriz) { strings.getString(it.label) }
                AudioActionButton(strings.getString(R.string.media_apply_phase_changes), Icons.Outlined.SwapHoriz, !isBusy && audio?.wav != null) {
                    controller.edit(AudioEdit.Phase(options.phaseMode))
                }
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_volume),
            subtitle = strings.getString(R.string.media_adjust_gain_or_normalize_peaks),
            icon = Icons.Outlined.GraphicEq
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ModeChips(WavVolumeMode.entries, options.volumeMode, { options.volumeMode = it }, Icons.Outlined.GraphicEq) { strings.getString(it.label) }
                AudioFields {
                    OutlinedTextField(
                        value = options.gainPercent,
                        onValueChange = { options.gainPercent = it },
                        label = { Text(strings.getString(R.string.media_volume_label)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = options.targetPeakPercent,
                        onValueChange = { options.targetPeakPercent = it },
                        label = { Text(strings.getString(R.string.media_peak)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                AudioActionButton(strings.getString(R.string.media_apply), Icons.Outlined.GraphicEq, !isBusy && audio?.wav != null) {
                    controller.edit(options.volume())
                }
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_channel_conversion),
            subtitle = strings.getString(R.string.media_convert_between_mono_and_stereo),
            icon = Icons.Outlined.SurroundSound
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val channels = audio?.wav?.data?.channels
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WavChannelMode.entries.forEach { mode ->
                        val supported = channels == null || (channels == 1 && mode == WavChannelMode.MONO_TO_STEREO) || (channels == 2 && mode == WavChannelMode.STEREO_TO_MONO)
                        FilterChip(
                            selected = options.channelMode == mode,
                            onClick = { if (supported) options.channelMode = mode },
                            enabled = supported,
                            label = { Text(strings.getString(mode.label)) },
                            leadingIcon = if (options.channelMode == mode) {
                                { Icon(Icons.Outlined.SurroundSound, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null
                        )
                    }
                }
                AudioActionButton(strings.getString(R.string.media_convert), Icons.Outlined.SurroundSound, !isBusy && audio?.wav != null) {
                    controller.edit(AudioEdit.Channels(options.channelMode))
                }
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_spectrogram_settings),
            subtitle = strings.getString(R.string.media_adjust_resolution_frequency_range_and_colors),
            icon = Icons.Outlined.GraphicEq
        ) {
            SpectrogramSettingsPanel(settings, preview)
        }
    }
}

@Composable
private fun AudioHistoryTimeline(
    steps: List<AudioHistoryStep>,
    currentIndex: Int,
    isBusy: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSelect: (Int) -> Unit
) {
    val strings = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                onClick = onUndo,
                enabled = !isBusy && currentIndex > 0,
                shape = smoothCornerShape(20.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text(strings.getString(R.string.media_undo))
            }
            FilledTonalButton(
                onClick = onRedo,
                enabled = !isBusy && currentIndex in 0 until steps.lastIndex,
                shape = smoothCornerShape(20.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text(strings.getString(R.string.media_redo))
            }
            Text(
                text = if (currentIndex in steps.indices) strings.getString(R.string.media_current, steps[currentIndex].label) else strings.getString(R.string.media_no_history_yet),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            steps.forEachIndexed { index, step ->
                FilterChip(
                    selected = index == currentIndex,
                    onClick = { if (!isBusy) onSelect(index) },
                    enabled = !isBusy,
                    label = { Text("${index + 1}. ${step.label}", style = MaterialTheme.typography.labelLarge.tacticalTabular(), maxLines = 1) },
                    leadingIcon = if (index == currentIndex) {
                        { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null
                )
            }
        }
    }
}

@Composable
private fun AudioModuleHeader(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = smoothCornerShape(10.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(8.dp).size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun <T> ModeChips(
    modes: List<T>,
    selected: T,
    onSelected: (T) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: (T) -> String
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        modes.forEach { mode ->
            FilterChip(
                selected = selected == mode,
                onClick = { onSelected(mode) },
                label = { Text(label(mode)) },
                leadingIcon = if (selected == mode) {
                    { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null
            )
        }
    }
}

@Composable
internal fun ColumnScope.AudioActionButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.card
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.size(AppSpacing.itemGap))
        Text(text)
    }
}

@Composable
private fun AudioFields(content: @Composable FlowRowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            maxItemsInEachRow = if (maxWidth / LocalDensity.current.fontScale >= 300.dp) 2 else 1,
            content = content
        )
    }
}

@Composable
private fun SpectrogramSettingsPanel(settings: AudioSpectrogramSettings, preview: AudioPreviewController) {
    val strings = LocalResources.current
    with(settings) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolSwitchRow(strings.getString(R.string.media_auto_tune_by_duration), autoSpectrogramTuning) {
                autoSpectrogramTuning = it
                if (it) applyAutoSpectrogramTuning(preview.wav)
            }
            AudioFields {
                OutlinedTextField(
                    value = spectrogramWindowSize,
                    onValueChange = { spectrogramWindowSize = it },
                    label = { Text(strings.getString(R.string.media_fft_window)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = spectrogramHopPercent,
                    onValueChange = { spectrogramHopPercent = it },
                    label = { Text(strings.getString(R.string.media_hop)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
            }

            AudioFields {
                OutlinedTextField(
                    value = spectrogramTimeBins,
                    onValueChange = { spectrogramTimeBins = it },
                    label = { Text(strings.getString(R.string.media_time_bins)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = spectrogramFrequencyBins,
                    onValueChange = { spectrogramFrequencyBins = it },
                    label = { Text(strings.getString(R.string.media_frequency_bins)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
            }

            OutlinedTextField(
                value = spectrogramCutoffHz,
                onValueChange = { spectrogramCutoffHz = it },
                label = { Text(strings.getString(R.string.media_cutoff_hz)) },
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(strings.getString(R.string.media_0_auto_half_the_sample_rate)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = smoothCornerShape(16.dp)
            )

            AudioFields {
                OutlinedTextField(
                    value = spectrogramGainDb,
                    onValueChange = { spectrogramGainDb = it },
                    label = { Text(strings.getString(R.string.media_gain_db)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = smoothCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = spectrogramGamma,
                    onValueChange = { spectrogramGamma = it },
                    label = { Text(strings.getString(R.string.media_gamma)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = smoothCornerShape(16.dp)
                )
            }
            OutlinedTextField(
                value = spectrogramFloorDb,
                onValueChange = { spectrogramFloorDb = it },
                label = { Text(strings.getString(R.string.media_noise_floor_db)) },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = smoothCornerShape(16.dp)
            )

            Text(strings.getString(R.string.media_color_scheme), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SpectrogramPalette.entries.forEach { option ->
                    FilterChip(
                        selected = spectrogramPalette == option,
                        onClick = { spectrogramPalette = option },
                        label = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = CircleShape, color = Color(option.highColorArgb), modifier = Modifier.size(10.dp)) {}
                                Surface(shape = CircleShape, color = Color(option.lowColorArgb), modifier = Modifier.size(10.dp)) {}
                                Text(strings.getString(option.label))
                            }
                        },
                        leadingIcon = if (spectrogramPalette == option) {
                            { Icon(Icons.Outlined.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null
                    )
                }
            }
            Text(strings.getString(R.string.media_redraw_to_apply_changes), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            AudioActionButton(strings.getString(R.string.media_redraw), Icons.Outlined.GraphicEq, preview.wav != null) {
                persistSpectrogramPreferences()
                preview.redraw()
            }
        }
    }
}

@Composable
private fun EmptyAudioPreview() {
    val strings = LocalResources.current
    Surface(
        shape = smoothCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.AudioFile,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
            Text(
                text = strings.getString(R.string.media_no_audio_imported),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = strings.getString(R.string.media_waveform_and_spectrogram_preview_nexports_as_wav),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AudioSummary(audio: AudioPreviewState) {
    val strings = LocalResources.current
    Surface(shape = smoothCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(audio.meta.name, fontWeight = FontWeight.SemiBold)
            val meta = audio.meta
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val style = MaterialTheme.typography.bodySmall.tacticalTabular()
                val tint = MaterialTheme.colorScheme.onSurfaceVariant
                Text(formatDuration(meta.durationMs), style = style, color = tint)
                if (audio.wav == null) meta.sampleRate?.let { Text("$it Hz", style = style, color = tint) }
                meta.bitrate?.let { Text("$it bps", style = style, color = tint) }
                Text(meta.mimeType, style = style, color = tint)
            }
            meta.artist?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            audio.wav?.let { wav ->
                Text(
                    strings.getString(R.string.media_wav_hz_bit_ch_peak, wav.data.sampleRate, wav.data.bitsPerSample, wav.data.channels, wav.peakPercent.format1()),
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
}
