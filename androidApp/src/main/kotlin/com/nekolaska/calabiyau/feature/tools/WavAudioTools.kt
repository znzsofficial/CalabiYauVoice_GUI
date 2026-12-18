package com.nekolaska.calabiyau.feature.tools

import com.nekolaska.calabiyau.R
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import com.nekolaska.calabiyau.core.media.audio.PcmWavData
import com.nekolaska.calabiyau.core.media.audio.SpectrogramConfig
import com.nekolaska.calabiyau.core.media.audio.buildSpectrogramPixels
import com.nekolaska.calabiyau.core.media.audio.calculatePcmPeakPercent
import com.nekolaska.calabiyau.core.media.audio.expectedPcmBlockAlign
import com.nekolaska.calabiyau.core.media.audio.maxAmplitude
import com.nekolaska.calabiyau.core.media.audio.readSignedSample
import com.nekolaska.calabiyau.core.util.bestEffort
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val MAX_ANDROID_PCM_BYTES = 256L * 1024L * 1024L

internal enum class WavTrimMode(val label: Int) {
    BOTH(R.string.media_both_ends),
    START_ONLY(R.string.media_start_only),
    END_ONLY(R.string.media_end_only)
}

internal enum class WavChannelMode(val label: Int) {
    MONO_TO_STEREO(R.string.media_mono_to_stereo),
    STEREO_TO_MONO(R.string.media_stereo_to_mono)
}

internal enum class WavVolumeMode(val label: Int) {
    GAIN(R.string.media_gain),
    NORMALIZE(R.string.media_normalize_peaks)
}

internal enum class WavPhaseMode(val label: Int) {
    INVERT_ALL(R.string.media_invert_all),
    INVERT_LEFT(R.string.media_invert_left),
    INVERT_RIGHT(R.string.media_invert_right),
    SWAP_STEREO(R.string.media_swap_channels)
}

internal data class AudioMeta(
    val name: String,
    val mimeType: String,
    val durationMs: Long,
    val artist: String?,
    val sampleRate: String?,
    val bitrate: String?,
    val size: Long
)

internal data class LoadedWavAudio(
    val name: String,
    val file: File,
    val data: PcmWavData,
    val durationMs: Long,
    val peakPercent: Double,
    val waveform: List<FloatArray>,
    val spectrogramBitmap: Bitmap? = null
)

internal data class AudioImport(val meta: AudioMeta, val wavFile: File?)

/** Borrow local files, materialize each URI once. Only a validated history copy needs a waveform. */
internal fun prepareAudioImport(context: Context, input: PickedInput, stagingDir: File): AudioImport? {
    val meta = inspectAudioMeta(context, input) ?: return null
    val source = materializeInputToFile(context, input, stagingDir) ?: return null
    val direct = RandomAccessFile(source, "r").use { readPcmLayout(it)?.channels in 1..2 }
    val wavFile = if (direct) source else decodeAudioInputToTempWav(source, stagingDir)
    return AudioImport(meta, wavFile)
}

internal fun loadWavAudioFileForPreview(file: File, name: String): LoadedWavAudio? {
    val wav = readPcmWav(file) ?: return null
    if (wav.channels !in 1..2) return null
    val frameCount = wav.pcmData.size / wav.blockAlign
    return LoadedWavAudio(
        name = name,
        file = file,
        data = wav,
        durationMs = frameCount * 1000L / wav.sampleRate,
        peakPercent = calculatePcmPeakPercent(wav),
        waveform = buildWaveformPreview(wav)
    )
}

private fun materializeInputToFile(context: Context, input: PickedInput, stagingDir: File): File? {
    input.file?.let { return it.takeIf(File::exists) }
    val uri = input.uri ?: return null
    val displayName = context.queryDisplayName(uri) ?: "audio.wav"
    val ext = displayName.substringAfterLast('.', "wav").takeIf { it.matches(Regex("[A-Za-z0-9]{1,10}")) } ?: "audio"
    val temp = File.createTempFile("audio_", ".$ext", stagingDir)
    try {
        val stream = context.contentResolver.openInputStream(uri) ?: mediaError(R.string.media_cannot_read_audio_file)
        stream.use { inputStream -> temp.outputStream().use { inputStream.copyToolBytes(it) } }
        return temp
    } catch (e: Throwable) { temp.deleteTempQuietly(); throw e }
}

