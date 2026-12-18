package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Publish
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ErrorStateActions
import com.nekolaska.calabiyau.core.ui.SimpleDropdownSelector
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.ui.wikiDiagnostic
import com.nekolaska.calabiyau.feature.wiki.bio.model.CardPageData
import com.nekolaska.calabiyau.feature.wiki.bio.model.DeckCardOption

@Composable
internal fun DeckShareComposerCard(
    session: BioDeckSession,
    data: CardPageData,
    isLoadingCardMap: Boolean,
    onReloadCardMap: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val editor = session.editor
    val cardMap = data.deckCardMap
    val cardMapError = data.deckEditorError
    val isLoggedIn = session.isLoggedIn
    val isSubmitting = session.isSubmitting
    val isExpanded = session.expanded
    val texts = LocalResources.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "composerChevron"
    )

    with(editor) {
        val factionOptions = remember(cardMap) { deckFactions(cardMap) }
        val cards = remember(cardMap, selectedFaction) { cardMap[selectedFaction].orEmpty() }
        val defaultCards = remember(cards) { cards.filter { it.isDefault } }
        val cardById = remember(cards) { cards.filter { it.cardId.isNotBlank() }.associateBy { it.cardId } }

        val mergedSelectedIds = editor.selection(cards)
        val unindexedCards = mergedSelectedIds.mapNotNull { cardById[it] }.filter { it.index < 0 }
        var allowCardListOnly by rememberSaveable(selectedFaction, mergedSelectedIds) { mutableStateOf(false) }

        val rarityCounts = remember(mergedSelectedIds, cardById) {
            editor.rarityCounts(cards)
        }
        val threshold = remember(selectedFaction) { DECK_RARITY_THRESHOLDS[selectedFaction].orEmpty() }
        val customCount = (mergedSelectedIds.size - defaultCards.size).coerceAtLeast(0)

        TacticalCard(accentColor = MaterialTheme.colorScheme.primary) {
            Column(
                modifier = Modifier.padding(AppSpacing.cardContent),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TacticalStyle.tileShape)
                        .clickable { session.expanded = !isExpanded }
                        .heightIn(min = 48.dp)
                        .padding(vertical = 2.dp)
                ) {
                    TacticalFramedIcon(Icons.Outlined.Publish, highlighted = true)
                    Spacer(Modifier.width(AppSpacing.large))
                    Column(Modifier.weight(1f)) {
                        Text(texts.getString(R.string.combat_publish_a_deck_beta), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = when {
                                !isLoggedIn -> texts.getString(R.string.combat_expand_to_sign_in_to_the_wiki)
                                customCount > 0 -> texts.getString(R.string.combat_custom_cards_selected, customCount)
                                else -> texts.getString(R.string.combat_expand_to_import_a_code_or_edit)
                            },
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = if (isExpanded) texts.getString(R.string.page_collapse) else texts.getString(R.string.combat_expand),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.rotate(chevronRotation)
                    )
                }

                AnimatedVisibility(visible = isExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                        if (!isLoggedIn) {
                            Surface(
                                shape = TacticalStyle.tileShape,
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        texts.getString(R.string.combat_sign_in_to_the_wiki_to_continue),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(onClick = { onOpenWikiUrl("https://wiki.biligame.com/wiki/Special:UserLogin?returnto=%E6%99%B6%E6%BA%90%E6%84%9F%E6%9F%93%E5%8D%A1%E7%BB%84%E5%88%86%E4%BA%AB") }, shape = TacticalStyle.tileShape) { Text(texts.getString(R.string.combat_sign_in)) }
                                        OutlinedButton(onClick = session::refreshLogin, shape = TacticalStyle.tileShape) { Text(texts.getString(R.string.ui_refresh)) }
                                    }
                                }
                            }
                        }

                        if (isLoadingCardMap) {
                            Text(texts.getString(R.string.combat_loading_cards), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else if (cardMapError != null) {
                            WikiListGroupError(
                                message = cardMapError,
                                loading = false,
                                title = texts.getString(R.string.combat_could_not_load_cards_for_the_deck),
                                modifier = Modifier,
                                tactical = true,
                                onRetry = onReloadCardMap
                            )
                        }

                        OutlinedTextField(
                            value = deckName,
                            onValueChange = { deckName = it },
                            label = { Text(texts.getString(R.string.combat_deck_name)) },
                            singleLine = true,
                            shape = TacticalStyle.tileShape,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = author,
                            onValueChange = { author = it },
                            label = { Text(texts.getString(R.string.combat_author)) },
                            singleLine = true,
                            shape = TacticalStyle.tileShape,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (factionOptions.isNotEmpty()) {
                            val factionByLabel = factionOptions.associateBy { texts.bioFactionName(it) }
                            SimpleDropdownSelector(
                                label = texts.getString(R.string.combat_faction),
                                options = factionByLabel.keys.toList(),
                                selected = texts.bioFactionName(selectedFaction),
                                onSelected = { label -> factionByLabel[label]?.let { selectFaction(it) } }
                            )
                        }

                        OutlinedTextField(
                            value = intro,
                            onValueChange = { intro = it },
                            label = { Text(texts.getString(R.string.combat_deck_description)) },
                            shape = TacticalStyle.tileShape,
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = shareCodeInput,
                                onValueChange = { shareCodeInput = it },
                                label = { Text(texts.getString(R.string.combat_import_share_code), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                placeholder = { Text(texts.getString(R.string.combat_paste_share_code), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                singleLine = true,
                                shape = TacticalStyle.tileShape,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                            onClick = { session.importCode(cards) },
                                shape = TacticalStyle.tileShape
                            ) { Text(texts.getString(R.string.combat_import)) }
                        }

                        if (defaultCards.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = texts.getString(R.string.combat_default_cards),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    defaultCards.forEach { card ->
                                        Surface(
                                            shape = TacticalStyle.badgeShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ) {
                                            Text(
                                                text = card.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (cards.isNotEmpty()) BioDeckQualitySummary(rarityCounts, threshold)

                        OutlinedButton(
                            onClick = { session.selecting = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = TacticalStyle.tileShape
                        ) {
                            Text(texts.getString(R.string.combat_choose_custom_cards_selected, customCount), style = MaterialTheme.typography.labelLarge.tacticalTabular())
                        }

                        status?.let { notice ->
                            Text(
                                notice.render(texts),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (unindexedCards.isNotEmpty()) {
                            Surface(
                                shape = TacticalStyle.tileShape,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        texts.getString(R.string.combat_the_wiki_has_no_share_ids_for, unindexedCards.joinToString(texts.getString(R.string.combat_bio_separator)) { it.name }),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(TacticalStyle.tileShape)
                                            .toggleable(value = allowCardListOnly, role = Role.Checkbox) { allowCardListOnly = it }
                                            .heightIn(min = 48.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                                    ) {
                                        Checkbox(
                                            checked = allowCardListOnly,
                                            onCheckedChange = null
                                        )
                                        Text(
                                            texts.getString(R.string.combat_publish_the_full_list_without_a_share),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        session.publicationError?.let { error ->
                            Column {
                                val title = texts.getString(deckPublicationLabel(error))
                                Text(title, style = MaterialTheme.typography.titleSmall)
                                ErrorStateActions(
                                    title = title,
                                    message = error.wikiDiagnostic(texts),
                                    onRetry = null,
                                    buttonShape = TacticalStyle.tileShape
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = { session.publish(cardMap, allowCardListOnly) },
                            enabled = cards.isNotEmpty() && !isSubmitting && !isLoadingCardMap && cardMapError == null &&
                                (unindexedCards.isEmpty() || allowCardListOnly),
                            shape = TacticalStyle.tileShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(texts.getString(R.string.combat_publishing))
                            } else {
                                Text(if (unindexedCards.isEmpty()) texts.getString(R.string.combat_publish_deck) else texts.getString(R.string.combat_publish_list_without_code))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BioDeckSelector(session: BioDeckSession, data: CardPageData) {
    val editor = session.editor
    val cardMap = data.deckCardMap
    val factionOptions = remember(cardMap) { deckFactions(cardMap) }
    LaunchedEffect(factionOptions) { editor.reconcileFactions(factionOptions) }
    if (!session.selecting) return
    val selectedFaction = editor.selectedFaction
    val cards = cardMap[selectedFaction].orEmpty()
    val pcCards = data.pcCards
    val mobileCards = data.mobileCards
    val userSelectableCards = remember(cards) { cards.filter { !it.isDefault } }
    val imageIndex = remember(pcCards, mobileCards) { BioDeckCardImageIndex(pcCards, mobileCards) }
    val cardImages = remember(cards, imageIndex, selectedFaction) {
        cards.associate { it.cardId to imageIndex.imageUrl(it, selectedFaction) }
    }
    BioDeckCardSelectorSheet(
        cards = userSelectableCards,
        selectedIds = editor.selectableIds.toList(),
        images = cardImages,
        rarityCounts = editor.rarityCounts(cards),
        minimums = DECK_RARITY_THRESHOLDS[selectedFaction].orEmpty(),
        onDismiss = { session.selecting = false },
        onToggle = { session.toggle(it, cards) }
    )
}

private fun deckFactions(cardMap: Map<String, List<DeckCardOption>>) =
    listOf("超弦体", "晶源体").filter { cardMap[it]?.isNotEmpty() == true }
        .ifEmpty { cardMap.keys.sorted() }
