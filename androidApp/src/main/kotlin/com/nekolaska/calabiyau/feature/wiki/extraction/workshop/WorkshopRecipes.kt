package com.nekolaska.calabiyau.feature.wiki.extraction.workshop

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionLabel
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionArtworkFrame
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionDetailHeader
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionQualityMark
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.model.*
import kotlinx.coroutines.launch

@Composable
internal fun WorkshopRecipes(
    page: WorkshopPage, query: String, acceptsInput: () -> Boolean, onQuery: (String) -> Unit,
    onNotes: () -> Unit, onRecipe: (RecipeMatch) -> Unit
) {
    val texts = LocalResources.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val results = remember(page.recipes, query) { page.recipes.searchRecipes(query) }
    fun search(text: String) {
        if (!acceptsInput()) return
        onQuery(text)
        if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
            scope.launch { if (acceptsInput()) listState.scrollToItem(0) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        SearchBar(
            modifier = WorkshopSearchModifier,
            keyword = query,
            onKeywordChange = ::search,
            onClear = { search("") },
            isSearching = false,
            placeholder = texts.getString(R.string.combat_search_products_or_materials)
        )
        LazyColumn(
            state = listState,
            contentPadding = WorkshopRecipeListPadding,
            verticalArrangement = WorkshopListSpacing
        ) {
            item("count") { WorkshopListHeader(texts.getString(R.string.combat_recipes, results.size), WORKSHOP_RECIPE_NOTES_LABEL, onNotes) }
            if (results.isEmpty()) item("empty") {
                TacticalEmptyResults(
                    message = if (query.isBlank()) texts.getString(R.string.combat_no_recipes_available) else texts.getString(R.string.combat_no_matching_recipes),
                    actionLabel = texts.getString(R.string.ui_clear_search),
                    onClear = if (query.isNotBlank()) ({ search("") }) else null
                )
            }
            items(results, key = { "recipe:${it.recipe.id}" }) { match ->
                RecipeCard(match, query) { onRecipe(match) }
            }
        }
    }
}

@Composable
private fun RecipeCard(match: RecipeMatch, query: String, onClick: () -> Unit) {
    val texts = LocalResources.current
    val recipe = match.recipe
    TacticalCard(
        modifier = Modifier.semantics {
            role = Role.Button
            onClick(label = texts.getString(R.string.combat_view_recipe), action = null)
        },
        onClick = onClick,
        compact = true,
        highlighted = match.materialTiers.isNotEmpty()
    ) {
        WorkshopLinkedCardContent(leading = { RecipeArtwork(recipe.image, WorkshopRecipeArtworkSize) }) {
            Text(
                workshopMatchText(recipe.name, query),
                style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                fontWeight = FontWeight.SemiBold
            )
            WorkshopLabels {
                TacticalBadge(recipe.room, tabular = true)
                if (recipe.category.isNotBlank()) TacticalBadge(recipe.category, tabular = true)
            }
            if (match.materialTiers.isNotEmpty()) {
                val qualities = match.materialTiers.joinToString(texts.getString(R.string.extraction_separator)) { texts.extractionLabel(it.quality) }
                Text(
                    texts.getString(R.string.combat_rarities_using_this_material, qualities),
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (recipe.range.isNotBlank()) {
                WorkshopCaption(recipe.range)
            }
        }
    }
}

@Composable
private fun RecipeArtwork(
    url: String?,
    modifier: Modifier,
    contentDescription: String? = null,
    previewLabel: String? = null,
    onPreview: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    var loaded by remember(url) { mutableStateOf(false) }
    ExtractionArtworkFrame(modifier, previewLabel = previewLabel, onPreview = onPreview.takeIf { loaded }) {
        if (!loaded) Icon(Icons.Outlined.Inventory2, null, modifier = Modifier.size(22.dp), tint = colors.onSurfaceVariant)
        if (!url.isNullOrBlank()) AsyncImage(
            model = url,
            contentDescription = contentDescription.takeIf { loaded },
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(4.dp),
            onLoading = { loaded = false },
            onError = { loaded = false },
            onSuccess = { loaded = true }
        )
    }
}

@Composable
internal fun workshopMatchText(text: String, query: String): AnnotatedString {
    val accent = MaterialTheme.colorScheme.primary
    return remember(text, query, accent) {
        buildAnnotatedString {
            append(text)
            val term = query.trim()
            if (term.isNotEmpty()) {
                var offset = text.indexOf(term, ignoreCase = true)
                while (offset >= 0) {
                    addStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold), offset, offset + term.length)
                    offset = text.indexOf(term, offset + term.length, ignoreCase = true)
                }
            }
        }
    }
}

@Composable
internal fun WorkshopRecipeSheet(
    recipe: WorkshopRecipe, tier: RecipeTier, query: String,
    onQuality: (String) -> Unit, onOriginal: () -> Unit, onDismiss: () -> Unit
) {
    var preview by rememberSaveable(recipe.id) { mutableStateOf(false) }
    val image = recipe.image?.takeIf(String::isNotBlank)
    WorkshopSheet(onOriginal, onDismiss) {
        workshopRecipeDetails(
            recipe,
            tier,
            query,
            onPreview = if (image != null) ({ preview = true }) else null,
            onQuality = onQuality
        )
    }
    if (preview && image != null) {
        ImagePreviewDialog(model = image, contentDescription = recipe.name, onDismiss = { preview = false })
    }
}

internal fun LazyListScope.workshopRecipeDetails(
    recipe: WorkshopRecipe,
    tier: RecipeTier,
    query: String,
    onPreview: (() -> Unit)? = null,
    onQuality: (String) -> Unit
) {
    item("recipe-overview") { RecipeDetailHeader(recipe, tier, onPreview) }
    if (recipe.tiers.size > 1) item("recipe-qualities") {
        val colors = MaterialTheme.colorScheme
        WorkshopChoiceRow {
            recipe.tiers.forEach { option ->
                val selected = option.quality == tier.quality
                val background = if (selected) colors.primaryContainer else colors.surfaceContainerLow
                TacticalFilterChip(
                    label = LocalResources.current.extractionLabel(option.quality),
                    selected = selected,
                    onClick = { onQuality(option.quality) },
                    colorDot = workshopQualityMark(option.quality, background)
                )
            }
        }
    }
    item("recipe-specs") { RecipeMetrics(tier) }
    item("recipe-materials") {
        TacticalCard(compact = true) {
            WorkshopInfoCardContent {
                TacticalSectionHeader(stringResource(R.string.combat_crafting_materials))
                when (val cost = tier.cost) {
                    is RecipeCost.Listed -> WorkshopMaterials(cost.materials, query)
                    RecipeCost.Unspecified -> WorkshopCaption(stringResource(R.string.combat_materials_not_listed))
                }
            }
        }
    }
}

@Composable
private fun RecipeDetailHeader(recipe: WorkshopRecipe, tier: RecipeTier, onPreview: (() -> Unit)? = null) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val image = recipe.image?.takeIf(String::isNotBlank)
    ExtractionDetailHeader(
        title = recipe.name,
        accent = workshopQualityMark(tier.quality, colors.surfaceContainerLow),
        artwork = if (image == null) null else { modifier ->
            RecipeArtwork(
                url = image,
                modifier = modifier,
                contentDescription = texts.getString(R.string.combat_product_image_of, recipe.name),
                previewLabel = texts.getString(R.string.combat_view_original_image_of, recipe.name),
                onPreview = onPreview
            )
        }
    ) {
        WorkshopLabels {
            TacticalBadge(
                text = texts.getString(R.string.combat_rarity_alt, texts.extractionLabel(tier.quality)),
                tabular = true,
                dotColor = workshopQualityMark(tier.quality, colors.surfaceContainerHigh)
            )
            if (recipe.category.isNotBlank()) TacticalBadge(recipe.category, tabular = true)
        }
        WorkshopCaption(texts.getString(R.string.combat_requires, recipe.room, tier.roomLevel))
    }
}

