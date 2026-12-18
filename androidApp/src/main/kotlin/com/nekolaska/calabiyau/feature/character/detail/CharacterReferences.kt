package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail

internal fun LazyListScope.characterReferences(
    detail: CharacterDetail,
    onOpenBalanceTrend: ((String) -> Unit)?,
    onOpenWikiUrl: (String) -> Unit
) {
    if (detail.isSuperstring && onOpenBalanceTrend != null) {
        item(key = "balance_trend") {
            BalanceTrendEntry(onClick = { onOpenBalanceTrend(detail.name) })
        }
    }

    // ── 更新改动历史 ──
    if (detail.updateHistory.isNotEmpty()) {
        item(key = "update_history") {
            Box(Modifier.padding(horizontal = 16.dp)) { UpdateHistoryCard(history = detail.updateHistory) }
        }
    }

    // ── 子页面导航 ──
    if (detail.subPages.isNotEmpty()) {
        item(key = "sub_pages") {
            Box(Modifier.padding(horizontal = 16.dp)) {
                SubPagesCard(
                    subPages = detail.subPages,
                    onOpenWikiUrl = onOpenWikiUrl
                )
            }
        }
    }
}

@Composable
private fun SubPagesCard(
    subPages: List<CharacterDetailApi.SubPage>,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.AutoMirrored.Outlined.Article,
                title = strings.getString(R.string.page_more)
            )
            Spacer(Modifier.height(8.dp))

            subPages.forEachIndexed { index, page ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                    )
                }
                Surface(
                    onClick = { onOpenWikiUrl(page.wikiUrl) },
                    shape = smoothCornerShape(14.dp),
                    color = Color.Transparent
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val icon = when {
                            page.displayName.contains("语音") -> Icons.Outlined.RecordVoiceOver
                            page.displayName.contains("誓约") -> Icons.Outlined.FavoriteBorder
                            page.displayName.contains("画廊") || page.displayName.contains("时装") -> Icons.Outlined.PhotoLibrary
                            page.displayName.contains("档案") -> Icons.Outlined.FolderOpen
                            page.displayName.contains("武器") -> Icons.Outlined.GpsFixed
                            else -> Icons.AutoMirrored.Outlined.Article
                        }
                        Surface(
                            modifier = Modifier.size(34.dp),
                            shape = smoothCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            gameName(page.displayName),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BalanceTrendEntry(onClick: () -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = characterCardShape(),
        colors = characterCardColors()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(smoothCornerShape(12.dp)).background(colors.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Timeline, contentDescription = null,
                    modifier = Modifier.size(18.dp), tint = colors.onPrimaryContainer
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(strings.getString(R.string.page_agent_trend), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(strings.getString(R.string.page_six_seasons), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun UpdateHistoryCard(history: List<CharacterDetailApi.UpdateEntry>) {
    val strings = LocalResources.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    // 默认只显示前 3 条
    val visibleHistory = if (expanded) history else history.take(3)
    val bulletTopPadding = with(LocalDensity.current) {
        ((MaterialTheme.typography.bodySmall.lineHeight.toDp() - 5.dp) / 2).coerceAtLeast(0.dp)
    }

    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.Outlined.History,
                title = strings.getString(R.string.page_history)
            )
            Spacer(Modifier.height(12.dp))

            visibleHistory.forEach { entry ->
                // 日期标题
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = AppShapes.capsule,
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Text(
                        entry.date,
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                // 改动条目
                entry.changes.forEach { change ->
                    Row(
                        Modifier.padding(start = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(end = 8.dp, top = bulletTopPadding)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        Text(
                            change,
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
            }

            // 展开/收起按钮
            if (history.size > 3) {
                TextButton(
                    onClick = { expanded = !expanded },
                    shape = AppShapes.capsule,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        if (expanded) strings.getString(R.string.page_collapse) else strings.getString(R.string.page_updates, history.size),
                        style = MaterialTheme.typography.labelLarge.tacticalTabular()
                    )
                }
            }
        }
    }
}
