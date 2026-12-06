package ui.components

import data.WikiEngine
import jna.flac.openNativeFlacPcmStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.Request
import util.AUDIO_EXTS
import util.downmixToStereo
import util.fileExt
import util.openDesktopStreamingAudioInputStream
import java.io.BufferedInputStream
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import javax.sound.sampled.UnsupportedAudioFileException

/**
 * 全局单例音频播放器，供多处 UI 共享。
 * 同一时刻只播放一个音频，使用流式播放避免卡顿。
 */
object AudioPlayerManager {
    private class PlaybackSession {
        val stopRequested = AtomicBoolean(false)

        @Volatile var thread: Thread? = null

        private val resourceLock = Any()
        private var networkCall: Call? = null
        private var inputStream: Closeable? = null
        private var decodedStream: AudioInputStream? = null
        private var line: SourceDataLine? = null

        fun registerNetworkCall(call: Call): Boolean = synchronized(resourceLock) {
            if (stopRequested.get()) false else true.also { networkCall = call }
        }

        fun registerInputStream(stream: Closeable): Boolean = synchronized(resourceLock) {
            if (stopRequested.get()) false else true.also { inputStream = stream }
        }

        fun registerDecodedStream(stream: AudioInputStream): Boolean = synchronized(resourceLock) {
            if (stopRequested.get()) false else true.also { decodedStream = stream }
        }

        fun replaceDecodedStream(stream: AudioInputStream): Boolean = synchronized(resourceLock) {
            if (stopRequested.get()) return@synchronized false
            decodedStream = stream
            true
        }

        fun openLine(sourceLine: SourceDataLine, format: AudioFormat): Boolean = synchronized(resourceLock) {
            if (stopRequested.get()) return@synchronized false
            line = sourceLine
            sourceLine.open(format)
            sourceLine.start()
            true
        }

        fun requestStop() {
            stopRequested.set(true)
            thread?.interrupt()
            closeResources()
        }

        fun closeResources() {
            val resources = synchronized(resourceLock) {
                val result = arrayOf(networkCall, line, decodedStream, inputStream)
                networkCall = null
                line = null
                decodedStream = null
                inputStream = null
                result
            }

            (resources[0] as? Call)?.cancel()
            (resources[1] as? SourceDataLine)?.let {
                runCatching { it.stop() }
                runCatching { it.close() }
            }
            runCatching { (resources[2] as? AudioInputStream)?.close() }
            runCatching { (resources[3] as? Closeable)?.close() }
        }
    }

    private val previewPlayback = AudioPreviewPlayback(::startPlayback)

    internal fun previewOwner(scope: CoroutineScope) = previewPlayback.Owner(scope)

    private fun startPlayback(
        url: String,
        fileName: String,
        onPlaying: () -> Unit,
        onFinished: (String?) -> Unit
    ): () -> Unit {
        val session = PlaybackSession()
        val thread = Thread {
            var error: String? = null
            try {
                error = playSession(session, url, fileName, onPlaying)
            } finally {
                onFinished(error)
            }
        }.apply { isDaemon = true }
        session.thread = thread
        thread.start()
        return session::requestStop
    }

    private fun playSession(session: PlaybackSession, url: String, fileName: String, onPlaying: () -> Unit): String? {
        var failure: String? = null
        try {
            val call = WikiEngine.client.newCall(Request.Builder().url(url).build())
            if (!session.registerNetworkCall(call)) return null
            val response = call.execute()
            if (!response.isSuccessful) {
                response.close()
                throw IllegalStateException("HTTP ${response.code}: ${response.message}")
            }
            if (!session.registerInputStream(response)) {
                response.close()
                return null
            }
            val source = BufferedInputStream(response.body.byteStream())
            val effectiveFileName = audioDecoderFileName(response.request.url, fileName)
            val isFlac = effectiveFileName?.fileExt() == "flac"
            val inputStream = if (isFlac) {
                openNativeFlacPcmStream(source, outputBits = 16)
            } else {
                openDesktopStreamingAudioInputStream(source, effectiveFileName)
            }
            if (!session.registerDecodedStream(inputStream)) {
                inputStream.close()
                return null
            }

            val baseFormat = inputStream.format
            val providerFormat = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                baseFormat.sampleRate, 16,
                baseFormat.channels, baseFormat.channels * 2,
                baseFormat.sampleRate, baseFormat.isBigEndian
            )
            val providerStream = if (inputStream.format.matches(providerFormat)) {
                inputStream
            } else {
                AudioSystem.getAudioInputStream(providerFormat, inputStream)
            }
            val decodedFormat = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                baseFormat.sampleRate, 16,
                baseFormat.channels, baseFormat.channels * 2,
                baseFormat.sampleRate, false
            )
            val pcmStream = if (providerFormat.isBigEndian) {
                AudioSystem.getAudioInputStream(decodedFormat, providerStream)
            } else {
                providerStream
            }
            val channelNormalizedStream = if (pcmStream.format.channels > 2) pcmStream.downmixToStereo() else pcmStream
            val decodedStream = selectPlaybackStream(channelNormalizedStream)
            if (decodedStream !== inputStream && !session.replaceDecodedStream(decodedStream)) {
                decodedStream.close()
                return null
            }