@Composable
private fun RecipeMetrics(tier: RecipeTier) {
    val texts = LocalResources.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minTile = 128.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val tileSemantics = Modifier.semantics(mergeDescendants = true) {}
        val energy = tier.speedupEnergy.toString()
        if (maxWidth >= minTile * 2 + 8.dp) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = WorkshopListSpacing) {
                TacticalSpecTile(texts.getString(R.string.combat_craft_time), tier.duration, tileSemantics.weight(1f).fillMaxHeight())
                TacticalSpecTile(texts.getString(R.string.combat_speedup_energy), energy, tileSemantics.weight(1f).fillMaxHeight())
            }
        } else {
            Column(verticalArrangement = WorkshopListSpacing) {
                TacticalSpecTile(texts.getString(R.string.combat_craft_time), tier.duration, tileSemantics.fillMaxWidth())
                TacticalSpecTile(texts.getString(R.string.combat_speedup_energy), energy, tileSemantics.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun workshopQualityMark(label: String, background: Color): Color {
    // These are palette slots only. The Wiki's workshop labels and their order stay intact.
    val paletteSlot = when (label) {
        "优秀" -> 1
        "精致" -> 2
        "卓越" -> 3
        "完美" -> 4
        "传说" -> 5
        "臻藏" -> 8
        else -> null
    }
    return extractionQualityMark(paletteSlot, background)
}
