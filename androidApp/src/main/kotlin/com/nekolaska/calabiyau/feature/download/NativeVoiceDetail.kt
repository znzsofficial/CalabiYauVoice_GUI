package com.nekolaska.calabiyau.feature.download

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nekolaska.calabiyau.core.media.AudioPlaybackPhase
import com.nekolaska.calabiyau.core.media.AudioPlaybackTiming
import com.nekolaska.calabiyau.core.media.AudioPlayerManager
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ErrorDetailsButton
import com.nekolaska.calabiyau.core.ui.ErrorState
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalSelectionRow
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.core.ui.tacticalTabular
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

private data class NativeVoiceRow(val key: String, val sectionTitle: String, val line: NativeVoiceLine? = null)

private fun nativeVoiceRows(sections: List<NativeVoiceSection>): List<NativeVoiceRow> = buildList {
    for ([chapterIndex, section] in sections.withIndex()) {
        val sectionKey = "${section.title}/$chapterIndex"
        add(NativeVoiceRow("chapter:$sectionKey", section.title))
        for ([lineIndex, line] in section.lines.withIndex()) {
            add(NativeVoiceRow("dialogue:$sectionKey/$lineIndex", section.title, line))
        }
    }
}

internal fun findNativeVoiceHit(sections: List<NativeVoiceSection>, key: NativeVoiceHitKey): Int {
    val [chapter, line] = locateNativeVoiceHit(sections, key) ?: return -1
    return sections.take(chapter).sumOf { it.lines.size + 1 } + 1 + line
}

internal enum class VoiceLanguage(val labelRes: Int) {
    CHINESE(R.string.ui_chinese), JAPANESE(R.string.ui_japanese), ENGLISH(R.string.ui_english)
}

internal enum class VoicePreviewPhase(val labelRes: Int) {
    RESOLVING(R.string.ui_resolving_audio_url), PREPARING(R.string.ui_preparing_audio), BUFFERING(R.string.ui_buffering), PLAYING(R.string.ui_playing), PAUSED(R.string.ui_paused)
}

internal data class VoicePreviewStatus(
    val language: VoiceLanguage,
    val phase: VoicePreviewPhase,
    val timing: AudioPlaybackTiming? = null
)

private data class VoicePlaybackTarget(val row: Int, val language: VoiceLanguage, val fileName: String)

private class VoicePlayback(val target: VoicePlaybackTarget) {
    var url by mutableStateOf<String?>(null)

    fun isActive(owner: Any) = url?.let { AudioPlayerManager.ownsSource(owner, it) } ?: true
}
private data class VoiceTrack(val language: VoiceLanguage, val audio: String, val text: String)
private class VoicePreviewFailure(val target: VoicePlaybackTarget, val issue: LookupIssue)
private class SubtitleExportFailure(val target: File, val label: Int)

