package com.nekolaska.calabiyau.feature.wiki.hub

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import data.SharedJson

private fun historyTerms(terms: List<String>) = terms.asSequence()
    .map(String::trim)
    .filter { it.length <= 100 && normalizeSearchText(it).isNotEmpty() && it.none(Char::isISOControl) }
    .distinctBy(::normalizeSearchText).take(8).toList()

internal class HubSearchHistory(stored: String?, private val persist: (String?) -> Unit) {
    var terms by mutableStateOf(historyTerms(runCatching {
        SharedJson.decodeFromString<List<String>>(stored ?: "[]")
    }.getOrDefault(emptyList())))
        private set

    fun submit(query: String) = update(historyTerms(listOf(query) + terms))
    fun remove(query: String) = update(terms - query)
    fun clear() = update(emptyList())

    private fun update(next: List<String>) {
        if (next == terms) return
        terms = next
        persist(next.takeIf { it.isNotEmpty() }?.let { SharedJson.encodeToString(it) })
    }
}

@Composable
internal fun rememberHubSearchHistory(): HubSearchHistory {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        val prefs = context.getSharedPreferences("wiki_hub_search", Context.MODE_PRIVATE)
        HubSearchHistory(runCatching { prefs.getString("queries", null) }.getOrNull()) { encoded ->
            prefs.edit { if (encoded == null) remove("queries") else putString("queries", encoded) }
        }
    }
}

@Composable
internal fun HubSearchHistoryRows(history: HubSearchHistory, onChoose: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.hub_search_history), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        TextButton(onClick = history::clear) { Text(stringResource(R.string.ui_clear_history)) }
    }
    history.terms.forEach { term ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Surface(onClick = { onChoose(term) }, modifier = Modifier.weight(1f), shape = smoothCornerShape(16.dp),
                color = colors.surfaceContainerHighest.copy(alpha = 0.55f)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.History, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                    Text(term, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = { history.remove(term) }) {
                Icon(Icons.Default.Close, stringResource(R.string.hub_remove_search, term), Modifier.size(18.dp))
            }
        }
    }
}