private fun decodeAudioInputToTempWav(sourceFile: File, stagingDir: File): File? {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    return try {
        extractor.setDataSource(sourceFile.absolutePath)
        val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
            extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return null
        val inputFormat = extractor.getTrackFormat(trackIndex)
        val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return null
        extractor.selectTrack(trackIndex)

        val decoder = MediaCodec.createDecoderByType(mime)
        codec = decoder
        decoder.configure(inputFormat, null, null, 0)
        decoder.start()

        val bufferInfo = MediaCodec.BufferInfo()
        val pcmOutput = ByteArrayOutputStream()
        var inputDone = false
        var outputDone = false
        var outputChannels = inputFormat.safeInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var outputSampleRate = inputFormat.safeInteger(MediaFormat.KEY_SAMPLE_RATE)
        var outputEncoding = AudioFormat.ENCODING_PCM_16BIT

        while (!outputDone) {
            checkToolCancellation()
            if (!inputDone) {
                val inputBufferIndex = decoder.dequeueInputBuffer(10_000)
                if (inputBufferIndex >= 0) {
                    val inputBuffer = decoder.getInputBuffer(inputBufferIndex)
                    val sampleSize = inputBuffer?.let { buffer ->
                        buffer.clear()
                        extractor.readSampleData(buffer, 0)
                    } ?: -1
                    if (sampleSize < 0) {
                        decoder.queueInputBuffer(inputBufferIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(inputBufferIndex, 0, sampleSize, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            when (val outputBufferIndex = decoder.dequeueOutputBuffer(bufferInfo, 10_000)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val outputFormat = decoder.outputFormat
                    outputChannels = outputFormat.safeInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    outputSampleRate = outputFormat.safeInteger(MediaFormat.KEY_SAMPLE_RATE)
                    outputEncoding = if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    } else {
                        AudioFormat.ENCODING_PCM_16BIT
                    }
                    if (outputChannels !in 1..2 || outputSampleRate <= 0 || outputEncoding != AudioFormat.ENCODING_PCM_16BIT) {
                        return null
                    }
                }
                else -> if (outputBufferIndex >= 0) {
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }
                    if (bufferInfo.size > 0) {
                        if (outputChannels !in 1..2 || outputSampleRate <= 0 || outputEncoding != AudioFormat.ENCODING_PCM_16BIT) {
                            return null
                        }
                        if (pcmOutput.size().toLong() + bufferInfo.size > MAX_ANDROID_PCM_BYTES) return null
                        decoder.getOutputBuffer(outputBufferIndex)?.writeBufferRangeTo(pcmOutput, bufferInfo.offset, bufferInfo.size)
                    }
                    decoder.releaseOutputBuffer(outputBufferIndex, false)
                }
            }
        }

        val pcmData = pcmOutput.toByteArray()
        val outputBlockAlign = expectedPcmBlockAlign(outputChannels, 16) ?: return null
        val alignedSize = pcmData.size - (pcmData.size % outputBlockAlign)
        if (alignedSize <= 0 || outputSampleRate <= 0) return null
        val alignedPcmData = if (alignedSize == pcmData.size) pcmData else pcmData.copyOf(alignedSize)
        val outputFile = File.createTempFile("decoded_", ".wav", stagingDir)
        try { writePcmWav(outputFile, alignedPcmData, outputChannels, outputSampleRate, 16) }
        catch (e: Throwable) { outputFile.deleteTempQuietly(); throw e }
        outputFile
    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (_: Exception) {
        null
    } finally {
        bestEffort { codec?.stop() }
        bestEffort { codec?.release() }
        bestEffort { extractor.release() }
    }
}

private fun MediaFormat.safeInteger(key: String): Int {
    return if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(0) else 0
}

private fun ByteBuffer.writeBufferRangeTo(output: ByteArrayOutputStream, offset: Int, size: Int) {
    val duplicate = duplicate().order(ByteOrder.LITTLE_ENDIAN)
    duplicate.position(offset)
    duplicate.limit(offset + size)
    val bytes = ByteArray(size)
    duplicate.get(bytes)
    output.write(bytes)
}

internal fun inspectAudioMeta(context: Context, input: PickedInput): AudioMeta? {
    val retriever = MediaMetadataRetriever()
    return try {
        input.file?.let { file ->
            retriever.setDataSource(file.absolutePath)
        } ?: input.uri?.let { uri ->
            retriever.setDataSource(context, uri)
        } ?: return null

        val name = input.file?.name ?: input.uri?.let(context::queryDisplayName) ?: "audio"
        val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: getMimeType(input.file ?: File(name))
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
        val sampleRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
        } else {
            null
        }
        val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
        val size = input.file?.length() ?: input.uri?.let { uri ->
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                descriptor.statSize
            } ?: 0L
        } ?: 0L

        AudioMeta(
            name = name,
            mimeType = mime,
            durationMs = duration,
            artist = artist,
            sampleRate = sampleRate,
            bitrate = bitrate,
            size = size
        )
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } finally {
        bestEffort { retriever.release() }
    }
}

private data class PcmLayout(
    val channels: Int, val sampleRate: Int, val bitsPerSample: Int, val blockAlign: Int,
    val dataOffset: Long, val alignedSize: Int
)

private fun readPcmLayout(raf: RandomAccessFile): PcmLayout? {
    if (raf.length() < 44) return null
    if (raf.readAscii(4) != "RIFF") return null
    raf.skipBytes(4)
    if (raf.readAscii(4) != "WAVE") return null

    var audioFormat = 0
    var channels = 0
    var sampleRate = 0
    var bitsPerSample = 0
    var blockAlign = 0
    var dataOffset = -1L
    var dataSize = 0L

    while (raf.filePointer + 8 <= raf.length()) {
        checkToolCancellation()
        val chunkId = raf.readAscii(4)
        val chunkSize = raf.readLittleUnsignedInt()
        val chunkStart = raf.filePointer
        when (chunkId) {
            "fmt " -> {
                if (chunkSize < 16) return null
                audioFormat = raf.readLittleShort()
                channels = raf.readLittleShort()
                sampleRate = raf.readLittleInt()
                raf.skipBytes(4)
                blockAlign = raf.readLittleShort()
                bitsPerSample = raf.readLittleShort()
                if (audioFormat == 0xFFFE) {
                    if (chunkSize < 40) return null
                    raf.readLittleShort()
                    raf.skipBytes(6)
                    val subFormat = ByteArray(16).also { raf.readFully(it) }
                    if (!subFormat.isPcmSubFormatGuid()) return null
                }
            }
            "data" -> {
                dataOffset = raf.filePointer
                dataSize = chunkSize
                raf.seek(chunkStart + chunkSize)
            }
            else -> raf.seek(chunkStart + chunkSize)
        }
        val next = chunkStart + chunkSize + (chunkSize and 1L)
        if (next < chunkStart || next > raf.length()) return null
        if (raf.filePointer < next) raf.seek(next)
    }

    val expectedBlockAlign = expectedPcmBlockAlign(channels, bitsPerSample)
    if ((audioFormat != 1 && audioFormat != 0xFFFE) || sampleRate <= 0 || expectedBlockAlign == null || blockAlign != expectedBlockAlign || dataOffset < 0 || dataSize <= 0) {
        return null
    }
    if (dataSize > Int.MAX_VALUE) return null
    if (dataSize > MAX_ANDROID_PCM_BYTES) return null
    val alignedSize = (dataSize - dataSize % blockAlign).toInt()
    if (alignedSize <= 0) return null
    return PcmLayout(channels, sampleRate, bitsPerSample, blockAlign, dataOffset, alignedSize)
}

internal fun readPcmWav(inputFile: File): PcmWavData? = RandomAccessFile(inputFile, "r").use { raf ->
    val layout = readPcmLayout(raf) ?: return null
    raf.seek(layout.dataOffset)
    checkToolCancellation()
    val data = ByteArray(layout.alignedSize)
    var cursor = 0
    while (cursor < data.size) {
        checkToolCancellation()
        val bytes = min(64 * 1024, data.size - cursor)
        raf.readFully(data, cursor, bytes)
        cursor += bytes
    }
    PcmWavData(
        channels = layout.channels,
        sampleRate = layout.sampleRate,
        bitsPerSample = layout.bitsPerSample,
        blockAlign = layout.blockAlign,
        pcmData = data
    )
}

private fun buildWaveformPreview(wav: PcmWavData, maxPoints: Int = 4800): List<FloatArray> {
    val frameCount = wav.pcmData.size / wav.blockAlign
    if (frameCount <= 0) return List(wav.channels) { FloatArray(0) }

    val pointCount = min(maxPoints, frameCount).coerceAtLeast(1)
    val framesPerPoint = max(1, frameCount / pointCount)
    val maxAmp = maxAmplitude(wav.bitsPerSample).coerceAtLeast(1.0)
    return List(wav.channels) { channel ->
        FloatArray(pointCount) { point ->
            if (point % 64 == 0) checkToolCancellation()
            val startFrame = point * framesPerPoint
            val endFrame = min(frameCount, if (point == pointCount - 1) frameCount else startFrame + framesPerPoint)
            var peak = 0.0
            var frame = startFrame
            while (frame < endFrame) {
                peak = max(peak, abs(readSignedSample(wav.pcmData, frame * wav.blockAlign + channel * (wav.bitsPerSample / 8), wav.bitsPerSample).toDouble()))
                frame++
            }
            (peak / maxAmp).coerceIn(0.0, 1.0).toFloat()
        }
    }
}

internal fun buildSpectrogramBitmap(
    wav: PcmWavData,
    config: SpectrogramConfig
): Bitmap {
    val pixels = buildSpectrogramPixels(wav, config, ::checkToolCancellation)
    checkToolCancellation()
    return Bitmap.createBitmap(pixels.argb, pixels.width, pixels.height, Bitmap.Config.ARGB_8888)
}

internal fun writePcmWav(file: File, pcmData: ByteArray, channels: Int, sampleRate: Int, bitsPerSample: Int) {
    val bytesPerSample = bitsPerSample / 8
    val byteRate = sampleRate * channels * bytesPerSample
    val blockAlign = channels * bytesPerSample
    mediaRequire(expectedPcmBlockAlign(channels, bitsPerSample) == blockAlign && sampleRate > 0, R.string.media_invalid_pcm_wav_parameters)
    mediaRequire(pcmData.isNotEmpty() && pcmData.size % blockAlign == 0, R.string.media_incomplete_pcm_sample_frames)
    val pad = pcmData.size and 1
    val riffSize = 36L + pcmData.size.toLong() + pad
    mediaRequire(riffSize <= 0xffffffffL, R.string.media_wav_exceeds_the_4_gb_riff_limit)
    file.outputStream().use { out ->
        val header = ByteArrayOutputStream()
        header.writeAscii("RIFF")
        header.writeLittleInt(riffSize.toInt())
        header.writeAscii("WAVE")
        header.writeAscii("fmt ")
        header.writeLittleInt(16)
        header.writeLittleShort(1)
        header.writeLittleShort(channels)
        header.writeLittleInt(sampleRate)
        header.writeLittleInt(byteRate)
        header.writeLittleShort(blockAlign)
        header.writeLittleShort(bitsPerSample)
        header.writeAscii("data")
        header.writeLittleInt(pcmData.size)
        out.write(header.toByteArray())
        checkToolCancellation()
        out.write(pcmData)
        if (pad != 0) out.write(0)
    }
}

private fun RandomAccessFile.readAscii(length: Int): String {
    val bytes = ByteArray(length)
    readFully(bytes)
    return bytes.decodeToString()
}

private fun RandomAccessFile.readLittleInt(): Int {
    val b0 = read()
    val b1 = read()
    val b2 = read()
    val b3 = read()
    return (b0 and 0xff) or ((b1 and 0xff) shl 8) or ((b2 and 0xff) shl 16) or ((b3 and 0xff) shl 24)
}

private fun RandomAccessFile.readLittleUnsignedInt(): Long = readLittleInt().toLong() and 0xffffffffL

private fun RandomAccessFile.readLittleShort(): Int {
    val b0 = read()
    val b1 = read()
    return (b0 and 0xff) or ((b1 and 0xff) shl 8)
}

private fun ByteArray.isPcmSubFormatGuid(): Boolean = contentEquals(
    byteArrayOf(
        0x01, 0x00, 0x00, 0x00,
        0x00, 0x00,
        0x10, 0x00,
        0x80.toByte(), 0x00,
        0x00, 0xAA.toByte(), 0x00, 0x38, 0x9B.toByte(), 0x71
    )
)

private fun ByteArrayOutputStream.writeAscii(value: String) {
    write(value.encodeToByteArray())
}

private fun ByteArrayOutputStream.writeLittleInt(value: Int) {
    write(byteArrayOf(
        (value and 0xff).toByte(),
        ((value shr 8) and 0xff).toByte(),
        ((value shr 16) and 0xff).toByte(),
        ((value shr 24) and 0xff).toByte()
    ))
}

private fun ByteArrayOutputStream.writeLittleShort(value: Int) {
    write(byteArrayOf(
        (value and 0xff).toByte(),
        ((value shr 8) and 0xff).toByte()
    ))
}
