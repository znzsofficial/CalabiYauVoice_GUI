package com.nekolaska.calabiyau.feature.character.detail

import android.content.res.Resources
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.OfflineBanner
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail

internal fun LazyListScope.characterSettings(
    detail: CharacterDetail, presentation: CharacterPresentation, measuredHeight: MutableIntState
) {
    val hasSettings = detail.settingSummary.isNotBlank() || detail.settingObserverQuote.isNotBlank() ||
        detail.relations.isNotEmpty() || detail.lifeInfo.isNotEmpty()
    detail.settingLoadError?.takeIf { presentation.showSettingLoadError }?.let { message ->
        item(key = "setting_error") {
            val strings = LocalResources.current
            WikiListGroupError(
                message = message,
                loading = presentation.settingsPending,
                title = if (hasSettings) strings.getString(R.string.page_lore_stale) else strings.getString(R.string.page_lore_error),
                modifier = Modifier.padding(horizontal = 16.dp),
                onRetry = presentation.retrySettings
            )
        }
    }
    // On return the article can arrive before its supplement. Keep the previous slot and its
    // measured height so the saved list offset isn't applied to the weapon or story instead.
    if (hasSettings || (presentation.settingsPending && measuredHeight.intValue > 0)) {
        item(key = "setting_extra") {
            if (hasSettings) {
                Column(Modifier.onSizeChanged { measuredHeight.intValue = it.height }) {
                    presentation.settingAge?.let { OfflineBanner(ageMs = it) }
                    Box(Modifier.padding(horizontal = 16.dp)) { SettingExtraCard(detail = detail) }
                }
            } else {
                val height = with(LocalDensity.current) { measuredHeight.intValue.toDp() }
                ShimmerBox(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(height), characterCardShape())
            }
        }
    }
}

internal fun LazyListScope.characterPersonalInfo(detail: CharacterDetail, strings: Resources) {
    val personalItems = buildList {
        val traitLabel = if (detail.crystalDossier != null) strings.getString(R.string.page_crystal_traits) else strings.getString(R.string.page_traits)
        if (detail.traits.isNotBlank()) add(traitLabel to detail.traits)
        if (detail.hobbies.isNotBlank()) add(strings.getString(R.string.page_hobbies) to detail.hobbies)
        if (detail.diet.isNotBlank()) add(strings.getString(R.string.page_diet) to detail.diet)
    }
    if (personalItems.isNotEmpty()) {
        item(key = "personal") {
            Box(Modifier.padding(horizontal = 16.dp)) { PersonalInfoCard(items = personalItems) }
        }
    }
}

@Composable
private fun PersonalInfoCard(items: List<Pair<String, String>>) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.Outlined.FavoriteBorder,
                title = strings.getString(R.string.page_personal)
            )
            Spacer(Modifier.height(14.dp))

            items.forEachIndexed { index, [label, value] ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun SettingExtraCard(detail: CharacterDetail) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.AutoMirrored.Outlined.Article,
                title = strings.getString(R.string.page_lore)
            )
            Spacer(Modifier.height(8.dp))
            Text(strings.getString(R.string.page_lore_source), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (detail.settingSummary.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    strings.getString(R.string.page_lore_intro),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    detail.settingSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (detail.settingObserverQuote.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    strings.getString(R.string.page_lore_quotes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    detail.settingObserverQuote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontStyle = FontStyle.Italic
                )
            }

            if (detail.relations.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Spacer(Modifier.height(16.dp))
                KeyValueSection(
                    title = strings.getString(R.string.page_relationships),
                    icon = Icons.Outlined.PeopleAlt,
                    items = detail.relations,
                    displayValue = { gameName(it) }
                )
            }

            if (detail.lifeInfo.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Spacer(Modifier.height(16.dp))
                KeyValueSection(
                    title = strings.getString(R.string.page_life),
                    icon = Icons.Outlined.Coffee,
                    items = detail.lifeInfo
                )
            }
        }
    }
}

@Composable
private fun KeyValueSection(
    title: String,
    icon: ImageVector,
    items: List<CharacterDetailApi.InfoPair>,
    displayValue: @Composable (String) -> String = { it }
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
    Spacer(Modifier.height(10.dp))

    items.forEachIndexed { index, item ->
        if (index > 0) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            )
        }
        Text(
            item.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            displayValue(item.value),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
