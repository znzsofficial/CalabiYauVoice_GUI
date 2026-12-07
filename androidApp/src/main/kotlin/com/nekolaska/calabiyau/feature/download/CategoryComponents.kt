package com.nekolaska.calabiyau.feature.download

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import data.CharacterGroup

@Composable
fun CategoryGroupList(
    characterGroups: List<CharacterGroup>,
    characterAvatars: Map<String, String>,
    hasSearched: Boolean,
    bottomContentPadding: Dp = AppSpacing.screen,
    favorites: Set<String> = emptySet(),
    onToggleFavorite: (String) -> Unit = {},
    onSelectGroup: (CharacterGroup) -> Unit
) {
    val sorted = remember(characterGroups, favorites) {
        characterGroups.sortedByDescending { it.characterName in favorites }
    }

    LazyColumn(
        contentPadding = downloadListPadding(bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
    ) {
        if (sorted.isEmpty()) {
            item {
                TacticalEmptyResults(
                    message = if (hasSearched) "没有找到匹配的角色分类。试试其他角色名。"
                    else "输入角色名查找资源分类。"
                )
            }
        }
        items(sorted, key = { it.rootCategory }) { group ->
            GroupCard(
                group = group,
                avatarUrl = characterAvatars[group.characterName],
                isFavorite = group.characterName in favorites,
                onToggleFavorite = { onToggleFavorite(group.characterName) },
                onClick = { onSelectGroup(group) }
            )
        }
    }
}

@Composable
fun GroupCard(
    group: CharacterGroup,
    avatarUrl: String?,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    TacticalCard(compact = true) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).heightIn(min = 60.dp)
                    .clickable(role = Role.Button, onClickLabel = "查看分类", onClick = onClick)
                    .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                var hasArt by remember(avatarUrl) { mutableStateOf(false) }
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = if (hasArt) CircleShape else TacticalStyle.iconFrameShape,
                    color = if (hasArt) Color.Transparent else colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    border = if (hasArt) null else TacticalStyle.tileBorder()
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (!hasArt) {
                            Text(
                                text = group.characterName.take(1),
                                modifier = Modifier.clearAndSetSemantics {},
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (!avatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = avatarUrl,
                                contentDescription = null,
                                modifier = Modifier.matchParentSize(),
                                contentScale = ContentScale.Crop,
                                onSuccess = { hasArt = true },
                                onError = { hasArt = false }
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                    Text(group.characterName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${group.subCategories.size} 个分类",
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = colors.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(AppSizes.iconSmall),
                    tint = colors.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (isFavorite) "取消收藏：${group.characterName}" else "收藏：${group.characterName}",
                    modifier = Modifier.size(AppSizes.iconMedium),
                    tint = if (isFavorite) colors.primary else colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun CategoryDetailContent(
    group: CharacterGroup,
    subCategories: List<String>,
    checkedCategories: List<String>,
    isScanning: Boolean,
    scanFailure: CategoryScanFailure?,
    onRetryScan: (CategoryScanFailure) -> Unit,
    isDownloading: Boolean,
    manualSelectionMap: Map<String, List<Pair<String, String>>>,
    onCheckAll: () -> Unit,
    onUncheckAll: () -> Unit,
    onCategoryChecked: (String, Boolean) -> Unit,
    onOpenFileDialog: (String) -> Unit,
    onDownload: () -> Unit
) {
    val failure = scanFailure?.takeIf { !isScanning && it.group == group }
    val showCategories = !isScanning && failure == null && subCategories.isNotEmpty()
    val checkedSet = remember(checkedCategories) { checkedCategories.toSet() }
    DownloadSelectionContent(
        heightFraction = 0.75f,
        footer = if (showCategories) {
            {
                DownloadSelectionFooter(
                    label = "下载选中分类 (${checkedCategories.size})",
                    icon = Icons.Filled.Download,
                    enabled = !isDownloading && checkedCategories.isNotEmpty(),
                    onClick = onDownload
                )
            }
        } else null
    ) {
        item(key = "category-heading") {
            DownloadSelectionHeader(
                title = group.characterName,
                icon = Icons.Outlined.FolderOpen,
                count = if (showCategories) "已选 ${checkedCategories.size} / ${subCategories.size} 个分类" else null
            )
        }
        when {
            isScanning -> item {
                DownloadLookupProgress("正在读取角色分类…")
            }
            failure != null -> item {
                WikiListGroupError(
                    message = wikiReadFailureDetails(failure.message),
                    loading = false,
                    title = "角色分类加载失败",
                    tactical = true,
                    onRetry = { onRetryScan(failure) }
                )
            }
            subCategories.isEmpty() -> item {
                TacticalEmptyResults(message = "此角色没有可选的资源分类。")
            }
            else -> {
                item(key = "category-actions") {
                    val allSelected = checkedCategories.size == subCategories.size
                    TacticalFilterChip(
                        label = if (allSelected) "取消全选" else "全选",
                        selected = allSelected,
                        onClick = if (allSelected) onUncheckAll else onCheckAll
                    )
                }
                items(subCategories, key = { "category:$it" }, contentType = { "category" }) { cat ->
                    val isRoot = cat == group.rootCategory
                    val cleanName = categoryDisplayName(cat)
                    val displayName = if (isRoot) "根分类" else cleanName.replace(group.characterName, "").trimStart('/', ' ', '-')
                    val manualFiles = manualSelectionMap[cat]

                    CategoryItem(
                        name = displayName.ifBlank { cleanName },
                        checked = cat in checkedSet,
                        isRoot = isRoot,
                        manualCount = manualFiles?.size,
                        onCheckedChange = { onCategoryChecked(cat, it) },
                        onSelectFiles = { onOpenFileDialog(cat) }
                    )
                }
            }
        }
    }
}

@Composable
fun CategoryItem(
    name: String,
    checked: Boolean,
    isRoot: Boolean,
    manualCount: Int?,
    onCheckedChange: (Boolean) -> Unit,
    onSelectFiles: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    TacticalCard(
        compact = true,
        highlighted = checked,
        containerColor = if (checked) colors.primaryContainer else colors.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                    .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
                    .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                Checkbox(checked = checked, onCheckedChange = null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                        fontWeight = if (isRoot) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (checked) colors.onPrimaryContainer else colors.onSurface
                    )
                    if (manualCount != null) {
                        Text(
                            text = "已手动选择 $manualCount 个文件",
                            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                            color = if (checked) colors.onPrimaryContainer else colors.onSurfaceVariant
                        )
                    }
                }
            }
            IconButton(
                onClick = onSelectFiles,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    Icons.Outlined.Checklist,
                    contentDescription = "选择文件：$name",
                    modifier = Modifier.size(AppSizes.iconMedium),
                    tint = if (checked) colors.onPrimaryContainer else colors.onSurfaceVariant
                )
            }
        }
    }
}
