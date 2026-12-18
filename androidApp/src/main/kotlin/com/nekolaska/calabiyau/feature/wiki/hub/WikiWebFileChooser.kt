package com.nekolaska.calabiyau.feature.wiki.hub

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** The launcher survives native view replacement so old picker results consume their own tombstone. */
@Composable
internal fun rememberWikiFileChooser(
    viewLifetime: WikiWebViewLifetime<WebView>
): WikiWebFileChooser {
    var pickerPending by rememberSaveable { mutableStateOf(false) }
    val fileChooser = remember(viewLifetime) {
        WikiFileChooserState<WebView, Array<Uri>>(pickerPending, viewLifetime::isMain) { pickerPending = it }
    }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        val uris = extractChosenUris(result)
        fileChooser.complete(uris)
    }
    return remember(fileChooser, fileChooserLauncher) {
        WikiWebFileChooser(fileChooser) { intent -> fileChooserLauncher.launch(intent) }
    }
}

internal class WikiWebFileChooser(
    private val state: WikiFileChooserState<WebView, Array<Uri>>,
    private val launch: (Intent) -> Unit
) {
    fun invalidate(owner: WebView) = state.invalidate(owner)
    fun dispose() = state.dispose()

    fun show(
        owner: WebView,
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams?
    ): Boolean {
        val multiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val ticket = state.begin(owner) { values ->
            callback.onReceiveValue(if (multiple) values else values?.take(1)?.toTypedArray())
        } ?: return true
        try {
            launch(buildWikiFileChooserIntent(params))
        } catch (_: Exception) {
            state.launchFailed(ticket)
        }
        return true
    }
}

private fun WebChromeClient.FileChooserParams?.normalizedAcceptTypes(): List<String> {
    return this?.acceptTypes
        .orEmpty()
        .flatMap { acceptType ->
            acceptType.split(',').map { it.trim() }
        }
        .filter { it.isNotEmpty() }
        .distinct()
        .ifEmpty { listOf("*/*") }
}

private fun buildWikiFileChooserIntent(
    params: WebChromeClient.FileChooserParams?
): Intent {
    val mimeTypes = params.normalizedAcceptTypes()
    val allowsMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
    val action = Intent.ACTION_OPEN_DOCUMENT

    return Intent(action).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = if (mimeTypes.size == 1) mimeTypes.first() else "*/*"
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowsMultiple)
        if (mimeTypes.isNotEmpty() && mimeTypes != listOf("*/*")) {
            putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
        }
    }
}

private fun extractChosenUris(result: ActivityResult): Array<Uri>? {
    val parsedUris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
    if (!parsedUris.isNullOrEmpty()) {
        return parsedUris
    }

    if (result.resultCode != Activity.RESULT_OK) {
        return null
    }

    val data = result.data ?: return null
    val clipData = data.clipData
    return when {
        clipData != null -> Array(clipData.itemCount) { index -> clipData.getItemAt(index).uri }
        data.data != null -> arrayOf(data.data!!)
        else -> null
    }
}
