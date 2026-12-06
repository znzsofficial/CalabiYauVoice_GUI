package com.nekolaska.calabiyau.feature.download

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SelectionOptionRow
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.feature.tools.publishToolOutput
import com.nekolaska.calabiyau.feature.tools.toolTaskJob
import com.nekolaska.calabiyau.feature.wiki.game.endReadingBlock
import data.NativeVoiceHitKey
import data.NativeVoiceLine
import data.NativeVoiceRepository
import data.NativeVoiceSection
import data.locateNativeVoiceHit
import data.nativeVoiceSubtitles
import data.sanitizeFileName
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class NativeVoiceRow(val sectionTitle: String, val line: NativeVoiceLine? = null)

internal fun nativeVoiceRows(sections: List<NativeVoiceSection>): List<NativeVoiceRow> = buildList {
    for (section in sections) {
        add(NativeVoiceRow(section.title))
        for (line in section.lines) add(NativeVoiceRow(section.title, line))
    }
}

internal fun findNativeVoiceHit(sections: List<NativeVoiceSection>, key: NativeVoiceHitKey): Int {
    val (chapter, line) = locateNativeVoiceHit(sections, key) ?: return -1
    return sections.take(chapter).sumOf { it.lines.size + 1 } + 1 + line
}

private class VoicePlayback(val fileName: String) {
    var url by mutableStateOf<String?>(null)

    fun isActive(owner: Any) = url?.let { AudioPlayerManager.ownsSource(owner, it) } ?: true
}
private data class VoiceTrack(val language: String, val audio: String, val text: String)

