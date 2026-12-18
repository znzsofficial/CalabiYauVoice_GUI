package com.nekolaska.calabiyau.feature.wiki.hub

import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.util.enqueueDownload

@Composable
internal fun WikiWebImageDialog(
    imageUrl: String,
    owner: WikiWebPageView,
    lifetime: WikiWebViewLifetime<WebView>,
    onDismiss: () -> Unit,
    showSnack: (String) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val imageName = wikiImageDisplayName(imageUrl) ?: resources.getString(R.string.wiki_browser_image)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(resources.getString(R.string.core_ui_save_image)) },
        text = {
            Text(
                imageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        shape = smoothCornerShape(28.dp),
        confirmButton = {
            FilledTonalButton(onClick = {
                onDismiss()
                if (!lifetime.isMain(owner)) return@FilledTonalButton
                try {
                    val fileName = URLUtil.guessFileName(imageUrl, null, null)
                    val dir = ensureWikiSaveDirectory()
                    context.enqueueDownload(
                        url = imageUrl,
                        dir = dir,
                        fileName = fileName,
                        description = resources.getString(R.string.web_saving_image),
                        headers = buildMap {
                            CookieManager.getInstance().getCookie(imageUrl)?.let { put("Cookie", it) }
                            owner.settings.userAgentString?.let { put("User-Agent", it) }
                        }
                    )
                    showSnack(resources.getString(R.string.web_queued, imageName))
                } catch (e: Exception) {
                    showSnack(context.wikiDownloadFailure(e, image = true))
                }
            }) { Text(resources.getString(R.string.core_ui_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(resources.getString(R.string.core_ui_cancel)) }
        }
    )
}
