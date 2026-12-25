package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppDropdownMenu
import com.nekolaska.calabiyau.core.ui.BackNavButton

private const val PASSPORT = "https://passport.bilibili.com/login?gourl=https%3A%2F%2Fwiki.biligame.com%2Fklbq%2F"

internal enum class WikiLoginMode(val label: Int, val startUrl: String, val desktop: Boolean?) {
    Desktop(R.string.signin_desktop, PASSPORT, true),
    Mobile(R.string.signin_mobile, PASSPORT, false),
    Wiki(R.string.signin_wiki, WIKI_HOME_URL, null)
}

@Composable
internal fun WikiLoginScreen(onExit: () -> Unit) {
    var mode by rememberSaveable { mutableStateOf(WikiLoginMode.Desktop) }
    // A fresh view per mode keeps the temporary browser profile out of normal Wiki browsing.
    key(mode) {
        WikiWebViewScreen(
            initialUrl = mode.startUrl,
            useTopBarMode = true,
            onExitWiki = onExit,
            loginMode = mode,
            onChangeLoginMode = { mode = it }
        )
    }
}

@Composable
internal fun WikiLoginBar(
    mode: WikiLoginMode,
    onChange: (WikiLoginMode) -> Unit,
    onExit: () -> Unit,
    onReturnToWiki: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth().statusBarsPadding().padding(end = 8.dp)) {
        val compact = maxWidth < 360.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackNavButton(onClick = onExit)
            Box(Modifier.weight(1f)) {
                LoginModeMenu(mode, onChange)
            }
            val returnLabel = stringResource(R.string.signin_return)
            if (compact) {
                IconButton(onClick = onReturnToWiki) {
                    Icon(Icons.Outlined.Home, contentDescription = returnLabel)
                }
            } else {
                TextButton(onClick = onReturnToWiki) { Text(returnLabel) }
            }
        }
    }
}

@Composable
private fun LoginModeMenu(mode: WikiLoginMode, onChange: (WikiLoginMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    FilledTonalButton(
        onClick = { expanded = true },
        contentPadding = PaddingValues(start = 16.dp, end = 8.dp)
    ) {
        Text(
            stringResource(mode.label),
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            Icons.Filled.ArrowDropDown,
            contentDescription = null,
            modifier = Modifier.padding(start = 4.dp).size(20.dp).rotate(if (expanded) 180f else 0f)
        )
    }
    AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        WikiLoginMode.entries.forEach { choice ->
            val active = mode == choice
            DropdownMenuItem(
                modifier = Modifier.semantics { selected = active },
                text = { Text(stringResource(choice.label)) },
                trailingIcon = { if (active) Icon(Icons.Filled.Check, contentDescription = null) },
                onClick = {
                    expanded = false
                    if (!active) onChange(choice)
                }
            )
        }
    }
}
