package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.CatalogEmptyResults
import com.nekolaska.calabiyau.core.ui.SelectionOptionRow
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData

@Composable
internal fun MapModePickerSkeleton() {
    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    ShimmerBox(
        Modifier.fillMaxWidth().height(maxOf(48.dp, labelHeight + 20.dp)),
        shape = AppShapes.card
    )
}

@Composable
internal fun MapModePicker(modes: List<GameModeData>, selected: Int, isActive: Boolean, onSelect: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val mode = hubModeName(modes[selected].displayName)
    val modeDescription = stringResource(R.string.hub_selected_mode, mode)
    val modeLabel = stringResource(R.string.hub_map_mode)
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val containerColor = remember(colors.surfaceContainerHigh, colors.onSurface, colors.onSurfaceVariant, hasWallpaper) {
        if (hasWallpaper) hubReadableTint(colors.surfaceContainerHigh, colors.onSurface, 0.84f, colors.onSurfaceVariant)
        else colors.surfaceContainerHigh
    }
    Surface(
        onClick = { if (isActive) open = true },
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.Button; contentDescription = modeDescription },
        shape = smoothCornerShape(24.dp),
        color = containerColor,
        contentColor = colors.onSurface
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.Tune,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.primary
            )
            BoxWithConstraints(Modifier.weight(1f)) {
                val style = MaterialTheme.typography.bodyMedium
                val full = buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.onSurfaceVariant, fontWeight = FontWeight.Normal)) {
                        append(modeLabel)
                        append(" ")
                    }
                    withStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.SemiBold)) { append(mode) }
                }
                if (rememberTextMeasurer().measure(full, style, softWrap = false).size.width <= constraints.maxWidth) {
                    Text(full, style = style)
                } else {
                    Text(mode, style = style, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.onSurfaceVariant
            )
        }
    }
    if (open && isActive) {
        var query by rememberSaveable { mutableStateOf("") }
        val matches = remember(modes, query) { matchingMapModes(modes, query) }
        WikiSelectionSheet(
            stringResource(R.string.hub_map_mode),
            onDismiss = { open = false },
            query = query,
            onQueryChange = { query = it },
            searchPlaceholder = stringResource(R.string.hub_search_modes)
        ) {
            if (matches.isEmpty()) item { CatalogEmptyResults(message = stringResource(R.string.hub_no_matching_modes), onClear = { query = "" }) }
            items(matches, key = { it.value.templateName }) { [index, mode] ->
                SelectionOptionRow(label = hubModeName(mode.displayName), selected = index == selected, onClick = {
                    onSelect(index)
                    open = false
                })
            }
        }
    }
}

/** Keep the source index: choosing row 0 of a filtered list need not select mode 0. */
internal fun matchingMapModes(modes: List<GameModeData>, query: String): List<IndexedValue<GameModeData>> {
    val term = normalizeSearchText(query)
    return modes.withIndex().filter { [_, mode] ->
        term.isEmpty() || listOfNotNull(mode.displayName, mode.templateName, hubEnglishName(mode.displayName))
            .any { term in normalizeSearchText(it) }
    }
}
