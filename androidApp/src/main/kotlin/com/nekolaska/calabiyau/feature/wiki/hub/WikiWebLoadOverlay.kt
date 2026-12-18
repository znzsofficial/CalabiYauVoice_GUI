package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier

@Composable
internal fun WikiWebLoadOverlay(
    pageLoad: WikiWebLoadState,
    isLoading: Boolean,
    isSidebarMode: Boolean,
    loginMode: WikiLoginMode?,
    pageAction: WikiWebPageAction,
    performPageAction: () -> Unit,
    showSnack: (String) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val copyError = rememberPlainTextClipboardCopier { showSnack(resources.getString(R.string.web_error_copied)) }
    val networkError = (pageLoad.problem as? WikiWebProblem.Network)?.error
    val blockedNavigationUrl = (pageLoad.problem as? WikiWebProblem.Blocked)?.url
    AnimatedVisibility(
        visible = isLoading && pageLoad.attempt?.committed != true && pageLoad.progress < 20,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
    }

    // 网络错误覆盖层
    if (pageLoad.problem != null) {
        val error = networkError
        var showErrorDetails by remember(pageLoad.problem) { mutableStateOf(false) }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp)
                    .padding(top = 32.dp, bottom = if (isSidebarMode) 80.dp else 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    modifier = Modifier.size(108.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (blockedNavigationUrl != null) Icons.Outlined.OpenInBrowser else Icons.Outlined.WifiOff,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    if (blockedNavigationUrl != null) resources.getString(R.string.web_blocked)
                    else resources.getString((error?.failure ?: WikiWebLoadFailure.OTHER).title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        blockedNavigationUrl != null -> resources.getString(R.string.web_external)
                        error?.canRetry == false -> resources.getString(R.string.web_no_resubmit)
                        else -> resources.getString((error?.failure ?: WikiWebLoadFailure.OTHER).hint)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))
                FilledTonalButton(onClick = performPageAction) {
                    Icon(
                        pageAction.icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(resources.getString(pageAction.labelRes))
                }
                if (error != null) {
                    TextButton(onClick = { showErrorDetails = !showErrorDetails }) {
                        Text(if (showErrorDetails) resources.getString(R.string.web_hide_details) else resources.getString(R.string.web_show_details))
                    }
                    if (showErrorDetails) {
                        val diagnostics = error.diagnostics(resources)
                        Text(
                            diagnostics,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        TextButton(onClick = { copyError(resources.getString(R.string.web_error), diagnostics) }) {
                            Text(resources.getString(R.string.web_copy_error))
                        }
                    }
                }
                blockedNavigationUrl?.takeIf { loginMode == null && WikiNavigationPolicy.classify(it) is WikiNavigation.External }?.let { url ->
                    TextButton(onClick = { handleWikiNavigation(context, url) {} }) { Text(resources.getString(R.string.web_external_open)) }
                }
            }
        }
    }
}
