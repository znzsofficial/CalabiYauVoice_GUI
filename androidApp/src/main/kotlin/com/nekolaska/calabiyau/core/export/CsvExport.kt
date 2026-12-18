package com.nekolaska.calabiyau.core.export

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Button
import com.nekolaska.calabiyau.core.AppScopes
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*

internal fun csvText(rows: List<List<Any?>>): String = buildString {
    append('\uFEFF')
    for (row in rows) {
        append(row.joinToString(",") { value ->
            val raw = value?.toString().orEmpty()
            val safe = if (value is String && raw.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$raw" else raw
            "\"" + safe.replace("\"", "\"\"") + "\""
        })
        append("\r\n")
    }
}

internal class CsvExporter(
    val busy: Boolean,
    val activeFile: String?,
    val save: (CsvExportOption) -> Unit
)

// Cleanup is opportunistic. A later sweep can remove any expired file left behind.
private inline fun cleanupSnapshot(cleanup: () -> Unit) {
    try {
        cleanup()
    } catch (_: java.io.IOException) {
        return
    } catch (_: SecurityException) {
        return
    }
}

/** Keep the launcher on the page, independent of the sheet and its data-loading state. */
@Composable
internal fun rememberCsvExporter(): CsvExporter {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext
    val store by remember(app) { lazy { CsvSnapshotStore(app.noBackupFilesDir) } }
    val preparation = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var activeFile by remember { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf(false) }
    fun notifyUser(message: Int) = Toast.makeText(app, resources.getString(message), Toast.LENGTH_SHORT).show()

    LaunchedEffect(app) {
        withContext(Dispatchers.IO) { cleanupSnapshot { store.prune() } }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val token = pending ?: return@rememberLauncherForActivityResult
        pending = null
        writing = true
        // The user can leave the page immediately after confirming the destination.
        AppScopes.io.launch {
            try {
                if (uri == null) {
                    store.discard(token)
                } else {
                    store.consume(token) { checkNotNull(app.contentResolver.openOutputStream(uri, "wt")) }
                    withContext(Dispatchers.Main) { notifyUser(R.string.csv_saved) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (uri != null) withContext(Dispatchers.Main) { notifyUser(R.string.csv_failed) }
            } finally {
                withContext(Dispatchers.Main) {
                    activeFile = null
                    writing = false
                }
            }
        }
    }
    fun busy() = activeFile != null || pending != null || writing
    return CsvExporter(busy(), activeFile) { option ->
        if (!busy()) {
            activeFile = option.filename
            preparation.launch {
                val token = CsvSnapshotStore.newToken()
                var launched = false
                try {
                    val content = withContext(Dispatchers.Default) { option.snapshot() }
                    withContext(Dispatchers.IO) { store.create(token, content) }
                    pending = token
                    picker.launch("${option.filename}.csv")
                    launched = true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: android.content.ActivityNotFoundException) {
                    notifyUser(R.string.csv_picker)
                } catch (_: Exception) {
                    notifyUser(R.string.csv_space)
                } finally {
                    if (!launched) {
                        pending = null
                        activeFile = null
                        AppScopes.io.launch { cleanupSnapshot { store.discard(token) } }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CsvExportButton(option: CsvExportOption, prominent: Boolean, exporter: CsvExporter) {
    val available = option.rows > 0 && !exporter.busy
    val writing = exporter.activeFile == option.filename
    val save = { exporter.save(option) }
    val content: @Composable RowScope.() -> Unit = {
        Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (writing) stringResource(R.string.csv_writing) else option.actionLabel)
    }
    val size = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    if (prominent) {
        Button(save, size, enabled = available, shape = TacticalStyle.tileShape, content = content)
    } else {
        OutlinedButton(save, size, enabled = available, shape = TacticalStyle.tileShape, content = content)
    }
}
