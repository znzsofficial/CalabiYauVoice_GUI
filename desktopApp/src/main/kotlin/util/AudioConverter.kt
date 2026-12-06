package util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.io.SequenceInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Collections
import kotlin.math.abs
import kotlin.math.roundToInt
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.UnsupportedAudioFileException

/** 可选的采样率列表；null 表示"原采样率" */
val SAMPLE_RATE_OPTIONS: List<Float?> = listOf(null, 44100f, 48000f, 88200f, 96000f, 176400f, 192000f)

enum class BitDepthTarget(val label: String) {
    ORIGINAL("原位深"),
    PCM_16("16 bit"),
    PCM_24("24 bit"),
    PCM_32("32 bit int"),
    FLOAT_32("32 bit float")
}

data class BitDepthOption(
    val target: BitDepthTarget,
    val label: String
)

val BIT_DEPTH_OPTIONS: List<BitDepthOption> = listOf(
    BitDepthOption(target = BitDepthTarget.ORIGINAL, label = BitDepthTarget.ORIGINAL.label),
    BitDepthOption(target = BitDepthTarget.PCM_16, label = BitDepthTarget.PCM_16.label),
    BitDepthOption(target = BitDepthTarget.PCM_24, label = BitDepthTarget.PCM_24.label),
    BitDepthOption(target = BitDepthTarget.PCM_32, label = BitDepthTarget.PCM_32.label),
    BitDepthOption(target = BitDepthTarget.FLOAT_32, label = BitDepthTarget.FLOAT_32.label)
)

val BIT_DEPTH_OPTION_LABELS: List<String> = BIT_DEPTH_OPTIONS.map(BitDepthOption::label)

/** 默认位深索引（原位深） */
const val DEFAULT_BIT_DEPTH_INDEX = 0

val SUPPORTED_AUDIO_SOURCE_EXTENSIONS: Set<String> = setOf("mp3", "flac", "ogg", "aac", "m4a")
private const val SUPPORTED_AUDIO_SOURCE_LABEL = "MP3/FLAC/OGG/AAC/M4A"
private const val GENERATED_MERGED_TAG = "_merged"
private val TEMP_MERGE_DIR_NAME = Regex("^_mp3conv_tmp_\\d+(?:_(.+))?$")
private const val AUDIO_RATE_TOLERANCE = 0.5f
private const val RIFF_MAX_CHUNK_SIZE = 0xFFFF_FFFFL
private const val WAVE_HEADER_BYTES_BEFORE_DATA = 36L

class BatchAudioConversionException(
    val convertedFiles: List<File>,
    val failedCount: Int,
    totalCount: Int
) : IOException("$failedCount of $totalCount audio conversions failed")

fun sampleRateLabel(rate: Float?): String = if (rate == null) "原采样率" else "${rate.toInt()} Hz"
fun bitDepthLabel(target: BitDepthTarget): String = target.label
fun bitDepthOptionAt(index: Int): BitDepthOption =
    BIT_DEPTH_OPTIONS.getOrElse(index) { BIT_DEPTH_OPTIONS[DEFAULT_BIT_DEPTH_INDEX] }

fun convertedWavFileName(
    source: File,
    targetSampleRate: Float?,
    targetBitDepth: BitDepthTarget,
    enableDitherOnDownsample: Boolean
): String {
    val output = runCatching { resolveOutputAudioParams(source, targetSampleRate, targetBitDepth, enableDitherOnDownsample) }
        .getOrElse { e ->
            if (e is UnsupportedAudioFileException) {
                fallbackOutputAudioParams(targetSampleRate, targetBitDepth, enableDitherOnDownsample)
            } else {
                throw e
            }
        }
    val ratePart = sampleRateFileSuffix(output.sampleRate)
    val depthPart = bitDepthFileSuffix(output.bitDepth, output.float)
    val ditherPart = if (output.dither) "dither" else "nodither"
    return "${source.nameWithoutExtension}_${ratePart}_${depthPart}_${ditherPart}.wav"
}

private fun fallbackOutputAudioParams(
    targetSampleRate: Float?,
    targetBitDepth: BitDepthTarget,
    enableDitherOnDownsample: Boolean
): OutputAudioParams {
    val outBits = when (targetBitDepth) {
        BitDepthTarget.ORIGINAL -> 16
        BitDepthTarget.PCM_16 -> 16
        BitDepthTarget.PCM_24 -> 24
        BitDepthTarget.PCM_32 -> 32
        BitDepthTarget.FLOAT_32 -> 32
    }
    val outFloat = targetBitDepth == BitDepthTarget.FLOAT_32
    val useDither = enableDitherOnDownsample && !outFloat && targetBitDepth != BitDepthTarget.ORIGINAL && 16 > outBits
    return OutputAudioParams(targetSampleRate ?: 44100f, outBits, outFloat, useDither)
}

private data class OutputAudioParams(
    val sampleRate: Float,
    val bitDepth: Int,
    val float: Boolean,
    val dither: Boolean
)

