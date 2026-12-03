package ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.nekolaska.calabiyau.core.media.gif.AnimatedGifEncoder
import com.formdev.flatlaf.util.SystemFileChooser
import io.github.composefluent.ExperimentalFluentApi
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.*
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.*
import io.github.composefluent.surface.Card
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.components.ComboBox
import ui.components.StyledWindow
import util.*
import java.awt.Desktop
import java.awt.Color
import java.awt.AlphaComposite
import java.awt.datatransfer.DataFlavor
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.io.BufferedReader
import java.io.File
import java.nio.file.Files
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.ImageWriter
import javax.imageio.metadata.IIOMetadataNode
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.min
import kotlin.math.max
import kotlin.math.roundToInt

private enum class AssetToolTab(val title: String) { IMAGE("图片"), TEXT("文本"), AUDIO("音频") }
private enum class ImageToolMode(val label: String) { COMPRESS("压缩/转换"), NINE_GRID("九宫格"), CROP("居中裁切"), GIF_SPLIT("GIF 分解"), GIF_COMPOSE("GIF 合成") }
private enum class ImageExportFormat(val label: String, val ext: String) { JPG("JPG", "jpg"), PNG("PNG", "png") }
internal enum class GifComposeScaleMode(val label: String) {
    FIT_LETTERBOX("适应（留黑边）"),
    FILL_CROP("填充（裁切）"),
    STRETCH("拉伸")
}
internal enum class TimelineExportFormat(val label: String, val ext: String) {
    SRT("SRT", "srt"),
    LRC("LRC", "lrc"),
    VTT("VTT", "vtt"),
    ASS("ASS", "ass"),
    SSA("SSA", "ssa")
}

internal data class TimelineClip(val id: Long, val startMs: Long, val endMs: Long, val text: String)
internal data class ParsedTimeline(
    val clips: List<TimelineClip>,
    val truncated: Boolean,
    val invalidTimingCount: Int
)

private const val MIN_CLIP_MS = 100L
private const val MAX_CLIPS = 8000
private val timelineShiftInputRegex = Regex("-?\\d*")
private val lrcTimestampRegex = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?]")
private val srtTimestampRegex = Regex("""(\d+):([0-5]\d):([0-5]\d)[,.](\d{1,3})""")
private val vttTimestampRegex = Regex("""(?:(\d{2,}):)?([0-5]\d):([0-5]\d)\.(\d{3})""")
private val assTimestampRegex = Regex("""(\d+):([0-5]\d):([0-5]\d)\.(\d{1,2})""")

private suspend inline fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }
}

@OptIn(ExperimentalFluentApi::class, ExperimentalComposeUiApi::class)
@Composable
fun AssetToolsWindow(onCloseRequest: () -> Unit) {
    var outputPath by remember { mutableStateOf(AppPrefs.assetToolsOutputPath) }
    var currentTab by remember { mutableStateOf(AssetToolTab.IMAGE) }
    var logLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var isBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val windowState = rememberWindowState(width = 1200.dp, height = 780.dp, position = WindowPosition(Alignment.Center))

    fun log(message: String) {
        logLines = (logLines + message).takeLast(200)
    }

    StyledWindow(
        title = "素材工具",
        onCloseRequest = onCloseRequest,
        state = windowState,
        onKeyEvent = { event ->
            if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                onCloseRequest(); true
            } else false
        }
    ) {
        Row(
            Modifier.fillMaxSize().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 左侧边栏 (导航与全局设置)
            Card(Modifier.width(220.dp).fillMaxHeight()) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("素材工作库", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("图像、文本与音频统一处理", fontSize = 12.sp, color = FluentTheme.colors.text.text.secondary)
                    }
                    
                    Spacer(Modifier.height(32.dp))
                    
                    AssetToolTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        val bg = if (selected) FluentTheme.colors.fillAccent.default else androidx.compose.ui.graphics.Color.Transparent
                        val contentColor = if (selected) FluentTheme.colors.text.onAccent.primary else FluentTheme.colors.text.text.primary
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(bg)
                                .clickable { currentTab = tab }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val icon = when (tab) {
                                AssetToolTab.IMAGE -> Icons.Regular.Image
                                AssetToolTab.TEXT -> Icons.Regular.DocumentText
                                AssetToolTab.AUDIO -> Icons.Regular.MusicNote1
                            }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = contentColor)
                            Spacer(Modifier.width(12.dp))
                            Text(tab.title, color = contentColor, fontSize = 14.sp, fontWeight = if(selected) FontWeight.SemiBold else FontWeight.Normal)
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    
                    Spacer(Modifier.weight(1f))
                    
                    if (isBusy) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProgressRing(size = 18.dp)
                            Text("处理中...", fontSize = 13.sp, color = FluentTheme.colors.text.text.secondary)
                        }
                    }
                    
                    Box(Modifier.fillMaxWidth().height(1.dp).background(FluentTheme.colors.stroke.surface.default))
                    Spacer(Modifier.height(16.dp))
                    
                    Text("输出目录", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            outputPath,
                            fontSize = 11.sp,
                            color = FluentTheme.colors.text.text.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            iconOnly = true,
                            onClick = { 
                                chooseDirectory(outputPath)?.let { 
                                    outputPath = it.absolutePath
                                    AppPrefs.assetToolsOutputPath = it.absolutePath 
                                } 
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Regular.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                        Button(
                            iconOnly = true,
                            onClick = { openDirectory(File(outputPath)) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Regular.Open, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            // 右侧主工作区
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (currentTab) {
                        AssetToolTab.IMAGE -> ImageToolsTab(outputPath, isBusy, { isBusy = it }, ::log, scope)
                        AssetToolTab.TEXT -> TextToolsTab(outputPath, isBusy, { isBusy = it }, ::log, scope)
                        AssetToolTab.AUDIO -> AudioToolsTab(outputPath, isBusy, { isBusy = it }, ::log)
                    }
                }

                if (logLines.isNotEmpty()) LogPanel(logLines, onClear = { logLines = emptyList() })
            }
        }
    }
}

