package com.nekolaska.calabiyau.core.navigation

import com.nekolaska.calabiyau.core.wiki.accountError
import com.nekolaska.calabiyau.core.wiki.groupLabel
import com.nekolaska.calabiyau.core.wiki.watchTypeLabel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppTabDivider
import com.nekolaska.calabiyau.core.ui.AppTabIndicator
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import com.nekolaska.calabiyau.core.wiki.WikiUserApi
import data.ApiResult
import data.CustomUserProfile
import kotlinx.coroutines.launch

// ─────────────────────── Wiki 用户信息底部弹窗 ───────────────────────
@Composable
internal fun WikiUserInfoBottomSheet(
    userInfo: WikiUserApi.UserInfo,
    isCurrent: () -> Boolean,
    customProfile: CustomUserProfile? = null,
    onDismiss: () -> Unit,
    profileReady: Boolean = true,
    profileLoading: Boolean = false,
    onEditProfile: () -> Unit = {}
) {
    val strings = LocalResources.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(strings.getString(R.string.ui_profile), strings.getString(R.string.ui_my_edits), strings.getString(R.string.ui_watchlist))

    // 编辑贡献状态
    var contributions by remember { mutableStateOf<List<WikiUserApi.UserContrib>>(emptyList()) }
    var isLoadingContribs by remember { mutableStateOf(false) }
    var contribError by remember { mutableStateOf<ApiResult.Error?>(null) }

    // 监视列表状态
    var watchlist by remember { mutableStateOf<List<WikiUserApi.WatchlistItem>>(emptyList()) }
    var isLoadingWatchlist by remember { mutableStateOf(false) }
    var watchlistError by remember { mutableStateOf<ApiResult.Error?>(null) }

    // 点赞状态
    var likeCount by remember { mutableIntStateOf(0) }
    var likedByMe by remember { mutableStateOf(false) }
    var isTogglingLike by remember { mutableStateOf(false) }

    val activityScope = rememberCoroutineScope()

    var likeChanged by remember { mutableStateOf(false) }

    // 打开弹窗即拉取点赞状态（带 Cookie 以标记自己是否已赞）
    LaunchedEffect(userInfo.id, userInfo.name) {
        if (!isCurrent()) return@LaunchedEffect
        when (val result = data.CustomUserApi.fetchLikes(bid = userInfo.name, wikiCookie = WikiAuthHelper.getWikiCookies())) {
            is ApiResult.Success -> {
                if (likeChanged || !isCurrent()) return@LaunchedEffect
                likeCount = result.value.count
                likedByMe = result.value.likedByMe
            }
            is ApiResult.Error -> { /* 静默 */ }
        }
    }

    fun toggleLike() {
        if (isTogglingLike || !isCurrent()) return
        val cookies = WikiAuthHelper.getWikiCookies()
        if (cookies.isNullOrBlank()) return
        val liked = !likedByMe
        isTogglingLike = true
        likeChanged = true
        activityScope.launch {
            try {
                if (!isCurrent() || WikiAuthHelper.getWikiCookies() != cookies) return@launch
                val result = data.CustomUserApi.setLike(targetBid = userInfo.name, liked = liked, wikiCookie = cookies)
                if (result is ApiResult.Success && isCurrent()) {
                    likedByMe = result.value.liked
                    likeCount = result.value.count
                }
            } finally {
                isTogglingLike = false
            }
        }
    }

    fun loadContributions() {
        if (isLoadingContribs || !isCurrent()) return
        isLoadingContribs = true
        contribError = null
        activityScope.launch {
            try {
                if (!isCurrent()) return@launch
                val result = WikiUserApi.fetchContributions(userInfo.name, limit = 30)
                if (!isCurrent()) return@launch
                when (result) {
                    is ApiResult.Success -> contributions = result.value
                    is ApiResult.Error -> contribError = result
                }
            } finally {
                isLoadingContribs = false
            }
        }
    }

    fun loadWatchlist() {
        if (isLoadingWatchlist || !isCurrent()) return
        isLoadingWatchlist = true
        watchlistError = null
        activityScope.launch {
            try {
                if (!isCurrent()) return@launch
                val result = WikiUserApi.fetchWatchlist(limit = 30)
                if (!isCurrent()) return@launch
                when (result) {
                    is ApiResult.Success -> watchlist = result.value
                    is ApiResult.Error -> watchlistError = result
                }
            } finally {
                isLoadingWatchlist = false
            }
        }
    }

    // 切到编辑贡献 Tab 时自动加载
    LaunchedEffect(selectedTab) {
        if (selectedTab == 1 && contributions.isEmpty() && !isLoadingContribs) {
            loadContributions()
        }
        if (selectedTab == 2 && watchlist.isEmpty() && !isLoadingWatchlist) {
            loadWatchlist()
        }
    }

    WikiSheetFrame(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            // 头像 + 用户名（始终可见）
            Row(
                modifier = Modifier.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CustomProfileAvatar(
                    profile = customProfile,
                    fallbackText = userInfo.name,
                    modifier = Modifier.size(48.dp),
                    textStyle = MaterialTheme.typography.titleMedium
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val displayName = customProfile?.customName?.takeIf { it.isNotBlank() } ?: userInfo.name
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sheetBadge = customProfile?.badge
                        if (!sheetBadge.isNullOrBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = AppShapes.pill
                            ) {
                                Text(
                                    text = sheetBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "Wiki ID: ${userInfo.id}",
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val sheetBio = customProfile?.bio
                    if (!sheetBio.isNullOrBlank()) {
                        Text(
                            text = sheetBio,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 资料刷新时保持用户名和 ID 可用宽度不变。
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onEditProfile, enabled = !profileLoading,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.getString(if (profileReady || profileLoading) R.string.ui_edit_profile else R.string.ui_retry_loading_profile))
                }
                FilledTonalButton(
                    onClick = { toggleLike() },
                    enabled = !isTogglingLike
                ) {
                    Icon(
                        imageVector = if (likedByMe) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = if (likedByMe) MaterialTheme.colorScheme.primary else LocalContentColor.current
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("$likeCount", style = MaterialTheme.typography.labelLarge.tacticalTabular())
                }
            }

            Spacer(Modifier.height(12.dp))

            // Tab 栏
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 6.dp,
                indicator = { AppTabIndicator(selectedTabIndex = selectedTab) },
                divider = { AppTabDivider() },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            title, modifier = Modifier.padding(horizontal = 6.dp), maxLines = 1,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            // Tab 内容
            when (selectedTab) {
                0 -> UserInfoTabContent(userInfo = userInfo)
                1 -> ActivityListContent(
                    items = contributions.mapIndexed { idx, contrib ->
                        ActivityItem(
                            id = contrib.revId * 10000 + idx,
                            title = contrib.title,
                            summary = contrib.comment.ifBlank { null },
                            timestamp = contrib.timestamp,
                            badge = buildString {
                                if (contrib.isNewPage) append(strings.getString(R.string.ui_new))
                                if (contrib.isMinor) append(strings.getString(R.string.ui_minor_edit))
                                val diff = contrib.sizeDiff
                                if (diff > 0) append("+$diff") else if (diff < 0) append("$diff")
                            }.trim().ifBlank { null },
                            badgePositive = contrib.sizeDiff >= 0
                        )
                    },
                    isLoading = isLoadingContribs,
                    error = contribError?.let { strings.accountError(it) },
                    emptyIcon = Icons.Outlined.Edit,
                    emptyText = strings.getString(R.string.ui_no_edits_yet),
                    loadingText = strings.getString(R.string.ui_loading_edits),
                    onRetry = { loadContributions() }
                )
                2 -> ActivityListContent(
                    items = watchlist.mapIndexed { idx, wl ->
                        ActivityItem(
                            id = wl.revId * 10000 + idx,
                            title = wl.title,
                            summary = wl.comment.ifBlank { null },
                            timestamp = wl.timestamp,
                            badge = strings.watchTypeLabel(wl.type),
                            badgePositive = true,
                            subtitle = wl.user.ifBlank { null }
                        )
                    },
                    isLoading = isLoadingWatchlist,
                    error = watchlistError?.let { strings.accountError(it) },
                    emptyIcon = Icons.Outlined.Visibility,
                    emptyText = strings.getString(R.string.ui_watchlist_empty),
                    loadingText = strings.getString(R.string.ui_loading_watchlist),
                    onRetry = { loadWatchlist() }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f))
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                OutlinedButton(onClick = onDismiss, shape = AppShapes.capsule) {
                    Text(strings.getString(R.string.core_ui_close))
                }
            }
        }
    }
}

// ─────────────────────── 个人信息 Tab ───────────────────────

@Composable
private fun UserInfoTabContent(userInfo: WikiUserApi.UserInfo) {
    val strings = LocalResources.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 用户组标签
        if (userInfo.displayGroups.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                userInfo.displayGroups.forEach { group ->
                    Surface(
                        shape = AppShapes.capsule,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = strings.groupLabel(group),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // 详细信息
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            UserDetailRow(label = strings.getString(R.string.ui_edits), value = "${userInfo.editCount}")

            if (userInfo.registrationDate.isNotBlank()) {
                UserDetailRow(
                    label = strings.getString(R.string.ui_registered),
                    value = WikiUserApi.formatTimestamp(userInfo.registrationDate)
                )
            }

            if (userInfo.email.isNotBlank()) {
                UserDetailRow(label = strings.getString(R.string.ui_email), value = userInfo.email)
            }

            if (userInfo.realName.isNotBlank()) {
                UserDetailRow(label = strings.getString(R.string.ui_real_name), value = userInfo.realName)
            }
        }
    }
}

// ─────────────────────── 通用活动列表数据 ───────────────────────

private data class ActivityItem(
    val id: Long,
    val title: String,
    val summary: String? = null,
    val timestamp: String = "",
    val badge: String? = null,
    val badgePositive: Boolean = true,
    val subtitle: String? = null         // 操作者（监视列表用）
)

// ─────────────────────── 通用活动列表 Tab ───────────────────────

@Composable
private fun ActivityListContent(
    items: List<ActivityItem>,
    isLoading: Boolean,
    error: String?,
    emptyIcon: ImageVector,
    emptyText: String,
    loadingText: String,
    onRetry: () -> Unit
) {
    val strings = LocalResources.current
    when {
        isLoading -> {
            ShimmerGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics { contentDescription = loadingText },
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repeat(3) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AppShapes.chip)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ShimmerBox(Modifier.fillMaxWidth(0.55f).height(14.dp))
                            ShimmerBox(Modifier.fillMaxWidth(0.85f).height(12.dp))
                            ShimmerBox(Modifier.width(96.dp).height(10.dp))
                        }
                    }
                }
            }
        }
        error != null -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                WikiErrorCard(
                    title = strings.getString(R.string.core_ui_failed),
                    message = error,
                    loading = false,
                    onRetry = onRetry
                )
            }
        }
        items.isEmpty() -> {
            val colors = MaterialTheme.colorScheme
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            shape = CircleShape,
                            color = colors.surfaceContainer.copy(alpha = 0.72f)
                        ) {}
                        Surface(
                            modifier = Modifier.size(54.dp),
                            shape = CircleShape,
                            color = colors.surfaceContainerHigh
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = emptyIcon,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = emptyText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
        else -> {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    ActivityItemCard(item)
                }
            }
        }
    }
}

// ─────────────────────── 单条活动卡片 ───────────────────────

@Composable
private fun ActivityItemCard(item: ActivityItem) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
    val time = item.timestamp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.chip)
            .background(bgColor)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // 页面标题 + 变更标签
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!item.badge.isNullOrBlank()) {
                    Surface(
                        shape = AppShapes.capsule,
                        color = if (item.badgePositive)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = item.badge,
                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                            color = if (item.badgePositive)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // 摘要/评论
            if (!item.summary.isNullOrBlank()) {
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 底部：操作者 + 时间
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (!item.subtitle.isNullOrBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (time.isNotBlank()) {
                    Text(
                        text = time,
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun UserDetailRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f).padding(end = 8.dp)
        )
        Text(
            text = value,
            modifier = Modifier.weight(0.6f),
            style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