private fun resolveOutputAudioParams(
    source: File,
    targetSampleRate: Float?,
    targetBitDepth: BitDepthTarget,
    enableDitherOnDownsample: Boolean
): OutputAudioParams {
    openDesktopAudioInputStream(source).use { sourceStream ->
        val baseFormat = sourceStream.format
        val naturalBits = baseFormat.sampleSizeInBits.takeIf { it > 0 } ?: 16
        val naturalRate = baseFormat.sampleRate.takeIf { it.isFinite() && it > 0f } ?: 44100f
        val outRate = targetSampleRate ?: naturalRate
        val outBits = when (targetBitDepth) {
            BitDepthTarget.ORIGINAL -> naturalBits
            BitDepthTarget.PCM_16 -> 16
            BitDepthTarget.PCM_24 -> 24
            BitDepthTarget.PCM_32 -> 32
            BitDepthTarget.FLOAT_32 -> 32
        }
        val outFloat = targetBitDepth == BitDepthTarget.FLOAT_32
        val useDither = enableDitherOnDownsample && !outFloat && naturalBits > outBits
        return OutputAudioParams(outRate, outBits, outFloat, useDither)
    }
}

private fun BitDepthTarget.toLegacyBitDepth(): Int? = when (this) {
    BitDepthTarget.ORIGINAL -> null
    BitDepthTarget.PCM_16 -> 16
    BitDepthTarget.PCM_24 -> 24
    BitDepthTarget.PCM_32 -> 32
    BitDepthTarget.FLOAT_32 -> 32
}

fun isSupportedAudioSource(file: File): Boolean = file.isFile && file.extension.lowercase() in SUPPORTED_AUDIO_SOURCE_EXTENSIONS

/**
 * 使用 libFLAC 或 Java Sound SPI 将目录下所有受支持的压缩音频文件批量转换为 WAV。
 *
 * @param dir              需要扫描的根目录（递归子目录）
 * @param deleteOriginal   转换成功后是否删除原始音频，默认 true
 * @param targetSampleRate 目标采样率（Hz）；null = 保留原始采样率
 * @param targetBitDepth   目标位深，默认保留原位深；FLOAT_32 表示 32-bit float
 * @param onLog            日志回调
 * @param onProgress       进度回调 (已完成数, 总数, 当前文件名)
 */
suspend fun batchConvertAudioToWav(
    dir: File,
    sourceFiles: List<File>? = null,
    deleteOriginal: Boolean = true,
    targetSampleRate: Float? = null,
    targetBitDepth: BitDepthTarget = BitDepthTarget.ORIGINAL,
    enableDitherOnDownsample: Boolean = false,
    onLog: (String) -> Unit = {},
    onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
): List<File> = withContext(Dispatchers.IO) {
    val checkCancelled = currentCoroutineContext()::ensureActive
    convertAudioBatch(
        dir, sourceFiles, targetSampleRate, targetBitDepth, enableDitherOnDownsample,
        checkCancelled, onLog, onProgress
    ) { staged, source ->
        commitWavOutputs(listOf(staged), if (deleteOriginal) listOf(source) else emptyList(), checkCancelled, onLog)
    }
}

/** Keep the downloaded sources and all final filenames intact until conversion and merge are ready. */
internal suspend fun postProcessDownloadedAudio(
    dir: File,
    sourceFiles: List<File>,
    deleteOriginal: Boolean,
    targetSampleRate: Float?,
    targetBitDepth: BitDepthTarget,
    enableDitherOnDownsample: Boolean,
    mergeMaxPerFile: Int?,
    beforeCommit: () -> Unit,
    onLog: (String) -> Unit,
    onProgress: (Int, Int, String) -> Unit
) = withContext(Dispatchers.IO) {
    val checkCancelled = currentCoroutineContext()::ensureActive
    val conversions = mutableListOf<StagedWav>()
    val merges = mutableListOf<StagedWav>()
    val originals = mutableListOf<File>()
    try {
        convertAudioBatch(
            dir, sourceFiles, targetSampleRate, targetBitDepth, enableDitherOnDownsample,
            checkCancelled, onLog, onProgress
        ) { staged, source ->
            conversions += staged
            if (deleteOriginal) originals += source
        }
        val outputs = if (mergeMaxPerFile == null) {
            conversions
        } else {
            val sourceWavs = mergeInputFiles(dir, sourceFiles, onLog)
            stageWavMerges(
                dir, sourceWavs + conversions.map { it.temp }, mergeMaxPerFile, merges,
                checkCancelled, onLog, onProgress
            )
            originals += sourceWavs
            merges
        }
        commitWavOutputs(outputs, originals, beforeCommit = {
            checkCancelled()
            beforeCommit()
        }, onLog = onLog)
    } finally {
        conversions.forEach { cleanupFileQuietly(it.temp) }
        merges.forEach { cleanupFileQuietly(it.temp) }
    }
}