@Composable
internal fun ToolSectionCard(title: String, modifier: Modifier = Modifier, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                if (subtitle != null) {
                    Text(subtitle, fontSize = 12.sp, color = FluentTheme.colors.text.text.secondary)
                }
            }
            content()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalFluentApi::class)
@Composable
private fun ImageToolsTab(
    outputPath: String,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onLog: (String) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope
) {
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var isDragging by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(ImageToolMode.COMPRESS) }
    var format by remember { mutableStateOf(ImageExportFormat.JPG) }
    var quality by remember { mutableStateOf("82") }
    var cropRatio by remember { mutableStateOf("1:1") }
    var gifFps by remember { mutableStateOf("10") }
    var gifLoopCount by remember { mutableStateOf("0") }
    var gifQuantizeSample by remember { mutableStateOf("10") }
    var gifDitherEnabled by remember { mutableStateOf(false) }
    var gifScaleMode by remember { mutableStateOf(GifComposeScaleMode.FIT_LETTERBOX) }
    val imageExts = setOf("jpg", "jpeg", "png", "bmp", "gif")

    fun runImageTool() {
        if (files.isEmpty()) return
        val selectedFiles = files
        val selectedMode = mode
        val selectedFormat = format
        val selectedQuality = quality.toIntOrNull()?.coerceIn(1, 100) ?: 82
        val selectedRatio = cropRatio
        val selectedGifFps = gifFps.toIntOrNull()?.coerceIn(1, 60) ?: 10
        val selectedGifLoopCount = gifLoopCount.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val selectedGifQuantizeSample = gifQuantizeSample.toIntOrNull()?.coerceIn(1, 30) ?: 10
        val selectedGifDither = gifDitherEnabled
        val selectedGifScaleMode = gifScaleMode
        scope.launch {
            onBusyChange(true)
            runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    val outDir = File(outputPath, "图片工具/${selectedMode.label}").also { it.mkdirs() }
                    var count = 0
                    selectedFiles.forEach { file ->
                        when (selectedMode) {
                            ImageToolMode.COMPRESS -> {
                                val out = uniqueOutputFile(outDir, file.nameWithoutExtension, selectedFormat.ext)
                                writeImage(readImage(file), out, selectedFormat, selectedQuality / 100f)
                                count++
                            }
                            ImageToolMode.NINE_GRID -> {
                                exportNineGrid(file, outDir, selectedFormat, selectedQuality / 100f)
                                count += 9
                            }
                            ImageToolMode.CROP -> {
                                val ratio = parseRatio(selectedRatio)
                                val out = uniqueOutputFile(outDir, file.nameWithoutExtension + "_crop", selectedFormat.ext)
                                writeImage(centerCrop(readImage(file), ratio.first, ratio.second), out, selectedFormat, selectedQuality / 100f)
                                count++
                            }
                            ImageToolMode.GIF_SPLIT -> {
                                count += exportGifFrames(file, outDir, selectedFormat, selectedQuality / 100f)
                            }
                            ImageToolMode.GIF_COMPOSE -> Unit
                        }
                    }
                    if (selectedMode == ImageToolMode.GIF_COMPOSE) {
                        val out = uniqueOutputFile(outDir, "composed_${System.currentTimeMillis()}", "gif")
                        val context = currentCoroutineContext()
                        composeGif(
                            files = selectedFiles,
                            out = out,
                            fps = selectedGifFps,
                            loopCount = selectedGifLoopCount,
                            quantizeSample = selectedGifQuantizeSample,
                            ditherEnabled = selectedGifDither,
                            scaleMode = selectedGifScaleMode,
                            checkCancelled = { context.ensureActive() }
                        )
                        count = 1
                    }
                    outDir to count
                }
            }.onSuccess { (dir, count) ->
                onLog("图片工具完成：输出 $count 个文件 -> ${dir.absolutePath}")
                openDirectory(dir)
            }.onFailure { onLog("图片工具失败：${it.message ?: it::class.simpleName}") }
            onBusyChange(false)
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ToolSectionCard(title = "图片处理", subtitle = "压缩、九宫格、居中裁切、GIF 分解与合成") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                ComboBox(header = "模式", items = ImageToolMode.entries.map { it.label }, selected = mode.ordinal, onSelectionChange = { i, _ -> mode = ImageToolMode.entries[i] })
                ComboBox(header = "格式", items = ImageExportFormat.entries.map { it.label }, selected = format.ordinal, onSelectionChange = { i, _ -> format = ImageExportFormat.entries[i] })
                if (mode in setOf(ImageToolMode.COMPRESS, ImageToolMode.NINE_GRID, ImageToolMode.CROP)) {
                    TextField(value = quality, onValueChange = { if (it.all(Char::isDigit)) quality = it }, header = { Text("质量 1-100", fontSize = 12.sp) }, modifier = Modifier.width(120.dp), singleLine = true)
                }
                if (mode == ImageToolMode.CROP) {
                    TextField(value = cropRatio, onValueChange = { cropRatio = it }, header = { Text("比例", fontSize = 12.sp) }, modifier = Modifier.width(120.dp), singleLine = true)
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { chooseFiles(imageExts, multi = true)?.let { files = (files + it).distinctBy(File::getAbsolutePath) } }, disabled = isBusy) { Text("选择图片") }
                Button(onClick = ::runImageTool, disabled = isBusy || files.isEmpty()) { Text("开始处理") }
            }
            if (mode == ImageToolMode.GIF_COMPOSE) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                    TextField(value = gifFps, onValueChange = { if (it.all(Char::isDigit)) gifFps = it }, header = { Text("帧速率 1-60", fontSize = 12.sp) }, modifier = Modifier.width(120.dp), singleLine = true)
                    TextField(value = gifLoopCount, onValueChange = { if (it.all(Char::isDigit)) gifLoopCount = it }, header = { Text("循环次数（0=无限）", fontSize = 12.sp) }, modifier = Modifier.width(160.dp), singleLine = true)
                    TextField(value = gifQuantizeSample, onValueChange = { if (it.all(Char::isDigit)) gifQuantizeSample = it }, header = { Text("量化质量 1-30", fontSize = 12.sp) }, modifier = Modifier.width(140.dp), singleLine = true)
                    ComboBox(header = "缩放模式", items = GifComposeScaleMode.entries.map { it.label }, selected = gifScaleMode.ordinal, onSelectionChange = { i, _ -> gifScaleMode = GifComposeScaleMode.entries[i] })
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(" ", fontSize = 12.sp)
                        Switcher(checked = gifDitherEnabled, onCheckStateChange = { gifDitherEnabled = it }, textBefore = true, text = "有序抖动")
                    }
                }
            }
        }
        FileDropList(
            files = files,
            isDragging = isDragging,
            onDraggingChange = { isDragging = it },
            onDropFiles = { dropped -> files = (files + collectFiles(dropped, imageExts)).distinctBy(File::getAbsolutePath) },
            onClear = { files = emptyList() },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalFluentApi::class)
