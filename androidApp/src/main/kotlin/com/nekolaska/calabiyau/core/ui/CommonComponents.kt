package com.nekolaska.calabiyau.core.ui

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.TabIndicatorScope
import androidx.compose.material3.ripple
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AppBarRow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

// ════════════════════════════════════════════════════════
//  Common lightweight building blocks
// ════════════════════════════════════════════════════════

/**
 * Shared rounded back button used by Wiki/detail pages that own their own top-row navigation.
 * Keeps a full 48dp touch target while clipping the visual pill and ripple to 40dp.
 */
@Composable
fun BackNavButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    contentDescription: String = stringResource(R.string.go_back),
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .padding(start = AppSpacing.xSmall, end = AppSpacing.xSmall)
            .size(AppSizes.touchTarget)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .size(AppSizes.iconButton)
                .clip(CircleShape)
                .indication(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true)
                ),
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            contentColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(AppSizes.iconMedium)
                )
            }
        }
    }
}

/**
 * Expressive spring press feedback for prominent cards and showcase tiles.
 * Share [interactionSource] with the clickable Surface to avoid duplicate clickable nodes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.97f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "ExpressivePressScale"
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Unified decorative circular accent dot shared by both Register A and Register B.
 */
@Composable
fun AccentDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = AppSizes.accentDot
) {
    Box(modifier.size(size).background(color, CircleShape))
}

/**
 * Unified rounded capsule indicator for PrimaryTabRow / PrimaryScrollableTabRow across the app.
 */
@Composable
fun TabIndicatorScope.AppTabIndicator(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    height: Dp = 3.dp,
    matchContentSize: Boolean = true
) {
    Box(
        modifier = modifier
            .tabIndicatorOffset(selectedTabIndex, matchContentSize = matchContentSize)
            .padding(horizontal = if (matchContentSize) 0.dp else 12.dp)
            .height(height)
            .background(color = color, shape = CircleShape)
    )
}

/**
 * Unified divider for tab bars across non-wallpaper and tactical pages.
 */
@Composable
fun AppTabDivider(
    color: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)
) {
    HorizontalDivider(color = color)
}

/**
 * Shared primary tab bar with rounded capsule indicator and consistent contrast colors.
 */
@Composable
fun AppTabRow(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.background,
    dividerColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f),
    indicatorColor: Color = MaterialTheme.colorScheme.primary,
    tabs: @Composable () -> Unit
) {
    PrimaryTabRow(
        selectedTabIndex = selectedTabIndex,
        modifier = modifier,
        containerColor = containerColor,
        indicator = {
            AppTabIndicator(
                selectedTabIndex = selectedTabIndex,
                color = indicatorColor
            )
        },
        divider = { AppTabDivider(dividerColor) },
        tabs = tabs
    )
}

/**
 * Filled search field with loading indicator, clear action, and IME search callback.
 */