private fun convertAudioBatch(
    dir: File,
    sourceFiles: List<File>?,
    targetSampleRate: Float?,
    targetBitDepth: BitDepthTarget,
    enableDitherOnDownsample: Boolean,
    checkCancelled: () -> Unit,
    onLog: (String) -> Unit,
    onProgress: (Int, Int, String) -> Unit,
    acceptOutput: (StagedWav, File) -> Unit
): List<File> {
    validateTargetFormat(targetSampleRate)

    val filesToConvert = (sourceFiles?.asSequence() ?: dir.walkTopDown())
        .onEach { checkCancelled() }
        .filter(::isSupportedAudioSource)
        .distinctBy { it.absoluteFile.normalize().path.lowercase() }
        .toList()

    if (filesToConvert.isEmpty()) {
        onLog("未找到需要转换的 $SUPPORTED_AUDIO_SOURCE_LABEL 文件。")
        return emptyList()
    }

    val rateDesc = sampleRateLabel(targetSampleRate)
    val depthDesc = bitDepthLabel(targetBitDepth)
    val ditherDesc = if (enableDitherOnDownsample) " / 降位深音质保护" else ""
    onLog("找到 ${filesToConvert.size} 个 $SUPPORTED_AUDIO_SOURCE_LABEL 文件，开始批量转换为 WAV ($rateDesc / $depthDesc$ditherDesc)…")
    var failCount = 0
    val convertedFiles = mutableListOf<File>()
    val reservedNames = mutableSetOf<String>()

    filesToConvert.forEachIndexed { index, sourceFile ->
        onProgress(index, filesToConvert.size, sourceFile.name)
        checkCancelled()

        try {
            val desired = File(
                sourceFile.parentFile ?: dir,
                convertedWavFileName(sourceFile, targetSampleRate, targetBitDepth, enableDitherOnDownsample)
            )
            val wavFile = uniqueSiblingFile(desired, reservedNames)
            val staged = stageWav(wavFile) { tmp ->
                writeConvertedWav(sourceFile, tmp, targetSampleRate, targetBitDepth, enableDitherOnDownsample, checkCancelled)
            }
            try {
                acceptOutput(staged, sourceFile)
            } catch (e: Throwable) {
                cleanupFileQuietly(staged.temp)
                throw e
            }
            convertedFiles += wavFile
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            checkCancelled()
            failCount++
            onLog("[转换失败] ${sourceFile.name}: ${e.message}")
        }
    }

    onProgress(filesToConvert.size, filesToConvert.size, "")
    onLog("转换完成：成功 ${convertedFiles.size} 个，失败 $failCount 个。")
    if (failCount > 0) {
        throw BatchAudioConversionException(convertedFiles.toList(), failCount, filesToConvert.size)
    }
    return convertedFiles
}


/**
 * 将单个受支持的压缩音频文件转换为 WAV 文件。
 * FLAC 使用 libFLAC；其他压缩格式使用通过 SPI 注册的 Java Sound 解码器。
 *
 * @param targetSampleRate 目标采样率；null = 保留原始
 * @param targetBitDepth   目标位深，默认保留原位深；FLOAT_32 表示 32-bit float
 */
fun convertAudioToWav(
    sourceFile: File,
    wavFile: File,
    targetSampleRate: Float? = null,
    targetBitDepth: BitDepthTarget = BitDepthTarget.ORIGINAL,
    enableDitherOnDownsample: Boolean = false
) {
    val checkCancelled = {
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Audio conversion was interrupted")
    }
    val staged = stageWav(wavFile) { tmp ->
        writeConvertedWav(sourceFile, tmp, targetSampleRate, targetBitDepth, enableDitherOnDownsample, checkCancelled)
    }
    try {
        checkCancelled()
        replaceFile(staged.temp, staged.target)
    } finally {
        cleanupFileQuietly(staged.temp)
    }
}

