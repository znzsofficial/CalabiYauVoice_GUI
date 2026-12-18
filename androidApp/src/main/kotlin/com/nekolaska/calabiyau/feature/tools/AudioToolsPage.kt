package com.nekolaska.calabiyau.feature.tools

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.*
import kotlin.math.*
import kotlin.time.Duration.Companion.milliseconds

private data class AudioProcessOutcome(
    val output: ToolOutput,
    val preview: LoadedWavAudio? = null
)

@Composable
internal fun AudioToolsPage(
    outputPath: String,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onResult: (ToolOutput) -> Unit,
    onPickDirectoryFromFileManager: (
        initialPath: String?,
        title: String,
        description: String,
        onPicked: (String) -> Unit
    ) -> Unit,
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
    var currentAudio by remember { mutableStateOf<AudioPreviewState?>(null) }
    val playbackOwner = remember { Any() }
    var spectrogramJob by remember { mutableStateOf<Job?>(null) }
    val audioHistory = remember { AudioHistoryController(File(context.cacheDir, "audio_tool_history_${System.nanoTime()}")) }
    var trimThresholdPercent by remember { mutableStateOf("1.5") }
    var minimumSilenceMs by remember { mutableStateOf("120") }
    var trimMode by remember { mutableStateOf(WavTrimMode.BOTH) }
    var channelMode by remember { mutableStateOf(WavChannelMode.STEREO_TO_MONO) }
    var volumeMode by remember { mutableStateOf(WavVolumeMode.NORMALIZE) }
    var gainPercent by remember { mutableStateOf("120") }
    var targetPeakPercent by remember { mutableStateOf("90") }
    var gateThresholdPercent by remember { mutableStateOf("2") }
    var gateReductionDb by remember { mutableStateOf("24") }
    var fadeInMs by remember { mutableStateOf("10") }
    var fadeOutMs by remember { mutableStateOf("50") }
    var phaseMode by remember { mutableStateOf(WavPhaseMode.INVERT_ALL) }
    var playheadMs by rememberSaveable { mutableLongStateOf(0L) }
    var viewportStartMs by rememberSaveable { mutableFloatStateOf(0f) }
    var viewportDurationMs by rememberSaveable { mutableFloatStateOf(30_000f) }
    var spectrogramRequestId by remember { mutableLongStateOf(0L) }
    var spectrogramWindowSize by rememberSaveable { mutableStateOf(AppPrefs.audioSpectrogramWindowSize.toString()) }
    var spectrogramHopPercent by rememberSaveable { mutableStateOf(AppPrefs.audioSpectrogramHopPercent.toString()) }
    var spectrogramTimeBins by rememberSaveable { mutableStateOf(AppPrefs.audioSpectrogramTimeBins.toString()) }
    var spectrogramFrequencyBins by rememberSaveable { mutableStateOf(AppPrefs.audioSpectrogramFrequencyBins.toString()) }
    var spectrogramCutoffHz by rememberSaveable { mutableStateOf(AppPrefs.audioSpectrogramCutoffHz.toString()) }
    var spectrogramGainDb by rememberSaveable { mutableStateOf(AppPrefs.audioSpectrogramGainDb.toString()) }
    var spectrogramGamma by rememberSaveable { mutableStateOf(AppPrefs.audioSpectrogramGamma.toString()) }
    var spectrogramFloorDb by rememberSaveable { mutableStateOf(AppPrefs.audioSpectrogramFloorDb.toString()) }
    var autoSpectrogramTuning by rememberSaveable { mutableStateOf(true) }
    var spectrogramPalette by rememberSaveable { mutableStateOf(SpectrogramPalette.fromPref(AppPrefs.audioSpectrogramPalette)) }
    val isAudioPlaying by AudioPlayerManager.isPlaying
    val playingSource by AudioPlayerManager.playingSource

    @Suppress("UNUSED_EXPRESSION")
    onPickDirectoryFromFileManager

    DisposableEffect(Unit) {
        onDispose {
            spectrogramJob?.cancel()
            AudioPlayerManager.stopOwned(playbackOwner)
            audioHistory.cleanup()
        }
    }

    fun applyAutoSpectrogramTuning(durationMs: Long? = currentAudio?.asset?.wav?.durationMs) {
        val durationSeconds = durationMs?.takeIf { it > 0 }?.let { it / 1000.0 } ?: 60.0
        spectrogramWindowSize = when {
            durationSeconds < 20.0 -> "512"
            durationSeconds < 180.0 -> "768"
            else -> "1024"
        }
        spectrogramHopPercent = when {
            durationSeconds < 60.0 -> "8"
            durationSeconds < 600.0 -> "10"
            else -> "14"
        }
        val timeBins = when {
            durationSeconds < 15.0 -> 2400
            durationSeconds < 120.0 -> 3200
            durationSeconds < 600.0 -> 5000
            else -> 7000
        }
        spectrogramTimeBins = timeBins.coerceIn(120, 12000).toString()
        val frequencyBins = if ((currentAudio?.asset?.wav?.data?.sampleRate ?: 0) >= 96000) 1024 else 768
        spectrogramFrequencyBins = frequencyBins.coerceIn(64, 2048).toString()
    }

    fun setPreview(state: AudioPreviewState) {
        currentAudio = state
        playheadMs = 0L
        viewportStartMs = 0f
        val preview = state.asset.wav
        if (preview != null) {
            viewportDurationMs = min(30_000f, max(1_000f, preview.durationMs.toFloat()))
            channelMode = if (preview.data.channels == 1) WavChannelMode.MONO_TO_STEREO else WavChannelMode.STEREO_TO_MONO
            if (autoSpectrogramTuning) applyAutoSpectrogramTuning(preview.durationMs)
        }
    }

    suspend fun pushAudioHistory(label: String, state: AudioPreviewState, replace: Boolean = false): AudioPreviewState {
        val committed = audioHistory.push(label, state, replace) ?: error(strings.getString(R.string.media_cannot_decode_audio_to_editable_wav))
        AudioPlayerManager.stopOwned(playbackOwner)
        setPreview(committed)
        return committed
    }

    fun currentAudioSource(): String? = currentAudio?.asset?.wav?.file?.absolutePath

    fun currentSpectrogramConfig(): SpectrogramRenderConfig {
        return SpectrogramRenderConfig(
            windowSize = spectrogramWindowSize.toIntOrNull()?.coerceIn(256, 8192) ?: 1024,
            hopRatio = (spectrogramHopPercent.toIntOrNull()?.coerceIn(5, 80) ?: 25) / 100f,
            maxTimeBins = spectrogramTimeBins.toIntOrNull()?.coerceIn(120, 12000) ?: 1200,
            maxFrequencyBins = spectrogramFrequencyBins.toIntOrNull()?.coerceIn(64, 2048) ?: 512,
            cutoffFrequencyHz = spectrogramCutoffHz.toIntOrNull()?.coerceIn(0, 96000) ?: 0,
            lowColorArgb = spectrogramPalette.lowColorArgb,
            highColorArgb = spectrogramPalette.highColorArgb,
            gainDb = spectrogramGainDb.toDoubleOrNull()?.coerceIn(-24.0, 36.0) ?: 6.0,
            gamma = spectrogramGamma.toDoubleOrNull()?.coerceIn(0.35, 3.0) ?: 1.2,
            floorDb = spectrogramFloorDb.toDoubleOrNull()?.coerceIn(-120.0, -24.0) ?: -72.0
        )
    }

    fun persistSpectrogramPreferences() {
        AppPrefs.audioSpectrogramWindowSize = spectrogramWindowSize.toIntOrNull()?.coerceIn(256, 8192) ?: 1024
        AppPrefs.audioSpectrogramHopPercent = spectrogramHopPercent.toIntOrNull()?.coerceIn(5, 80) ?: 25
        AppPrefs.audioSpectrogramTimeBins = spectrogramTimeBins.toIntOrNull()?.coerceIn(120, 12000) ?: 1200
        AppPrefs.audioSpectrogramFrequencyBins = spectrogramFrequencyBins.toIntOrNull()?.coerceIn(64, 2048) ?: 512
        AppPrefs.audioSpectrogramCutoffHz = spectrogramCutoffHz.toIntOrNull()?.coerceIn(0, 96000) ?: 0
        AppPrefs.audioSpectrogramPalette = spectrogramPalette.prefKey
        AppPrefs.audioSpectrogramGainDb = spectrogramGainDb.toFloatOrNull()?.coerceIn(-24f, 36f) ?: 6f
        AppPrefs.audioSpectrogramGamma = spectrogramGamma.toFloatOrNull()?.coerceIn(0.35f, 3f) ?: 1.2f
        AppPrefs.audioSpectrogramFloorDb = spectrogramFloorDb.toFloatOrNull()?.coerceIn(-120f, -24f) ?: -72f
    }

    fun isPreviewPlaying(): Boolean = isAudioPlaying && playingSource == currentAudioSource()

    fun togglePlayback(positionMs: Long = playheadMs) {
        val source = currentAudioSource() ?: return
        if (isPreviewPlaying()) {
            AudioPlayerManager.playFrom(source, null, playbackOwner)
        } else {
            AudioPlayerManager.playFrom(source, positionMs.toInt(), playbackOwner)
        }
    }

    fun attachSpectrogramPreview(requestId: Long, wav: LoadedWavAudio) {
        if (spectrogramRequestId != requestId) return
        val current = currentAudio ?: return
        if (current.asset.wav?.file != wav.file) return
        currentAudio = current.copy(
            asset = current.asset.copy(
                wav = wav
            )
        )
    }

    fun scheduleSpectrogramPreview(
        wav: LoadedWavAudio,
        config: SpectrogramRenderConfig = currentSpectrogramConfig(),
        force: Boolean = false
    ) {
        if (!force && wav.spectrogramBitmap != null) return
        val requestId = ++spectrogramRequestId
        spectrogramJob?.cancel()
        spectrogramJob = scope.launch {
            var owned: android.graphics.Bitmap? = null
            try {
                val updated = withContext(Dispatchers.Default + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
                    wav.copy(spectrogramBitmap = buildSpectrogramBitmap(wav.data, config).also { owned = it })
                }
                if (spectrogramRequestId == requestId && currentAudio?.asset?.wav?.file == wav.file) {
                    attachSpectrogramPreview(requestId, updated)
                    owned = null
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showSnack(strings.getString(R.string.media_spectrogram_failed, e.mediaMessage(strings))) }
            finally { owned?.recycle() }
        }
    }

    fun selectAudioHistory(index: Int) {
        scope.launch {
            onBusyChange(true)
            runCatching {
                audioHistory.select(index) ?: return@runCatching null
            }.onSuccess { selected ->
                val [step, state] = selected ?: return@onSuccess
                AudioPlayerManager.stopOwned(playbackOwner)
                setPreview(state)
                state.asset.wav?.let { scheduleSpectrogramPreview(it, force = true) }
                showSnack(strings.getString(R.string.media_timeline, step.label))
            }.onFailure {
                if (it is CancellationException) { onBusyChange(false); throw it }
                showSnack(strings.getString(R.string.media_cannot_load_history, it.mediaMessage(strings)))
            }
            onBusyChange(false)
        }
    }

    fun moveAudioHistory(delta: Int) {
        selectAudioHistory(audioHistory.nextIndex(delta))
    }

    fun loadInput(input: PickedInput) {
        scope.launch {
            onBusyChange(true)
            try {
                withAudioWorkspace(context.cacheDir) { dir ->
                    val asset = withContext(Dispatchers.IO + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
                        loadAudioAssetForPreview(context, input, dir) ?: error(strings.getString(R.string.media_cannot_read_audio_file))
                    }
                    // A metadata-only source is still a useful preview, but a failed replacement
                    // must never discard an existing editable session.
                    if (asset.wav == null) {
                        check(audioHistory.steps.isEmpty()) { strings.getString(R.string.media_decoding_failed_your_edits_are_intact) }
                        setPreview(AudioPreviewState(asset, false))
                    } else {
                        val state = pushAudioHistory(strings.getString(R.string.media_import), AudioPreviewState(asset, true), replace = true)
                        state.asset.wav?.let { scheduleSpectrogramPreview(it, force = true) }
                    }
                    showSnack(strings.getString(R.string.media_imported, asset.meta.name))
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showSnack(strings.getString(R.string.media_audio_import_failed, e.mediaMessage(strings))) }
            finally { onBusyChange(false) }
        }
    }

    fun processCurrent(title: String, block: (PickedInput, File) -> AudioProcessOutcome) {
        val audio = currentAudio?.asset?.wav ?: run {
            showSnack(strings.getString(R.string.media_no_audio_imported))
            return
        }
        scope.launch {
            onBusyChange(true)
            try { withAudioWorkspace(context.cacheDir) { previewDir ->
                val outcome = withContext(Dispatchers.IO + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
                    block(audio.input, previewDir)
                }
                check(outcome.output.files.isEmpty() || outcome.preview != null) { strings.getString(R.string.media_cannot_read_result_your_edits_are_intact) }
                outcome.preview?.let { preview ->
                    val meta = withContext(Dispatchers.IO) {
                        inspectAudioMeta(context, preview.input) ?: error(strings.getString(R.string.media_cannot_read_audio_metadata))
                    }
                    val currentState = pushAudioHistory(
                        title,
                        AudioPreviewState(
                            LoadedAudioAsset(
                                input = preview.input,
                                file = preview.file,
                                meta = meta,
                                wav = preview
                            ),
                            canPreviewWaveform = true
                        )
                    )
                    currentState.asset.wav?.let { scheduleSpectrogramPreview(it, force = true) }
                }
                showSnack(outcome.output.message)
            } } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showSnack(strings.getString(R.string.media_processing_failed, e.mediaMessage(strings))) }
            finally { onBusyChange(false) }
        }
    }

    fun exportCurrentAudio() {
        val wav = currentAudio?.asset?.wav ?: run { showSnack(strings.getString(R.string.media_no_audio_to_export)); return }
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_export_failed)
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "音频工具/导出音频")
            val requested = File(outputDir, "${sanitizeFileName(wav.name.substringBeforeLast('.'))}.wav")
            val target = publishToolOutput(requested) { wav.file.copyToolFile(it) }
            ToolOutput(title = strings.getString(R.string.media_audio_exported), message = strings.getString(R.string.media_exported, target.name), files = listOf(target), directory = outputDir)
        }
    }

    LaunchedEffect(currentAudio?.asset?.wav?.file?.absolutePath) {
        while (true) {
            val source = currentAudio?.asset?.wav?.file?.absolutePath ?: break
            if (playingSource == source && isAudioPlaying) {
                playheadMs = AudioPlayerManager.getCurrentPosition().toLong()
            }
            delay(120.milliseconds)
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { loadInput(PickedInput(uri = it)) }
    }

    val audio = currentAudio
    val audioSourcePath = audio?.asset?.wav?.file?.absolutePath
    val playbackProgress = audio?.asset?.wav?.durationMs?.takeIf { it > 0L }?.let { durationMs ->
        (playheadMs.coerceIn(0L, durationMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } ?: 0f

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
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Icon(
                            Icons.Outlined.AudioFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.getString(R.string.media_audio_preview), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(strings.getString(R.string.media_import_audio_to_see_its_waveform_and), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        paths.toPickedFileInputs().firstOrNull()?.let(::loadInput)
                    }
                }
                AudioActionButton(
                    text = strings.getString(R.string.media_export_audio),
                    icon = Icons.Outlined.FileDownload,
                    enabled = !isBusy && audio?.asset?.wav != null
                ) { exportCurrentAudio() }

                if (audio == null) {
                    EmptyAudioPreview()
                } else {
                    AudioSummary(audio)
                    if (audio.canPreviewWaveform && audio.asset.wav != null) {
                        val wav = audio.asset.wav
                        AudioTimelineViewport(
                            audio = wav,
                            playheadMs = playheadMs,
                            viewportStartMs = viewportStartMs,
                            viewportDurationMs = viewportDurationMs,
                            onPlayheadChange = { newPlayhead ->
                                playheadMs = newPlayhead
                                if (playingSource == audioSourcePath && isAudioPlaying) {
                                    AudioPlayerManager.seekTo(newPlayhead.toInt())
                                }
                            },
                            onPanViewport = { delta ->
                                val maxStart = max(0f, wav.durationMs.toFloat() - viewportDurationMs)
                                viewportStartMs = (viewportStartMs + delta).coerceIn(0f, maxStart)
                            },
                            onZoomViewport = { zoom, focusRatio ->
                                val oldDuration = viewportDurationMs
                                val newDuration = (oldDuration / zoom).coerceIn(500f, max(500f, wav.durationMs.toFloat()))
                                val focusMs = viewportStartMs + oldDuration * focusRatio
                                val maxStart = max(0f, wav.durationMs.toFloat() - newDuration)
                                viewportDurationMs = newDuration
                                viewportStartMs = (focusMs - newDuration * focusRatio).coerceIn(0f, maxStart)
                            }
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
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        FilledIconButton(
                                            onClick = { togglePlayback() },
                                            enabled = !isBusy,
                                            shape = CircleShape,
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                if (isPreviewPlaying()) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = if (isPreviewPlaying()) strings.getString(R.string.media_playing) else strings.getString(R.string.media_paused),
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
                                        onClick = {
                                            playheadMs = 0L
                                            if (playingSource == audioSourcePath && isAudioPlaying) {
                                                AudioPlayerManager.seekTo(0)
                                            }
                                        },
                                        enabled = !isBusy
                                    ) {
                                        Icon(Icons.Outlined.SkipPrevious, contentDescription = strings.getString(R.string.media_back_to_start))
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { playbackProgress },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                    strokeCap = StrokeCap.Round,
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            }
                        }
                        Text(
                            if (wav.spectrogramBitmap == null) {
                                strings.getString(R.string.media_generating_spectrogram_you_can_still_pan_and)
                            } else {
                                strings.getString(R.string.media_drag_to_pan_pinch_to_zoom_tap)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AudioHistoryTimeline(
                            steps = audioHistory.steps,
                            currentIndex = audioHistory.currentIndex,
                            isBusy = isBusy,
                            onUndo = { moveAudioHistory(-1) },
                            onRedo = { moveAudioHistory(1) },
                            onSelect = ::selectAudioHistory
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
                        AudioHistoryTimeline(
                            steps = audioHistory.steps,
                            currentIndex = audioHistory.currentIndex,
                            isBusy = isBusy,
                            onUndo = { moveAudioHistory(-1) },
                            onRedo = { moveAudioHistory(1) },
                            onSelect = ::selectAudioHistory
                        )
                    }
                }

            }
        }

        ToolCard(
            title = strings.getString(R.string.media_trim_silence),
            subtitle = strings.getString(R.string.media_remove_silence_from_the_start_or_end),
            icon = Icons.Outlined.SpaceBar
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = trimThresholdPercent,
                        onValueChange = { trimThresholdPercent = it },
                        label = { Text(strings.getString(R.string.media_threshold)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = minimumSilenceMs,
                        onValueChange = { minimumSilenceMs = it },
                        label = { Text(strings.getString(R.string.media_min_silence_ms)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                ModeChips(WavTrimMode.entries, trimMode, { trimMode = it }, Icons.Outlined.SpaceBar) { strings.getString(it.label) }
                AudioActionButton(strings.getString(R.string.media_trim), Icons.Outlined.SpaceBar, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent(strings.getString(R.string.media_trim_silence)) { input, outputDir ->
                        val thresholdRatio = trimThresholdPercent.toDoubleOrNull()?.div(100.0)?.coerceIn(0.001, 0.2) ?: 0.015
                        val minSilence = minimumSilenceMs.toIntOrNull()?.coerceIn(10, 5000) ?: 120
                        val result = trimWavInputSilence(context, input, outputDir, thresholdRatio, minSilence, trimMode)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(
                            output = ToolOutput(
                                title = strings.getString(R.string.media_silence_trimmed),
                                message = result?.let { strings.getString(R.string.media_preview_updated_removed_ms_at_start_and, it.trimmedStartMs, it.trimmedEndMs) } ?: strings.getString(R.string.media_no_silence_to_trim),
                                files = result?.let { listOf(it.outputFile) } ?: emptyList(),
                                directory = outputDir
                            ),
                            preview = preview
                        )
                    }
                }
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_audio_repair),
            subtitle = strings.getString(R.string.media_noise_gate_fades_dc_offset_and_phase),
            icon = Icons.Outlined.Healing
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AudioModuleHeader("De-noise", strings.getString(R.string.media_reduce_background_noise_in_quiet_passages), Icons.Outlined.Healing)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = gateThresholdPercent,
                        onValueChange = { gateThresholdPercent = it },
                        label = { Text(strings.getString(R.string.media_gate)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = gateReductionDb,
                        onValueChange = { gateReductionDb = it },
                        label = { Text(strings.getString(R.string.media_reduction_db)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                AudioActionButton(strings.getString(R.string.media_apply_noise_gate), Icons.Outlined.Healing, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent(strings.getString(R.string.media_noise_gate)) { input, outputDir ->
                        val result = applyWavNoiseGate(context, input, outputDir, gateThresholdPercent.toDoubleOrNull() ?: 2.0, gateReductionDb.toDoubleOrNull() ?: 24.0)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(
                            output = ToolOutput(strings.getString(R.string.media_noise_gate_applied), result?.let { strings.getString(R.string.media_preview_updated) } ?: strings.getString(R.string.media_no_audio_data_to_process), result?.let { listOf(it.outputFile) } ?: emptyList(), outputDir),
                            preview = preview
                        )
                    }
                }
                AudioModuleHeader("Fade / Repair", strings.getString(R.string.media_reduce_clicks_at_both_ends_and_correct), Icons.Outlined.Tune)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = fadeInMs,
                        onValueChange = { fadeInMs = it.filter(Char::isDigit) },
                        label = { Text(strings.getString(R.string.media_fade_in_ms)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = fadeOutMs,
                        onValueChange = { fadeOutMs = it.filter(Char::isDigit) },
                        label = { Text(strings.getString(R.string.media_fade_out_ms)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                AudioActionButton(strings.getString(R.string.media_apply_fades), Icons.Outlined.Tune, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent(strings.getString(R.string.media_fade)) { input, outputDir ->
                        val result = applyWavFade(context, input, outputDir, fadeInMs.toIntOrNull() ?: 10, fadeOutMs.toIntOrNull() ?: 50)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(ToolOutput(strings.getString(R.string.media_fades_applied), result?.let { strings.getString(R.string.media_preview_updated) } ?: strings.getString(R.string.media_no_audio_data_to_process), result?.let { listOf(it.outputFile) } ?: emptyList(), outputDir), preview)
                    }
                }
                AudioActionButton(strings.getString(R.string.media_remove_dc_offset), Icons.Outlined.CenterFocusStrong, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent(strings.getString(R.string.media_dc_offset)) { input, outputDir ->
                        val result = removeWavDcOffset(context, input, outputDir)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(ToolOutput(strings.getString(R.string.media_dc_offset_removed), result?.let { strings.getString(R.string.media_preview_updated) } ?: strings.getString(R.string.media_no_audio_data_to_process), result?.let { listOf(it.outputFile) } ?: emptyList(), outputDir), preview)
                    }
                }
                AudioModuleHeader("Phase", strings.getString(R.string.media_invert_polarity_or_swap_stereo_channels), Icons.Outlined.SwapHoriz)
                ModeChips(WavPhaseMode.entries, phaseMode, { phaseMode = it }, Icons.Outlined.SwapHoriz) { strings.getString(it.label) }
                AudioActionButton(strings.getString(R.string.media_apply_phase_changes), Icons.Outlined.SwapHoriz, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent(strings.getString(R.string.media_phase)) { input, outputDir ->
                        val result = applyWavPhase(context, input, outputDir, phaseMode)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(ToolOutput(strings.getString(R.string.media_phase_adjusted), result?.let { strings.getString(R.string.media_preview_updated) } ?: strings.getString(R.string.media_no_audio_data_to_process), result?.let { listOf(it.outputFile) } ?: emptyList(), outputDir), preview)
                    }
                }
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_volume),
            subtitle = strings.getString(R.string.media_adjust_gain_or_normalize_peaks),
            icon = Icons.Outlined.GraphicEq
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ModeChips(WavVolumeMode.entries, volumeMode, { volumeMode = it }, Icons.Outlined.GraphicEq) { strings.getString(it.label) }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = gainPercent,
                        onValueChange = { gainPercent = it },
                        label = { Text(strings.getString(R.string.media_volume_label)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = targetPeakPercent,
                        onValueChange = { targetPeakPercent = it },
                        label = { Text(strings.getString(R.string.media_peak)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                AudioActionButton(strings.getString(R.string.media_apply), Icons.Outlined.GraphicEq, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent(strings.getString(R.string.media_volume)) { input, outputDir ->
                        val gain = gainPercent.toIntOrNull()?.coerceIn(10, 400) ?: 120
                        val targetPeak = targetPeakPercent.toIntOrNull()?.coerceIn(10, 100) ?: 90
                        val result = adjustWavVolume(context, input, outputDir, volumeMode, gain, targetPeak)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(
                            output = ToolOutput(
                                title = strings.getString(R.string.media_volume_adjusted),
                                message = result?.let { strings.getString(R.string.media_preview_updated_label, it.sourcePeakPercent.format1(), it.targetPeakPercent.format1()) } ?: strings.getString(R.string.media_no_audio_data_to_process),
                                files = result?.let { listOf(it.outputFile) } ?: emptyList(),
                                directory = outputDir
                            ),
                            preview = preview
                        )
                    }
                }
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_channel_conversion),
            subtitle = strings.getString(R.string.media_convert_between_mono_and_stereo),
            icon = Icons.Outlined.SurroundSound
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val channels = currentAudio?.asset?.wav?.data?.channels
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WavChannelMode.entries.forEach { mode ->
                        val supported = channels == null || (channels == 1 && mode == WavChannelMode.MONO_TO_STEREO) || (channels == 2 && mode == WavChannelMode.STEREO_TO_MONO)
                        FilterChip(
                            selected = channelMode == mode,
                            onClick = { if (supported) channelMode = mode },
                            enabled = supported,
                            label = { Text(strings.getString(mode.label)) },
                            leadingIcon = if (channelMode == mode) {
                                { Icon(Icons.Outlined.SurroundSound, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null
                        )
                    }
                }
                AudioActionButton(strings.getString(R.string.media_convert), Icons.Outlined.SurroundSound, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent(strings.getString(R.string.media_channel_conversion)) { input, outputDir ->
                        val result = convertWavChannels(context, input, outputDir, channelMode)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(
                            output = ToolOutput(
                                title = strings.getString(R.string.media_channels_converted),
                                message = result?.let { strings.getString(R.string.media_preview_updated_channels, it.sourceChannels, it.targetChannels) } ?: strings.getString(R.string.media_unsupported_channel_conversion),
                                files = result?.let { listOf(it.outputFile) } ?: emptyList(),
                                directory = outputDir
                            ),
                            preview = preview
                        )
                    }
                }
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_spectrogram_settings),
            subtitle = strings.getString(R.string.media_adjust_resolution_frequency_range_and_colors),
            icon = Icons.Outlined.GraphicEq
        ) {
            SpectrogramSettingsPanel(
                windowSize = spectrogramWindowSize,
                onWindowSizeChange = { spectrogramWindowSize = it },
                hopPercent = spectrogramHopPercent,
                onHopPercentChange = { spectrogramHopPercent = it },
                timeBins = spectrogramTimeBins,
                onTimeBinsChange = { spectrogramTimeBins = it },
                frequencyBins = spectrogramFrequencyBins,
                onFrequencyBinsChange = { spectrogramFrequencyBins = it },
                cutoffHz = spectrogramCutoffHz,
                onCutoffHzChange = { spectrogramCutoffHz = it },
                gainDb = spectrogramGainDb,
                onGainDbChange = { spectrogramGainDb = it },
                gamma = spectrogramGamma,
                onGammaChange = { spectrogramGamma = it },
                floorDb = spectrogramFloorDb,
                onFloorDbChange = { spectrogramFloorDb = it },
                autoTuning = autoSpectrogramTuning,
                onAutoTuningChange = {
                    autoSpectrogramTuning = it
                    if (it) applyAutoSpectrogramTuning()
                },
                palette = spectrogramPalette,
                onPaletteChange = { spectrogramPalette = it },
                enabled = audio?.asset?.wav != null,
                onApply = {
                    persistSpectrogramPreferences()
                    audio?.asset?.wav?.let { scheduleSpectrogramPreview(it, currentSpectrogramConfig(), force = true) }
                }
            )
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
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
private fun SpectrogramSettingsPanel(
    windowSize: String,
    onWindowSizeChange: (String) -> Unit,
    hopPercent: String,
    onHopPercentChange: (String) -> Unit,
    timeBins: String,
    onTimeBinsChange: (String) -> Unit,
    frequencyBins: String,
    onFrequencyBinsChange: (String) -> Unit,
    cutoffHz: String,
    onCutoffHzChange: (String) -> Unit,
    gainDb: String,
    onGainDbChange: (String) -> Unit,
    gamma: String,
    onGammaChange: (String) -> Unit,
    floorDb: String,
    onFloorDbChange: (String) -> Unit,
    autoTuning: Boolean,
    onAutoTuningChange: (Boolean) -> Unit,
    palette: SpectrogramPalette,
    onPaletteChange: (SpectrogramPalette) -> Unit,
    enabled: Boolean,
    onApply: () -> Unit
) {
    val strings = LocalResources.current
    Surface(
        shape = smoothCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.getString(R.string.media_spectrogram_settings), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(strings.getString(R.string.media_redraw_to_apply_changes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = autoTuning, onCheckedChange = onAutoTuningChange)
                    Text(strings.getString(R.string.media_auto_tune_by_duration), style = MaterialTheme.typography.bodyMedium)
                }
                FilledTonalButton(onClick = onApply, enabled = enabled, shape = smoothCornerShape(20.dp)) {
                    Text(strings.getString(R.string.media_redraw))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = windowSize,
                    onValueChange = onWindowSizeChange,
                    label = { Text(strings.getString(R.string.media_fft_window)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = hopPercent,
                    onValueChange = onHopPercentChange,
                    label = { Text(strings.getString(R.string.media_hop)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = timeBins,
                    onValueChange = onTimeBinsChange,
                    label = { Text(strings.getString(R.string.media_time_bins)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = frequencyBins,
                    onValueChange = onFrequencyBinsChange,
                    label = { Text(strings.getString(R.string.media_frequency_bins)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
            }

            OutlinedTextField(
                value = cutoffHz,
                onValueChange = onCutoffHzChange,
                label = { Text(strings.getString(R.string.media_cutoff_hz)) },
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(strings.getString(R.string.media_0_auto_half_the_sample_rate)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = smoothCornerShape(16.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = gainDb,
                    onValueChange = onGainDbChange,
                    label = { Text(strings.getString(R.string.media_gain_db)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = smoothCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = gamma,
                    onValueChange = onGammaChange,
                    label = { Text(strings.getString(R.string.media_gamma)) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = smoothCornerShape(16.dp)
                )
            }
            OutlinedTextField(
                value = floorDb,
                onValueChange = onFloorDbChange,
                label = { Text(strings.getString(R.string.media_noise_floor_db)) },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = smoothCornerShape(16.dp)
            )

            Text(strings.getString(R.string.media_color_scheme), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SpectrogramPalette.entries.forEach { option ->
                    FilterChip(
                        selected = palette == option,
                        onClick = { onPaletteChange(option) },
                        label = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = CircleShape, color = Color(option.highColorArgb), modifier = Modifier.size(10.dp)) {}
                                Surface(shape = CircleShape, color = Color(option.lowColorArgb), modifier = Modifier.size(10.dp)) {}
                                Text(strings.getString(option.label))
                            }
                        },
                        leadingIcon = if (palette == option) {
                            { Icon(Icons.Outlined.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null
                    )
                }
            }
        }
    }
}

private enum class SpectrogramPalette(
    val label: Int,
    val lowColorArgb: Int,
    val highColorArgb: Int
) {
    Ocean(R.string.media_ocean, 0xFF0F172A.toInt(), 0xFF38BDF8.toInt()),
    Sunset(R.string.media_sunset, 0xFF1F2937.toInt(), 0xFFF97316.toInt()),
    Neon(R.string.media_neon, 0xFF111827.toInt(), 0xFFA78BFA.toInt()),
    Forest(R.string.media_forest, 0xFF052E16.toInt(), 0xFF4ADE80.toInt());

    val prefKey: String
        get() = name

    companion object {
        fun fromPref(value: String): SpectrogramPalette = entries.firstOrNull { it.name == value } ?: Ocean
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
            Text(audio.asset.meta.name, fontWeight = FontWeight.SemiBold)
            Text(
                listOfNotNull(
                    formatDuration(audio.asset.meta.durationMs),
                    audio.asset.meta.sampleRate?.let { "${it}Hz" },
                    audio.asset.meta.bitrate?.let { "${it}bps" },
                    audio.asset.meta.artist,
                    audio.asset.meta.mimeType
                ).joinToString(", ").ifBlank { strings.getString(R.string.media_no_metadata) },
                style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            audio.asset.wav?.let { wav ->
                Text(
                    strings.getString(R.string.media_wav_hz_bit_ch_peak, wav.data.sampleRate, wav.data.bitsPerSample, wav.data.channels, wav.peakPercent.format1()),
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AudioTimelineViewport(
    audio: LoadedWavAudio,
    playheadMs: Long,
    viewportStartMs: Float,
    viewportDurationMs: Float,
    onPlayheadChange: (Long) -> Unit,
    onPanViewport: (Float) -> Unit,
    onZoomViewport: (Float, Float) -> Unit
) {
    val bg = MaterialTheme.colorScheme.surfaceContainerHighest
    val waveformColor = MaterialTheme.colorScheme.primary
    val rightWaveformColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val playheadColor = MaterialTheme.colorScheme.error
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val latestDuration by rememberUpdatedState(audio.durationMs)
    val latestViewportStart by rememberUpdatedState(viewportStartMs)
    val latestViewportDuration by rememberUpdatedState(viewportDurationMs)
    val latestOnPlayheadChange by rememberUpdatedState(onPlayheadChange)
    val latestOnPanViewport by rememberUpdatedState(onPanViewport)
    val latestOnZoomViewport by rememberUpdatedState(onZoomViewport)
    val gridStep = remember(viewportDurationMs) { chooseAudioGridStepMs(viewportDurationMs.toLong()) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(360.dp)
            .background(bg, AppShapes.compactCard)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width <= 0f) return@detectTapGestures
                    val ratio = (offset.x / size.width.toDouble()).coerceIn(0.0, 1.0)
                    val tappedMs = latestViewportStart.toDouble() + latestViewportDuration.toDouble() * ratio
                    latestOnPlayheadChange(tappedMs.roundToLong().coerceIn(0L, max(1L, latestDuration)))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { _, dragAmount ->
                    if (size.width <= 0f) return@detectDragGestures
                    latestOnPanViewport(-(dragAmount.x / size.width) * latestViewportDuration)
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures(panZoomLock = true) { centroid, pan, zoom, _ ->
                    if (size.width <= 0f) return@detectTransformGestures
                    if (abs(zoom - 1f) >= 0.001f) {
                        latestOnZoomViewport(zoom, (centroid.x / size.width).coerceIn(0f, 1f))
                    } else if (abs(pan.x) >= 0.5f) {
                        latestOnPanViewport(-(pan.x / size.width) * latestViewportDuration)
                    }
                }
            }
            .padding(10.dp)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val start = viewportStartMs
            val end = viewportStartMs + viewportDurationMs
            val labelHeight = 18f
            val waveformTop = labelHeight + 8f
            val waveformHeight = size.height * 0.38f
            val specTop = waveformTop + waveformHeight + 14f
            val specHeight = size.height - specTop - 4f

            drawRoundRect(Color.Gray.copy(alpha = 0.22f), cornerRadius = CornerRadius(12f, 12f), style = Stroke(2f))
            drawTimeGrid(start, end, viewportDurationMs, gridStep, gridColor)
            drawWaveformTracks(audio, start, viewportDurationMs, waveformTop, waveformHeight, waveformColor, rightWaveformColor)
            drawSpectrogramBitmap(audio, start, viewportDurationMs, specTop, specHeight)
            drawLine(
                color = textColor.copy(alpha = 0.45f),
                start = Offset(0f, specTop - 7f),
                end = Offset(size.width, specTop - 7f),
                strokeWidth = 1f
            )
            if (playheadMs.toFloat() in start..end) {
                val x = ((playheadMs - start) / viewportDurationMs) * size.width
                drawLine(playheadColor, Offset(x, 0f), Offset(x, size.height), 2.4f)
                drawCircle(playheadColor, radius = 6.dp.toPx(), center = Offset(x, 6.dp.toPx()))
                drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(x, 6.dp.toPx()))
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTimeGrid(
    start: Float,
    end: Float,
    duration: Float,
    gridStep: Long,
    gridColor: Color
) {
    var t = (start.toLong() / gridStep) * gridStep
    if (t < start.toLong()) t += gridStep
    while (t <= end.toLong()) {
        val x = ((t - start) / duration) * size.width
        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), if ((t / gridStep) % 5L == 0L) 1.5f else 1f)
        t += gridStep
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWaveformTracks(
    audio: LoadedWavAudio,
    startMs: Float,
    durationMs: Float,
    top: Float,
    height: Float,
    leftColor: Color,
    rightColor: Color
) {
    val channels = audio.waveform.size
    val trackHeight = height / channels.coerceAtLeast(1)
    audio.waveform.forEachIndexed { channel, samples ->
        if (samples.isEmpty()) return@forEachIndexed
        val centerY = top + channel * trackHeight + trackHeight / 2f
        val ampScale = trackHeight * 0.42f
        val from = ((startMs / audio.durationMs) * samples.size).toInt().coerceIn(0, samples.lastIndex)
        val to = (((startMs + durationMs) / audio.durationMs) * samples.size).toInt().coerceIn(from + 1, samples.size)
        val count = max(1, to - from)
        var previous: Offset? = null
        for (i in from until to) {
            val x = ((i - from).toFloat() / count) * size.width
            val y = centerY - samples[i] * ampScale
            previous?.let { drawLine(if (channel == 0) leftColor else rightColor, it, Offset(x, y), 1.8f) }
            drawLine(if (channel == 0) leftColor else rightColor, Offset(x, centerY), Offset(x, centerY + samples[i] * ampScale), 1.2f)
            previous = Offset(x, y)
        }
        drawLine(Color.Gray.copy(alpha = 0.35f), Offset(0f, centerY), Offset(size.width, centerY), 1f)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSpectrogramBitmap(
    audio: LoadedWavAudio,
    startMs: Float,
    durationMs: Float,
    top: Float,
    height: Float
) {
    val bitmap = audio.spectrogramBitmap
    if (bitmap == null) {
        drawRoundRect(
            color = Color.Gray.copy(alpha = 0.12f),
            topLeft = Offset(0f, top),
            size = Size(size.width, height),
            cornerRadius = CornerRadius(12f, 12f)
        )
        return
    }

    val image = bitmap.asImageBitmap()
    val sourceWidth = max(1, (bitmap.width * (durationMs / audio.durationMs)).roundToInt())
    val sourceX = (bitmap.width * (startMs / audio.durationMs)).roundToInt().coerceIn(0, max(0, bitmap.width - sourceWidth))
    drawImage(
        image = image,
        srcOffset = IntOffset(sourceX, 0),
        srcSize = IntSize(sourceWidth, bitmap.height),
        dstOffset = IntOffset(0, top.toInt()),
        dstSize = IntSize(size.width.toInt(), height.toInt()),
        filterQuality = FilterQuality.Low
    )
}

private fun chooseAudioGridStepMs(viewportDurationMs: Long): Long = when {
    viewportDurationMs <= 5_000L -> 100L
    viewportDurationMs <= 10_000L -> 200L
    viewportDurationMs <= 20_000L -> 500L
    viewportDurationMs <= 60_000L -> 1_000L
    viewportDurationMs <= 180_000L -> 2_000L
    else -> 5_000L
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
}

private fun Double.format1(): String = String.format(Locale.getDefault(), "%.1f", this)
