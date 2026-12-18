package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataSection

@Composable
internal fun WeaponSupplementaryCard(
    title: String,
    sections: List<WeaponDataSection>,
    diagramCount: Int = 0,
    initiallyExpanded: Boolean = false,
    diagrams: @Composable () -> Unit = {}
) {
    val texts = LocalResources.current
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val itemCount = sections.sumOf { it.values.size } + diagramCount
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "weaponSuppChevron"
    )
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 整行可点击折叠头 + 条数胶囊，替代孤立文本按钮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(AppShapes.chip)
                    .clickable(role = Role.Button, onClickLabel = if (expanded) texts.getString(R.string.page_collapse) else texts.getString(R.string.combat_expand)) { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) texts.getString(R.string.page_expanded) else texts.getString(R.string.csv_collapsed) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                ) {
                    Box(Modifier.align(Alignment.CenterVertically)) { SectionTitle(Icons.Outlined.Info, title) }
                    Surface(
                        shape = AppShapes.capsule,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Text(
                            text = texts.getString(R.string.combat_items, itemCount),
                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation)
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing))
            ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                diagrams()
                val sharedNotices = sections.mapNotNull { it.notice.takeIf(String::isNotBlank) }.distinct()
                sharedNotices.forEach { notice ->
                    Surface(
                        shape = smoothCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            notice,
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                sections.forEach { section ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                texts.weaponLabel(section.title),
                                style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        val isProseBlock = section.title == "参考公式" || section.values.any { it.value.length > 24 }
                        if (isProseBlock) {
                            section.values.forEach { stat ->
                                Surface(
                                    shape = smoothCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            texts.weaponLabel(stat.label),
                                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            texts.weaponValue(stat.value),
                                            style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        } else {
                            WeaponSpecGrid(section.values.map { it.label to it.value })
                        }
                    }
                }
                }
            }
        }
    }
}