private fun writeConvertedWav(
    sourceFile: File,
    tempFile: File,
    targetSampleRate: Float?,
    targetBitDepth: BitDepthTarget,
    enableDitherOnDownsample: Boolean,
    checkCancelled: () -> Unit
) {
    checkCancelled()
    require(sourceFile.isFile) { "音频文件不存在：${sourceFile.absolutePath}" }
    require(isSupportedAudioSource(sourceFile)) {
        "不支持的音频格式：${sourceFile.extension.ifBlank { "<none>" }}，仅支持 ${SUPPORTED_AUDIO_SOURCE_EXTENSIONS.joinToString("/")}" }
    validateTargetFormat(targetSampleRate)

    // 1. FLAC 由 libFLAC 解码，其他压缩格式由 Java Sound SPI 接管。
    openDesktopAudioInputStream(sourceFile).use { sourceStream ->
        val baseFormat = sourceStream.format

        // mp3spi 对压缩格式报告的 sampleSizeInBits 为 NOT_SPECIFIED (-1)，
        // 需回退到合理默认值；mp3spi 始终将 MP3 解码为 PCM_SIGNED 16-bit。
        val naturalBits = baseFormat.sampleSizeInBits.takeIf { it > 0 } ?: 16
        val naturalRate = baseFormat.sampleRate.takeIf { it.isFinite() && it > 0f } ?: 44100f
        val channels = baseFormat.channels.takeIf { it > 0 } ?: 2

        val outRate = targetSampleRate ?: naturalRate
        val outBits = when (targetBitDepth) {
            BitDepthTarget.ORIGINAL -> naturalBits
            BitDepthTarget.PCM_16 -> 16
            BitDepthTarget.PCM_24 -> 24
            BitDepthTarget.PCM_32 -> 32
            BitDepthTarget.FLOAT_32 -> 32
        }
        val outFloat = targetBitDepth == BitDepthTarget.FLOAT_32
        val useDither = enableDitherOnDownsample && !outFloat && naturalBits > outBits

        // 第一步：将压缩流解码为 PCM_SIGNED LE（固定用源采样率）。
        // mp3spi 只支持 PCM_SIGNED 16-bit 输出，不在此步骤指定目标格式，
        // 避免 SPI 因不支持的格式抛出异常。
        val providerFmt = AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED, naturalRate, naturalBits,
            channels, channels * (naturalBits / 8), naturalRate, baseFormat.isBigEndian
        )
        val naturalFmt = AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED, naturalRate, naturalBits,
            channels, channels * (naturalBits / 8), naturalRate, false
        )

        val providerPcm = if (sourceStream.format.matches(providerFmt)) {
            sourceStream
        } else {
            AudioSystem.getAudioInputStream(providerFmt, sourceStream)
        }
        providerPcm.use {
            val pcm = if (providerFmt.isBigEndian && naturalBits > 8) {
                AudioSystem.getAudioInputStream(naturalFmt, providerPcm)
            } else {
                providerPcm
            }
            pcm.use {
                val checkedPcm = pcm.withCancellationChecks(checkCancelled)
                val sameRate = approximatelyEquals(outRate, naturalRate)
                // 降位深：源高于目标且目标不是浮点 → 用算术右移缩放，避免溢出
                // Manual bit depth conversion logic (handle both up/down scaling)
                // Java Sound's specific PCM conversion capability varies, manual shifting is more reliable for 16<->24/32 integer PCM.
                val needsBitDepthChange = !outFloat && naturalBits != outBits

                when {
                    // 无需任何格式变换，直接写出
                    sameRate && !needsBitDepthChange && !outFloat ->
                        writeCancellableWav(pcm, tempFile, checkCancelled)

                    // 整数位深变换（含可选的采样率转换）：手动位移缩放
                    needsBitDepthChange -> {
                        val targetFmt = AudioFormat(
                            AudioFormat.Encoding.PCM_SIGNED, outRate, outBits,
                            channels, channels * (outBits / 8), outRate, false
                        )
                        if (!sameRate) {
                            val rsFmt = AudioFormat(
                                AudioFormat.Encoding.PCM_SIGNED, outRate, naturalBits,
                                channels, channels * (naturalBits / 8), outRate, false
                            )
                            AudioSystem.getAudioInputStream(rsFmt, checkedPcm).use { resampled ->
                                writeBitDepthConvertedWav(resampled, naturalBits, outBits, useDither, targetFmt, tempFile, checkCancelled)
                            }
                        } else {
                            writeBitDepthConvertedWav(checkedPcm, naturalBits, outBits, useDither, targetFmt, tempFile, checkCancelled)
                        }
                    }

                    // 浮点转换或仅采样率变换（位深不变）：交给 Java Sound
                    else -> {
                        val enc = if (outFloat) AudioFormat.Encoding.PCM_FLOAT else AudioFormat.Encoding.PCM_SIGNED
                        val tgtFmt = AudioFormat(
                            enc, outRate, outBits,
                            channels, channels * (outBits / 8), outRate, false
                        )
                        AudioSystem.getAudioInputStream(tgtFmt, checkedPcm).use { conv ->
                            writeCancellableWav(conv, tempFile, checkCancelled)
                        }
                    }
                }
            }
        }
    }
}


/**
 * 将目录下所有 WAV 文件按顺序合并为一个（或多个）WAV 文件。
 *
 * @param dir            WAV 文件所在目录（递归扫描）
 * @param maxPerFile     每个合并文件最多包含的源文件数；0 或负数表示全部合并为一个
 * @param deleteOriginal 合并成功后是否删除原始单个 WAV
 * @param onLog          日志回调
 * @param onProgress     进度回调 (已完成组数, 总组数, 当前输出文件名)
 */
suspend fun mergeWavFiles(
    dir: File,
    sourceFiles: List<File>? = null,
    maxPerFile: Int = 0,
    deleteOriginal: Boolean = false,
    onLog: (String) -> Unit = {},
    onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
): List<File> = withContext(Dispatchers.IO) {
    val checkCancelled = currentCoroutineContext()::ensureActive
    val files = mergeInputFiles(dir, sourceFiles, onLog)
    val staged = mutableListOf<StagedWav>()
    try {
        stageWavMerges(dir, files, maxPerFile, staged, checkCancelled, onLog, onProgress)
        commitWavOutputs(staged, if (deleteOriginal) files else emptyList(), checkCancelled, onLog)
        staged.map { it.target }
    } finally {
        staged.forEach { cleanupFileQuietly(it.temp) }
    }
}

private fun mergeInputFiles(dir: File, sourceFiles: List<File>?, onLog: (String) -> Unit): List<File> {
    val allWavFiles = (sourceFiles?.asSequence() ?: dir.walkTopDown())
        .filter { it.isFile && it.extension.equals("wav", ignoreCase = true) }
        .distinctBy { it.absoluteFile.normalize().path.lowercase() }
        .toList()
    val mergeDir = dir.absoluteFile.normalize()
    val generatedNameRegex = generatedMergedWavNameRegex(dir)
    val wavFiles = allWavFiles.filterNot { file ->
        file.parentFile?.absoluteFile?.normalize() == mergeDir && generatedNameRegex.matches(file.name)
    }
    val skippedMergedCount = allWavFiles.size - wavFiles.size
    if (skippedMergedCount > 0) {
        onLog("已跳过 $skippedMergedCount 个已生成的合并 WAV 文件。")
    }
    return if (sourceFiles == null) wavFiles.sortedBy { it.name.lowercase() } else wavFiles
}

