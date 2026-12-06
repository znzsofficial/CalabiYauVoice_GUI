package com.nekolaska.calabiyau.feature.download

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.nekolaska.calabiyau.core.media.AudioPlaybackTiming
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import data.NativeVoiceHit
import data.NativeVoiceLine
import data.NativeVoiceSearchResult

private val previewLine = NativeVoiceLine(
    category = "集合地点",
    cnAudio = "zh.mp3",
    cnText = "集合后再出发，别让队友落单。",
    jpAudio = "ja.mp3",
    jpText = "集合してから行こう。仲間を置いていかないで。",
    enAudio = "",
    enText = "Regroup before we move out. Nobody gets left behind."
)

@Preview(name = "台词检索 · 浅色", widthDp = 390, heightDp = 620, locale = "zh-rCN")
@Preview(name = "台词检索 · 深色", widthDp = 390, heightDp = 620, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun NativeVoiceCatalogPreview() = VoiceCatalogFixture(amoled = false)

@Preview(name = "台词检索 · AMOLED 大字号", widthDp = 320, heightDp = 640, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun NativeVoiceCatalogNarrowPreview() = VoiceCatalogFixture(amoled = true)

@Composable
private fun VoiceCatalogFixture(amoled: Boolean) = VoicePreviewTheme(amoled) {
    val result = NativeVoiceSearchResult(listOf(NativeVoiceHit("星绘", "作战语音", previewLine)), scanned = 7, total = 24)
    val state = NativeVoiceSearchUiState(query = "集合", result = result, attempt = Unit)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { NativeVoiceTopBar("角色台词", "返回资源下载", {}, refreshEnabled = false, onRefresh = {}) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            VoiceSearchField(state, enabled = true, showSubmit = true, onChange = {}, onFind = {}, onCancel = {})
            Column(
                modifier = Modifier.padding(AppSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                VoiceSearchStatus(state, progress = result, error = null, onRetry = {}, onClear = {})
                VoiceCatalogRow("星绘", sectionTitle = "作战语音", excerpt = previewLine.cnText, query = state.query, onClick = {})
            }
        }
    }
}

@Preview(name = "角色台词 · 浅色", widthDp = 390, heightDp = 700, locale = "zh-rCN")
@Preview(name = "角色台词 · 深色", widthDp = 390, heightDp = 700, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun NativeVoiceDetailPreview() = VoiceDetailFixture(amoled = false)

@Preview(name = "角色台词 · AMOLED 大字号", widthDp = 320, heightDp = 760, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun NativeVoiceDetailNarrowPreview() = VoiceDetailFixture(amoled = true)

@Composable
private fun VoiceDetailFixture(amoled: Boolean) = VoicePreviewTheme(amoled) {
    val playback = if (amoled) {
        VoicePreviewStatus(VoiceLanguage.CHINESE, VoicePreviewPhase.BUFFERING)
    } else {
        VoicePreviewStatus(VoiceLanguage.CHINESE, VoicePreviewPhase.PLAYING, AudioPlaybackTiming(1_900, 5_100))
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { NativeVoiceTopBar("星绘", "返回角色台词", {}, refreshEnabled = true, onRefresh = {}) },
        bottomBar = { VoiceSubtitleBar(exporting = false, errorDetails = null, enabled = true, onExport = {}) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentPadding = PaddingValues(AppSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            item { TacticalSectionHeader("作战语音") }
            item {
                VoiceLineRow(
                    line = previewLine,
                    isMatch = true,
                    matchQuery = "集合",
                    playback = playback,
                    onPlay = { _, _ -> }
                )
            }
            item {
                VoiceLineRow(
                    line = previewLine.copy(category = "语音片段", cnAudio = "short.mp3", cnText = "", jpAudio = "", jpText = "", enText = ""),
                    onPlay = { _, _ -> }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VoicePreviewTheme(amoled: Boolean, content: @Composable () -> Unit) {
    DynamicMaterialExpressiveTheme(
        seedColor = Color(0xFF9C27B0),
        motionScheme = MotionScheme.expressive(),
        isDark = amoled || isSystemInDarkTheme(),
        isAmoled = amoled,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false,
        content = content
    )
}
