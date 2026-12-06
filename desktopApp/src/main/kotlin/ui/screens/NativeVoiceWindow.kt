package ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import data.NativeVoiceHit
import data.NativeVoiceLine
import data.NativeVoiceRepository
import data.NativeVoiceSearchResult
import data.NativeVoiceSection
import data.WikiEngine
import data.locateNativeVoiceHit
import data.nativeVoiceSubtitles
import data.sanitizeFileName
import io.github.composefluent.ExperimentalFluentApi
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.*
import io.github.composefluent.surface.Card
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.components.AudioPlayButton
import ui.components.AudioPreviewState
import ui.components.AudioPreviewStatus
import ui.components.ComboBox
import ui.components.StyledWindow
import ui.components.rememberAudioPreviewOwner
import util.jChoose
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.cancellation.CancellationException

@OptIn(ExperimentalFluentApi::class)
@Composable
internal fun NativeVoiceWindow(onCloseRequest: () -> Unit) {
    val repository = remember {
        val parent = System.getenv("LOCALAPPDATA") ?: System.getenv("APPDATA") ?: System.getProperty("user.home")
        NativeVoiceRepository.usingSiteCache(File(parent, "CalabiYauVoice/voice-cache"), WikiEngine::readPublicWiki)
    }
    val scope = rememberCoroutineScope()
    var searchMode by remember { mutableStateOf(false) }
    var character by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<NativeVoiceHit?>(null) }
    var query by remember { mutableStateOf("") }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var searchResult by remember { mutableStateOf<NativeVoiceSearchResult?>(null) }
    var searchMessage by remember { mutableStateOf<String?>(null) }
    val previewOwner = rememberAudioPreviewOwner()
    val preview by previewOwner.state.collectAsState()

    fun stopPreview() {
        previewOwner.clear()
    }

    fun togglePreview(fileName: String) {
        previewOwner.toggle(fileName, fileName) { repository.audioUrl(fileName) }
    }

    fun cancelSearch() {
        val request = searchJob
        searchJob = null
        if (request != null) {
            request.cancel()
            searchMessage = "搜索已取消。"
        }
    }

    fun changeMode(search: Boolean) {
        if (searchMode == search) return
        cancelSearch()
        stopPreview()
        searchMode = search
    }

    fun startSearch() {
        val term = query.trim()
        if (term.isEmpty() || searchJob != null) return
        stopPreview()
        searchResult = null
        searchMessage = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val request = currentCoroutineContext()[Job]
            try {
                val result = repository.search(term) { progress ->
                    scope.launch {
                        if (searchJob === request && request?.isActive == true) searchResult = progress
                    }
                }
                ensureActive()
                if (searchJob === request) searchResult = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (searchJob === request && request?.isActive == true) {
                    searchMessage = "搜索失败：${e.message ?: "请稍后重试"}"
                }
            } finally {
                if (searchJob === request) searchJob = null
            }
        }
        searchJob = job
        job.start()
    }

    fun close() {
        cancelSearch()
        previewOwner.close()
        onCloseRequest()
    }

    DisposableEffect(Unit) {
        onDispose {
            searchJob?.cancel()
        }
    }

    StyledWindow(
        title = "角色台词",
        onCloseRequest = ::close,
        state = rememberWindowState(width = 900.dp, height = 720.dp, position = WindowPosition(Alignment.Center)),
        onKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                close()
                true
            } else false
        }
    ) { modifier ->
        Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectorBar {
                SelectorBarItem(selected = !searchMode, onSelectedChange = { changeMode(false) }, text = { Text("按角色") })
                SelectorBarItem(selected = searchMode, onSelectedChange = { changeMode(true) }, text = { Text("全文搜索") })
            }
            AudioPreviewStatus(preview, ::stopPreview)
            Card(Modifier.weight(1f).fillMaxWidth()) {
                if (searchMode) {
                    VoiceSearchContent(
                        query = query,
                        onQueryChange = { value ->
                            if (query != value) {
                                cancelSearch()
                                stopPreview()
                                query = value
                                searchResult = null
                                searchMessage = null
                            }
                        },
                        result = searchResult,
                        message = searchMessage,
                        loading = searchJob != null,
                        onSearch = ::startSearch,
                        onCancel = ::cancelSearch,
                        onLocate = {
                            character = it.character
                            target = it
                            changeMode(false)
                        },
                        preview = preview,
                        onPlay = ::togglePreview
                    )
                } else {
                    VoiceBrowseContent(
                        repository = repository,
                        character = character,
                        target = target,
                        onSelectCharacter = {
                            if (it != character) stopPreview()
                            character = it
                            target = null
                        },
                        preview = preview,
                        onStop = ::stopPreview,
                        onPlay = ::togglePreview
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFluentApi::class, ExperimentalLayoutApi::class)
@Composable
private fun VoiceBrowseContent(
    repository: NativeVoiceRepository,
    character: String?,
    target: NativeVoiceHit?,
    onSelectCharacter: (String) -> Unit,
    preview: AudioPreviewState,
    onStop: () -> Unit,
    onPlay: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var characters by remember { mutableStateOf<List<String>>(emptyList()) }
    var catalogRefresh by remember { mutableIntStateOf(0) }
    var catalogLoading by remember { mutableStateOf(true) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var sections by remember(character) { mutableStateOf<List<NativeVoiceSection>>(emptyList()) }
    var pageRefresh by remember(character) { mutableIntStateOf(0) }
    var pageLoading by remember(character) { mutableStateOf(character != null) }
    var pageError by remember(character) { mutableStateOf<String?>(null) }
    var exportingCharacter by remember { mutableStateOf<String?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(catalogRefresh) {
        catalogLoading = true
        catalogError = null
        try {
            val result = repository.catalog(forceRefresh = catalogRefresh > 0)
            ensureActive()
            characters = result.distinct()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ensureActive()
            catalogError = e.message ?: "请稍后重试"
        } finally {
            catalogLoading = false
        }
    }

    LaunchedEffect(character, pageRefresh) {
        val name = character ?: return@LaunchedEffect
        pageLoading = true
        pageError = null
        try {
            val result = repository.sections(name, forceRefresh = pageRefresh > 0)
            ensureActive()
            sections = result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ensureActive()
            pageError = e.message ?: "请稍后重试"
        } finally {
            pageLoading = false
        }
    }

    val options = if (character != null && character !in characters) characters + character else characters
    val hasLines = remember(sections) { sections.any { it.lines.isNotEmpty() } }
    val hasSubtitles = remember(sections) {
        sections.any { section ->
            section.lines.any { line -> line.cnText.isNotBlank() || line.jpText.isNotBlank() || line.enText.isNotBlank() }
        }
    }

    fun refreshPage() {
        if (character == null || pageLoading) return
        pageLoading = true
        onStop()
        pageRefresh++
    }

    fun exportSubtitles() {
        val name = character ?: return
        if (pageLoading || !hasSubtitles || exportingCharacter != null) return
        val currentSections = sections
        exportingCharacter = name
        scope.launch {
            try {
                var chosenDirectory: File? = null
                jChoose { chosenDirectory = it }
                val directory = chosenDirectory ?: return@launch
                exportMessage = null
                val file = exportVoiceSubtitles(directory, name, currentSections)
                exportMessage = "已导出「$name」的台词 TXT：${file.absolutePath}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                exportMessage = "「$name」的台词导出失败：${e.message ?: "请检查保存目录"}"
            } finally {
                exportingCharacter = null
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ComboBox(
                placeholder = "选择角色",
                items = options,
                selected = character?.let { options.indexOf(it) },
                disabled = catalogLoading || options.isEmpty(),
                onSelectionChange = { _, name -> onSelectCharacter(name) }
            )
            Button(onClick = { catalogRefresh++ }, disabled = catalogLoading) { Text("刷新目录") }
            Button(onClick = ::refreshPage, disabled = character == null || pageLoading) { Text("刷新台词") }
            Button(onClick = ::exportSubtitles, disabled = !hasSubtitles || pageLoading || exportingCharacter != null) {
                Text("导出 TXT")
            }
        }
        catalogError?.let { VoiceMessage("角色目录加载失败：$it") }
        pageError?.let {
            VoiceMessage(if (hasLines) "台词刷新失败，正在显示上次内容：$it" else "台词加载失败：$it")
        }
        val exportingName = exportingCharacter
        if (exportingName != null) VoiceMessage("正在导出「$exportingName」的台词…", loading = true)
        else exportMessage?.let { VoiceMessage(it) }

        if (pageLoading) VoiceMessage("正在加载 $character 的台词…", loading = true)
        when {
            hasLines -> key(character) {
                VoiceSections(
                    sections,
                    target?.takeIf { it.character == character },
                    preview,
                    previewEnabled = !pageLoading,
                    onPlay = { if (!pageLoading) onPlay(it) }
                )
            }
            pageLoading -> Unit
            catalogLoading && character == null -> VoiceMessage("正在加载角色目录…", loading = true)
            character == null && catalogError == null -> {
                VoiceMessage(if (options.isEmpty()) "目录中没有角色。" else "选择角色后，可试听台词或仅导出字幕 TXT。")
            }
            character != null && pageError == null -> VoiceMessage("没有找到该角色的台词。")
        }
    }
}

@Composable
private fun VoiceSections(
    sections: List<NativeVoiceSection>,
    target: NativeVoiceHit?,
    preview: AudioPreviewState,
    previewEnabled: Boolean,
    onPlay: (String) -> Unit
) {
    val listState = rememberLazyListState()
    val targetIndex = remember(sections, target) { target?.let { findVoiceLineIndex(sections, it) } }
    var didScrollToHit by remember(target) { mutableStateOf(false) }
    LaunchedEffect(target, targetIndex) {
        if (!didScrollToHit && targetIndex != null) {
            listState.scrollToItem(targetIndex)
            didScrollToHit = true
        }
    }
    if (target != null && targetIndex == null) VoiceMessage("这条匹配已不在当前台词章节中。")

    ScrollbarContainer(adapter = rememberScrollbarAdapter(scrollState = listState), modifier = Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            var sectionStart = 0
            sections.forEach { section ->
                item {
                    Text(section.title.ifBlank { "未分组" }, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.padding(top = 8.dp))
                }
                val firstLineIndex = sectionStart + 1
                items(section.lines.size) { index ->
                    VoiceLineContent(
                        section.lines[index], preview, onPlay,
                        highlighted = firstLineIndex + index == targetIndex,
                        previewEnabled = previewEnabled
                    )
                }
                sectionStart += section.lines.size + 1
            }
        }
    }
}

internal fun findVoiceLineIndex(sections: List<NativeVoiceSection>, target: NativeVoiceHit): Int? {
    val (chapter, line) = locateNativeVoiceHit(sections, target) ?: return null
    return sections.take(chapter).sumOf { it.lines.size + 1 } + 1 + line
}

@Composable
private fun VoiceSearchContent(
    query: String,
    onQueryChange: (String) -> Unit,
    result: NativeVoiceSearchResult?,
    message: String?,
    loading: Boolean,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
    onLocate: (NativeVoiceHit) -> Unit,
    preview: AudioPreviewState,
    onPlay: (String) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f).onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp && event.key == Key.Enter) {
                        onSearch()
                        true
                    } else false
                },
                placeholder = { Text("输入台词关键词") },
                singleLine = true
            )
            if (loading) Button(onClick = onCancel) { Text("取消搜索") }
            else Button(onClick = onSearch, disabled = query.isBlank()) { Text("搜索") }
        }
        if (result != null) {
            VoiceMessage("已查询 ${result.scanned} / ${result.total} 个角色 · ${result.hits.size} 条匹配", loading)
        } else if (loading) {
            VoiceMessage("正在搜索台词…", loading = true)
        }
        result?.message?.let { VoiceMessage(it) }
        message?.let { VoiceMessage(it) }
        when {
            result == null && !loading && message == null -> VoiceMessage("输入关键词查找台词，点击「定位台词」可跳到对应章节。")
            result != null && !loading && result.hits.isEmpty() && result.message == null && message == null -> {
                VoiceMessage("已查询角色中没有匹配台词。")
            }
        }

        val listState = rememberLazyListState()
        LaunchedEffect(query) { listState.scrollToItem(0) }
        ScrollbarContainer(adapter = rememberScrollbarAdapter(scrollState = listState), modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(result?.hits.orEmpty()) { hit ->
                    Column(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${hit.character} · ${hit.sectionTitle.ifBlank { "未分组" }}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Button(onClick = { onLocate(hit) }) { Text("定位台词") }
                        }
                        VoiceLineContent(hit.line, preview, onPlay)
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceLineContent(
    line: NativeVoiceLine,
    preview: AudioPreviewState,
    onPlay: (String) -> Unit,
    highlighted: Boolean = false,
    previewEnabled: Boolean = true
) {
    Column(
        Modifier.fillMaxWidth()
            .background(if (highlighted) FluentTheme.colors.control.secondary else Color.Transparent)
            .padding(vertical = 6.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (line.category.isNotBlank()) Text(line.category, fontWeight = FontWeight.Medium)
        VoiceLanguageLine("中文", line.cnText, line.cnAudio, preview, previewEnabled, onPlay)
        VoiceLanguageLine("日语", line.jpText, line.jpAudio, preview, previewEnabled, onPlay)
        VoiceLanguageLine("英语", line.enText, line.enAudio, preview, previewEnabled, onPlay)
    }
}

@Composable
private fun VoiceLanguageLine(
    language: String,
    text: String,
    fileName: String,
    preview: AudioPreviewState,
    previewEnabled: Boolean,
    onPlay: (String) -> Unit
) {
    if (text.isBlank() && fileName.isBlank()) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(language, color = FluentTheme.colors.text.text.secondary, fontSize = 12.sp)
        Text(text.ifBlank { "（无字幕）" }, Modifier.weight(1f))
        if (fileName.isNotBlank()) {
            val active = preview.key == fileName
            AudioPlayButton(
                isActive = active,
                isLoading = active && preview.isLoading,
                onClick = { onPlay(fileName) },
                enabled = previewEnabled
            )
        }
    }
}

@Composable
private fun VoiceMessage(message: String, loading: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (loading) ProgressRing(size = 16.dp)
        Text(message, color = FluentTheme.colors.text.text.secondary)
    }
}

internal suspend fun exportVoiceSubtitles(dir: File, character: String, sections: List<NativeVoiceSection>): File =
    withContext(Dispatchers.IO) {
        val output = uniqueOutputFile(dir, sanitizeFileName("$character-台词"), "txt")
        val temp = Files.createTempFile(dir.toPath(), "voice-subtitles-", ".tmp")
        try {
            Files.writeString(temp, nativeVoiceSubtitles(character, sections))
            ensureActive()
            Files.move(temp, output.toPath())
            output
        } finally {
            Files.deleteIfExists(temp)
        }
    }