@Composable
private fun TextToolsTab(
    outputPath: String,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onLog: (String) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope
) {
    var inputFile by remember { mutableStateOf<File?>(null) }
    var clips by remember { mutableStateOf<List<TimelineClip>>(emptyList()) }
    var format by remember { mutableStateOf(TimelineExportFormat.SRT) }
    var shiftMs by remember { mutableStateOf("0") }
    var normalize by remember { mutableStateOf(true) }
    var skipEmpty by remember { mutableStateOf(false) }

    fun importTimeline(file: File) {
        scope.launch {
            onBusyChange(true)
            runCatchingCancellable { withContext(Dispatchers.IO) { parseTimelineFile(file) } }
                .onSuccess {
                    inputFile = file
                    clips = it.clips
                    val details = buildString {
                        if (it.truncated) append("（已截断）")
                        if (it.invalidTimingCount > 0) append("（已跳过 ${it.invalidTimingCount} 条无效时间）")
                    }
                    onLog("已导入 ${it.clips.size} 条时间轴$details: ${file.name}")
                }
                .onFailure { onLog("导入失败：${it.message ?: it::class.simpleName}") }
            onBusyChange(false)
        }
    }

    fun exportTimeline() {
        val sourceClips = clips
        if (sourceClips.isEmpty()) return
        val selectedFormat = format
        val selectedShift = shiftMs.toIntOrNull() ?: 0
        val doNormalize = normalize
        val doSkipEmpty = skipEmpty
        scope.launch {
            onBusyChange(true)
            runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    val outDir = File(outputPath, "文本工具/时间轴").also { it.mkdirs() }
                    val out = uniqueOutputFile(outDir, inputFile?.nameWithoutExtension ?: "timeline", selectedFormat.ext)
                    val prepared = prepareTimeline(sourceClips, selectedShift, doNormalize, doSkipEmpty)
                    out.writeText(serializeTimeline(prepared, selectedFormat))
                    out
                }
            }.onSuccess {
                onLog("时间轴导出完成：${it.absolutePath}")
                openDirectory(it.parentFile)
            }.onFailure { onLog("导出失败：${it.message ?: it::class.simpleName}") }
            onBusyChange(false)
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ToolSectionCard(title = "时间轴转换", subtitle = "导入字幕或时间轴后可统一调整并导出") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                Button(onClick = { chooseFiles(setOf("srt", "lrc", "vtt", "ass", "ssa"), multi = false)?.firstOrNull()?.let(::importTimeline) }, disabled = isBusy) { Text("导入字幕/时间轴") }
                ComboBox(header = "导出格式", items = TimelineExportFormat.entries.map { it.label }, selected = format.ordinal, onSelectionChange = { i, _ -> format = TimelineExportFormat.entries[i] })
                TextField(value = shiftMs, onValueChange = { if (timelineShiftInputRegex.matches(it)) shiftMs = it }, header = { Text("整体偏移 ms", fontSize = 12.sp) }, modifier = Modifier.width(140.dp), singleLine = true)
                Spacer(Modifier.weight(1f))
                Button(onClick = ::exportTimeline, disabled = isBusy || clips.isEmpty()) { Text("导出") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Switcher(checked = normalize, onCheckStateChange = { normalize = it }, textBefore = true, text = "规整排序")
                Switcher(checked = skipEmpty, onCheckStateChange = { skipEmpty = it }, textBefore = true, text = "跳过空文本")
            }
            Text(inputFile?.absolutePath ?: "未导入文件", fontSize = 12.sp, color = FluentTheme.colors.text.text.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TimelinePreview(clips, modifier = Modifier.weight(1f).fillMaxWidth())
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalFluentApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun FileDropList(
    files: List<File>,
    isDragging: Boolean,
    onDraggingChange: (Boolean) -> Unit,
    onDropFiles: (List<File>) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isDragging) FluentTheme.colors.fillAccent.default else FluentTheme.colors.stroke.card.default
    Card(modifier) {
        Box(
            Modifier.fillMaxSize().border(2.dp, borderColor, RoundedCornerShape(6.dp)).dragAndDropTarget(
                shouldStartDragAndDrop = { true },
                target = remember {
                    object : DragAndDropTarget {
                        override fun onStarted(event: DragAndDropEvent) = onDraggingChange(true)
                        override fun onEnded(event: DragAndDropEvent) = onDraggingChange(false)
                        override fun onDrop(event: DragAndDropEvent): Boolean {
                            onDraggingChange(false)
                            val drop = event.nativeEvent as? java.awt.dnd.DropTargetDropEvent ?: return false
                            drop.acceptDrop(java.awt.dnd.DnDConstants.ACTION_COPY)
                            @Suppress("UNCHECKED_CAST")
                            val dropped = runCatching { drop.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File> }.getOrNull() ?: return false
                            onDropFiles(dropped)
                            return true
                        }
                    }
                }
            )
        ) {
            if (files.isEmpty()) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Regular.ArrowDownload, contentDescription = null, modifier = Modifier.size(32.dp), tint = FluentTheme.colors.text.text.secondary)
                    Text("拖入图片文件或文件夹", color = FluentTheme.colors.text.text.secondary)
                }
            } else {
                Column(Modifier.fillMaxSize().padding(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${files.size} 个文件", fontSize = 12.sp, color = FluentTheme.colors.text.text.secondary)
                        Spacer(Modifier.weight(1f))
                        Button(onClick = onClear, modifier = Modifier.height(26.dp)) { Text("清空", fontSize = 11.sp) }
                    }
                    Spacer(Modifier.height(6.dp))
                    val state = rememberLazyListState()
                    ScrollbarContainer(adapter = rememberScrollbarAdapter(state), modifier = Modifier.fillMaxSize()) {
                        LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxSize()) {
                            items(files) { file ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(FluentTheme.colors.control.secondary).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Regular.Document, contentDescription = null, modifier = Modifier.size(14.dp), tint = FluentTheme.colors.fillAccent.default)
                                    Spacer(Modifier.width(6.dp))
                                    Text(file.name, modifier = Modifier.weight(1f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("%.1f KB".format(file.length() / 1024.0), fontSize = 11.sp, color = FluentTheme.colors.text.text.secondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFluentApi::class)
@Composable
private fun TimelinePreview(clips: List<TimelineClip>, modifier: Modifier = Modifier) {
    Card(modifier) {
        val state = rememberLazyListState()
        ScrollbarContainer(adapter = rememberScrollbarAdapter(state), modifier = Modifier.fillMaxSize()) {
            LazyColumn(state = state, contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (clips.isEmpty()) {
                    item { Text("导入后将在这里预览时间轴", color = FluentTheme.colors.text.text.secondary) }
                } else {
                    items(clips.take(300)) { clip ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(FluentTheme.colors.control.secondary).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${formatShortTime(clip.startMs)} - ${formatShortTime(clip.endMs)}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.width(150.dp))
                            Text(clip.text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFluentApi::class)
@Composable
private fun LogPanel(logLines: List<String>, onClear: () -> Unit) {
    Card(Modifier.fillMaxWidth().height(120.dp)) {
        Column(Modifier.fillMaxSize().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("日志", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Button(onClick = onClear, modifier = Modifier.height(24.dp)) { Text("清空", fontSize = 11.sp) }
            }
            val state = rememberLazyListState()
            LaunchedEffect(logLines.size) { if (logLines.isNotEmpty()) state.animateScrollToItem(logLines.size - 1) }
            ScrollbarContainer(adapter = rememberScrollbarAdapter(state), modifier = Modifier.fillMaxSize()) {
                LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                    items(logLines) { Text(it, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                }
            }
        }
    }
}

private fun chooseDirectory(initialPath: String): File? = SystemFileChooser(initialPath.ifBlank { home }).apply {
    fileSelectionMode = SystemFileChooser.DIRECTORIES_ONLY
}.takeIf { it.showOpenDialog(null) == SystemFileChooser.APPROVE_OPTION }?.selectedFile

internal fun chooseFiles(exts: Set<String>, multi: Boolean): List<File>? = SystemFileChooser(home).apply {
    fileSelectionMode = SystemFileChooser.FILES_ONLY
    isMultiSelectionEnabled = multi
}.takeIf { it.showOpenDialog(null) == SystemFileChooser.APPROVE_OPTION }?.let { chooser ->
    val files = if (multi) chooser.selectedFiles.toList() else listOf(chooser.selectedFile)
    files.filter { it.isFile && it.extension.lowercase() in exts }
}

private fun collectFiles(files: List<File>, exts: Set<String>): List<File> = files.flatMap { file ->
    if (file.isDirectory) file.walkTopDown().filter { it.isFile && it.extension.lowercase() in exts }.toList()
    else listOf(file).filter { it.isFile && it.extension.lowercase() in exts }
}

internal fun openDirectory(dir: File?) {
    val target = dir?.let { if (it.exists()) it else it.parentFile } ?: return
    runCatching { Desktop.getDesktop().open(target) }
}

internal fun uniqueOutputFile(dir: File, baseName: String, extension: String): File {
    dir.mkdirs()
    var candidate = File(dir, "$baseName.$extension")
    var index = 2
    while (candidate.exists()) {
        candidate = File(dir, "$baseName ($index).$extension")
        index++
    }
    return candidate
}

private fun readImage(file: File): BufferedImage = ImageIO.read(file) ?: error("无法读取图片：${file.name}")

private fun writeImage(source: BufferedImage, out: File, format: ImageExportFormat, quality: Float) {
    val image = if (format == ImageExportFormat.JPG && source.type != BufferedImage.TYPE_INT_RGB) {
        BufferedImage(source.width, source.height, BufferedImage.TYPE_INT_RGB).also { rgb ->
            val g = rgb.createGraphics()
            g.color = java.awt.Color.WHITE
            g.fillRect(0, 0, rgb.width, rgb.height)
            g.drawImage(source, 0, 0, null)
            g.dispose()
        }
    } else source
    if (format == ImageExportFormat.JPG) {
        val writer: ImageWriter = ImageIO.getImageWritersByFormatName("jpg").next()
        try {
            ImageIO.createImageOutputStream(out).use { ios ->
                writer.output = ios
                val params = writer.defaultWriteParam
                params.compressionMode = ImageWriteParam.MODE_EXPLICIT
                params.compressionQuality = quality.coerceIn(0.01f, 1f)
                writer.write(null, IIOImage(image, null, null), params)
            }
        } finally {
            writer.dispose()
        }
    } else {
        check(ImageIO.write(image, "png", out)) { "当前环境不支持 PNG 写出" }
    }
}

private fun exportNineGrid(file: File, outDir: File, format: ImageExportFormat, quality: Float) {
    val image = readImage(file)
    val cellW = image.width / 3
    val cellH = image.height / 3
    if (cellW <= 0 || cellH <= 0) error("图片尺寸过小：${file.name}")
    for (y in 0 until 3) {
        for (x in 0 until 3) {
            val w = if (x == 2) image.width - x * cellW else cellW
            val h = if (y == 2) image.height - y * cellH else cellH
            val part = image.getSubimage(x * cellW, y * cellH, w, h)
            val out = uniqueOutputFile(outDir, "${file.nameWithoutExtension}_${y * 3 + x + 1}", format.ext)
            writeImage(part, out, format, quality)
        }
    }
}

private fun exportGifFrames(file: File, outDir: File, format: ImageExportFormat, quality: Float): Int {
    require(file.extension.equals("gif", ignoreCase = true)) { "请选择 GIF 文件" }
    val reader = ImageIO.getImageReadersByFormatName("gif").asSequence().firstOrNull() ?: error("当前环境不支持 GIF 解码")
    ImageIO.createImageInputStream(file).use { input ->
        reader.input = input
        val count = reader.getNumImages(true)
        val canvasSize = readGifCanvasSize(reader)
        val canvas = BufferedImage(canvasSize.first, canvasSize.second, BufferedImage.TYPE_INT_ARGB)
        val graphics = canvas.createGraphics()
        try {
            for (index in 0 until count) {
                val frame = reader.read(index)
                val metadata = reader.getImageMetadata(index)
                val offset = readGifFrameOffset(metadata)
                val disposal = readGifDisposalMethod(metadata)
                val previousCanvas = if (disposal == "restoreToPrevious") deepCopy(canvas) else null
                graphics.drawImage(frame, offset.first, offset.second, null)
                val out = uniqueOutputFile(outDir, "${file.nameWithoutExtension}_%03d".format(index + 1), format.ext)
                writeImage(canvas, out, format, quality)
                when (disposal) {
                    "restoreToBackgroundColor" -> graphics.clearTransparent(offset.first, offset.second, frame.width, frame.height)
                    "restoreToPrevious" -> {
                        graphics.clearTransparent(0, 0, canvas.width, canvas.height)
                        if (previousCanvas != null) graphics.drawImage(previousCanvas, 0, 0, null)
                    }
                }
            }
        } finally {
            graphics.dispose()
            reader.dispose()
        }
        return count
    }
}

private fun Graphics2D.clearTransparent(x: Int, y: Int, width: Int, height: Int) {
    val oldComposite = composite
    try {
        composite = AlphaComposite.Clear
        fillRect(x, y, width, height)
    } finally {
        composite = oldComposite
    }
}

private fun readGifCanvasSize(reader: javax.imageio.ImageReader): Pair<Int, Int> {
    val root = reader.streamMetadata?.getAsTree("javax_imageio_gif_stream_1.0") as? IIOMetadataNode
    val descriptor = root?.childElements()
        ?.firstOrNull { it.nodeName == "LogicalScreenDescriptor" }
    val width = descriptor?.getAttribute("logicalScreenWidth")?.toIntOrNull()?.takeIf { it > 0 } ?: reader.getWidth(0)
    val height = descriptor?.getAttribute("logicalScreenHeight")?.toIntOrNull()?.takeIf { it > 0 } ?: reader.getHeight(0)
    return width to height
}

private fun readGifFrameOffset(metadata: javax.imageio.metadata.IIOMetadata): Pair<Int, Int> {
    val root = metadata.getAsTree("javax_imageio_gif_image_1.0") as? IIOMetadataNode
    val descriptor = root?.childElements()
        ?.firstOrNull { it.nodeName == "ImageDescriptor" }
    val left = descriptor?.getAttribute("imageLeftPosition")?.toIntOrNull() ?: 0
    val top = descriptor?.getAttribute("imageTopPosition")?.toIntOrNull() ?: 0
    return left to top
}

private fun readGifDisposalMethod(metadata: javax.imageio.metadata.IIOMetadata): String {
    val root = metadata.getAsTree("javax_imageio_gif_image_1.0") as? IIOMetadataNode
    return root?.childElements()
        ?.firstOrNull { it.nodeName == "GraphicControlExtension" }
        ?.getAttribute("disposalMethod")
        .orEmpty()
}

private fun IIOMetadataNode.childElements(): List<IIOMetadataNode> =
    (0 until childNodes.length).mapNotNull { index -> childNodes.item(index) as? IIOMetadataNode }

private fun deepCopy(source: BufferedImage): BufferedImage =
    BufferedImage(source.width, source.height, BufferedImage.TYPE_INT_ARGB).also { copy ->
        val g = copy.createGraphics()
        try {
            g.drawImage(source, 0, 0, null)
        } finally {
            g.dispose()
        }
    }

internal fun composeGif(
    files: List<File>,
    out: File,
    fps: Int,
    loopCount: Int = 0,
    quantizeSample: Int = 10,
    ditherEnabled: Boolean = false,
    scaleMode: GifComposeScaleMode = GifComposeScaleMode.FIT_LETTERBOX,
    checkCancelled: () -> Unit
) {
    val frameFiles = files.filter { it.extension.lowercase() in setOf("jpg", "jpeg", "png", "bmp") }
        .sortedBy { it.name.lowercase() }
    require(frameFiles.isNotEmpty()) { "请选择用于合成 GIF 的静态图片" }
    checkCancelled()

    val target = out.toPath().toAbsolutePath()
    val staged = Files.createTempFile(target.parent, ".gif-compose-", ".tmp")
    try {
        AnimatedGifEncoder(checkCancelled).use { encoder ->
            encoder.setDelay(1000 / fps.coerceIn(1, 60))
            encoder.setRepeat(loopCount.coerceAtLeast(0))
            encoder.setQuality(quantizeSample.coerceIn(1, 30))
            var width = 0
            var height = 0
            frameFiles.forEachIndexed { index, file ->
                checkCancelled()
                val image = readImage(file)
                checkCancelled()
                if (index == 0) {
                    width = image.width
                    height = image.height
                    encoder.setSize(width, height)
                    check(encoder.start(staged.toString())) { "GIF 编码器启动失败" }
                }

                val normalized = normalizeGifFrame(image, width, height, scaleMode)
                val prepared = if (ditherEnabled) applyOrderedDither(normalized, checkCancelled) else normalized
                val pixels = IntArray(width * height)
                prepared.getRGB(0, 0, width, height, pixels, 0, width)
                check(encoder.addFrame(pixels, width, height)) { "GIF 第 ${index + 1} 帧写入失败：${file.name}" }
            }
            checkCancelled()
            check(encoder.finish()) { "GIF 结束写入失败" }
        }

        checkCancelled()
        // The staging file is a complete GIF. Keep the no-replace policy if the name was taken meanwhile.
        Files.move(staged, target)
    } finally {
        Files.deleteIfExists(staged)
    }
}

private fun normalizeGifFrame(source: BufferedImage, targetWidth: Int, targetHeight: Int, mode: GifComposeScaleMode): BufferedImage {
    if (source.width == targetWidth && source.height == targetHeight) return source
    return when (mode) {
        GifComposeScaleMode.STRETCH -> scaleBufferedImage(source, targetWidth, targetHeight)
        GifComposeScaleMode.FIT_LETTERBOX -> {
            val scale = min(targetWidth.toFloat() / source.width.toFloat(), targetHeight.toFloat() / source.height.toFloat())
            val drawW = max(1, (source.width * scale).roundToInt())
            val drawH = max(1, (source.height * scale).roundToInt())
            val scaled = scaleBufferedImage(source, drawW, drawH)
            BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB).also { out ->
                val g = out.createGraphics()
                try {
                    g.color = Color.BLACK
                    g.fillRect(0, 0, targetWidth, targetHeight)
                    val left = ((targetWidth - drawW) / 2f).roundToInt()
                    val top = ((targetHeight - drawH) / 2f).roundToInt()
                    g.drawImage(scaled, left, top, null)
                } finally {
                    g.dispose()
                }
            }
        }
        GifComposeScaleMode.FILL_CROP -> {
            val scale = max(targetWidth.toFloat() / source.width.toFloat(), targetHeight.toFloat() / source.height.toFloat())
            val drawW = max(1, (source.width * scale).roundToInt())
            val drawH = max(1, (source.height * scale).roundToInt())
            val scaled = scaleBufferedImage(source, drawW, drawH)
            val x = ((drawW - targetWidth) / 2).coerceAtLeast(0)
            val y = ((drawH - targetHeight) / 2).coerceAtLeast(0)
            BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB).also { out ->
                val g = out.createGraphics()
                try {
                    g.drawImage(scaled, 0, 0, targetWidth, targetHeight, x, y, x + targetWidth, y + targetHeight, null)
                } finally {
                    g.dispose()
                }
            }
        }
    }
}

private fun applyOrderedDither(source: BufferedImage, checkCancelled: () -> Unit): BufferedImage {
    val width = source.width
    val height = source.height
    val out = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val matrix = arrayOf(
        intArrayOf(0, 8, 2, 10),
        intArrayOf(12, 4, 14, 6),
        intArrayOf(3, 11, 1, 9),
        intArrayOf(15, 7, 13, 5)
    )
    for (y in 0 until height) {
        checkCancelled()
        for (x in 0 until width) {
            val color = source.getRGB(x, y)
            val threshold = matrix[y and 3][x and 3] - 8
            val alpha = color ushr 24 and 0xff
            val red = (((color ushr 16) and 0xff) + threshold * 2).coerceIn(0, 255)
            val green = (((color ushr 8) and 0xff) + threshold * 2).coerceIn(0, 255)
            val blue = ((color and 0xff) + threshold * 2).coerceIn(0, 255)
            out.setRGB(x, y, (alpha shl 24) or (red shl 16) or (green shl 8) or blue)
        }
    }
    return out
}

private fun scaleBufferedImage(source: BufferedImage, targetWidth: Int, targetHeight: Int): BufferedImage {
    if (source.width == targetWidth && source.height == targetHeight) return source
    val out = BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB)
    val g = out.createGraphics()
    try {
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(source, 0, 0, targetWidth, targetHeight, null)
    } finally {
        g.dispose()
    }
    return out
}

private fun BufferedImage.toArgb(): BufferedImage {
    if (type == BufferedImage.TYPE_INT_ARGB) return this
    return BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { out ->
        val g = out.createGraphics()
        g.drawImage(this, 0, 0, null)
        g.dispose()
    }
}

private fun centerCrop(image: BufferedImage, ratioW: Int, ratioH: Int): BufferedImage {
    val targetRatio = ratioW.toDouble() / ratioH
    val currentRatio = image.width.toDouble() / image.height
    val cropW: Int
    val cropH: Int
    if (currentRatio > targetRatio) {
        cropH = image.height
        cropW = (cropH * targetRatio).roundToInt().coerceAtLeast(1)
    } else {
        cropW = image.width
        cropH = (cropW / targetRatio).roundToInt().coerceAtLeast(1)
    }
    val x = (image.width - cropW) / 2
    val y = (image.height - cropH) / 2
    return image.getSubimage(x, y, cropW, cropH)
}

private fun parseRatio(value: String): Pair<Int, Int> {
    val parts = value.split(':', '/', 'x', 'X').mapNotNull { it.trim().toIntOrNull() }
    return if (parts.size >= 2 && parts[0] > 0 && parts[1] > 0) parts[0] to parts[1] else 1 to 1
}

internal fun parseTimelineFile(file: File): ParsedTimeline = file.bufferedReader().use { reader ->
    reader.mark(1)
    if (reader.read() != '\uFEFF'.code) reader.reset()
    when (file.extension.lowercase()) {
        "vtt" -> parseCueStream(reader, webVtt = true)
        "lrc" -> parseLrcStream(reader)
        "ass", "ssa" -> parseAssStream(reader)
        else -> parseCueStream(reader, webVtt = false)
    }
}

private fun parseCueStream(reader: BufferedReader, webVtt: Boolean): ParsedTimeline {
    val timestampRegex = if (webVtt) vttTimestampRegex else srtTimestampRegex
    val clips = mutableListOf<TimelineClip>()
    var truncated = false
    var invalidTimingCount = 0
    val block = mutableListOf<String>()
    fun flush() {
        if (webVtt && block.firstOrNull()?.takeWhile { !it.isWhitespace() } == "NOTE") return
        val timeIndex = block.indexOfFirst { "-->" in it }
        if (timeIndex < 0) return

        val timing = block[timeIndex]
        val start = parseTimelineTimestamp(timing.substringBefore("-->").trim(), timestampRegex)
        val endToken = timing.substringAfter("-->").trimStart().takeWhile { !it.isWhitespace() }
        val end = parseTimelineTimestamp(endToken, timestampRegex)
        if (start == null || end == null || end <= start) {
            invalidTimingCount++
            return
        }
        if (clips.size == MAX_CLIPS) {
            truncated = true
            return
        }
        val text = block.drop(timeIndex + 1).joinToString("\n").trim()
        clips += TimelineClip(clips.size + 1L, start, end, text)
    }
    for (line in reader.lineSequence()) {
        if (line.isBlank()) {
            flush()
            block.clear()
            if (truncated) break
        } else {
            block += line
        }
    }
    if (!truncated) flush()
    return ParsedTimeline(clips, truncated, invalidTimingCount)
}

private fun parseLrcStream(reader: BufferedReader): ParsedTimeline {
    val entries = mutableListOf<Pair<Long, String>>()
    var truncated = false
    var invalidTimingCount = 0
    for (line in reader.lineSequence()) {
        if (entries.size >= MAX_CLIPS) {
            truncated = true
            break
        }
        val text = line.substringAfterLast(']').trim()
        for (match in lrcTimestampRegex.findAll(line)) {
            val (minutes, seconds, fraction) = match.destructured
            val second = seconds.toLong()
            if (second >= 60) {
                invalidTimingCount++
                continue
            }
            val timestamp = (minutes.toLong() * 60 + second) * 1000 + fraction.padEnd(3, '0').toLong()
            entries += timestamp to text
        }
    }
    val sorted = entries.sortedBy { it.first }.take(MAX_CLIPS)
    val clips = sorted.mapIndexed { index, entry ->
        val end = sorted.getOrNull(index + 1)?.first ?: (entry.first + 2000)
        TimelineClip(1L + index, entry.first, max(entry.first + MIN_CLIP_MS, end), entry.second)
    }
    return ParsedTimeline(clips, truncated || entries.size > MAX_CLIPS, invalidTimingCount)
}

private fun parseAssStream(reader: BufferedReader): ParsedTimeline {
    val clips = mutableListOf<TimelineClip>()
    var truncated = false
    var invalidTimingCount = 0
    for (line in reader.lineSequence()) {
        if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
        val fields = line.substringAfter(':').trim().split(',', limit = 10)
        if (fields.size < 10) {
            invalidTimingCount++
            continue
        }
        val start = parseTimelineTimestamp(fields[1].trim(), assTimestampRegex)
        val end = parseTimelineTimestamp(fields[2].trim(), assTimestampRegex)
        if (start == null || end == null || end <= start) {
            invalidTimingCount++
            continue
        }
        if (clips.size == MAX_CLIPS) {
            truncated = true
            break
        }
        val text = fields[9].replace("\\N", "\n")
        clips += TimelineClip(clips.size + 1L, start, end, text)
    }
    return ParsedTimeline(clips, truncated, invalidTimingCount)
}

private fun prepareTimeline(source: List<TimelineClip>, shiftMs: Int, normalize: Boolean, skipEmpty: Boolean): List<TimelineClip> {
    var clips = if (skipEmpty) source.filter { it.text.isNotBlank() } else source
    if (clips.isEmpty()) error("没有可导出的片段")
    clips = clips.sortedBy { it.startMs }
    if (normalize) {
        var cursor = 0L
        clips = clips.map { clip ->
            val start = max(cursor, max(0L, clip.startMs))
            val end = max(Math.addExact(start, MIN_CLIP_MS), clip.endMs)
            cursor = end
            clip.copy(startMs = start, endMs = end)
        }
    }
    val shift = shiftMs.toLong()
    return clips.map {
        val start = max(0L, Math.addExact(it.startMs, shift))
        val end = max(Math.addExact(start, MIN_CLIP_MS), Math.addExact(it.endMs, shift))
        it.copy(startMs = start, endMs = end)
    }
}

internal fun serializeTimeline(clips: List<TimelineClip>, format: TimelineExportFormat): String = buildString {
    when (format) {
        TimelineExportFormat.SRT -> clips.forEachIndexed { index, clip ->
            appendLine(index + 1)
            appendLine("${formatSrt(clip.startMs)} --> ${formatSrt(clip.endMs)}")
            appendLine(clip.text)
            appendLine()
        }
        TimelineExportFormat.LRC -> clips.forEach { clip ->
            val text = clip.text.replace('\n', ' ')
            appendLine("[${lrcTime(clip.startMs)}]$text")
        }
        TimelineExportFormat.VTT -> {
            appendLine("WEBVTT")
            appendLine()
            clips.forEach { clip ->
                appendLine("${formatVttTime(clip.startMs)} --> ${formatVttTime(clip.endMs)}")
                appendLine(clip.text)
                appendLine()
            }
        }
        TimelineExportFormat.ASS, TimelineExportFormat.SSA -> {
            val legacy = format == TimelineExportFormat.SSA
            val scriptType = if (legacy) "v4.00" else "v4.00+"
            val firstColumn = if (legacy) "Marked" else "Layer"
            appendLine("[Script Info]")
            appendLine("ScriptType: $scriptType")
            appendLine("[Events]")
            appendLine(
                "Format: $firstColumn, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text"
            )

            val dialogueStart = if (legacy) "Dialogue: Marked=0," else "Dialogue: 0,"
            clips.forEach { clip ->
                append(dialogueStart)
                append(formatAssTime(clip.startMs))
                append(',')
                append(formatAssTime(clip.endMs))
                append(",Default,,0,0,0,,")
                appendLine(clip.text.replace('\n', ' '))
            }
        }
    }
}

private fun parseTimelineTimestamp(value: String, timestampRegex: Regex): Long? {
    val (hourText, minutes, seconds, fraction) = timestampRegex.matchEntire(value)?.destructured ?: return null
    val hours = hourText.ifEmpty { "0" }.toLongOrNull() ?: return null
    val minuteMs = minutes.toLong() * 60_000
    val secondMs = seconds.toLong() * 1_000
    val fractionMs = fraction.padEnd(3, '0').toLong()
    val partialMs = minuteMs + secondMs + fractionMs
    if (hours > (Long.MAX_VALUE - partialMs) / 3_600_000) return null
    return hours * 3_600_000 + partialMs
}

private fun formatSrt(ms: Long): String = "%02d:%02d:%02d,%03d".format(
    ms / 3_600_000,
    (ms / 60_000) % 60,
    (ms / 1000) % 60,
    ms % 1000
)

private fun formatVttTime(ms: Long): String = formatSrt(ms).replace(',', '.')
private fun lrcTime(ms: Long): String = "%02d:%02d.%02d".format(ms / 60_000, (ms / 1000) % 60, (ms % 1000) / 10)
private fun formatAssTime(ms: Long): String = "%d:%02d:%02d.%02d".format(
    ms / 3_600_000,
    (ms / 60_000) % 60,
    (ms / 1000) % 60,
    (ms % 1000) / 10
)

private fun formatShortTime(ms: Long): String = "%02d:%02d.%03d".format((ms / 60_000) % 60, (ms / 1000) % 60, ms % 1000)
internal fun formatDuration(ms: Long): String = "%02d:%02d.%03d".format(ms / 60_000, (ms / 1000) % 60, ms % 1000)
