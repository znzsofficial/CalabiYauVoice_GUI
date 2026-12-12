package com.nekolaska.calabiyau.feature.tools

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
    val showSnack = rememberSnackbarLauncher()
    val scope = rememberCoroutineScope()
    val toolJobs = ToolJobCallbacks(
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
        val committed = audioHistory.push(label, state, replace) ?: error("音频不能解码为可编辑的 WAV")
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
            catch (e: Exception) { showSnack("频谱生成失败：${e.message ?: "未知错误"}") }
            finally { owned?.recycle() }
        }
    }

    fun selectAudioHistory(index: Int) {
        scope.launch {
            onBusyChange(true)
            runCatching {
                audioHistory.select(index) ?: return@runCatching null
            }.onSuccess { selected ->
                val (step, state) = selected ?: return@onSuccess
                AudioPlayerManager.stopOwned(playbackOwner)
                setPreview(state)
                state.asset.wav?.let { scheduleSpectrogramPreview(it, force = true) }
                showSnack("时间轴：${step.label}")
            }.onFailure {
                if (it is CancellationException) { onBusyChange(false); throw it }
                showSnack("历史节点加载失败：${it.message ?: "未知错误"}")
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
                        loadAudioAssetForPreview(context, input, dir) ?: error("无法读取音频文件")
                    }
                    // A metadata-only source is still a useful preview, but a failed replacement
                    // must never discard an existing editable session.
                    if (asset.wav == null) {
                        check(audioHistory.steps.isEmpty()) { "无法解码此音频，已保留原编辑" }
                        setPreview(AudioPreviewState(asset, false))
                    } else {
                        val state = pushAudioHistory("导入", AudioPreviewState(asset, true), replace = true)
                        state.asset.wav?.let { scheduleSpectrogramPreview(it, force = true) }
                    }
                    showSnack("已导入 ${asset.meta.name}")
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showSnack("导入音频失败：${e.message ?: "未知错误"}") }
            finally { onBusyChange(false) }
        }
    }

    fun processCurrent(title: String, block: (PickedInput, File) -> AudioProcessOutcome) {
        val audio = currentAudio?.asset?.wav ?: run {
            showSnack("尚未导入音频")
            return
        }
        scope.launch {
            onBusyChange(true)
            try { withAudioWorkspace(context.cacheDir) { previewDir ->
                val outcome = withContext(Dispatchers.IO + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
                    block(audio.input, previewDir)
                }
                check(outcome.output.files.isEmpty() || outcome.preview != null) { "无法读取处理结果，已保留原编辑" }
                outcome.preview?.let { preview ->
                    val meta = withContext(Dispatchers.IO) {
                        inspectAudioMeta(context, preview.input) ?: error("无法读取音频元数据")
                    }
                    val currentState = pushAudioHistory(
                        title.substringAfterLast('/').removePrefix("WAV"),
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
            catch (e: Exception) { showSnack("处理失败：${e.message ?: "未知错误"}") }
            finally { onBusyChange(false) }
        }
    }

    fun exportCurrentAudio() {
        val wav = currentAudio?.asset?.wav ?: run { showSnack("暂无可导出的音频"); return }
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = "导出失败"
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "音频工具/导出音频")
            val requested = File(outputDir, "${sanitizeFileName(wav.name.substringBeforeLast('.'))}.wav")
            val target = publishToolOutput(requested) { wav.file.copyToolFile(it) }
            ToolOutput(title = "音频导出完成", message = "已导出 ${target.name}", files = listOf(target), directory = outputDir)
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
                        Text("音频预览", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("导入音频文件预览波形与频谱", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Surface(shape = AppShapes.capsule, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Text(
                            text = if (audio == null) "未导入" else "已导入",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                AudioActionButton(
                    text = "导入音频",
                    icon = Icons.Outlined.AudioFile,
                    enabled = !isBusy
                ) {
                    onPickFilesFromFileManager(
                        AppPrefs.savePath,
                        "选择音频文件",
                        "选择音频文件，可在文件管理中选文件，也可改用系统选择器。",
                        false,
                        { audioPicker.launch("audio/*") }
                    ) { paths ->
                        paths.toPickedFileInputs().firstOrNull()?.let(::loadInput)
                    }
                }
                AudioActionButton(
                    text = "导出音频",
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
                                                text = if (isPreviewPlaying()) "正在播放" else "已暂停",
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
                                        Icon(Icons.Outlined.SkipPrevious, contentDescription = "回到开头")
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
                                "频谱图生成中，仍可拖动和缩放"
                            } else {
                                "拖动平移，双指缩放，点按定位"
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
                                text = "当前文件无法生成波形预览，仅显示元数据。",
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
            title = "静音裁剪",
            subtitle = "裁掉音频开头或结尾的静音片段",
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
                        label = { Text("静音阈值 (%)") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = minimumSilenceMs,
                        onValueChange = { minimumSilenceMs = it },
                        label = { Text("最短静音 (ms)") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                ModeChips(WavTrimMode.entries, trimMode, { trimMode = it }, Icons.Outlined.SpaceBar) { it.label }
                AudioActionButton("开始裁剪", Icons.Outlined.SpaceBar, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent("音频工具/WAV静音裁剪") { input, outputDir ->
                        val thresholdRatio = trimThresholdPercent.toDoubleOrNull()?.div(100.0)?.coerceIn(0.001, 0.2) ?: 0.015
                        val minSilence = minimumSilenceMs.toIntOrNull()?.coerceIn(10, 5000) ?: 120
                        val result = trimWavInputSilence(context, input, outputDir, thresholdRatio, minSilence, trimMode)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(
                            output = ToolOutput(
                                title = "静音裁剪完成",
                                message = result?.let { "预览已更新，去头 ${it.trimmedStartMs}ms / 去尾 ${it.trimmedEndMs}ms" } ?: "未检测到可裁剪静音",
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
            title = "修复处理",
            subtitle = "降噪门、淡化、DC 偏移和相位处理",
            icon = Icons.Outlined.Healing
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AudioModuleHeader("De-noise", "压低空白段和低电平底噪", Icons.Outlined.Healing)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = gateThresholdPercent,
                        onValueChange = { gateThresholdPercent = it },
                        label = { Text("门限 (%)") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = gateReductionDb,
                        onValueChange = { gateReductionDb = it },
                        label = { Text("衰减 dB") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                AudioActionButton("应用降噪门", Icons.Outlined.Healing, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent("音频工具/WAV降噪门") { input, outputDir ->
                        val result = applyWavNoiseGate(context, input, outputDir, gateThresholdPercent.toDoubleOrNull() ?: 2.0, gateReductionDb.toDoubleOrNull() ?: 24.0)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(
                            output = ToolOutput("降噪门完成", result?.let { "预览已更新" } ?: "没有可处理的音频数据", result?.let { listOf(it.outputFile) } ?: emptyList(), outputDir),
                            preview = preview
                        )
                    }
                }
                AudioModuleHeader("Fade / Repair", "修整首尾爆点并移除波形偏移", Icons.Outlined.Tune)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = fadeInMs,
                        onValueChange = { fadeInMs = it.filter(Char::isDigit) },
                        label = { Text("淡入 ms") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = fadeOutMs,
                        onValueChange = { fadeOutMs = it.filter(Char::isDigit) },
                        label = { Text("淡出 ms") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                AudioActionButton("应用淡化", Icons.Outlined.Tune, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent("音频工具/WAV淡化") { input, outputDir ->
                        val result = applyWavFade(context, input, outputDir, fadeInMs.toIntOrNull() ?: 10, fadeOutMs.toIntOrNull() ?: 50)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(ToolOutput("淡化完成", result?.let { "预览已更新" } ?: "没有可处理的音频数据", result?.let { listOf(it.outputFile) } ?: emptyList(), outputDir), preview)
                    }
                }
                AudioActionButton("移除 DC 偏移", Icons.Outlined.CenterFocusStrong, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent("音频工具/WAV_DC偏移移除") { input, outputDir ->
                        val result = removeWavDcOffset(context, input, outputDir)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(ToolOutput("DC 偏移移除完成", result?.let { "预览已更新" } ?: "没有可处理的音频数据", result?.let { listOf(it.outputFile) } ?: emptyList(), outputDir), preview)
                    }
                }
                AudioModuleHeader("Phase", "处理反相、声道接反和立体声方向", Icons.Outlined.SwapHoriz)
                ModeChips(WavPhaseMode.entries, phaseMode, { phaseMode = it }, Icons.Outlined.SwapHoriz) { it.label }
                AudioActionButton("应用相位处理", Icons.Outlined.SwapHoriz, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent("音频工具/WAV相位处理") { input, outputDir ->
                        val result = applyWavPhase(context, input, outputDir, phaseMode)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(ToolOutput("相位处理完成", result?.let { "预览已更新" } ?: "没有可处理的音频数据", result?.let { listOf(it.outputFile) } ?: emptyList(), outputDir), preview)
                    }
                }
            }
        }

        ToolCard(
            title = "音量处理",
            subtitle = "调整音量或按峰值自动标准化",
            icon = Icons.Outlined.GraphicEq
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ModeChips(WavVolumeMode.entries, volumeMode, { volumeMode = it }, Icons.Outlined.GraphicEq) { it.label }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = gainPercent,
                        onValueChange = { gainPercent = it },
                        label = { Text("音量 (%)") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        value = targetPeakPercent,
                        onValueChange = { targetPeakPercent = it },
                        label = { Text("目标峰值 (%)") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = smoothCornerShape(16.dp)
                    )
                }
                AudioActionButton("开始处理", Icons.Outlined.GraphicEq, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent("音频工具/WAV音量处理") { input, outputDir ->
                        val gain = gainPercent.toIntOrNull()?.coerceIn(10, 400) ?: 120
                        val targetPeak = targetPeakPercent.toIntOrNull()?.coerceIn(10, 100) ?: 90
                        val result = adjustWavVolume(context, input, outputDir, volumeMode, gain, targetPeak)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(
                            output = ToolOutput(
                                title = "音量处理完成",
                                message = result?.let { "预览已更新：${it.sourcePeakPercent.format1()}% → ${it.targetPeakPercent.format1()}%" } ?: "没有可处理的音频数据",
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
            title = "声道转换",
            subtitle = "在单声道和双声道之间转换",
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
                            label = { Text(mode.label) },
                            leadingIcon = if (channelMode == mode) {
                                { Icon(Icons.Outlined.SurroundSound, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null
                        )
                    }
                }
                AudioActionButton("开始转换", Icons.Outlined.SurroundSound, !isBusy && currentAudio?.asset?.wav != null) {
                    processCurrent("音频工具/WAV声道转换") { input, outputDir ->
                        val result = convertWavChannels(context, input, outputDir, channelMode)
                        val preview = result?.outputFile?.let { loadWavAudioFileForPreview(it, includeSpectrogram = false) }
                        AudioProcessOutcome(
                            output = ToolOutput(
                                title = "声道转换完成",
                                message = result?.let { "预览已更新：${it.sourceChannels} 声道 → ${it.targetChannels} 声道" } ?: "当前声道不支持所选转换",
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
            title = "频谱图设置",
            subtitle = "调整频谱图精度、频率范围和配色",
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                onClick = onUndo,
                enabled = !isBusy && currentIndex > 0,
                shape = smoothCornerShape(20.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("撤销")
            }
            FilledTonalButton(
                onClick = onRedo,
                enabled = !isBusy && currentIndex in 0 until steps.lastIndex,
                shape = smoothCornerShape(20.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("重做")
            }
            Text(
                text = if (currentIndex in steps.indices) "当前：${steps[currentIndex].label}" else "时间轴待生成",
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
    Surface(
        shape = smoothCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text("频谱图设置", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("参数修改在重绘后生效", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = autoTuning, onCheckedChange = onAutoTuningChange)
                    Text("自动根据时长调参", style = MaterialTheme.typography.bodyMedium)
                }
                FilledTonalButton(onClick = onApply, enabled = enabled, shape = smoothCornerShape(20.dp)) {
                    Text("重绘")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = windowSize,
                    onValueChange = onWindowSizeChange,
                    label = { Text("FFT 窗长") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = hopPercent,
                    onValueChange = onHopPercentChange,
                    label = { Text("步进 (%)") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = timeBins,
                    onValueChange = onTimeBinsChange,
                    label = { Text("时间桶") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = frequencyBins,
                    onValueChange = onFrequencyBinsChange,
                    label = { Text("频率桶") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = smoothCornerShape(16.dp)
                )
            }

            OutlinedTextField(
                value = cutoffHz,
                onValueChange = onCutoffHzChange,
                label = { Text("截止频率 Hz") },
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("0 = 自动（采样率的一半）") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = smoothCornerShape(16.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = gainDb,
                    onValueChange = onGainDbChange,
                    label = { Text("显示增益 dB") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = smoothCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = gamma,
                    onValueChange = onGammaChange,
                    label = { Text("伽马") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = smoothCornerShape(16.dp)
                )
            }
            OutlinedTextField(
                value = floorDb,
                onValueChange = onFloorDbChange,
                label = { Text("底噪 dB") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = smoothCornerShape(16.dp)
            )

            Text("颜色方案", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SpectrogramPalette.entries.forEach { option ->
                    FilterChip(
                        selected = palette == option,
                        onClick = { onPaletteChange(option) },
                        label = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = CircleShape, color = Color(option.highColorArgb), modifier = Modifier.size(10.dp)) {}
                                Surface(shape = CircleShape, color = Color(option.lowColorArgb), modifier = Modifier.size(10.dp)) {}
                                Text(option.label)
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
    val label: String,
    val lowColorArgb: Int,
    val highColorArgb: Int
) {
    Ocean("海洋蓝", 0xFF0F172A.toInt(), 0xFF38BDF8.toInt()),
    Sunset("暮光橙", 0xFF1F2937.toInt(), 0xFFF97316.toInt()),
    Neon("霓虹紫", 0xFF111827.toInt(), 0xFFA78BFA.toInt()),
    Forest("森林绿", 0xFF052E16.toInt(), 0xFF4ADE80.toInt());

    val prefKey: String
        get() = name

    companion object {
        fun fromPref(value: String): SpectrogramPalette = entries.firstOrNull { it.name == value } ?: Ocean
    }
}

@Composable
private fun EmptyAudioPreview() {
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
                text = "尚未导入音频",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "波形与频谱预览\n处理结果默认导出为 WAV",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AudioSummary(audio: AudioPreviewState) {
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
                ).joinToString(" · ").ifBlank { "无元数据" },
                style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            audio.asset.wav?.let { wav ->
                Text(
                    "WAV：${wav.data.sampleRate}Hz · ${wav.data.bitsPerSample}bit · ${wav.data.channels} 声道 · 峰值 ${wav.peakPercent.format1()}%",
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
