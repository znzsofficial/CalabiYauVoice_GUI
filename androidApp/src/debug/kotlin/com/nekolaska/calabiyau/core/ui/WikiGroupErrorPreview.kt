package com.nekolaska.calabiyau.core.ui

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import data.ApiResult
import data.ErrorKind

@Preview(name = "列表错误 · 浅色", widthDp = 360, heightDp = 180, locale = "zh-rCN")
@Preview(name = "列表错误 · 窄屏大字号", widthDp = 320, heightDp = 240, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun WikiGroupErrorPreview() {
    WikiErrorPreviewSurface {
        WikiListGroupError(
            title = "图片未加载完整，仍可查看武器资料",
            message = "SocketTimeoutException: Read timed out",
            loading = false,
            modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
            onRetry = {}
        )
    }
}

@Preview(name = "首开失败 · 短屏大字号", widthDp = 320, heightDp = 170, fontScale = 2f, locale = "zh-rCN")
@Composable
internal fun WikiInitialErrorPreview() {
    WikiErrorPreviewSurface {
        ErrorState(message = "未读到预期的 Wiki 章节", kind = ErrorKind.PARSE, onRetry = {})
    }
}

@Preview(name = "离线刷新失败 · 窄屏大字号", widthDp = 320, heightDp = 240, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun WikiRetainedErrorPreview() {
    val failure = ApiResult.Error("SocketTimeoutException: Read timed out", ErrorKind.TIMEOUT)
    WikiErrorPreviewSurface {
        WikiErrorCard(
            message = failure.message,
            loading = false,
            title = androidx.compose.ui.res.stringResource(retainedWikiPageError(failure.kind)),
            modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
            supportingText = offlineDataLabel(7_200_000L),
            onRetry = {}
        )
    }
}

@Composable
private fun WikiErrorPreviewSurface(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize(), content = content)
    }
}
