package com.nekolaska.calabiyau.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.core.os.LocaleListCompat
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes

@Composable
internal fun LanguageSetting() {
    var open by remember { mutableStateOf(false) }
    val selected = AppCompatDelegate.getApplicationLocales()[0]?.language.orEmpty()
    val choices = listOf("" to stringResource(R.string.language_system), "zh" to "简体中文", "en" to "English")
    val title = stringResource(R.string.language)
    SettingsItem(
        icon = Icons.Outlined.Translate,
        title = title,
        value = choices.firstOrNull { it.first == selected }?.second ?: choices.first().second,
        onClick = { open = true }
    )
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        shape = AppShapes.dialog,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup()) {
                for ([code, label] in choices) {
                    val active = selected == code
                    Row(
                        Modifier.fillMaxWidth().selectable(active, role = Role.RadioButton) {
                            open = false
                            if (!active) {
                                val tag = if (code == "zh") "zh-Hans" else code
                                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                            }
                        }.minimumInteractiveComponentSize(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(active, onClick = null)
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = { open = false }, shape = AppShapes.capsule) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}
