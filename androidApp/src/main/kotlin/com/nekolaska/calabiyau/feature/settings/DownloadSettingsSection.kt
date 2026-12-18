package com.nekolaska.calabiyau.feature.settings

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.tools.getWritablePathFromTreeUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class DownloadOption { PATH, CONCURRENCY, BAR_STYLE }

@Composable
internal fun DownloadSettingsSection(
    concurrency: Int,
    onConcurrencyChange: (Int) -> Unit,
    onOpenStorage: () -> Unit
) {
    val strings = LocalResources.current
    var savePath by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { savePath = withContext(Dispatchers.IO) { AppPrefs.savePath } }
    var barStyle by remember { mutableIntStateOf(AppPrefs.bottomBarStyle) }
    var option by rememberSaveable { mutableStateOf<DownloadOption?>(null) }
    var pickerError by rememberSaveable { mutableStateOf<String?>(null) }
    val showSnack = rememberSnackbarLauncher()
    val barStyles = listOf(
        AppPrefs.BAR_STYLE_DOCKED_TOOLBAR to strings.getString(R.string.ui_floating_toolbar),
        AppPrefs.BAR_STYLE_BOTTOM_APP_BAR to strings.getString(R.string.ui_classic_navigation)
    )

    SettingsGroupHeader(strings.getString(R.string.ui_download_settings), topPadding = AppSpacing.small)
    SettingsCard {
        SettingsItem(
            icon = Icons.Outlined.Folder,
            title = strings.getString(R.string.ui_save_location),
            subtitle = savePath?.let { downloadDirectorySummary(it, downloads = strings.getString(R.string.drawer_download), unset = strings.getString(R.string.ui_unset)) } ?: strings.getString(R.string.ui_loading),
            compactSubtitle = savePath?.let { downloadDirectorySummary(it, includeParent = false, downloads = strings.getString(R.string.drawer_download), unset = strings.getString(R.string.ui_unset)) }
        ) {
            pickerError = null
            option = DownloadOption.PATH
        }
        SettingsDivider()
        SettingsItem(
            icon = Icons.Outlined.Speed,
            title = strings.getString(R.string.ui_concurrent_downloads),
            value = strings.getString(R.string.ui_item_count, concurrency),
            tabularValue = true
        ) { option = DownloadOption.CONCURRENCY }
        SettingsDivider()
        SettingsItem(
            icon = Icons.Outlined.ViewDay,
            title = strings.getString(R.string.ui_download_navigation),
            value = barStyles.find { it.first == barStyle }?.second ?: strings.getString(R.string.ui_classic_navigation)
        ) { option = DownloadOption.BAR_STYLE }
    }

    SettingsGroupHeader(strings.getString(R.string.ui_storage_management))
    SettingsCard {
        SettingsItem(
            icon = Icons.Outlined.Storage,
            title = SettingsPage.STORAGE.title,
            subtitle = strings.getString(R.string.ui_offline_pages_downloads_and_cache),
            onClick = onOpenStorage
        )
    }

    when (option) {
        DownloadOption.PATH -> {
            val scope = rememberCoroutineScope()
            var checking by remember { mutableStateOf(false) }
            var draft by rememberSaveable { mutableStateOf<String?>(null) }
            val pathReady = savePath != null
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                if (uri != null) {
                    checking = true
                    scope.launch {
                        try {
                            val path = withContext(Dispatchers.IO) { getWritablePathFromTreeUri(uri) }
                            if (option == DownloadOption.PATH) {
                                if (path != null) draft = path else pickerError = strings.getString(R.string.ui_choose_a_writable_folder_on_this_device)
                            }
                        } finally { checking = false }
                    }
                }
            }
            SettingsDialog(
                title = { Text(strings.getString(R.string.ui_save_location)) },
                onDismissRequest = { option = null },
                text = {
                    Column {
                        OutlinedTextField(
                            value = draft ?: savePath.orEmpty(),
                            readOnly = checking || !pathReady,
                            onValueChange = { draft = it; pickerError = null },
                            placeholder = { if (!pathReady) Text(strings.getString(R.string.ui_loading)) },
                            label = { Text(strings.getString(R.string.ui_folder_path)) },
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 3,
                            shape = SettingsIconFrameShape
                        )
                        Spacer(Modifier.height(AppSpacing.large))
                        OutlinedButton(
                            enabled = pathReady && !checking,
                            onClick = { pickerError = null; picker.launch(null) }
                        ) { Text(strings.getString(R.string.ui_choose_folder)) }
                        pickerError?.let {
                            Spacer(Modifier.height(AppSpacing.xSmall))
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    FilledTonalButton(
                        enabled = pathReady && !checking,
                        onClick = {
                            if (checking || option != DownloadOption.PATH) return@FilledTonalButton
                            val path = draft ?: savePath ?: return@FilledTonalButton
                            checking = true
                            scope.launch {
                                try {
                                    val writable = withContext(Dispatchers.IO) { isDownloadDirectoryPath(path) }
                                    if (option != DownloadOption.PATH) return@launch
                                    if (writable) {
                                        savePath = path
                                        AppPrefs.savePath = path
                                        option = null
                                        showSnack(strings.getString(R.string.ui_save_location_updated))
                                    } else pickerError = strings.getString(R.string.ui_enter_the_full_path_to_a_writable)
                                } finally { checking = false }
                            }
                        }
                    ) { Text(if (checking) strings.getString(R.string.ui_checking) else strings.getString(R.string.ui_save)) }
                },
                dismissButton = { TextButton(onClick = { option = null }) { Text(strings.getString(R.string.cancel)) } }
            )
        }

        DownloadOption.CONCURRENCY -> {
            var draft by rememberSaveable { mutableStateOf(concurrency.toString()) }
            val validCount = draft.toIntOrNull()?.takeIf { it in 1..32 }
            SettingsDialog(
                title = { Text(strings.getString(R.string.ui_concurrent_downloads)) },
                onDismissRequest = { option = null },
                text = {
                    Column {
                        Text(
                            strings.getString(R.string.ui_download_between_1_and_32_files_at),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (validCount == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(AppSpacing.large))
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            isError = validCount == null,
                            label = { Text(strings.getString(R.string.ui_concurrent_files)) },
                            textStyle = MaterialTheme.typography.bodyLarge.tacticalTabular(),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = SettingsIconFrameShape
                        )
                    }
                },
                confirmButton = {
                    FilledTonalButton(
                        onClick = {
                            onConcurrencyChange(validCount ?: return@FilledTonalButton)
                            option = null
                        },
                        enabled = validCount != null
                    ) { Text(strings.getString(R.string.ui_ok)) }
                },
                dismissButton = { TextButton(onClick = { option = null }) { Text(strings.getString(R.string.cancel)) } }
            )
        }

        DownloadOption.BAR_STYLE -> SettingsSingleChoiceDialog(
            title = strings.getString(R.string.ui_download_navigation),
            options = barStyles,
            selectedValue = barStyle,
            onSelect = { barStyle = it; AppPrefs.bottomBarStyle = it; option = null },
            onDismissRequest = { option = null }
        )

        null -> Unit
    }
}

/** Keep a valid custom spelling; a not-yet-created download directory is supported. */
internal fun isDownloadDirectoryPath(path: String): Boolean = runCatching {
    val file = File(path)
    file.isAbsolute && generateSequence(file.canonicalFile) { it.parentFile }.firstOrNull { it.exists() }
        ?.let { it.isDirectory && it.canWrite() } == true
}.getOrDefault(false)