private fun stageWavMerges(
    dir: File,
    wavFiles: List<File>,
    maxPerFile: Int,
    staged: MutableList<StagedWav>,
    checkCancelled: () -> Unit,
    onLog: (String) -> Unit,
    onProgress: (Int, Int, String) -> Unit
) {
    if (wavFiles.isEmpty()) {
        onLog("未找到需要合并的 WAV 文件。")
        return
    }

    val chunkSize = if (maxPerFile > 0) maxPerFile else wavFiles.size
    val chunks = wavFiles.chunked(chunkSize)
    onLog("共 ${wavFiles.size} 个 WAV，将合并为 ${chunks.size} 个文件（每组最多 $chunkSize 个）…")
    var failCount = 0
    val outputFiles = reserveMergeOutputFiles(dir, chunks.size)

    chunks.forEachIndexed { idx, chunk ->
        val outFile = outputFiles[idx]
        onProgress(idx, chunks.size, outFile.name)
        checkCancelled()
        try {
            staged += stageWav(outFile) { tmp ->
                writeMergedWav(chunk, tmp, checkCancelled)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            checkCancelled()
            failCount++
            onLog("[合并失败] ${outFile.name}: ${e.message}")
        }
    }

    onProgress(chunks.size, chunks.size, "")
    if (failCount > 0) {
        throw IOException("$failCount 个 WAV 合并失败，本次合并结果未保存。")
    }
}

/**
 * 将一组 WAV 文件顺序拼接写入 [tempFile]。
 * 以第一个文件的格式为基准，其余文件若格式不符则尝试转码后合并。
 */
private fun writeMergedWav(files: List<File>, tempFile: File, checkCancelled: () -> Unit) {
    require(files.isNotEmpty())

    val format: AudioFormat = AudioSystem.getAudioInputStream(files.first()).use { it.format }
    val streams = mutableListOf<AudioInputStream>()

    try {
        files.forEach { file ->
            checkCancelled()
            val sourceStream = AudioSystem.getAudioInputStream(file)
            try {
                val stream = if (audioFormatEquals(sourceStream.format, format)) {
                    sourceStream
                } else {
                    AudioSystem.getAudioInputStream(format, sourceStream)
                }
                streams += stream
            } catch (e: Exception) {
                runCatching { sourceStream.close() }
                throw e
            }
        }

        require(format.frameSize > 0) { "WAV 帧大小无效：${format.frameSize}" }
        val maxDataBytes = RIFF_MAX_CHUNK_SIZE - WAVE_HEADER_BYTES_BEFORE_DATA
        val maxFrames = maxDataBytes / format.frameSize
        val totalFrames = files.zip(streams).fold(0L) { acc, (file, stream) ->
            val frames = stream.frameLength
            require(frames != AudioSystem.NOT_SPECIFIED.toLong()) {
                "无法确定 ${file.name} 的长度，不能安全写入 RIFF/WAV"
            }
            require(frames <= maxFrames - acc) {
                "合并结果超过 RIFF/WAV 4 GiB 上限"
            }
            acc + frames
        }

        val checkedStreams = streams.map { it.withCancellationChecks(checkCancelled) }
        val combinedInput = SequenceInputStream(Collections.enumeration(checkedStreams))
        val combined = AudioInputStream(combinedInput, format, totalFrames)
        combined.use { writeCancellableWav(it, tempFile, checkCancelled) }
    } finally {
        streams.forEach { runCatching { it.close() } }
    }
}

/** AudioFormat 没有重写 equals，手动比较各字段 */
private fun audioFormatEquals(a: AudioFormat, b: AudioFormat): Boolean =
    a.encoding == b.encoding &&
        approximatelyEquals(a.sampleRate, b.sampleRate) &&
        a.sampleSizeInBits == b.sampleSizeInBits &&
        a.channels == b.channels &&
        a.frameSize == b.frameSize &&
        approximatelyEquals(a.frameRate, b.frameRate) &&
        a.isBigEndian == b.isBigEndian

private fun writeBitDepthConvertedWav(
    source: AudioInputStream,
    sourceBits: Int,
    targetBits: Int,
    enableDither: Boolean,
    targetFormat: AudioFormat,
    outputFile: File,
    checkCancelled: () -> Unit
) {
    AudioInputStream(
        BitDepthConversionInputStream(
            audioSource = source,
            sourceBits = sourceBits,
            targetBits = targetBits,
            enableDither = enableDither
        ),
        targetFormat,
        AudioSystem.NOT_SPECIFIED.toLong()
    ).use { scaled ->
        writeCancellableWav(scaled, outputFile, checkCancelled)
    }
}

internal fun writeCancellableWav(stream: AudioInputStream, file: File, checkCancelled: () -> Unit) {
    checkCancelled()
    AudioSystem.write(stream.withCancellationChecks(checkCancelled), AudioFileFormat.Type.WAVE, file)
    checkCancelled()
}

private fun AudioInputStream.withCancellationChecks(checkCancelled: () -> Unit): AudioInputStream =
    object : AudioInputStream(this, format, frameLength) {
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            checkCancelled()
            return super.read(buffer, offset, length).also { checkCancelled() }
        }

        override fun read(): Int {
            checkCancelled()
            return super.read().also { checkCancelled() }
        }
    }