@Composable
fun SearchBar(
    modifier: Modifier = Modifier,
    keyword: String,
    onKeywordChange: (String) -> Unit,
    onSearch: (() -> Unit)? = null,
    onClear: () -> Unit,
    isSearching: Boolean,
    placeholder: String = stringResource(R.string.ui_search_agents)
) {
    TextField(
        value = keyword,
        onValueChange = onKeywordChange,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = AppSizes.searchMinHeight),
        shape = AppShapes.sheet,
        colors = TextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            unfocusedIndicatorColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent
        ),
        placeholder = {
            Text(
                placeholder,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            if (isSearching) {
                CircularProgressIndicator(
                    Modifier.size(AppSizes.iconMedium),
                    strokeWidth = AppSpacing.tiny,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        trailingIcon = {
            if (keyword.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Default.Close, stringResource(R.string.clear))
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = if (onSearch == null) ImeAction.Done else ImeAction.Search),
        // The default Done action dismisses the IME for live local filters.
        keyboardActions = if (onSearch == null) KeyboardActions.Default else KeyboardActions(onSearch = { onSearch() })
    )
}

/**
 * Minimal exposed dropdown for single-choice filters.
 */
@Composable
fun SimpleDropdownSelector(
    label: String,
    options: List<String>,
    selected: String,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember(options, selected) { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true),
            shape = AppShapes.compactCard,
            singleLine = true
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

/**
 * Shared dropdown menu with G2 corners, consistent surface tone, and optional tactical border override.
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = AppShapes.compactCard,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    border: BorderStroke? = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = shape,
        containerColor = containerColor,
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
        border = border,
        content = content
    )
}

/**
 * Horizontally scrollable filter chips for simple enum/category filters.
 */
@Composable
fun <T> HorizontalFilterChips(
    items: List<T>,
    selected: T,
    label: (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    showCheckIcon: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        items.forEach { item ->
            val isSelected = item == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelected(item) },
                shape = AppShapes.chip,
                label = { Text(label(item), maxLines = 1) },
                leadingIcon = if (showCheckIcon && isSelected) {
                    { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else null
            )
        }
    }
}

/**
 * Quality filter row with a nullable "all" selection and optional selected-color mapping.
 */
@Composable
fun QualityFilterChips(
    selectedLevel: Int?,
    levels: List<Pair<Int, String>>,
    onSelectedLevelChange: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    allLabel: String = stringResource(R.string.ui_rarity),
    colorForLevel: (@Composable (Int) -> Color)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        FilterChip(
            selected = selectedLevel == null,
            onClick = { onSelectedLevelChange(null) },
            shape = AppShapes.chip,
            label = { Text(allLabel, maxLines = 1) }
        )
        levels.forEach { [level, label] ->
            FilterChip(
                selected = selectedLevel == level,
                onClick = { onSelectedLevelChange(if (selectedLevel == level) null else level) },
                shape = AppShapes.chip,
                label = { Text(label, maxLines = 1) },
                colors = colorForLevel?.let { color ->
                    FilterChipDefaults.filterChipColors(selectedContainerColor = color(level).copy(alpha = 0.2f))
                } ?: FilterChipDefaults.filterChipColors()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WikiTonalAction(
    onClick: () -> Unit,
    enabled: Boolean = true,
    label: String,
    content: @Composable () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState()
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
            content = content
        )
    }
}

@Composable
fun RefreshActionButton(onClick: () -> Unit, enabled: Boolean = true) {
    WikiTonalAction(onClick, enabled, label = stringResource(R.string.ui_refresh)) {
        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.ui_refresh))
    }
}

/** The Hub owns the native destination, which can differ from its source article. */
internal val LocalWikiFavoriteAction = compositionLocalOf<@Composable () -> Unit> { {} }

/** Opens the original Wiki URL when available; disabled for blank URLs. */
@Composable
fun OpenWikiActionButton(
    wikiUrl: String,
    onOpenWikiUrl: (String) -> Unit,
    contentDescription: String = stringResource(R.string.drawer_open_wiki)
) {
    LocalWikiFavoriteAction.current()
    OriginalArticleButton(wikiUrl, onOpenWikiUrl, contentDescription)
}

@Composable
private fun OriginalArticleButton(wikiUrl: String, onOpenWikiUrl: (String) -> Unit, contentDescription: String) {
    WikiTonalAction(
        onClick = { if (wikiUrl.isNotBlank()) onOpenWikiUrl(wikiUrl) },
        enabled = wikiUrl.isNotBlank(),
        label = contentDescription
    ) {
        Icon(Icons.Outlined.OpenInBrowser, contentDescription = contentDescription)
    }
}

/** Keep the destination and favorite visible; collapse secondary actions only when the name needs space. */
@Composable
internal fun WikiPageTopBar(
    title: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    wikiUrl: String,
    onOpenWikiUrl: (String) -> Unit,
    refreshEnabled: Boolean = true,
    backDescription: String = stringResource(R.string.go_back),
    originalDescription: String = stringResource(R.string.ui_original),
    scrollBehavior: TopAppBarScrollBehavior? = null,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors()
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        val titleWidth = rememberTextMeasurer().measure(title, style, softWrap = false).size.width
        // Keep full touch targets. First free one action slot, then use the smaller title style.
        val available = constraints.maxWidth - with(LocalDensity.current) { (64.dp + 8.dp).roundToPx() }
        val slot = with(LocalDensity.current) { 48.dp.roundToPx() }
        val compact = titleWidth > available - 3 * slot
        val titleStyle = if (titleWidth > available - 2 * slot) MaterialTheme.typography.titleMedium else style
        TopAppBar(
            title = {
                Text(title, style = titleStyle, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            navigationIcon = { BackNavButton(onClick = onBack, contentDescription = backDescription) },
            actions = {
                LocalWikiFavoriteAction.current()
                AppBarRow(
                    maxItemCount = if (compact) 1 else 2,
                    overflowIndicator = { menu ->
                        WikiTonalAction(onClick = { menu.show() }, label = stringResource(R.string.ui_more_actions)) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.ui_more_actions))
                        }
                    }
                ) {
                    customItem(
                        appbarContent = { RefreshActionButton(onRefresh, refreshEnabled) },
                        menuContent = { menu ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ui_refresh)) },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, null) },
                                enabled = refreshEnabled,
                                onClick = { menu.dismiss(); onRefresh() }
                            )
                        }
                    )
                    customItem(
                        appbarContent = { OriginalArticleButton(wikiUrl, onOpenWikiUrl, originalDescription) },
                        menuContent = { menu ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ui_original)) },
                                leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, null) },
                                enabled = wikiUrl.isNotBlank(),
                                onClick = { menu.dismiss(); onOpenWikiUrl(wikiUrl) }
                            )
                        }
                    )
                }
            },
            colors = colors,
            scrollBehavior = scrollBehavior
        )
    }
}

