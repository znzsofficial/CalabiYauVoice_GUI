package com.nekolaska.calabiyau.feature.wiki.game

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTabRow
import com.nekolaska.calabiyau.core.ui.WikiRichText
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock.Kind
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileRankedSeason
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileRankedSections
import com.nekolaska.calabiyau.feature.wiki.hub.LocalHasWallpaper

private enum class RankPanel(val title: Int) { SEASONS(R.string.catalog_ui_seasons), RULES(R.string.catalog_ui_rank_rules) }
private val rangeSeparator = Regex("\\s*[~～—–]\\s*")
private val chineseDateTime = Regex("""^(\d{4})年(\d{2})月(\d{2})日\s*(\d{2}:\d{2})$""")

@Composable
internal fun MobileRankedModeReader(ranked: MobileRankedSections, onOpenLink: (String) -> Unit) {
    var panel by rememberSaveable { mutableStateOf(RankPanel.SEASONS) }
    val readingStates = rememberSaveableStateHolder()
    val hasWallpaper = LocalHasWallpaper.current
    val colors = MaterialTheme.colorScheme
    val selectedColor = if (hasWallpaper) colors.onSurface else TabRowDefaults.primaryContentColor
    val unselectedColor = colors.onSurfaceVariant
    Column(Modifier.fillMaxSize()) {
        AppTabRow(
            selectedTabIndex = panel.ordinal,
            containerColor = if (hasWallpaper) Color.Transparent else colors.background,
            indicatorColor = selectedColor
        ) {
            RankPanel.entries.forEach { item ->
                Tab(
                    selected = item == panel,
                    onClick = { panel = item },
                    text = { Text(stringResource(item.title)) },
                    selectedContentColor = selectedColor,
                    unselectedContentColor = unselectedColor
                )
            }
        }
        readingStates.SaveableStateProvider(panel.name) {
            when (panel) {
                RankPanel.SEASONS -> MobileSeasonList(ranked, onOpenLink)
                RankPanel.RULES -> FieldGuideChapterPage(ranked.rules, onOpenLink)
            }
        }
    }
}

@Composable
private fun MobileSeasonList(ranked: MobileRankedSections, onOpenLink: (String) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(AppSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
    ) {
        item("season-heading") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                MobileModesHeading(stringResource(R.string.catalog_ui_season_dates))
                ranked.rewardsSource?.let { ModeWikiLink(stringResource(R.string.catalog_ui_rewards), it, onOpenLink) }
            }
        }
        itemsIndexed(ranked.seasons, key = { index, season -> "season:$index:${season.title}" }) { index, season ->
            MobileSeasonCard(season, highlighted = index == 0, onOpenLink = onOpenLink)
        }
        if (ranked.rewardNotes.isNotEmpty() || ranked.unmatchedRewards.isNotEmpty()) item("other-rewards") {
            Column(Modifier.padding(top = AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                MobileModesHeading(stringResource(R.string.catalog_ui_season_rewards))
                ranked.rewardNotes.forEach { block ->
                    val isHeading = block.kind == Kind.HEADING
                    val modifier = if (isHeading) Modifier.semantics { heading() } else Modifier
                    WikiRichText(block.content, onOpenLink, modifier, heading = isHeading)
                }
                ranked.unmatchedRewards.forEach { reward -> ModeWikiLink(reward.title, reward.url, onOpenLink) }
            }
        }
        ranked.dateSource?.let { url ->
            item("dates-source") { ModeWikiLink(stringResource(R.string.catalog_ui_dates_source), url, onOpenLink) }
        }
    }
}

@Composable
private fun MobileSeasonCard(season: MobileRankedSeason, highlighted: Boolean, onOpenLink: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.card,
        color = if (highlighted) colors.surfaceContainerHigh else colors.surfaceContainerLow,
        contentColor = colors.onSurface
    ) { SeasonCardContent(season, onOpenLink) }
}

@Composable
private fun SeasonCardContent(season: MobileRankedSeason, onOpenLink: (String) -> Unit) {
    Column(Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        Text(season.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val dates = remember(season.period) { season.period.split(rangeSeparator, limit = 2) }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (dates.size != 2 || dates.any(String::isBlank)) {
                Text(season.period, style = MaterialTheme.typography.bodyMedium.tacticalTabular())
            } else if (maxWidth >= 376.dp && LocalDensity.current.fontScale <= 1.2f) {
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                    SeasonDate(stringResource(R.string.catalog_ui_start), dates[0], Modifier.weight(1f))
                    SeasonDate(stringResource(R.string.catalog_ui_end), dates[1], Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                    SeasonDate(stringResource(R.string.catalog_ui_start), dates[0])
                    SeasonDate(stringResource(R.string.catalog_ui_end), dates[1])
                }
            }
        }
        season.rewardUrl?.let { url ->
            val rewardLabel = stringResource(R.string.catalog_ui_rank_label, season.title)
            ModeWikiLink(stringResource(R.string.catalog_ui_rank_rewards), url, onOpenLink, modifier = Modifier.semantics {
                onClick(label = rewardLabel, action = null)
            })
        }
    }
}

@Composable
private fun SeasonDate(label: String, value: String, modifier: Modifier = Modifier) {
    val display = remember(value) {
        chineseDateTime.matchEntire(value)?.destructured?.let { [year, month, day, time] -> "$year-$month-$day $time" } ?: value
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(display, style = MaterialTheme.typography.bodyMedium.tacticalTabular())
    }
}
