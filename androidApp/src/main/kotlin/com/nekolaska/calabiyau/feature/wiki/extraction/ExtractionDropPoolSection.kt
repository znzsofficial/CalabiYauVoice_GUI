package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropArtworkIndex
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionDropPoolGroup

/** Each visible item is independently lazy, including after expanding a 300+ item pool. */
internal fun LazyListScope.extractionDropPoolSection(
    group: ExtractionDropPoolGroup, expanded: Boolean, onItemClick: ((String) -> Unit)? = null,
    artwork: DropArtworkIndex = DropArtworkIndex.Empty, exclusiveLabel: String? = null, onToggle: () -> Unit
) {
    item(key = "pool-heading:${group.key}", contentType = "pool-heading") {
        val texts = LocalResources.current
        val colors = MaterialTheme.colorScheme
        val shape = TacticalStyle.compactCardShape
        val canExpand = group.items.size > 8
        val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(DropMotion.reveal), label = "drop-pool-arrow")
        Surface(
            modifier = Modifier.dropItemMotion(this).fillMaxWidth().clip(shape).semantics { heading() }
                .then(if (canExpand) Modifier.clickable(
                    role = Role.Button,
                    onClickLabel = if (expanded) texts.getString(R.string.combat_collapse_items) else texts.getString(R.string.combat_show_all_items),
                    onClick = onToggle
                ).semantics { stateDescription = if (expanded) texts.getString(R.string.page_expanded) else texts.getString(R.string.combat_showing_first_8_items) } else Modifier),
            shape = shape,
            color = colors.surfaceContainer,
            border = TacticalStyle.cardBorder()
        ) {
            FlowRow(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.align(Alignment.CenterVertically).padding(end = 8.dp)) {
                    ExtractionDropQualityBadge(label = group.label, code = group.qualityCode ?: -1)
                }
                Text(
                    texts.getString(R.string.combat_possible_items_alt, group.items.size),
                    Modifier.align(Alignment.CenterVertically).then(if (canExpand) Modifier.padding(end = 8.dp) else Modifier),
                    style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                    fontWeight = FontWeight.SemiBold
                )
                if (canExpand) {
                    Row(
                        Modifier.align(Alignment.CenterVertically),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            if (expanded) texts.getString(R.string.page_collapse) else texts.getString(R.string.combat_show_all),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            Icons.Outlined.ExpandMore,
                            null,
                            Modifier.size(18.dp).rotate(rotation),
                            tint = colors.primary
                        )
                    }
                }
            }
        }
    }
    val occurrences = mutableMapOf<String, Int>()
    val visible = if (expanded) group.items else group.items.take(8)
    val keys = visible.map { text ->
        val occurrence = occurrences.getOrDefault(text, 0)
        occurrences[text] = occurrence + 1
        "${group.key.length}:${group.key}:${text.length}:$text:$occurrence"
    }
    items(count = visible.size, key = { "pool-item:${keys[it]}" }, contentType = { "pool-item" }) { index ->
        val name = visible[index]
        ExtractionDetailItemRow(
            modifier = Modifier.dropItemMotion(this),
            name = name,
            qualityLabel = group.label,
            qualityCode = group.qualityCode ?: -1,
            imageUrl = artwork.imageFor(name, group.label),
            secondaryBadge = exclusiveLabel?.takeIf { name in group.exclusiveItems },
            onClick = onItemClick?.let { { it(name) } }
        )
    }
}

@Composable
internal fun ExtractionDetailItemRow(
    name: String, qualityLabel: String, qualityCode: Int, imageUrl: String?, onClick: (() -> Unit)?,
    modifier: Modifier = Modifier, secondaryBadge: String? = null
) {
    val texts = LocalResources.current
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    TacticalCard(
        modifier = modifier.then(
            if (onClick == null) Modifier else Modifier.semantics {
                role = Role.Button
                onClick(label = texts.getString(R.string.combat_view_item_sources), action = null)
            }
        ),
        onClick = onClick?.let { click -> { focus.clearFocus(); click() } },
        compact = true
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ExtractionDropThumbnail(
                qualityCode = qualityCode,
                imageUrl = imageUrl,
                modifier = Modifier.size(48.dp)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = MaterialTheme.typography.bodyLarge.tacticalTabular(), fontWeight = FontWeight.Medium)
                if (qualityLabel.isNotBlank() || secondaryBadge != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (qualityLabel.isNotBlank()) ExtractionDropQualityBadge(label = qualityLabel, code = qualityCode)
                        secondaryBadge?.let { TacticalBadge(texts.extractionLabel(it), dotColor = colors.tertiary) }
                    }
                }
            }
            if (onClick != null) Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.onSurfaceVariant
            )
        }
    }
}