/**
 * Small image/icon container used by list rows and detail rows.
 *
 * If [imageUrl] is blank, [fallbackIcon] is rendered instead. This intentionally keeps image
 * loading simple; screens that need preview, retry, or custom error fallback should compose their
 * own image block instead of using this helper.
 */
@Composable
fun WikiIconBox(
    imageUrl: String?,
    fallbackIcon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = AppSizes.iconBox,
    shape: Shape = AppShapes.compactCard,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    contentScale: ContentScale = ContentScale.Fit,
    imagePadding: Dp = AppSpacing.small,
    contentDescription: String? = null
) {
    Surface(shape = shape, color = containerColor, modifier = modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(imagePadding)
                )
            } else {
                Icon(
                    fallbackIcon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(size * 0.48f)
                )
            }
        }
    }
}

/**
 * Generic label/value row for detail cards.
 *
 * Optional [imageUrl], [fallbackImageUrl], or [icon] adds a compact leading badge. Use a custom row
 * when the screen requires image-specific onError handling or richer fallback behavior.
 */
@Composable
fun DetailInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    imageUrl: String? = null,
    fallbackImageUrl: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    labelWidth: Dp? = null,
    stacked: Boolean = false
) {
    if (stacked) {
        DetailField(modifier = modifier, label = label, value = value)
        return
    }
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        if (icon != null || imageUrl != null || fallbackImageUrl != null) {
            WikiIconBox(
                imageUrl = imageUrl ?: fallbackImageUrl,
                fallbackIcon = icon ?: Icons.Outlined.Info,
                size = AppSizes.buttonMedium,
                shape = CircleShape,
                imagePadding = AppSpacing.small
            )
            Spacer(Modifier.width(AppSpacing.iconGap))
        }
        Text(
            label,
            modifier = labelWidth?.let { Modifier.width(it) } ?: Modifier.width(AppSizes.labelWidth),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor
        )
    }
}

/**
 * Icon + title heading used inside cards and detail sections.
 */
@Composable
fun SectionTitle(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)) {
        Surface(
            shape = AppShapes.sectionIcon,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(AppSpacing.medium).size(AppSizes.iconMedium))
        }
        Text(title, style = AppTextStyles.sectionTitle)
    }
}

/**
 * Compact informational badge with caller-provided semantic colors.
 */
@Composable
fun InfoChip(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = AppShapes.chip,
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.chipHorizontal, vertical = AppSpacing.chipVertical),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(AppSizes.iconXSmall))
            Spacer(Modifier.width(AppSpacing.small))
            Text(label, style = AppTextStyles.chipLabel)
        }
    }
}
