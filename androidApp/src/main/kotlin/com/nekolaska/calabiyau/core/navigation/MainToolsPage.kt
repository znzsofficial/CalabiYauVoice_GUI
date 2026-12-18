package com.nekolaska.calabiyau.core.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.feature.tools.FileManagerDirectoryPickerConfig
import com.nekolaska.calabiyau.feature.tools.FileManagerPickerMode
import com.nekolaska.calabiyau.feature.tools.FileManagerScreen
import com.nekolaska.calabiyau.feature.tools.ToolsHomeScreen
import com.nekolaska.calabiyau.feature.tools.toolBrowserLocation

internal class ToolFileManagerOverlayState(
    val initialPath: String? = null,
    val directoryPickerConfig: FileManagerDirectoryPickerConfig? = null,
    val onDirectoryPicked: ((String) -> Unit)? = null,
    val onFilesPicked: ((List<String>) -> Unit)? = null
)

@Composable
internal fun MainToolsPage(nav: MainNavigationState, owner: Any) {
    val strings = LocalResources.current
    Box(Modifier.fillMaxSize()) {
        ToolsHomeScreen(
            onBack = { nav.back(owner, MainBackTarget.GoHome) },
            backEnabled = nav.picker == null,
            onOpenFileManager = { path ->
                nav.showPicker(owner, ToolFileManagerOverlayState(initialPath = path))
            },
            onPickDirectoryFromFileManager = { initialPath, title, description, onPicked ->
                nav.showPicker(owner, ToolFileManagerOverlayState(
                    initialPath = initialPath,
                    directoryPickerConfig = FileManagerDirectoryPickerConfig(
                        title = title,
                        description = description
                    ),
                    onDirectoryPicked = onPicked
                ))
            },
            onPickFilesFromFileManager = { initialPath, title, description, allowMultiSelect, onOpenSystemPicker, onPicked ->
                lateinit var request: ToolFileManagerOverlayState
                request = ToolFileManagerOverlayState(
                    initialPath = initialPath,
                    directoryPickerConfig = FileManagerDirectoryPickerConfig(
                        title = title,
                        description = description,
                        actionLabel = if (allowMultiSelect) strings.getString(R.string.ui_confirm_selection) else strings.getString(R.string.ui_select_file),
                        pickMode = FileManagerPickerMode.FILES,
                        allowMultiSelect = allowMultiSelect,
                        systemPickerLabel = strings.getString(R.string.ui_open_system_picker),
                        onOpenSystemPicker = {
                            nav.consume(request) { onOpenSystemPicker() }
                        }
                    ),
                    onFilesPicked = onPicked
                )
                nav.showPicker(owner, request)
            }
        )

        AnimatedVisibility(
            visible = nav.picker != null,
            enter = fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 6 },
            exit = fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { it / 6 }
        ) {
            val overlay = nav.picker
            if (overlay != null) key(overlay) {
                // FileManagerScreen checks initialPath against this root; a tool result
                // is only an initial location and must never grant management authority.
                val savedRoot = AppPrefs.savePath
                val location = remember(savedRoot, overlay.initialPath) { toolBrowserLocation(savedRoot, overlay.initialPath) }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    FileManagerScreen(
                        rootPath = location.rootPath,
                        initialPath = location.initialPath,
                        onBack = { nav.consume(overlay) },
                        directoryPickerConfig = overlay.directoryPickerConfig,
                        onDirectoryPicked = { file ->
                            nav.consume(overlay) { overlay.onDirectoryPicked?.invoke(file.absolutePath) }
                        },
                        onFilesPicked = { files ->
                            nav.consume(overlay) { overlay.onFilesPicked?.invoke(files.map { it.absolutePath }) }
                        }
                    )
                }
            }
        }
    }
}
