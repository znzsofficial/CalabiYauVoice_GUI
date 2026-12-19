package com.nekolaska.calabiyau.feature.settings

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppTheme
import com.nekolaska.calabiyau.core.ui.LocalSnackbarHostState
import com.nekolaska.calabiyau.feature.download.DownloadHistoryScreen
import com.nekolaska.calabiyau.feature.download.DownloadViewModel
import data.DownloadRecord

@Preview(name = "手机", widthDp = 393, heightDp = 820, locale = "zh-rCN")
@Preview(name = "窄屏 · 大字", widthDp = 320, heightDp = 760, fontScale = 1.3f, locale = "zh-rCN")
private annotation class SettingsSizes

@SettingsSizes
@Composable
internal fun SettingsLandingPreview() = PreviewEnvironment {
    SettingsScreen(onBack = {})
}

@SettingsSizes
@Composable
internal fun AppearanceSettingsPreview() = RestoredSettingsPreview(SettingsPage.APPEARANCE)

@SettingsSizes
@Composable
internal fun WallpaperSettingsPreview() = RestoredSettingsPreview(SettingsPage.WALLPAPER)

@SettingsSizes
@Composable
internal fun DownloadSettingsPreview() = RestoredSettingsPreview(SettingsPage.DOWNLOADS)

@Preview(name = "更新提醒", widthDp = 393, heightDp = 780, locale = "zh-rCN")
@Preview(name = "更新提醒 · 深色", widthDp = 393, heightDp = 780, locale = "en", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "更新提醒 · 窄屏大字", widthDp = 320, heightDp = 760, fontScale = 1.5f, locale = "en")
@Composable
internal fun UpdateReminderPreview() = PreviewEnvironment { UpdateExample() }

@Preview(name = "更新提醒 · 纯黑", widthDp = 393, heightDp = 780, locale = "zh-rCN", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun UpdateReminderAmoledPreview() = PreviewEnvironment(amoled = true) { UpdateExample() }

@Preview(name = "更新 · 下载中", widthDp = 360, heightDp = 640, locale = "zh-rCN")
@Composable
internal fun UpdateProgressPreview() = PreviewEnvironment {
    UpdateExample(UpdateDownloadState(ApkDownloadUi.Downloading, .62f, "3.2 MB / 5.2 MB (62%)"))
}

@Preview(name = "更新 · 已暂停", widthDp = 320, heightDp = 600, fontScale = 1.5f, locale = "en")
@Composable
internal fun UpdatePausedPreview() = PreviewEnvironment {
    UpdateExample(UpdateDownloadState(ApkDownloadUi.Paused, message = stringResource(R.string.ui_waiting_for_wi_fi)))
}

@Preview(name = "更新 · 重试", widthDp = 320, heightDp = 600, fontScale = 1.5f, locale = "en")
@Composable
internal fun UpdateFailedPreview() = PreviewEnvironment {
    UpdateExample(UpdateDownloadState(ApkDownloadUi.Failed, message = stringResource(R.string.ui_download_interrupted_try_again)))
}

@Preview(name = "更新 · 手动安装", widthDp = 360, heightDp = 640, locale = "zh-rCN")
@Composable
internal fun UpdateInstallPreview() = PreviewEnvironment {
    UpdateExample(UpdateDownloadState(ApkDownloadUi.Ready), skipped = true)
}

@Composable
private fun UpdateExample(download: UpdateDownloadState = UpdateDownloadState(), skipped: Boolean = false) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val info = UpdateApi.UpdateInfo("v2.6.0", "2.6.0", 79L,
            "支持用英文名称查找角色、武器和部分地图，保留中文名称与昵称搜索。\n" +
                "武器排行、对比和平衡数据支持英文显示。统计仍来自国服，CSV 保留原始表头和数据。\n" +
                "角色技能可以同时展开，查看下一项时不再自动收起上一项。", "", null)
        UpdateDialogContent("2.5.2", info, download,
            onDownload = {}, onInstall = {}, onCancel = {}, onOpenBrowser = {}, onDismiss = {},
            onSkip = if (skipped) null else ({}))
    }
}

@Preview(name = "离线资料", widthDp = 393, heightDp = 680, locale = "zh-rCN")
@Preview(name = "离线资料 · 深色", widthDp = 393, heightDp = 680, locale = "zh-rCN", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "离线资料 · 窄屏大字", widthDp = 320, heightDp = 960, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun OfflineMaterialsPreview() = PreviewEnvironment {
    Column {
        OfflineMaterialsContent(
            entries = OfflineMaterial.entries.associateWith { item ->
                val file = if (item == OfflineMaterial.HISTORY) null else OfflineCache.EntryInfo(183_451, 1795303800000L)
                OfflineMaterialState(file, file != null && item != OfflineMaterial.BGM)
            },
            enabled = true, active = null, removing = false, inspectionFailed = false,
            feedback = null, onInspect = {}, onUpdate = {}, onRemove = {}, onDismiss = {}
        )
    }
}

// SettingsScreen's first rememberSaveable is its navigation stack. Restore only that entry,
// using the production saved form, so previews include the real scaffold and insets.
@Composable
private fun RestoredSettingsPreview(page: SettingsPage) = PreviewEnvironment {
    val registry = remember(page) {
        val registry = SaveableStateRegistry(null) { true }
        object : SaveableStateRegistry by registry {
            private var initial: Any? = mutableStateOf(SettingsNavigation().open(SettingsPage.HOME, page).save())
            override fun consumeRestored(key: String): Any? = initial?.also { initial = null } ?: registry.consumeRestored(key)
        }
    }
    CompositionLocalProvider(LocalSaveableStateRegistry provides registry) { SettingsScreen(onBack = {}) }
}

@SettingsSizes
@Composable
internal fun DownloadHistoryPreview() = PreviewEnvironment {
    // History reads the preference snapshot on construction. It does not subscribe to the
    // network flow, start searches, enqueue downloads or use the application's services.
    DownloadHistoryScreen(remember { DownloadViewModel(Application()) }, onBack = {})
}

@Composable
private fun PreviewEnvironment(amoled: Boolean = false, content: @Composable () -> Unit) {
    check(LocalInspectionMode.current)
    val context = LocalContext.current
    val ready = remember(context) { mutableStateOf(false) }
    LaunchedEffect(context) {
        val defaults = context.getSharedPreferences("preview-only", Context.MODE_PRIVATE)
        val history = DownloadRecord.encodeToJson(listOf(
            DownloadRecord("文件搜索 (6个)", 6, 1795303800000L),
            DownloadRecord("下载失败", 0, 1795303200000L, status = "error"),
            DownloadRecord("星绘 / 默认", 3, 1795302600000L),
            DownloadRecord("明", 18, 1795217400000L),
            DownloadRecord("文件搜索 (12个)", 12, 1795213800000L)
        ))
        val snapshot = object : SharedPreferences by defaults {
            override fun getBoolean(key: String?, defValue: Boolean) = if (key == "amoledDark") amoled else defaults.getBoolean(key, defValue)
            override fun getString(key: String?, defValue: String?): String? = when (key) {
                "downloadHistoryJson" -> history
                "savePath" -> "/storage/emulated/0/Download/CalabiYauVoice"
                else -> defValue
            }
        }
        AppPrefs.init(object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = snapshot
        })
        ready.value = true
    }
    if (!ready.value) return
    CompositionLocalProvider(
        LocalUpdateCheckSession provides remember { UpdateCheckSession() },
        LocalSnackbarHostState provides remember { SnackbarHostState() }
    ) {
        AppTheme { Surface(Modifier.fillMaxSize(), content = content) }
    }
}