@Composable
internal fun NativeVoiceDetail(
    character: String,
    hitKey: NativeVoiceHitKey?,
    repository: NativeVoiceRepository,
    isActive: () -> Boolean,
    onBack: () -> Unit
) {
    val pageIsActive by rememberUpdatedState(isActive)
    val visible = pageIsActive()
    val detail = rememberNativeVoiceLoadState(initial = emptyList<NativeVoiceSection>(), isVisible = { pageIsActive() }) { force ->
        repository.sections(character, force)
    }
    val sections = detail.data
    val rows = remember(sections) { nativeVoiceRows(sections) }
    val hitRow = remember(sections, hitKey) { hitKey?.let { findNativeVoiceHit(sections, it) } ?: -1 }
    val chapters = remember(rows) { rows.withIndex().filter { it.value.line == null } }
    val listState = rememberLazyListState()
    var didScrollToHit by rememberSaveable(hitKey) { mutableStateOf(false) }
    var endChapterTarget by rememberSaveable { mutableIntStateOf(-1) }
    val loading = detail.isLoading
    val actionsEnabled = visible && !loading
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val player = AudioPlayerManager
    val playbackOwner = remember { Any() }
    var playback by remember { mutableStateOf<VoicePlayback?>(null) }
    var playbackJob by remember { mutableStateOf<Job?>(null) }
    val activeFile = playback?.takeIf { visible && it.isActive(playbackOwner) }?.fileName
    var showChapters by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    val hasSubtitles = remember(sections) {
        sections.any { section -> section.lines.any { it.cnText.isNotBlank() || it.jpText.isNotBlank() || it.enText.isNotBlank() } }
    }

    fun stopPlayback() {
        playback = null
        playbackJob?.cancel()
        playbackJob = null
        player.stopOwned(playbackOwner)
    }

    val close = {
        if (pageIsActive()) {
            stopPlayback()
            onBack()
        }
    }
    BackHandler(enabled = visible, onBack = close)
    LifecycleResumeEffect(playbackOwner) {
        onPauseOrDispose { stopPlayback() }
    }
    LaunchedEffect(visible) {
        if (!visible) {
            stopPlayback()
            showChapters = false
            snackbar.currentSnackbarData?.dismiss()
        }
    }

    LaunchedEffect(visible, hitKey, hitRow) {
        if (visible && !didScrollToHit && hitRow >= 0) {
            // The fixed status item precedes the chapter headings and lines.
            listState.scrollToItem(hitRow + 1)
            if (pageIsActive()) didScrollToHit = true
        }
    }
    LaunchedEffect(visible, listState, endChapterTarget) {
        if (visible && endChapterTarget >= 0) {
            snapshotFlow { listState.layoutInfo.totalItemsCount > 0 && listState.canScrollForward }.first { it }
            if (pageIsActive()) endChapterTarget = -1
        }
    }

    fun canUseDetailActions() = pageIsActive() && !detail.isLoading

    fun refreshDetail() {
        if (!canUseDetailActions()) return
        stopPlayback()
        detail.refresh()
    }

    fun playOrStop(fileName: String) {
        if (!canUseDetailActions()) return
        val stop = playback?.let { it.fileName == fileName && it.isActive(playbackOwner) } == true
        stopPlayback()
        snackbar.currentSnackbarData?.dismiss()
        if (stop) return

        val clip = VoicePlayback(fileName)
        playback = clip
        playbackJob = scope.launch {
            if (!canUseDetailActions() || playback !== clip) return@launch
            try {
                val url = repository.audioUrl(fileName)
                currentCoroutineContext().ensureActive()
                if (playback !== clip) return@launch
                if (!canUseDetailActions()) {
                    stopPlayback()
                    return@launch
                }
                clip.url = url
                player.playFrom(url, positionMs = null, owner = playbackOwner, onError = {
                    scope.launch {
                        if (playback === clip && canUseDetailActions()) {
                            playback = null
                            snackbar.showSnackbar("无法播放音频，请重试")
                        }
                    }
                })
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (playback === clip && canUseDetailActions()) {
                    playback = null
                    snackbar.showSnackbar("音频加载已中断，请重试")
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (playback === clip && canUseDetailActions()) {
                    playback = null
                    snackbar.showSnackbar(e.message ?: "无法取得音频地址")
                }
            }
        }
    }

    fun exportSubtitles() {
        if (!canUseDetailActions() || !hasSubtitles || exporting) return
        exporting = true
        scope.launch {
            val message = try {
                val output = saveNativeVoiceSubtitles(character, sections)
                "已保存至 角色台词/${output.name}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "字幕保存失败：${e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName.orEmpty()}"
            } finally {
                exporting = false
            }
            currentCoroutineContext().ensureActive()
            if (pageIsActive()) snackbar.showSnackbar(message)
        }
    }

    Scaffold(
        topBar = {
            NativeVoiceTopBar(
                title = character,
                backLabel = "返回角色台词",
                onBack = close,
                refreshLabel = "刷新台词",
                refreshEnabled = actionsEnabled,
                onRefresh = ::refreshDetail,
                actions = {
                    if (chapters.size > 1) {
                        TextButton(onClick = { if (pageIsActive()) showChapters = true }, enabled = visible) { Text("章节") }
                    }
                }
            )
        },
        bottomBar = {
            if (hasSubtitles) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Button(
                        onClick = ::exportSubtitles,
                        enabled = actionsEnabled && !exporting,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(
                            horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap
                        )
                    ) {
                        Text(if (exporting) "正在保存字幕…" else "仅导出 TXT")
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            state = listState,
            contentPadding = PaddingValues(AppSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            item(key = "voice-detail-status") {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                    val error = detail.error
                    when {
                        loading -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("正在读取台词…", style = MaterialTheme.typography.bodyMedium)
                        }
                        error != null -> {
                            val summary = if (rows.isEmpty()) "无法读取角色台词" else "台词刷新失败，正在显示上次内容"
                            Text(
                                "$summary：$error",
                                color = MaterialTheme.colorScheme.error
                            )
                            TextButton(onClick = ::refreshDetail, enabled = actionsEnabled) { Text("重试加载") }
                        }
                        rows.none { it.line != null } -> Text("该角色暂无台词。")
                    }
                    if (hitKey != null && hitRow < 0 && !loading && rows.isNotEmpty()) {
                        Text("这条台词已变更，无法定位原搜索结果。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            itemsIndexed(rows) { index, row ->
                val line = row.line
                if (line == null) {
                    Text(
                        row.sectionTitle.ifBlank { "未分组" },
                        modifier = Modifier.padding(top = AppSpacing.itemGap).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium
                    )
                } else {
                    VoiceLineRow(
                        line = line,
                        highlightedSection = row.sectionTitle.takeIf { index == hitRow },
                        activeFile = activeFile,
                        previewEnabled = actionsEnabled,
                        onPlay = ::playOrStop
                    )
                }
            }
        }
    }

    if (visible && showChapters && chapters.size > 1) {
        val currentChapter by remember(chapters, listState) {
            derivedStateOf {
                val top = listState.firstVisibleItemIndex
                val readingItem = if (listState.canScrollForward) top else endReadingBlock(
                    visible = top..(listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: top),
                    atStart = !listState.canScrollBackward,
                    selected = endChapterTarget
                )
                chapters.lastOrNull { it.index + 1 <= readingItem } ?: chapters.first()
            }
        }
        WikiSelectionSheet(title = "章节", onDismiss = { showChapters = false }) {
            items(chapters, key = { it.index }) { chapter ->
                SelectionOptionRow(
                    label = chapter.value.sectionTitle.ifBlank { "未分组" },
                    selected = chapter == currentChapter,
                    onClick = {
                        if (pageIsActive()) {
                            stopPlayback()
                            showChapters = false
                            scope.launch {
                                if (!pageIsActive()) return@launch
                                val target = chapter.index + 1
                                listState.scrollToItem(target)
                                if (pageIsActive()) endChapterTarget = if (listState.canScrollForward) -1 else target
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun VoiceLineRow(
    line: NativeVoiceLine,
    highlightedSection: String?,
    activeFile: String?,
    previewEnabled: Boolean,
    onPlay: (String) -> Unit
) {
    val tracks = with(line) {
        listOf(VoiceTrack("中文", cnAudio, cnText), VoiceTrack("日语", jpAudio, jpText), VoiceTrack("英语", enAudio, enText))
    }
    val highlighted = highlightedSection != null
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.compactCard,
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    ) {
        Column(Modifier.padding(AppSpacing.screen), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
            highlightedSection?.let {
                Text("${it.ifBlank { "未分组" }}（搜索命中）", style = MaterialTheme.typography.labelLarge)
            }
            if (line.category.isNotBlank()) Text(line.category, style = MaterialTheme.typography.titleSmall)
            tracks.filter { it.audio.isNotBlank() || it.text.isNotBlank() }.forEach { track ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                        Text(track.language, style = MaterialTheme.typography.labelMedium)
                        Text(track.text.ifBlank { "无字幕" }, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (track.audio.isNotBlank()) {
                        val active = track.audio == activeFile
                        FilledTonalIconButton(onClick = { onPlay(track.audio) }, enabled = previewEnabled) {
                            Icon(
                                if (active) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = if (active) "停止${track.language}音频" else "播放${track.language}音频"
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun saveNativeVoiceSubtitles(character: String, sections: List<NativeVoiceSection>): File =
    withContext(Dispatchers.IO + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
        val contents = nativeVoiceSubtitles(character, sections)
        check(contents.isNotBlank()) { "没有可导出的字幕" }
        val directory = File(AppPrefs.savePath, "角色台词")
        val requested = File(directory, "${sanitizeFileName(character)}-字幕.txt")
        publishToolOutput(requested) { it.writeText(contents, Charsets.UTF_8) }
    }
