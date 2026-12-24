package com.nekolaska.calabiyau.feature.community

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.wiki.CookieSessionGuard
import com.nekolaska.calabiyau.core.wiki.CustomProfileEditDialog
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import com.nekolaska.calabiyau.core.wiki.WikiUserApi
import com.nekolaska.calabiyau.core.wiki.accountError
import data.ApiResult
import data.CustomUserApi
import data.CustomUserProfile

internal class BoardProfileEditor(val user: WikiUserApi.UserInfo, val ticket: CookieSessionGuard.Ticket)

internal fun MessageBoardState.beginProfileEditor(): BoardProfileEditor? {
    val user = userInfo ?: return null
    val cookie = WikiAuthHelper.getWikiCookies() ?: return null
    val ticket = WikiAuthHelper.beginCookieRequest(cookie)
    if (ticket.revision != sessionVersion || !WikiAuthHelper.isCurrentRequest(ticket)) return null
    return BoardProfileEditor(user, ticket)
}

@Composable
internal fun BoardProfileEditorDialog(
    editor: BoardProfileEditor,
    board: MessageBoardState,
    isOpen: () -> Boolean,
    close: () -> Unit,
    onSaved: (CustomUserProfile) -> Unit
) {
    val user = editor.user
    val ticket = editor.ticket
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(attempt) { mutableStateOf<ApiResult<CustomUserProfile?>?>(null) }
    LaunchedEffect(attempt) {
        val response = CustomUserApi.fetchProfileForEdit(user.id)
        if (!isOpen()) return@LaunchedEffect
        result = if (!WikiAuthHelper.isCurrentRequest(ticket) ||
            (response is ApiResult.Success && !board.acceptProfile(user.id, ticket.revision, response.value))) {
            board.syncIdentity()
            ApiResult.Error("Profile owner changed", apiCode = "IDENTITY_CHANGED")
        } else response
    }
    val current = result
    if (current is ApiResult.Success) {
        CustomProfileEditDialog(
            currentProfile = current.value, bid = user.name, wikiUserId = user.id,
            editorSession = ticket, isOpen = isOpen, onDismiss = close,
            onSaved = { saved ->
                if (isOpen()) {
                    board.acceptProfile(user.id, ticket.revision, saved)
                    onSaved(saved)
                    close()
                }
            }
        )
        return
    }
    val failure = current as? ApiResult.Error
    AlertDialog(
        onDismissRequest = close,
        shape = AppShapes.dialog,
        title = { Text(stringResource(if (failure == null) R.string.ui_edit_profile else R.string.core_ui_profile_error)) },
        text = {
            if (failure == null) LinearProgressIndicator()
            else Text(LocalResources.current.accountError(failure))
        },
        confirmButton = {
            if (failure != null && failure.apiCode != "IDENTITY_CHANGED") {
                FilledTonalButton({ attempt++ }) { Text(stringResource(R.string.core_ui_retry)) }
            }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.core_ui_cancel)) } }
    )
}
