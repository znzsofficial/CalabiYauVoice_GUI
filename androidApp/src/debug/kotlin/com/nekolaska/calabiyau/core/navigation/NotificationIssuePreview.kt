package com.nekolaska.calabiyau.core.navigation

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.nekolaska.calabiyau.core.ui.AppSpacing

@Preview(name = "回复通知 · 大字号", widthDp = 320, heightDp = 200, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun NotificationIssuePreview() {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.padding(AppSpacing.screen)) {
                NotificationIssueCard(
                    issue = NotificationIssue(NotificationFailure.MARK_READ, data.ApiResult.Error("", data.ErrorKind.TIMEOUT)),
                    retainingItems = true,
                    loading = false,
                    onDismiss = {},
                    onRecover = {}
                )
            }
        }
    }
}
