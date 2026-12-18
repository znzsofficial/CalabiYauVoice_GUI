package com.nekolaska.calabiyau.feature.wiki.extraction.workshop

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionFixedSheet
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionOriginalButton
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionSheetFooter

internal val WorkshopListPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
internal val WorkshopRecipeListPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp)
internal val WorkshopListSpacing = Arrangement.spacedBy(8.dp)
private val WorkshopCardPadding = 12.dp
internal val WorkshopRecipeArtworkSize = Modifier.size(width = 64.dp, height = 52.dp)
internal val WorkshopRoomIconSize = 38.dp
internal val WorkshopSearchModifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
internal val WorkshopChoiceBarModifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
internal const val WORKSHOP_RECIPE_NOTES_LABEL = "配方说明"
internal const val WORKSHOP_ROOM_NOTES_LABEL = "舱室说明"

@Composable
internal fun WorkshopListHeader(count: String, action: String, onClick: () -> Unit) {
    WorkshopListHeaderLayout(
        count = { WorkshopCaption(count) },
        action = {
            OutlinedButton(
                onClick = onClick,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = TacticalStyle.tileShape,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                border = TacticalStyle.cardBorder(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(action, style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@Composable
internal fun WorkshopListHeaderLayout(count: @Composable () -> Unit, action: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.padding(end = 8.dp), contentAlignment = Alignment.CenterStart) { count() }
        action()
    }
}

@Composable
internal fun WorkshopLinkedCardContent(
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit = {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(AppSizes.iconSmall),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    },
    content: @Composable ColumnScope.() -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(WorkshopCardPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        leading()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
        trailing()
    }
}

@Composable
internal fun WorkshopLabels(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) { content() }
}

@Composable
internal fun WorkshopChoiceRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) { content() }
}

@Composable
internal fun WorkshopNoteCard(content: @Composable () -> Unit) {
    TacticalCard(compact = true, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Box(Modifier.fillMaxWidth().padding(horizontal = WorkshopCardPadding, vertical = 10.dp)) { content() }
    }
}

@Composable
internal fun WorkshopInfoCardContent(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(WorkshopCardPadding),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

@Composable
internal fun WorkshopCaption(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
internal fun WorkshopSheet(onOriginal: () -> Unit, onDismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    val texts = LocalResources.current
    ExtractionFixedSheet(
        onDismiss = onDismiss,
        footer = {
            ExtractionSheetFooter(texts.getString(R.string.core_ui_close), onDismiss) {
                ExtractionOriginalButton(onOriginal)
            }
        },
        content = content
    )
}