private fun validateTargetFormat(targetSampleRate: Float?) {
    require(targetSampleRate == null || (targetSampleRate.isFinite() && targetSampleRate > 0f)) {
        "目标采样率必须为正数：$targetSampleRate"
    }
}

private fun approximatelyEquals(a: Float, b: Float): Boolean {
    if (a == b) return true
    if (!a.isFinite() || !b.isFinite()) return a == b
    return abs(a - b) < AUDIO_RATE_TOLERANCE
}

private fun generatedMergedWavNameRegex(mergeDir: File): Regex {
    val expectedPrefix = Regex.escape("${mergeOutputBaseName(mergeDir)}$GENERATED_MERGED_TAG")
    return Regex("^$expectedPrefix(?:_[1-9]\\d*)?(?: \\((?:[2-9]|[1-9]\\d+)\\))?\\.wav$", RegexOption.IGNORE_CASE)
}

private fun reserveMergeOutputFiles(dir: File, count: Int): List<File> {
    val baseName = mergeOutputBaseName(dir)
    var collisionIndex = 1
    while (true) {
        val collisionSuffix = if (collisionIndex == 1) "" else " ($collisionIndex)"
        val candidates = List(count) { index ->
            val chunkSuffix = if (count == 1) "" else "_${index + 1}"
            File(dir, "$baseName$GENERATED_MERGED_TAG$chunkSuffix$collisionSuffix.wav")
        }
        if (candidates.none(File::exists)) return candidates
        collisionIndex++
    }
}

internal fun mergeOutputBaseName(dir: File): String {
    val name = dir.name
    return TEMP_MERGE_DIR_NAME.matchEntire(name)?.groupValues?.get(1)
        ?.takeIf { it.isNotBlank() }
        ?: name
}

private fun sampleRateFileSuffix(sampleRate: Float): String {
    val rounded = sampleRate.toInt()
    return if (abs(sampleRate - rounded) < AUDIO_RATE_TOLERANCE) "${rounded}hz" else "${sampleRate.toString().replace('.', '_')}hz"
}

private fun bitDepthFileSuffix(bits: Int, float: Boolean): String =
    if (float) "${bits}bit-float" else "${bits}bit-int"

private data class StagedWav(val temp: File, val target: File)

internal fun exportStagedWavs(
    files: List<File>,
    outDir: File,
    originalsToDelete: List<File>,
    checkCancelled: () -> Unit,
    onLog: (String) -> Unit
): List<File> {
    val outputs = mutableListOf<StagedWav>()
    val reservedNames = mutableSetOf<String>()
    try {
        for (source in files) {
            checkCancelled()
            val target = uniqueSiblingFile(File(outDir, source.name), reservedNames)
            outputs += stageWav(target) { temporary -> copyAudioFile(source, temporary, checkCancelled) }
        }
        commitWavOutputs(outputs, originalsToDelete, checkCancelled, onLog)
        return outputs.map { it.target }
    } finally {
        outputs.forEach { cleanupFileQuietly(it.temp) }
    }
}

internal fun copyAudioFile(source: File, target: File, checkCancelled: () -> Unit) {
    checkCancelled()
    source.inputStream().use { input ->
        target.outputStream().use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkCancelled()
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
            }
        }
    }
}

private fun stageWav(target: File, write: (File) -> Unit): StagedWav {
    val parent = target.absoluteFile.parentFile
    parent.mkdirs()
    val temp = Files.createTempFile(parent.toPath(), ".calabiyau-wav-", ".tmp").toFile()
    try {
        write(temp)
        return StagedWav(temp, target)
    } catch (e: Throwable) {
        cleanupFileQuietly(temp)
        throw e
    }
}

private fun commitWavOutputs(
    staged: List<StagedWav>,
    deleteOriginals: List<File>,
    beforeCommit: () -> Unit,
    onLog: (String) -> Unit
) {
    // Before this point only temporary files exist. Once commit starts, finish publishing and
    // deleting together; a cancellation check between them would leave duplicate work on retry.
    beforeCommit()
    val published = mutableListOf<File>()
    try {
        staged.forEach { output ->
            Files.move(output.temp.toPath(), output.target.toPath())
            published += output.target
        }
    } catch (e: Exception) {
        published.forEach(::cleanupFileQuietly)
        throw e
    }

    val undeleted = if (published.isEmpty()) emptyList() else deleteOriginals.filterNot { original ->
        runCatching { original.delete() }.getOrDefault(false)
    }
    undeleted.forEach { onLog("[删除失败] ${it.name}") }
    if (published.isNotEmpty()) onLog("已保存 ${published.size} 个 WAV 文件。")
}

