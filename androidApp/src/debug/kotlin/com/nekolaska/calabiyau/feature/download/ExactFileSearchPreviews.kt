package com.nekolaska.calabiyau.feature.download

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import data.ExactFileEntry
import data.ExactFileLookupResult
import data.ExactFileStatus

@Preview(name = "按文件名 · 浅色", widthDp = 390, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_NO, locale = "zh-rCN")
@Preview(name = "按文件名 · 深色", widthDp = 390, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun ExactFileSearchPreview() = ExactFileSearchFixture(partial = false)

@Preview(name = "按文件名 · 部分结果 · AMOLED 大字号", widthDp = 320, heightDp = 860, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun ExactFileSearchNarrowPreview() = ExactFileSearchFixture(partial = true, amoled = true)

@Preview(name = "按文件名 · 键盘上方", widthDp = 320, heightDp = 265, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun ExactFileSearchShortPreview() = ExactFileSearchFixture(partial = false, editingWithIme = true)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExactFileSearchFixture(partial: Boolean, amoled: Boolean = false, editingWithIme: Boolean = false) {
    val entries = listOf(
        ExactFileEntry("香奈美角色选择BGM.mp3", ExactFileStatus.FOUND, "https://example.invalid/selection.mp3"),
        ExactFileEntry("香奈美庆典头像.png", ExactFileStatus.FOUND, "https://example.invalid/avatar.png", stale = partial),
        ExactFileEntry("香奈美绝招演示.webm", ExactFileStatus.MISSING),
        ExactFileEntry("香奈美收藏语音.ogg", if (partial) ExactFileStatus.UNRESOLVED else ExactFileStatus.MISSING),
        ExactFileEntry("香奈美[旧轨道].ogg", ExactFileStatus.INVALID)
    )
    val state = ExactFileSearchUiState(
        input = entries.joinToString(", ") { it.name },
        result = if (editingWithIme) null else ExactFileLookupResult(
            entries = entries,
            error = if (partial) "Wiki 分页结果的新旧状态不一致，部分文件未查完" else null
        ),
        selectedNames = when {
            editingWithIme -> emptySet()
            partial -> setOf(entries[1].name)
            else -> setOf(entries.first().name)
        }
    )
    DynamicMaterialExpressiveTheme(
        seedColor = Color(0xFF9C27B0),
        motionScheme = MotionScheme.expressive(),
        isDark = amoled || isSystemInDarkTheme(),
        isAmoled = amoled,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            ExactFileSearchPane(
                state = state,
                editingWithIme = editingWithIme,
                bottomContentPadding = 16.dp,
                onInputChange = {},
                onFind = { _, _ -> },
                onCancel = {},
                onToggle = {},
                onToggleAll = {}
            )
        }
    }
}