            val playbackFormat = decodedStream.format
            val info = DataLine.Info(SourceDataLine::class.java, playbackFormat)
            val sourceLine = AudioSystem.getLine(info) as SourceDataLine
            if (!session.openLine(sourceLine, playbackFormat)) {
                sourceLine.close()
                return null
            }

            onPlaying()

            val buffer = ByteArray(8192)
            while (!session.stopRequested.get()) {
                val count = decodedStream.read(buffer)
                if (count == -1) break
                if (count > 0) sourceLine.write(buffer, 0, count)
            }
            if (!session.stopRequested.get()) sourceLine.drain()
        } catch (e: Exception) {
            if (!session.stopRequested.get()) {
                val isUnsupportedAacProfile = e::class.simpleName == "AACException" &&
                    e.message?.contains("unsupported profile", ignoreCase = true) == true
                val message = if (isUnsupportedAacProfile) {
                    "AAC SSR profile is not supported by the bundled JavaSound AAC decoder"
                } else {
                    "${e::class.simpleName}: ${e.message}"
                }
                failure = if (isUnsupportedAacProfile) "暂不支持 AAC SSR 音频。" else "无法播放此音频，请稍后重试。"
                System.err.println("[AudioPlayerManager] Playback failed: $message")
            }
        } finally {
            session.closeResources()
        }
        return failure
    }
}

internal data class AudioPreviewState(
    val key: String? = null,
    val fileName: String = "",
    val isLoading: Boolean = false,
    val error: String? = null
)

/** A click claims the shared player before any URL resolution or stream startup. */
internal class AudioPreviewPlayback(
    private val start: (String, String, () -> Unit, (String?) -> Unit) -> (() -> Unit)
) {
    private class Request(val key: String, val state: MutableStateFlow<AudioPreviewState>) {
        var lookup: Job? = null
        var stopPlayback: (() -> Unit)? = null
    }

    private val lock = Any()
    private var active: Request? = null

    inner class Owner(private val scope: CoroutineScope) {
        private val _state = MutableStateFlow(AudioPreviewState())
        val state = _state.asStateFlow()
        private var closed = false

        fun toggle(key: String, fileName: String, resolveUrl: suspend () -> String) {
            synchronized(lock) {
                if (closed) return
                val previous = active
                if (previous != null) {
                    finish(previous, stop = true)
                    if (previous.state === _state && previous.key == key) return
                }

                val request = Request(key, _state)
                active = request
                _state.value = AudioPreviewState(key, fileName, isLoading = true)
                val lookup = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val url = resolveUrl()
                        ensureActive()
                        synchronized(lock) {
                            if (active !== request) return@launch
                            val stop = start(url, fileName, {
                                synchronized(lock) {
                                    if (active === request) _state.value = _state.value.copy(isLoading = false)
                                }
                            }, { error ->
                                synchronized(lock) { finish(request, error) }
                            })
                            if (active === request) request.stopPlayback = stop else stop()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        synchronized(lock) { finish(request, e.message ?: "请稍后重试。", stop = true) }
                    }
                }
                request.lookup = lookup
                lookup.invokeOnCompletion { cause ->
                    if (cause is CancellationException) {
                        synchronized(lock) { finish(request, stop = true) }
                    }
                }
                lookup.start()
            }
        }

        fun clear() = synchronized(lock) {
            active?.takeIf { it.state === _state }?.let { finish(it, stop = true) }
            _state.value = AudioPreviewState()
        }

        fun close() = synchronized(lock) {
            closed = true
            clear()
        }
    }

    private fun finish(request: Request, error: String? = null, stop: Boolean = false) {
        if (active !== request) return
        active = null
        request.state.value = AudioPreviewState(error = error)
        if (stop) {
            request.lookup?.cancel()
            request.stopPlayback?.invoke()
        }
    }
}

internal fun audioDecoderFileName(url: HttpUrl, requestedFileName: String?): String? {
    val urlFileName = url.pathSegments.last()
    val extension = urlFileName.substringAfterLast('.', "").lowercase()
    return if (extension in AUDIO_EXTS) urlFileName else requestedFileName
}

private fun selectPlaybackStream(source: AudioInputStream): AudioInputStream {
    val sourceFormat = source.format
    val rates = buildList {
        add(sourceFormat.sampleRate)
        add(48_000f)
        add(44_100f)
        add(22_050f)
    }.filter { it.isFinite() && it > 0f }.distinct()

    var lastConversionError: Exception? = null
    for (rate in rates) {
        val target = AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            rate,
            16,
            sourceFormat.channels,
            sourceFormat.channels * 2,
            rate,
            false
        )
        val lineInfo = DataLine.Info(SourceDataLine::class.java, target)
        if (!AudioSystem.isLineSupported(lineInfo)) continue
        if (sourceFormat.matches(target)) return source
        try {
            return AudioSystem.getAudioInputStream(target, source)
        } catch (error: Exception) {
            lastConversionError = error
        }
    }

    throw IllegalArgumentException(
        "No compatible audio output format for ${sourceFormat.sampleRate} Hz, ${sourceFormat.channels} channels",
        lastConversionError
    )
}

private fun AudioFormat.matches(other: AudioFormat): Boolean =
    encoding == other.encoding &&
        sampleRate == other.sampleRate &&
        sampleSizeInBits == other.sampleSizeInBits &&
        channels == other.channels &&
        frameSize == other.frameSize &&
        frameRate == other.frameRate &&
        isBigEndian == other.isBigEndian
