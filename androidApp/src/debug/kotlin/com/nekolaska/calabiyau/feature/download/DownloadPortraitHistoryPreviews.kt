package com.nekolaska.calabiyau.feature.download

import android.content.res.Configuration
import android.graphics.BitmapFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.tooling.preview.Preview
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.decode.DataSource
import coil3.request.SuccessResult
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import data.DownloadRecord
import java.io.File

@Preview(name = "手机 · 浅色", widthDp = 393, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_NO, locale = "zh-rCN")
@Preview(name = "手机 · 深色", widthDp = 393, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
private annotation class DownloadPhonePreviews

@DownloadPhonePreviews
@Composable
internal fun PortraitGridLayoutPreview() = DownloadPreviewTheme { PortraitGridSample() }

@Preview(name = "立绘 · 窄屏大字号 AMOLED", widthDp = 320, heightDp = 720, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun PortraitGridAmoledPreview() = DownloadPreviewTheme(amoled = true) { PortraitGridSample() }

@DownloadPhonePreviews
@Composable
internal fun ResourceDownloadHistoryPreview() = DownloadPreviewTheme { DownloadHistorySample() }

@Preview(name = "下载历史 · 窄屏大字号 AMOLED", widthDp = 320, heightDp = 720, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun ResourceDownloadHistoryAmoledPreview() = DownloadPreviewTheme(amoled = true) { DownloadHistorySample() }

private val sampleCharacters = mapOf("米雪儿·李" to 101, "玛德蕾娜·利里" to 107, "星绘" to 146, "白墨" to 110, "拉薇" to null)

@OptIn(ExperimentalCoilApi::class)
@Composable
private fun PortraitGridSample() {
    var favorites by remember { mutableStateOf(setOf("米雪儿·李")) }
    val files = remember {
        val avatarDir = System.getenv("WIKI_PORTRAIT_PREVIEW_DIR")?.let(::File)
            ?: generateSequence(File(".").absoluteFile) { it.parentFile }
                .map { File(it, "downloadPage/public/balance-avatars") }
                .firstOrNull { it.isDirectory }
        sampleCharacters.mapNotNull { (name, id) ->
            if (avatarDir == null || id == null) null
            else File(avatarDir, "$id.webp").takeIf { it.isFile }?.let { name to it }
        }.toMap()
    }
    val avatars = remember(files) { files.mapValues { (_, file) -> file.toURI().toString() } }
    val handler = remember(files) {
        val filesByUri = files.values.associateBy { it.toURI().toString() }
        AsyncImagePreviewHandler { _, request ->
            val bitmap = filesByUri[request.data.toString()]?.inputStream()?.use(BitmapFactory::decodeStream)
            if (bitmap == null) AsyncImagePainter.State.Loading(null)
            else AsyncImagePainter.State.Success(
                BitmapPainter(bitmap.asImageBitmap()), SuccessResult(bitmap.asImage(), request, DataSource.MEMORY)
            )
        }
    }
    CompositionLocalProvider(LocalAsyncImagePreviewHandler provides handler) {
        PortraitGrid(
            characters = sampleCharacters.keys.toList(),
            characterAvatars = avatars,
            hasSearched = true,
            favorites = favorites,
            onToggleFavorite = { name -> favorites = if (name in favorites) favorites - name else favorites + name },
            onSelectCharacter = {}
        )
    }
}

@Composable
private fun DownloadHistorySample() {
    var history by remember {
        mutableStateOf(listOf(
            DownloadRecord("文件搜索 (12个)", 12, 1795303800000L),
            DownloadRecord("玛德蕾娜·利里 / 默认时装", 3, 1795303200000L, PARTIAL_DOWNLOAD_STATUS,
                "/storage/emulated/0/Download/CalabiYauVoice/立绘/玛德蕾娜·利里/默认时装"),
            DownloadRecord("按文件名", 0, 1795303200000L, "error"),
            DownloadRecord("星绘", 0, 1795302600000L, "unknown")
        ))
    }
    DownloadHistoryContent(history, onBack = {}, onClearHistory = { history = emptyList() })
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadPreviewTheme(amoled: Boolean = false, content: @Composable () -> Unit) {
    DynamicMaterialExpressiveTheme(
        seedColor = Color(0xFF6750A4),
        motionScheme = MotionScheme.expressive(),
        isDark = isSystemInDarkTheme(),
        isAmoled = amoled,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
    }
}