private fun uniqueSiblingFile(file: File, reservedNames: MutableSet<String>): File {
    var candidate = file
    var index = 2
    while (candidate.exists() || !reservedNames.add(candidate.absoluteFile.normalize().path.lowercase())) {
        candidate = File(file.parentFile ?: File("."), "${file.nameWithoutExtension} ($index).${file.extension}")
        index++
    }
    return candidate
}

private fun cleanupFileQuietly(file: File) {
    if (file.exists()) runCatching { Files.deleteIfExists(file.toPath()) }
}

private fun replaceFile(tempFile: File, targetFile: File) {
    try {
        Files.move(
            tempFile.toPath(),
            targetFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE
        )
    } catch (_: IOException) {
        Files.move(
            tempFile.toPath(),
            targetFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING
        )
    }
}

/**
 * 将已解码的 PCM_SIGNED little-endian 流从 [sourceBits] 位深转换至 [targetBits]。
 *
 * - 降位深 (Downscale): 算术右移 (shr)，避免溢出。
 * - 升位深 (Upscale): 左移 (shl)，并在低位补零 (保持有效幅度)。
 * 仅适用于两者均为 8 的整数倍的场景。
 */
private class BitDepthConversionInputStream(
    audioSource: AudioInputStream,
    private val sourceBits: Int,
    private val targetBits: Int,
    private val enableDither: Boolean = false
) : InputStream() {
    private val source = BufferedInputStream(audioSource, 64 * 1024)
    private val srcBytesPerSample = sourceBits / 8
    private val dstBytesPerSample = targetBits / 8
    private val channels = audioSource.format.channels
    private val srcFrameSize = channels * srcBytesPerSample
    private val dstFrameSize = channels * dstBytesPerSample
    private val batchFrames = 4096
    private val srcBatchBuf = ByteArray(batchFrames * srcFrameSize)
    private val dstBatchBuf = ByteArray(batchFrames * dstFrameSize)
    private var dstBatchPos = 0
    private var dstBatchLen = 0
    private val previousError = DoubleArray(channels)
    private var rngState = initialNoiseSeed(sourceBits, targetBits, channels)

    // 计算位移量
    // 降位深: source > target, shift > 0 (右移)
    // 升位深: source < target, shift < 0 (左移 = shift absolute value)
    private val shift = sourceBits - targetBits
    private val sourcePeak = (1L shl (sourceBits - 1)).toDouble()
    private val targetPeak = (1L shl (targetBits - 1)).toDouble()
    private val peakRatio = targetPeak / sourcePeak
    private val targetMin = if (targetBits == 32) Int.MIN_VALUE else -(1 shl (targetBits - 1))
    private val targetMax = if (targetBits == 32) Int.MAX_VALUE else (1 shl (targetBits - 1)) - 1

    override fun read(): Int {
        if (dstBatchPos >= dstBatchLen && !fillBatch()) return -1
        return dstBatchBuf[dstBatchPos++].toInt() and 0xFF
    }

    override fun read(buf: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        var written = 0
        while (written < len) {
            if (dstBatchPos >= dstBatchLen && !fillBatch()) return if (written == 0) -1 else written
            val toCopy = minOf(len - written, dstBatchLen - dstBatchPos)
            System.arraycopy(dstBatchBuf, dstBatchPos, buf, off + written, toCopy)
            dstBatchPos += toCopy
            written += toCopy
        }
        return written
    }

    private fun fillBatch(): Boolean {
        var read = 0
        while (read < srcBatchBuf.size) {
            val n = source.read(srcBatchBuf, read, srcBatchBuf.size - read)
            if (n <= 0) break
            read += n
        }

        val framesRead = read / srcFrameSize
        if (framesRead == 0) return false
        if (!enableDither && convertFastPath(framesRead)) {
            // Fast paths are byte-equivalent to the generic arithmetic shift for little-endian PCM.
        } else {
            for (frame in 0 until framesRead) {
                for (ch in 0 until channels) {
                    val srcOff = frame * srcFrameSize + ch * srcBytesPerSample
                    val dstOff = frame * dstFrameSize + ch * dstBytesPerSample
                    val sample = readSignedLE(srcBatchBuf, srcOff, sourceBits)
                    val converted = if (enableDither && shift > 0) {
                        ditheredDownscale(sample, ch)
                    } else if (shift > 0) {
                        sample shr shift // Downscale
                    } else {
                        sample shl (-shift) // Upscale
                    }
                    writeSignedLE(dstBatchBuf, dstOff, converted, targetBits)
                }
            }
        }

        dstBatchPos = 0
        dstBatchLen = framesRead * dstFrameSize
        return true
    }

    private fun convertFastPath(framesRead: Int): Boolean {
        when {
            sourceBits == 16 && targetBits == 24 -> convert16To24(framesRead)
            sourceBits == 16 && targetBits == 32 -> convert16To32(framesRead)
            sourceBits == 24 && targetBits == 16 -> convert24To16(framesRead)
            sourceBits == 24 && targetBits == 32 -> convert24To32(framesRead)
            sourceBits == 32 && targetBits == 16 -> convert32To16(framesRead)
            sourceBits == 32 && targetBits == 24 -> convert32To24(framesRead)
            else -> return false
        }
        return true
    }

    private fun convert16To24(framesRead: Int) {
        for (frame in 0 until framesRead) {
            for (ch in 0 until channels) {
                val srcOff = frame * srcFrameSize + ch * 2
                val dstOff = frame * dstFrameSize + ch * 3
                dstBatchBuf[dstOff] = 0
                dstBatchBuf[dstOff + 1] = srcBatchBuf[srcOff]
                dstBatchBuf[dstOff + 2] = srcBatchBuf[srcOff + 1]
            }
        }
    }

    private fun convert16To32(framesRead: Int) {
        for (frame in 0 until framesRead) {
            for (ch in 0 until channels) {
                val srcOff = frame * srcFrameSize + ch * 2
                val dstOff = frame * dstFrameSize + ch * 4
                dstBatchBuf[dstOff] = 0
                dstBatchBuf[dstOff + 1] = 0
                dstBatchBuf[dstOff + 2] = srcBatchBuf[srcOff]
                dstBatchBuf[dstOff + 3] = srcBatchBuf[srcOff + 1]
            }
        }
    }

    private fun convert24To16(framesRead: Int) {
        for (frame in 0 until framesRead) {
            for (ch in 0 until channels) {
                val srcOff = frame * srcFrameSize + ch * 3
                val dstOff = frame * dstFrameSize + ch * 2
                dstBatchBuf[dstOff] = srcBatchBuf[srcOff + 1]
                dstBatchBuf[dstOff + 1] = srcBatchBuf[srcOff + 2]
            }
        }
    }

    private fun convert24To32(framesRead: Int) {
        for (frame in 0 until framesRead) {
            for (ch in 0 until channels) {
                val srcOff = frame * srcFrameSize + ch * 3
                val dstOff = frame * dstFrameSize + ch * 4
                dstBatchBuf[dstOff] = 0
                dstBatchBuf[dstOff + 1] = srcBatchBuf[srcOff]
                dstBatchBuf[dstOff + 2] = srcBatchBuf[srcOff + 1]
                dstBatchBuf[dstOff + 3] = srcBatchBuf[srcOff + 2]
            }
        }
    }

    private fun convert32To16(framesRead: Int) {
        for (frame in 0 until framesRead) {
            for (ch in 0 until channels) {
                val srcOff = frame * srcFrameSize + ch * 4
                val dstOff = frame * dstFrameSize + ch * 2
                dstBatchBuf[dstOff] = srcBatchBuf[srcOff + 2]
                dstBatchBuf[dstOff + 1] = srcBatchBuf[srcOff + 3]
            }
        }
    }

    private fun convert32To24(framesRead: Int) {
        for (frame in 0 until framesRead) {
            for (ch in 0 until channels) {
                val srcOff = frame * srcFrameSize + ch * 4
                val dstOff = frame * dstFrameSize + ch * 3
                dstBatchBuf[dstOff] = srcBatchBuf[srcOff + 1]
                dstBatchBuf[dstOff + 1] = srcBatchBuf[srcOff + 2]
                dstBatchBuf[dstOff + 2] = srcBatchBuf[srcOff + 3]
            }
        }
    }

    private fun ditheredDownscale(sample: Int, channel: Int): Int {
        val targetSample = sample.toDouble() * peakRatio

        val shaped = targetSample + previousError[channel] * 0.85
        val dither = triangularPdfNoise()
        val quantized = (shaped + dither)
            .roundToInt()
            .coerceIn(targetMin, targetMax)

        previousError[channel] = (shaped - quantized).coerceIn(-2.0, 2.0)
        return quantized
    }

    private fun triangularPdfNoise(): Double = nextUnitNoise() - nextUnitNoise()

    private fun nextUnitNoise(): Double {
        rngState = rngState xor (rngState ushr 12)
        rngState = rngState xor (rngState shl 25)
        rngState = rngState xor (rngState ushr 27)
        val mantissa = (rngState * 2685821657736338717L) ushr 11
        return mantissa.toDouble() / UNIT_NOISE_DIVISOR
    }

    private fun readSignedLE(b: ByteArray, off: Int, bits: Int): Int {
        val bytes = bits / 8
        var result = 0
        for (i in 0 until bytes - 1) {
            result = result or ((b[off + i].toInt() and 0xFF) shl (i * 8))
        }
        return result or (b[off + bytes - 1].toInt() shl ((bytes - 1) * 8)) // MSB 保留符号
    }

    private fun writeSignedLE(b: ByteArray, off: Int, value: Int, bits: Int) {
        val bytes = bits / 8
        for (i in 0 until bytes) {
            b[off + i] = ((value shr (i * 8)) and 0xFF).toByte()
        }
    }

    override fun close() = source.close()

    private companion object {
        private const val UNIT_NOISE_DIVISOR = 9007199254740992.0
    }
}

private fun initialNoiseSeed(sourceBits: Int, targetBits: Int, channels: Int): Long {
    var seed = 0x9E3779B97F4A7C15uL.toLong()
    seed = seed xor (sourceBits.toLong() shl 32)
    seed = seed xor (targetBits.toLong() shl 16)
    seed = seed xor channels.toLong()
    return if (seed != 0L) seed else 0x6A09E667F3BCC909uL.toLong()
}
