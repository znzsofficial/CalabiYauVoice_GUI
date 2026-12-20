package com.nekolaska.calabiyau.feature.weapon.components

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SportsMartialArts
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SelectionOptionRow
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi
import com.nekolaska.calabiyau.feature.weapon.skin.WeaponSkinFilterApi

data class WeaponCategorySelectorOption(
    val category: String,
    val skinCount: Int = 0,
    val subTypes: List<String> = emptyList()
)

data class WeaponSelectorOption(
    val category: String,
    val type: String,
    val weapon: String,
    val skinCount: Int = 0
)

private val weaponCategoryOrder = listOf(
    WeaponListApi.WeaponCategory.PRIMARY.displayName,
    WeaponListApi.WeaponCategory.SECONDARY.displayName,
    WeaponListApi.WeaponCategory.MELEE.displayName,
    WeaponListApi.WeaponCategory.TACTICAL.displayName
)

@Composable
fun WeaponCategorySelector(
    options: List<WeaponCategorySelectorOption>,
    selectedCategory: String?,
    onSelectedCategoryChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.combat_weapon_class),
    allLabel: String = stringResource(R.string.combat_all_classes),
    showSubTypes: Boolean = true
) {
    var showSheet by remember { mutableStateOf(false) }
    WeaponFilterTrigger(
        label, selectedCategory?.let { gameName(it) } ?: allLabel, hasFilter = selectedCategory != null,
        modifier = modifier, onClick = { showSheet = true }
    )

    if (showSheet) {
        WikiSelectionSheet(title = label, onDismiss = { showSheet = false }) {
            item(key = "__all") {
                SelectionOptionRow(
                    label = allLabel,
                    selected = selectedCategory == null,
                    onClick = {
                        onSelectedCategoryChange(null)
                        showSheet = false
                    }
                )
            }
            item(key = "__options_grid") {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val useTwoColumns = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) >= 240.dp
                    if (useTwoColumns) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            maxItemsInEachRow = 2
                        ) {
                            options.forEach { option ->
                                WeaponCategoryGridItem(
                                    modifier = Modifier.weight(1f),
                                    option = option,
                                    selected = option.category == selectedCategory,
                                    showSubTypes = showSubTypes,
                                    reserveMetaLine = true,
                                    onClick = {
                                        onSelectedCategoryChange(option.category)
                                        showSheet = false
                                    }
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            options.forEach { option ->
                                WeaponCategoryGridItem(
                                    modifier = Modifier.fillMaxWidth(),
                                    option = option,
                                    selected = option.category == selectedCategory,
                                    showSubTypes = showSubTypes,
                                    reserveMetaLine = false,
                                    onClick = {
                                        onSelectedCategoryChange(option.category)
                                        showSheet = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponFilterTrigger(
    label: String,
    selection: String,
    hasFilter: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.semantics {
            role = Role.Button
            contentDescription = texts.getString(R.string.combat_filter_by_selected, label, selection)
        },
        shape = AppShapes.capsule,
        color = if (hasFilter) colors.secondaryContainer else colors.surfaceContainerHigh,
        contentColor = if (hasFilter) colors.onSecondaryContainer else colors.onSurfaceVariant
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = AppSpacing.large),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
        ) {
            Text(
                selection, Modifier.weight(1f, fill = false).clearAndSetSemantics {},
                style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(AppSizes.iconXSmall))
        }
    }
}

@Composable
private fun WeaponCategoryGridItem(
    modifier: Modifier = Modifier,
    option: WeaponCategorySelectorOption,
    selected: Boolean,
    showSubTypes: Boolean = true,
    reserveMetaLine: Boolean = true,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { this.selected = selected },
        shape = AppShapes.compactCard,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainer,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeaponCategoryIcon(category = option.category, modifier = Modifier.size(AppSizes.buttonMedium))
                Spacer(Modifier.weight(1f))
                if (selected) {
                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(AppSizes.iconMedium))
                }
            }

            Column {
                Text(
                    gameName(option.category),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                val meta = weaponOptionMeta(LocalResources.current, option, showSubTypes, maxSubTypes = 2)
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
                    )
                } else if (reserveMetaLine) {
                    val metaLineHeight = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
                    Spacer(Modifier.height(metaLineHeight))
                }
            }
        }
    }
}

private fun weaponOptionMeta(texts: android.content.res.Resources,
    option: WeaponCategorySelectorOption,
    showSubTypes: Boolean,
    maxSubTypes: Int = Int.MAX_VALUE
): String {
    return buildList {
        if (option.skinCount > 0) add(texts.getString(R.string.combat_skins, option.skinCount))
        if (showSubTypes && option.subTypes.isNotEmpty()) {
            add(option.subTypes.take(maxSubTypes).joinToString(", ", transform = texts::gameName))
        }
    }.joinToString(", ")
}

@Composable
private fun WeaponCategoryIcon(category: String?, modifier: Modifier = Modifier) {
    val icon = weaponCategoryIcon(category)
    Surface(
        modifier = modifier,
        shape = AppShapes.sectionIcon,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.primary
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(AppSizes.iconMedium))
        }
    }
}

private fun weaponCategoryIcon(category: String?): ImageVector = when (category) {
    WeaponListApi.WeaponCategory.PRIMARY.displayName -> Icons.Outlined.Tune
    WeaponListApi.WeaponCategory.SECONDARY.displayName -> Icons.Outlined.Security
    WeaponListApi.WeaponCategory.MELEE.displayName -> Icons.Outlined.SportsMartialArts
    WeaponListApi.WeaponCategory.TACTICAL.displayName -> Icons.Outlined.Construction
    else -> Icons.Outlined.Widgets
}