@Composable
internal fun NativeVoiceDetail(
    character: String,
    hitKey: NativeVoiceHitKey?,
    matchQuery: String?,
    repository: NativeVoiceRepository,
    isActive: () -> Boolean,
    onBack: () -> Unit
) {
    val strings = LocalResources.current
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
    var previewFailure by remember { mutableStateOf<VoicePreviewFailure?>(null) }
    var showChapters by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var exportFailure by remember(sections) { mutableStateOf<SubtitleExportFailure?>(null) }
    val hasSubtitles = remember(sections) {
        sections.any { section -> section.lines.any { it.cnText.isNotBlank() || it.jpText.isNotBlank() || it.enText.isNotBlank() } }
    }
    val hasLines = remember(rows) { rows.any { it.line != null } }

    fun stopPlayback() {
        playback = null
        previewFailure = null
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

    fun canUseDetailActions() = pageIsActive() && !detail.isLoading && detail.data === sections

    fun refreshDetail() {
        if (!canUseDetailActions()) return
        stopPlayback()
        detail.refresh()
    }

    fun playOrStop(target: VoicePlaybackTarget) {
        if (!canUseDetailActions()) return
        val stop = playback?.let { it.target == target && it.isActive(playbackOwner) } == true
        val forceRefresh = previewFailure?.target?.fileName == target.fileName
        stopPlayback()
        snackbar.currentSnackbarData?.dismiss()
        if (stop) return

        val clip = VoicePlayback(target)
        playback = clip
        playbackJob = scope.launch {
            if (!canUseDetailActions() || playback !== clip) return@launch
            try {
                val url = repository.audioUrl(target.fileName, forceRefresh = forceRefresh)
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
                            previewFailure = VoicePreviewFailure(target, LookupIssue.Reason(R.string.ui_could_not_read_audio))
                        }
                    }
                })
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (playback === clip && canUseDetailActions()) {
                    playback = null
                    snackbar.showSnackbar(strings.getString(R.string.ui_audio_loading_interrupted_try_again))
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (playback === clip && canUseDetailActions()) {
                    playback = null
                    previewFailure = VoicePreviewFailure(target, e.lookupIssue())
                }
            }
        }
    }

    fun exportSubtitles(expected: SubtitleExportFailure?) {
        if (!canUseDetailActions() || !hasSubtitles || exporting) return
        if (exportFailure !== expected) return
        val target = expected?.target ?: File(File(AppPrefs.savePath, "角色台词"), "${sanitizeFileName(character)}-字幕.txt")
        exporting = true
        exportFailure = null
        scope.launch {
            val message = try {
                val output = saveNativeVoiceSubtitles(character, sections, target)
                strings.getString(R.string.ui_subtitles_saved, output.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (pageIsActive() && detail.data === sections) {
                    exportFailure = SubtitleExportFailure(target, e.downloadStorageHint() ?: R.string.ui_could_not_save_subtitles_check_your_download)
                }
                strings.getString(R.string.ui_could_not_save_subtitles_check_your_download)
            } finally {
                exporting = false
            }
            currentCoroutineContext().ensureActive()
            if (pageIsActive()) snackbar.showSnackbar(message)
        }
    }

    val colors = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colors.background,
        contentColor = colors.onBackground,
        topBar = {
            NativeVoiceTopBar(
                title = gameName(character),
                backLabel = strings.getString(R.string.ui_back_to_voice_lines),
                onBack = close,
                refreshEnabled = actionsEnabled,
                onRefresh = ::refreshDetail,
                actions = {
                    if (chapters.size > 1) {
                        TextButton(
                            onClick = { if (pageIsActive()) showChapters = true },
                            enabled = visible,
                            shape = TacticalStyle.tileShape
                        ) { Text(strings.getString(R.string.ui_chapter)) }
                    }
                }
            )
        },
        bottomBar = {
            if (hasSubtitles) {
                val failedExport = exportFailure
                VoiceSubtitleBar(
                    exporting = exporting,
                    errorDetails = failedExport?.let { strings.getString(it.label) },
                    enabled = actionsEnabled,
                    onExport = { exportSubtitles(failedExport) }
                )
            }
        },
        snackbarHost = { DownloadSnackbarHost(snackbar) }
    ) { padding ->
        val body = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        val error = detail.error
        if (!hasLines && loading) {
            VoiceDetailSkeleton(body)
            return@Scaffold
        }
        if (!hasLines && error != null) {
            ErrorState(modifier = body, message = error.render(strings), onRetry = ::refreshDetail)
            return@Scaffold
        }
        LazyColumn(
            modifier = body,
            state = listState,
            contentPadding = PaddingValues(AppSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            item(key = "voice-detail-status") {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                    when {
                        loading -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(strings.getString(R.string.ui_loading_voice_lines), style = MaterialTheme.typography.bodyMedium)
                        }
                        error != null && previewFailure != null -> Text(
                            strings.getString(R.string.ui_showing_saved_lines),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                        error != null -> {
                            WikiListGroupError(
                                message = error.render(strings),
                                loading = false,
                                title = strings.getString(R.string.ui_refresh_failed_showing_saved_lines),
                                retryLabel = strings.getString(R.string.ui_retry_lines),
                                tactical = true,
                                onRetry = ::refreshDetail
                            )
                        }
                        !hasLines -> TacticalEmptyResults(strings.getString(R.string.ui_no_voice_lines_for_this_agent))
                    }
                    if (hitKey != null && hitRow < 0 && error == null && !loading && rows.isNotEmpty()) {
                        Text(
                            strings.getString(R.string.ui_this_line_changed_and_the_original_match),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            itemsIndexed(
                rows,
                key = { _, row -> row.key },
                contentType = { _, row -> if (row.line == null) "voice-chapter" else "voice-dialogue" }
            ) { index, row ->
                val line = row.line
                if (line == null) {
                    TacticalSectionHeader(
                        title = row.sectionTitle.ifBlank { strings.getString(R.string.ui_other) },
                        modifier = if (index > 0) Modifier.padding(top = AppSpacing.itemGap) else Modifier
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                        val clip = playback?.takeIf { visible && it.target.row == index }
                        val failure = previewFailure?.takeIf { visible && it.target.row == index }
                        VoiceLineRow(
                            line = line,
                            isMatch = index == hitRow,
                            matchQuery = matchQuery.takeIf { index == hitRow },
                            playback = voicePreviewStatus(clip, playbackOwner),
                            failedLanguage = failure?.target?.language,
                            previewEnabled = actionsEnabled,
                            onPlay = { language, file -> playOrStop(VoicePlaybackTarget(index, language, file)) }
                        )
                        if (failure != null) {
                            WikiListGroupError(
                                message = failure.issue.render(strings),
                                loading = false,
                                title = strings.getString(R.string.ui_voice_failed, strings.getString(failure.target.language.labelRes)),
                                retryLabel = strings.getString(R.string.ui_play_again),
                                tactical = true,
                                onRetry = { if (previewFailure === failure) playOrStop(failure.target) }
                            )
                        }
                    }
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
        WikiSelectionSheet(title = strings.getString(R.string.ui_chapter), onDismiss = { showChapters = false }) {
            items(chapters, key = { it.value.key }) { chapter ->
                TacticalSelectionRow(
                    title = chapter.value.sectionTitle.ifBlank { strings.getString(R.string.ui_other) },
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
private fun voicePreviewStatus(clip: VoicePlayback?, owner: Any): VoicePreviewStatus? {
    if (clip == null) return null
    val source = clip.url ?: return VoicePreviewStatus(clip.target.language, VoicePreviewPhase.RESOLVING)
    val phase = when (AudioPlayerManager.ownedPlaybackPhase(owner, source)) {
        AudioPlaybackPhase.PREPARING -> return VoicePreviewStatus(clip.target.language, VoicePreviewPhase.PREPARING)
        AudioPlaybackPhase.BUFFERING -> VoicePreviewPhase.BUFFERING
        AudioPlaybackPhase.PLAYING -> VoicePreviewPhase.PLAYING
        AudioPlaybackPhase.PAUSED -> VoicePreviewPhase.PAUSED
        null -> return null
    }
    // Only the initiated row samples timing; leaving composition stops sampling, not playback.
    var timing by remember(clip, source) { mutableStateOf<AudioPlaybackTiming?>(null) }
    LaunchedEffect(clip, source, phase) {
        while (clip.isActive(owner)) {
            timing = AudioPlayerManager.ownedPlaybackTiming(owner, source)
            if (phase == VoicePreviewPhase.PAUSED) break
            delay(200.milliseconds)
        }
    }
    return VoicePreviewStatus(clip.target.language, phase, timing)
}

@Composable
internal fun VoiceLineRow(
    line: NativeVoiceLine,
    isMatch: Boolean = false,
    matchQuery: String? = null,
    playback: VoicePreviewStatus? = null,
    failedLanguage: VoiceLanguage? = null,
    previewEnabled: Boolean = true,
    onPlay: (VoiceLanguage, String) -> Unit
) {
    val strings = LocalResources.current
    val tracks = remember(line) {
        with(line) {
            listOf(
                VoiceTrack(VoiceLanguage.CHINESE, cnAudio, cnText),
                VoiceTrack(VoiceLanguage.JAPANESE, jpAudio, jpText),
                VoiceTrack(VoiceLanguage.ENGLISH, enAudio, enText)
            ).filter { it.audio.isNotBlank() || it.text.isNotBlank() }
        }
    }
    val colors = MaterialTheme.colorScheme
    val query = matchQuery.takeIf { isMatch }
    VoiceDialogueFrame(isMatch) {
        if (line.category.isNotBlank() || isMatch) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                if (line.category.isNotBlank()) {
                    Text(
                        voiceMatchText(line.category, query),
                        style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (isMatch) TacticalBadge(strings.getString(R.string.ui_match), highlighted = true)
            }
        }
        tracks.forEachIndexed { index, track ->
            if (index > 0) HorizontalDivider(color = TacticalStyle.dividerColor())
            val current = playback?.takeIf { it.language == track.language }
            VoiceTrackLayout(
                control = {
                    if (track.audio.isNotBlank() && track.language != failedLanguage) {
                        VoicePlayButton(track.language, current?.phase, previewEnabled) { onPlay(track.language, track.audio) }
                    }
                }
            ) {
                Text(
                    strings.getString(track.language.labelRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (current != null) colors.onSurface else colors.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    voiceMatchText(track.text.ifBlank { strings.getString(R.string.ui_no_subtitles) }, query.takeIf { track.text.isNotBlank() }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (track.text.isNotBlank()) colors.onSurface else colors.onSurfaceVariant
                )
            }
            if (current != null) VoiceTrackProgress(current)
        }
    }
}

@Composable
private fun VoiceDialogueFrame(isMatch: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    TacticalCard(compact = true, highlighted = isMatch, accentColor = MaterialTheme.colorScheme.primary.takeIf { isMatch }) {
        Column(
            modifier = Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.itemGap),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
            content = content
        )
    }
}

@Composable
private fun VoiceTrackLayout(control: @Composable () -> Unit, subtitle: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall), content = subtitle)
        control()
    }
}

@Composable
private fun VoicePlayButton(language: VoiceLanguage, phase: VoicePreviewPhase?, enabled: Boolean, onClick: () -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).semantics { if (phase != null) stateDescription = strings.getString(phase.labelRes) },
        shape = TacticalStyle.iconFrameShape,
        colors = IconButtonDefaults.outlinedIconButtonColors(
            containerColor = if (phase == null) colors.surfaceContainerHigh else colors.primaryContainer,
            contentColor = if (phase == null) colors.onSurfaceVariant else colors.onPrimaryContainer
        ),
        border = TacticalStyle.tileBorder(highlighted = phase != null)
    ) {
        val resolving = phase == VoicePreviewPhase.RESOLVING
        Box(contentAlignment = Alignment.Center) {
            if (resolving || phase == VoicePreviewPhase.PREPARING || phase == VoicePreviewPhase.BUFFERING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp).clearAndSetSemantics {},
                    color = LocalContentColor.current,
                    strokeWidth = AppSpacing.tiny
                )
            }
            Icon(
                imageVector = if (phase == null) Icons.Default.PlayArrow else Icons.Default.Stop,
                contentDescription = when {
                    phase == null -> strings.getString(R.string.ui_voice_play, strings.getString(language.labelRes))
                    resolving -> strings.getString(R.string.ui_voice_cancel, strings.getString(language.labelRes))
                    else -> strings.getString(R.string.ui_voice_stop, strings.getString(language.labelRes))
                },
                modifier = Modifier.size(if (phase == null) 22.dp else 16.dp)
            )
        }
    }
}

@Composable
private fun VoiceTrackProgress(playback: VoicePreviewStatus) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val timing = playback.timing
    val duration = timing?.durationMs
    val position = timing?.positionMs
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
    ) {
        Text(strings.getString(playback.phase.labelRes), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        if (position != null) {
            val showTenths = duration == null || duration < 10_000
            val elapsed = voiceClock(position, showTenths)
            Text(
                if (duration != null) "$elapsed / ${voiceClock(duration, showTenths)}" else elapsed,
                style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                color = colors.onSurfaceVariant
            )
        }
    }
    if (position != null && duration != null && duration > 0) {
        LinearProgressIndicator(
            progress = { (position.toFloat() / duration).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = strings.getString(R.string.ui_voice_progress, strings.getString(playback.language.labelRes)) },
            trackColor = colors.surfaceContainerHighest
        )
    }
}

private fun voiceClock(milliseconds: Int, showTenths: Boolean): String {
    val seconds = milliseconds / 1_000
    val clock = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    return if (showTenths) "$clock.${milliseconds % 1_000 / 100}" else clock
}

@Composable
internal fun VoiceSubtitleBar(exporting: Boolean, errorDetails: String?, enabled: Boolean, onExport: () -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.background, contentColor = colors.onBackground) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = TacticalStyle.dividerColor())
            FlowRow(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.itemGap),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onExport,
                    enabled = enabled && !exporting,
                    shape = TacticalStyle.tileShape,
                    contentPadding = PaddingValues(horizontal = AppSpacing.xLarge, vertical = AppSpacing.small),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    if (exporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp).clearAndSetSemantics {},
                            strokeWidth = AppSpacing.tiny,
                            color = colors.onSurfaceVariant
                        )
                    } else Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(AppSpacing.medium))
                    Text(when {
                        exporting -> strings.getString(R.string.ui_saving_subtitles)
                        errorDetails != null -> strings.getString(R.string.ui_retry_txt_export)
                        else -> strings.getString(R.string.ui_export_subtitles_txt)
                    })
                }
                if (errorDetails != null) {
                    ErrorDetailsButton(
                        errorDetails,
                        contentColor = colors.onSurfaceVariant,
                        buttonShape = TacticalStyle.tileShape
                    )
                } else {
                    Text(
                        strings.getString(R.string.ui_text_only),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceDetailSkeleton(modifier: Modifier) = ShimmerGroup {
    val strings = LocalResources.current
    val titleHeight = with(LocalDensity.current) { MaterialTheme.typography.titleSmall.lineHeight.toDp() }
    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    val textHeight = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    LazyColumn(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = strings.getString(R.string.ui_loading_lines)
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        contentPadding = PaddingValues(AppSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
        userScrollEnabled = false
    ) {
        item(key = "voice-skeleton-heading") { ShimmerBox(Modifier.width(100.dp).height(titleHeight)) }
        items(3, key = { "voice-skeleton:$it" }) {
            VoiceDialogueFrame {
                SkeletonTextLine(widthFraction = 0.34f, height = titleHeight)
                repeat(2) { track ->
                    if (track > 0) HorizontalDivider(color = TacticalStyle.dividerColor())
                    VoiceTrackLayout(control = { ShimmerBox(Modifier.size(48.dp), shape = TacticalStyle.iconFrameShape) }) {
                        SkeletonTextLine(widthFraction = 0.20f, height = labelHeight)
                        SkeletonTextLine(widthFraction = 0.75f, height = textHeight)
                    }
                }
            }
        }
    }
}

private suspend fun saveNativeVoiceSubtitles(character: String, sections: List<NativeVoiceSection>, target: File): File =
    withContext(Dispatchers.IO + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
        val contents = nativeVoiceSubtitles(character, sections)
        check(contents.isNotBlank()) { "没有可导出的字幕" }
        publishToolOutput(target) { it.writeText(contents, Charsets.UTF_8) }
    }
