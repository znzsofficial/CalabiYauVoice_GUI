package com.nekolaska.calabiyau.core.ui

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** [title] describes the affected group; [retryLabel] names the recovery action. */
@Composable
internal fun WikiListGroupError(
    message: String,
    loading: Boolean,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.core_ui_group_error),
    retryLabel: String = stringResource(R.string.core_ui_retry),
    supportingText: String? = null,
    tactical: Boolean = false,
    onRetry: () -> Unit
) = WikiErrorCard(
    message = message,
    loading = loading,
    title = title,
    modifier = modifier,
    retryLabel = retryLabel,
    supportingText = supportingText,
    tactical = tactical,
    onRetry = onRetry
)

/** [title] and [supportingText] are visible on the card; [message] is only shown on request. */
@Composable
internal fun WikiErrorCard(
    message: String,
    loading: Boolean,
    title: String,
    modifier: Modifier = Modifier,
    retryLabel: String = stringResource(R.string.core_ui_retry),
    supportingText: String? = null,
    tactical: Boolean = false,
    onRetry: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val buttonShape = if (tactical) TacticalStyle.tileShape else AppShapes.capsule
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = if (tactical) TacticalStyle.compactCardShape else AppShapes.compactCard,
        color = if (tactical) colors.surfaceContainerLow else colors.surfaceContainer,
        contentColor = colors.onSurface,
        border = if (tactical) TacticalStyle.cardBorder() else null
    ) {
        Column(
            modifier = Modifier.padding(
                start = AppSpacing.large,
                end = AppSpacing.large,
                top = AppSpacing.large,
                bottom = if (loading) AppSpacing.large else AppSpacing.xSmall
            ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(AppSizes.iconMedium),
                        strokeWidth = AppSpacing.tiny,
                        color = colors.onSurfaceVariant
                    )
                } else {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(AppSizes.iconMedium),
                        tint = colors.error
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                    Text(
                        if (loading) stringResource(R.string.core_ui_loading) else title,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!loading && !supportingText.isNullOrBlank()) {
                        Text(supportingText, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (!loading) {
                ErrorStateActions(title, message, onRetry, retryLabel = retryLabel, buttonShape = buttonShape)
            }
        }
    }
}

@Composable
internal fun ErrorStateActions(
    title: String,
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.Start,
    retryLabel: String = stringResource(R.string.core_ui_retry),
    buttonShape: Shape = AppShapes.capsule
) {
    val details = message.takeIf { it.isNotBlank() && it.trim() != title.trim() }
    if (onRetry == null && details == null) return

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap, alignment),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
    ) {
        if (onRetry != null) {
            FilledTonalButton(onClick = onRetry, shape = buttonShape) { Text(retryLabel) }
        }
        if (details != null) {
            key(title, details) {
                ErrorDetailsButton(
                    details,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    buttonShape = buttonShape
                )
            }
        }
    }
}

@Composable
internal fun ErrorDetailsButton(
    message: String,
    contentColor: Color = MaterialTheme.colorScheme.primary,
    buttonShape: Shape = AppShapes.capsule
) {
    val detail = remember(message) { boundedErrorDetail(message) }
    if (detail.isBlank()) return
    var showDetails by remember(message) { mutableStateOf(false) }
    TextButton(
        onClick = { showDetails = true },
        shape = buttonShape,
        colors = ButtonDefaults.textButtonColors(contentColor = contentColor)
    ) {
        Text(stringResource(R.string.core_ui_details))
    }
    if (showDetails) {
        val strings = LocalResources.current
        val copy = rememberPlainTextClipboardCopier()
        AlertDialog(
            onDismissRequest = { showDetails = false },
            shape = AppShapes.dialog,
            title = { Text(stringResource(R.string.core_ui_details), style = AppTextStyles.dialogTitle) },
            text = {
                Text(
                    detail,
                    modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text(stringResource(R.string.core_ui_close)) } },
            dismissButton = { TextButton(onClick = { copy(strings.getString(R.string.core_ui_details), detail) }) { Text(stringResource(R.string.core_ui_copy)) } }
        )
    }
}

private const val MAX_ERROR_DETAIL_LENGTH = 8_000
private const val BIDI_CONTROLS = "\u061C\u200E\u200F\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069"

internal fun boundedErrorDetail(message: String): String = buildString {
    for (character in message.take(MAX_ERROR_DETAIL_LENGTH)) {
        if (character == '\n' || character == '\t') append(character)
        else if (!character.isISOControl() && character !in BIDI_CONTROLS) append(character)
    }
    if (message.length > MAX_ERROR_DETAIL_LENGTH) append("\n…")
}

/** Only technical identifiers may be copied; response text may contain user data or private paths. */
internal fun data.ApiResult.Error.wikiDiagnostic(strings: android.content.res.Resources): String = buildList {
    httpStatus?.takeIf { it in 100..599 }?.let { add("HTTP $it") }
    apiCode?.takeIf { it.length in 1..64 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_' } }
        ?.let { add("Wiki: $it") }
    val reason = kind.wikiReason()
    if (reason != null) add(strings.getString(reason))
}.joinToString("\n")

internal fun data.ErrorKind.wikiReason(): Int? = when (this) {
    data.ErrorKind.NETWORK -> R.string.core_ui_network
    data.ErrorKind.TIMEOUT -> R.string.core_ui_timeout
    data.ErrorKind.CDN_BLOCKED -> R.string.core_ui_restricted
    data.ErrorKind.PARSE -> R.string.core_ui_parse
    data.ErrorKind.NOT_FOUND -> R.string.core_ui_missing_data
    data.ErrorKind.UNKNOWN -> null
}
