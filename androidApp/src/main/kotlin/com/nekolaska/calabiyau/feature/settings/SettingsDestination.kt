package com.nekolaska.calabiyau.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper

@Composable
internal fun SettingsDestination(
    page: SettingsPage,
    editorVisit: Int,
    isCurrent: () -> Boolean,
    open: (SettingsPage) -> Unit,
    back: () -> Unit
) {
    when (page) {
        SettingsPage.QUICK_ENTRIES -> key(editorVisit) {
            QuickEntryEditorScreen(isActive = isCurrent, onBack = back)
        }
        SettingsPage.ABOUT -> AboutScreen(onBack = back)
        SettingsPage.STORAGE -> StorageSettingsScreen(onBack = back)
        SettingsPage.HOME -> SettingsPageLayout(page.title, back) { SettingsHome(isCurrent, open) }
        SettingsPage.APPEARANCE -> SettingsPageLayout(page.title, back) {
            AppearanceSettingsSection(onOpenColors = { open(SettingsPage.COLORS) })
        }
        SettingsPage.COLORS -> SettingsPageLayout(page.title, back) { ColorSettingsSection() }
        SettingsPage.WALLPAPER -> SettingsPageLayout(page.title, back) {
            val autoRefresh by AppPrefs.wallpaperAutoRefreshState.collectAsState()
            WallpaperSettingsSection(autoRefresh) { AppPrefs.wallpaperAutoRefresh = it }
        }
        SettingsPage.DOWNLOADS -> SettingsPageLayout(page.title, back) {
            val concurrency by AppPrefs.maxConcurrencyState.collectAsState()
            DownloadSettingsSection(
                concurrency = concurrency,
                onConcurrencyChange = { AppPrefs.maxConcurrency = it },
                onOpenStorage = { open(SettingsPage.STORAGE) }
            )
        }
        SettingsPage.WIKI -> SettingsPageLayout(page.title, back) { WikiAccountSettings() }
    }
}

@Composable
private fun SettingsPageLayout(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, style = AppTextStyles.topBarTitle) },
                navigationIcon = { BackNavButton(onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(top = AppSpacing.small, bottom = AppSpacing.xxxLarge)) { content() }
        }
    }
}

@Composable
private fun WikiAccountSettings() {
    val strings = LocalResources.current
    val desktopMode by AppPrefs.wikiDesktopModeState.collectAsState()
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    val logout by WikiAuthHelper.logoutState.collectAsState()
    val clearing = logout == WikiAuthHelper.Logout.CLEARING
    SettingsGroupHeader(strings.getString(R.string.ui_browsing_and_account), topPadding = AppSpacing.small)
    SettingsCard {
        SettingsToggleItem(
            icon = Icons.Outlined.DesktopWindows,
            title = strings.getString(R.string.desktop_site),
            subtitle = if (desktopMode) strings.getString(R.string.ui_request_desktop_pages_by_default) else strings.getString(R.string.ui_request_mobile_pages_by_default),
            checked = desktopMode,
            onCheckedChange = { AppPrefs.wikiDesktopMode = it }
        )
        SettingsDivider()
        SettingsItem(
            icon = Icons.Outlined.DeleteSweep,
            title = strings.getString(R.string.ui_sign_out),
            subtitle = strings.getString(when (logout) {
                WikiAuthHelper.Logout.IDLE -> R.string.ui_clear_wiki_credentials
                WikiAuthHelper.Logout.CLEARING -> R.string.account_signing_out
                WikiAuthHelper.Logout.FAILED -> R.string.account_logout_failed
            }),
            iconTint = MaterialTheme.colorScheme.error
        ) { if (!clearing) confirmLogout = true }
    }
    if (confirmLogout) {
        SettingsDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(strings.getString(R.string.ui_sign_out)) },
            text = { Text(strings.getString(R.string.account_logout_scope)) },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        WikiAuthHelper.clearLoginCookies()
                        confirmLogout = false
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) { Text(strings.getString(R.string.ui_confirm_logout)) }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(strings.getString(R.string.cancel)) } }
        )
    }
}
