package com.nekolaska.calabiyau.feature.tools

import androidx.compose.runtime.*
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import kotlinx.coroutines.*
import kotlin.math.*
import kotlin.time.Duration.Companion.milliseconds

internal class AudioPreviewController(
    private val scope: CoroutineScope,
    private val callbacks: ToolJobCallbacks,
    val settings: AudioSpectrogramSettings
) {
    private val playbackOwner = Any()
    private var render: Job? = null
    private var revision = 0L
    var rendering by mutableStateOf(false)
        private set
    var wav by mutableStateOf<LoadedWavAudio?>(null)
        private set
    var playheadMs by mutableLongStateOf(0L)
        private set
    var viewportStartMs by mutableFloatStateOf(0f)
        private set
    var viewportDurationMs by mutableFloatStateOf(30_000f)
        private set

    fun close() {
        revision++
        render?.cancel()
        rendering = false
        AudioPlayerManager.stopOwned(playbackOwner)
        wav = null
    }

    fun show(audio: LoadedWavAudio?) {
        close()
        wav = audio ?: return
        playheadMs = 0L
        viewportStartMs = 0f
        viewportDurationMs = min(30_000f, max(1_000f, audio.durationMs.toFloat()))
        if (settings.autoSpectrogramTuning) settings.applyAutoSpectrogramTuning(audio)
        redraw()
    }

    fun redraw() {
        val source = wav ?: return
        val config = settings.currentSpectrogramConfig()
        val request = ++revision
        render?.cancel()
        rendering = true
        render = scope.launch {
            var owned: android.graphics.Bitmap? = null
            try {
                val bitmap = withContext(Dispatchers.Default + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
                    buildSpectrogramBitmap(source.data, config).also { owned = it }
                }
                if (revision == request && wav === source) {
                    wav = source.copy(spectrogramBitmap = bitmap)
                    owned = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive && revision == request) {
                    val strings = callbacks.strings
                    callbacks.showSnack(strings.getString(R.string.media_spectrogram_failed, e.mediaMessage(strings)))
                }
            } finally {
                if (revision == request) rendering = false
                owned?.recycle()
            }
        }
    }

    private fun currentAudioSource() = wav?.file?.absolutePath
    private val isAudioPlaying by AudioPlayerManager.isPlaying
    private val playingSource by AudioPlayerManager.playingSource

    fun isPreviewPlaying(): Boolean = isAudioPlaying && playingSource == currentAudioSource()

    fun togglePlayback(positionMs: Long = playheadMs) {
        val source = currentAudioSource() ?: return
        if (isPreviewPlaying()) {
            AudioPlayerManager.playFrom(source, null, playbackOwner)
        } else {
            AudioPlayerManager.playFrom(source, positionMs.toInt(), playbackOwner)
        }
    }

    suspend fun trackPlayback() {
        while (isPreviewPlaying()) {
            playheadMs = AudioPlayerManager.getCurrentPosition().toLong()
            delay(120.milliseconds)
        }
    }

    fun seek(position: Long) {
        playheadMs = position
        if (isPreviewPlaying()) AudioPlayerManager.seekTo(position.toInt())
    }

    fun pan(delta: Float) {
        val wav = wav ?: return
        val maxStart = max(0f, wav.durationMs.toFloat() - viewportDurationMs)
        viewportStartMs = (viewportStartMs + delta).coerceIn(0f, maxStart)
    }

    fun zoom(zoom: Float, focusRatio: Float) {
        val wav = wav ?: return
        val oldDuration = viewportDurationMs
        val newDuration = (oldDuration / zoom).coerceIn(500f, max(500f, wav.durationMs.toFloat()))
        val focusMs = viewportStartMs + oldDuration * focusRatio
        val maxStart = max(0f, wav.durationMs.toFloat() - newDuration)
        viewportDurationMs = newDuration
        viewportStartMs = (focusMs - newDuration * focusRatio).coerceIn(0f, maxStart)
    }
}

@Composable
internal fun TrackAudioPlayback(preview: AudioPreviewController) {
    LaunchedEffect(preview, preview.wav?.file, preview.isPreviewPlaying()) { preview.trackPlayback() }
}