fun buildWeaponCategorySelectorOptions(
    categoryStats: Map<String, Pair<Int, List<String>>>
): List<WeaponCategorySelectorOption> {
    return weaponCategoryOrder.mapNotNull { category ->
        val [count, subTypes] = categoryStats[category] ?: return@mapNotNull null
        WeaponCategorySelectorOption(
            category = category,
            skinCount = count,
            subTypes = subTypes
        )
    }
}

@Composable
fun WeaponSelector(
    weapons: List<WeaponSelectorOption>,
    selectedCategory: String?,
    selectedWeapon: String?,
    onSelected: (category: String?, weapon: String?) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.quick_weapons),
    allLabel: String = stringResource(R.string.combat_all_weapons)
) {
    var showSheet by remember { mutableStateOf(false) }
    val categories = remember(weapons) {
        weaponCategoryOrder.filter { category -> weapons.any { it.category == category } }
    }
    var sheetCategory by remember(selectedCategory, categories) {
        mutableStateOf(
            listOfNotNull(selectedCategory, weaponCategoryOrder.firstOrNull())
                .firstOrNull { it in categories }
                ?: categories.firstOrNull()
        )
    }

    val selectedLabel = (selectedWeapon ?: selectedCategory)?.let { gameName(it) } ?: allLabel
    WeaponFilterTrigger(
        label, selectedLabel, hasFilter = selectedWeapon != null || selectedCategory != null,
        modifier = modifier, onClick = { showSheet = true }
    )

    if (showSheet) {
        WikiSheetFrame(onDismiss = { showSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

                SelectionOptionRow(
                    label = allLabel,
                    selected = selectedCategory == null && selectedWeapon == null,
                    onClick = {
                        onSelected(null, null)
                        showSheet = false
                    }
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { category ->
                        FilterChip(
                            selected = sheetCategory == category,
                            onClick = { sheetCategory = category },
                            label = { Text(weaponCategoryShortName(category)) },
                            shape = AppShapes.capsule,
                            colors = weaponFilterChipColors(),
                            border = null
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val currentWeapons = weapons.filter { it.category == sheetCategory }
                    if (sheetCategory == WeaponListApi.WeaponCategory.PRIMARY.displayName) {
                        val grouped = currentWeapons
                            .groupBy { it.type.ifBlank { "其他" } }
                            .toSortedMap(compareBy { it })
                        grouped.forEach { [type, typedWeapons] ->
                            item(key = "type-$type") {
                                Text(
                                    gameName(type),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                )
                            }
                            item(key = "grid-$type") {
                                WeaponOptionGrid(
                                    options = typedWeapons,
                                    selectedWeapon = selectedWeapon,
                                    onSelected = { option ->
                                        onSelected(option.category, option.weapon)
                                        showSheet = false
                                    }
                                )
                            }
                        }
                    } else {
                        item(key = "grid-${sheetCategory.orEmpty()}") {
                            WeaponOptionGrid(
                                options = currentWeapons,
                                selectedWeapon = selectedWeapon,
                                onSelected = { option ->
                                    onSelected(option.category, option.weapon)
                                    showSheet = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponOptionGrid(
    options: List<WeaponSelectorOption>,
    selectedWeapon: String?,
    onSelected: (WeaponSelectorOption) -> Unit
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            WeaponOptionCard(
                modifier = Modifier,
                option = option,
                selected = option.weapon == selectedWeapon,
                onClick = { onSelected(option) }
            )
        }
    }
}

@Composable
private fun WeaponOptionCard(
    modifier: Modifier = Modifier,
    option: WeaponSelectorOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { this.selected = selected },
        shape = AppShapes.compactCard,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainer,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface
    ) {
        Column(
            modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 96.dp).padding(horizontal = AppSpacing.large, vertical = AppSpacing.itemGap),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny, Alignment.CenterVertically)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = gameName(option.weapon),
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                if (selected) {
                    Spacer(Modifier.width(AppSpacing.small))
                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(AppSizes.iconXSmall))
                }
            }
            if (option.skinCount > 0) {
                Text(
                    text = texts.getString(R.string.combat_skins_alt, option.skinCount),
                    style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                    color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun weaponFilterChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun weaponCategoryShortName(category: String): String = when (category) {
    WeaponListApi.WeaponCategory.PRIMARY.displayName -> stringResource(R.string.combat_primary)
    WeaponListApi.WeaponCategory.SECONDARY.displayName -> stringResource(R.string.combat_secondary)
    WeaponListApi.WeaponCategory.MELEE.displayName -> stringResource(R.string.combat_melee)
    WeaponListApi.WeaponCategory.TACTICAL.displayName -> stringResource(R.string.combat_tactical)
    else -> category
}

fun buildWeaponSelectorOptions(
    skins: Collection<WeaponSkinFilterApi.WeaponSkinInfo>
): List<WeaponSelectorOption> {
    val statsByWeapon = skins
        .filter { it.weapon.isNotBlank() }
        .groupBy { it.weapon }

    return statsByWeapon.mapNotNull { [weapon, weaponSkins] ->
        val first = weaponSkins.firstOrNull() ?: return@mapNotNull null
        WeaponSelectorOption(
            category = first.weaponCategory.ifBlank { "其他" },
            type = first.weaponType,
            weapon = weapon,
            skinCount = weaponSkins.size
        )
    }.sortedWith(
        compareBy<WeaponSelectorOption> { weaponCategoryOrder.indexOf(it.category).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE }
            .thenBy { it.type }
            .thenBy { it.weapon }
    )
}
