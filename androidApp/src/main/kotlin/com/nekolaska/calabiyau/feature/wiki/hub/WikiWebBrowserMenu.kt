package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.smoothCornerShape

internal val WikiWebPageAction.labelRes: Int
    get() = when (this) {
        WikiWebPageAction.STOP -> R.string.wiki_browser_stop
        WikiWebPageAction.REFRESH -> R.string.ui_refresh
        WikiWebPageAction.RETRY -> R.string.wiki_browser_reload
        WikiWebPageAction.BACK -> R.string.wiki_browser_back
        WikiWebPageAction.HOME -> R.string.wiki_browser_home
    }

internal val WikiWebPageAction.icon
    get() = when (this) {
        WikiWebPageAction.STOP -> Icons.Default.Close
        WikiWebPageAction.BACK -> Icons.AutoMirrored.Filled.ArrowBack
        WikiWebPageAction.HOME -> Icons.Default.Home
        WikiWebPageAction.REFRESH, WikiWebPageAction.RETRY -> Icons.Default.Refresh
    }

// ─────────────────────── 底部工具栏 ───────────────────────

/**
 * Wiki 底部工具栏 —— 导航 + 溢出菜单。
 * 采用 BottomAppBar 风格，按钮宽松分布，易于单手操作。
 */
@Composable
internal fun WikiBottomToolbar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    pageAction: WikiWebPageAction,
    onGoBack: () -> Unit,
    onGoForward: () -> Unit,
    onPageAction: () -> Unit,
    onGoHome: () -> Unit,
    overflowMenu: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 6.dp,
            modifier = Modifier.height(64.dp)
        ) {
            // 等距分布 5 个按钮
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // ← 后退
                IconButton(
                    onClick = onGoBack,
                    enabled = canGoBack
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.web_back),
                        modifier = Modifier.size(22.dp)
                    )
                }

                // → 前进
                IconButton(
                    onClick = onGoForward,
                    enabled = canGoForward
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.web_forward),
                        modifier = Modifier.size(22.dp)
                    )
                }

                // 🏠 首页 (稍微突出一点的视觉设计)
                IconButton(onClick = onGoHome) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Home,
                                contentDescription = stringResource(R.string.web_wiki_home),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // 刷新、停止或错误恢复
                IconButton(onClick = onPageAction) {
                    Icon(
                        pageAction.icon,
                        contentDescription = stringResource(pageAction.labelRes),
                        modifier = Modifier.size(22.dp)
                    )
                }

                overflowMenu()
            }
        }
    }
}

// ─────────────────────── 溢出菜单（共用） ───────────────────────

@Composable
internal fun WikiOverflowMenu(
    showMenu: Boolean,
    onDismiss: () -> Unit,
    textZoomLevel: Int,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
    onOpenInBrowser: (() -> Unit)?,
    onShare: () -> Unit,
    onGoBack: (() -> Unit)? = null,
    onGoHome: (() -> Unit)? = null,
    onGoForward: (() -> Unit)? = null
) {
    DropdownMenu(
        expanded = showMenu,
        onDismissRequest = onDismiss,
        shape = smoothCornerShape(16.dp)
    ) {
        // 额外导航项
        if (onGoBack != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.web_back)) },
                onClick = { onGoBack(); onDismiss() },
                leadingIcon = {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }
        if (onGoForward != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.web_forward)) },
                onClick = { onGoForward(); onDismiss() },
                leadingIcon = {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }
        if (onGoHome != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.web_wiki_home)) },
                onClick = { onGoHome(); onDismiss() },
                leadingIcon = { Icon(Icons.Default.Home, null, modifier = Modifier.size(20.dp)) }
            )
        }
        if (onGoBack != null || onGoForward != null || onGoHome != null) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        }

        if (onOpenInBrowser != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.page_browser)) },
                onClick = { onOpenInBrowser(); onDismiss() },
                leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, null, modifier = Modifier.size(20.dp)) }
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.ui_share)) },
            onClick = { onShare(); onDismiss() },
            leadingIcon = { Icon(Icons.Outlined.Share, null, modifier = Modifier.size(20.dp)) }
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        DropdownMenuItem(
            text = { Text(stringResource(R.string.web_larger)) },
            onClick = { onZoomIn(); onDismiss() },
            leadingIcon = { Icon(Icons.Outlined.ZoomIn, null, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                Text(
                    stringResource(R.string.wiki_browser_zoom_percent, textZoomLevel), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.web_smaller)) },
            onClick = { onZoomOut(); onDismiss() },
            leadingIcon = { Icon(Icons.Outlined.ZoomOut, null, modifier = Modifier.size(20.dp)) }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.web_reset_zoom)) },
            onClick = { onResetZoom(); onDismiss() },
            enabled = textZoomLevel != 100,
            leadingIcon = { Icon(Icons.Outlined.RestartAlt, null, modifier = Modifier.size(20.dp)) }
        )
    }
}
