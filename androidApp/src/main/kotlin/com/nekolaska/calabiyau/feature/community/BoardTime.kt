package com.nekolaska.calabiyau.feature.community

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import java.text.SimpleDateFormat
import java.util.Date

@Composable
internal fun boardRelativeTime(epochSeconds: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val diff = System.currentTimeMillis() / 1000 - epochSeconds
    fun formatted(pattern: String) = SimpleDateFormat(pattern, locale).format(Date(epochSeconds * 1000))
    return when {
        diff < 60 -> stringResource(R.string.core_ui_now)
        diff < 3600 -> stringResource(R.string.core_ui_minutes, diff / 60)
        diff < 86400 -> stringResource(R.string.core_ui_hours, diff / 3600)
        diff < 172800 -> stringResource(R.string.core_ui_yesterday, formatted("HH:mm"))
        diff < 31536000 -> formatted("MM-dd HH:mm")
        else -> formatted("yyyy-MM-dd")
    }
}
