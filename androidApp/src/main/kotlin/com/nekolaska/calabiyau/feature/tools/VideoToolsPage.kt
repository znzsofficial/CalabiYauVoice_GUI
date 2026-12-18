package com.nekolaska.calabiyau.feature.tools

import com.nekolaska.calabiyau.R
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun VideoToolsPage(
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
    var biliVideoInput by remember { mutableStateOf<PickedInput?>(null) }
    var biliAudioInput by remember { mutableStateOf<PickedInput?>(null) }
    var biliVideoName by remember { mutableStateOf<String?>(null) }
    var biliAudioName by remember { mutableStateOf<String?>(null) }
    var splitInput by remember { mutableStateOf<PickedInput?>(null) }
    var splitName by remember { mutableStateOf<String?>(null) }
    var frameInput by remember { mutableStateOf<PickedInput?>(null) }
    var frameName by remember { mutableStateOf<String?>(null) }
    var frameDurationMs by remember { mutableLongStateOf(0L) }
    var framePositionMs by remember { mutableLongStateOf(0L) }
    var framePreview by remember { mutableStateOf<Bitmap?>(null) }
    var framePreviewJob by remember { mutableStateOf<Job?>(null) }

    val biliVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            biliVideoInput = PickedInput(uri = it)
            biliVideoName = context.queryDisplayName(it) ?: "video.m4s"
        }
    }
    val biliAudioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            biliAudioInput = PickedInput(uri = it)
            biliAudioName = context.queryDisplayName(it) ?: "audio.m4s"
        }
    }
    val splitPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            splitInput = PickedInput(uri = it)
            splitName = context.queryDisplayName(it) ?: "video.mp4"
        }
    }
    val framePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            frameInput = PickedInput(uri = it)
            frameName = context.queryDisplayName(it) ?: "video.mp4"
            frameDurationMs = readVideoDurationMs(context, PickedInput(uri = it))
            framePositionMs = 0L
        }
    }

    fun updateFramePreview(input: PickedInput, positionMs: Long, debounceMs: Long = 0L) {
        framePreviewJob?.cancel()
        framePreviewJob = scope.launch {
            if (debounceMs > 0L) delay(debounceMs.milliseconds)
            val bitmap = withContext(Dispatchers.IO) { extractVideoFrameBitmap(context, input, positionMs) }
            framePreview?.takeIf { it !== bitmap && !it.isRecycled }?.recycle()
            framePreview = bitmap
        }
    }

    LaunchedEffect(frameInput) {
        frameInput?.let { updateFramePreview(it, framePositionMs) }
    }

    DisposableEffect(Unit) {
        onDispose {
            framePreviewJob?.cancel()
            framePreview?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    fun runBilibiliMux() {
        val video = biliVideoInput ?: run { showSnack(strings.getString(R.string.media_select_video_m4s_first)); return }
        val audioTrack = biliAudioInput ?: run { showSnack(strings.getString(R.string.media_select_audio_m4s_first)); return }
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_merge_failed)
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "视频工具/B站缓存音画合成")
            val result = muxBilibiliM4sCache(context, video, audioTrack, outputDir)
            scanMediaLibrary(context, listOf(result.outputFile))
            ToolOutput(title = strings.getString(R.string.media_bilibili_tracks_merged), message = strings.getString(R.string.media_created, result.outputFile.name), files = listOf(result.outputFile), directory = outputDir)
        }
    }

    fun runMediaSplit() {
        val input = splitInput ?: run { showSnack(strings.getString(R.string.media_select_a_video_first)); return }
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_split_failed)
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "视频工具/音视频拆分")
            val result = splitMediaTracks(context, input, outputDir)
            val files = listOfNotNull(result.videoFile, result.audioFile)
            scanMediaLibrary(context, files)
            ToolOutput(title = strings.getString(R.string.media_tracks_separated), message = strings.getString(R.string.media_files_created_video_frames_audio_frames, files.size, result.videoSamples, result.audioSamples), files = files, directory = outputDir)
        }
    }

    fun runFrameExport() {
        val input = frameInput ?: run { showSnack(strings.getString(R.string.media_select_a_video_first)); return }
        val position = framePositionMs
        val sourceName = frameName?.substringBeforeLast('.') ?: input.file?.nameWithoutExtension ?: "video"
        scope.launchToolJob(
            callbacks = toolJobs,
            errorLabel = strings.getString(R.string.media_frame_export_failed)
        ) {
            val outputDir = resolveOutputDirectory(outputPath, "视频工具/帧画面提取")
            val requested = File(outputDir, "${sanitizeFileName(sourceName)}_${position}ms.png")
            val bitmap = extractVideoFrameBitmap(context, input, position) ?: throw IllegalStateException(strings.getString(R.string.media_cannot_read_frame_at_this_position))
            val target = try { publishEncodedImage(requested) { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            } } finally { bitmap.recycle() }
            scanMediaLibrary(context, listOf(target))
            ToolOutput(title = strings.getString(R.string.media_frame_exported), message = strings.getString(R.string.media_exported, target.name), files = listOf(target), directory = outputDir)
        }
    }

    ToolPageColumn {
        ToolCard(
            title = strings.getString(R.string.media_extract_frame),
            subtitle = strings.getString(R.string.media_save_a_video_frame_as_an_image),
            icon = Icons.Outlined.Image,
            expandedByDefault = true
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                VideoPickedFilePanel(label = strings.getString(R.string.media_source), name = frameName ?: strings.getString(R.string.media_no_video_selected))
                AudioActionButton(
                    text = frameName?.let { strings.getString(R.string.media_change_video) } ?: strings.getString(R.string.media_select_video),
                    icon = Icons.Outlined.VideoFile,
                    enabled = !isBusy
                ) {
                    onPickFilesFromFileManager(
                        AppPrefs.savePath,
                        strings.getString(R.string.media_select_a_video_for_frame_extraction),
                        strings.getString(R.string.media_choose_an_mp4_webm_m4s_or_another),
                        false,
                        { framePicker.launch("video/*") }
                    ) { paths ->
                        paths.firstOrNull()?.let {
                            val input = PickedInput(file = File(it))
                            frameInput = input
                            frameName = File(it).name
                            frameDurationMs = readVideoDurationMs(context, input)
                            framePositionMs = 0L
                        }
                    }
                }
                frameInput?.let { selected ->
                    Text(
                        text = strings.getString(R.string.media_position, formatVideoFrameTime(framePositionMs), formatVideoFrameTime(frameDurationMs)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val framePositionState = rememberSyncedSliderState(
                        framePositionMs.toFloat(),
                        0f..frameDurationMs.coerceAtLeast(1L).toFloat()
                    )
                    Slider(
                        state = framePositionState,
                        onValueChange = {
                            framePositionMs = it.toLong().coerceIn(0L, frameDurationMs.coerceAtLeast(0L))
                            updateFramePreview(selected, framePositionMs, debounceMs = 120L)
                        },
                        enabled = !isBusy && frameDurationMs > 0L
                    )
                    Surface(shape = smoothCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
                            val preview = framePreview
                            if (preview != null && !preview.isRecycled) {
                                androidx.compose.foundation.Image(
                                    bitmap = preview.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    strings.getString(R.string.media_loading_frame),
                                    modifier = Modifier.padding(16.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = { runFrameExport() },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.card
                    ) {
                        Icon(Icons.Outlined.Image, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(strings.getString(R.string.media_export_current_frame))
                    }
                }
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_merge_bilibili_tracks),
            subtitle = strings.getString(R.string.media_combine_cached_video_and_audio),
            icon = Icons.Outlined.VideoFile,
            expandedByDefault = false
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                VideoPickedFilePanel(label = strings.getString(R.string.media_video_track), name = biliVideoName ?: strings.getString(R.string.media_no_video_m4s_selected))
                AudioActionButton(
                    text = biliVideoName?.let { strings.getString(R.string.media_change_video_m4s) } ?: strings.getString(R.string.media_select_video_m4s),
                    icon = Icons.Outlined.VideoFile,
                    enabled = !isBusy
                ) {
                    onPickFilesFromFileManager(
                        AppPrefs.savePath,
                        strings.getString(R.string.media_select_video_m4s),
                        strings.getString(R.string.media_choose_video_m4s_from_the_bilibili_cache),
                        false,
                        { biliVideoPicker.launch("*/*") }
                    ) { paths ->
                        paths.firstOrNull()?.let {
                            biliVideoInput = PickedInput(file = File(it))
                            biliVideoName = File(it).name
                        }
                    }
                }

                VideoPickedFilePanel(label = strings.getString(R.string.media_audio_track), name = biliAudioName ?: strings.getString(R.string.media_no_audio_m4s_selected))
                AudioActionButton(
                    text = biliAudioName?.let { strings.getString(R.string.media_change_audio_m4s) } ?: strings.getString(R.string.media_select_audio_m4s),
                    icon = Icons.Outlined.AudioFile,
                    enabled = !isBusy
                ) {
                    onPickFilesFromFileManager(
                        AppPrefs.savePath,
                        strings.getString(R.string.media_select_audio_m4s),
                        strings.getString(R.string.media_choose_audio_m4s_from_the_bilibili_cache),
                        false,
                        { biliAudioPicker.launch("*/*") }
                    ) { paths ->
                        paths.firstOrNull()?.let {
                            biliAudioInput = PickedInput(file = File(it))
                            biliAudioName = File(it).name
                        }
                    }
                }

                Spacer(Modifier.size(4.dp))
                AudioActionButton(
                    text = strings.getString(R.string.media_combine),
                    icon = Icons.Outlined.VideoFile,
                    enabled = !isBusy && biliVideoInput != null && biliAudioInput != null,
                    onClick = { runBilibiliMux() }
                )
            }
        }

        ToolCard(
            title = strings.getString(R.string.media_split_media),
            subtitle = strings.getString(R.string.media_separate_audio_and_video_tracks),
            icon = Icons.Outlined.VideoFile
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                VideoPickedFilePanel(label = strings.getString(R.string.media_source), name = splitName ?: strings.getString(R.string.media_no_video_selected))
                AudioActionButton(
                    text = splitName?.let { strings.getString(R.string.media_change_video) } ?: strings.getString(R.string.media_select_video),
                    icon = Icons.Outlined.VideoFile,
                    enabled = !isBusy
                ) {
                    onPickFilesFromFileManager(
                        AppPrefs.savePath,
                        strings.getString(R.string.media_select_a_video_to_split),
                        strings.getString(R.string.media_choose_an_mp4_m4s_webm_or_another),
                        false,
                        { splitPicker.launch("*/*") }
                    ) { paths ->
                        paths.firstOrNull()?.let {
                            splitInput = PickedInput(file = File(it))
                            splitName = File(it).name
                        }
                    }
                }
                AudioActionButton(
                    text = strings.getString(R.string.media_split_tracks),
                    icon = Icons.Outlined.VideoFile,
                    enabled = !isBusy && splitInput != null,
                    onClick = { runMediaSplit() }
                )
            }
        }
    }
}

private fun readVideoDurationMs(context: Context, input: PickedInput): Long {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, input)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } catch (_: Throwable) {
        0L
    } finally {
        retriever.release()
    }
}

private fun extractVideoFrameBitmap(context: Context, input: PickedInput, positionMs: Long): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, input)
        retriever.getFrameAtTime(positionMs.coerceAtLeast(0L) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
    } catch (_: Throwable) {
        null
    } finally {
        retriever.release()
    }
}

private fun MediaMetadataRetriever.setDataSource(context: Context, input: PickedInput) {
    when {
        input.file != null -> setDataSource(input.file.absolutePath)
        input.uri != null -> setDataSource(context, input.uri)
        else -> throw IllegalArgumentException(context.getString(R.string.media_missing_input_file))
    }
}

private fun formatVideoFrameTime(durationMs: Long): String {
    val safe = durationMs.coerceAtLeast(0L)
    val totalSeconds = safe / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    val millis = safe % 1000L
    return String.format(Locale.getDefault(), "%02d:%02d.%03d", minutes, seconds, millis)
}

@Composable
private fun VideoPickedFilePanel(label: String, name: String) {
    Surface(
        shape = AppShapes.sectionIcon,
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
