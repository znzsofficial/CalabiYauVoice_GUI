package com.nekolaska.calabiyau.feature.community

import com.nekolaska.calabiyau.core.wiki.accountError

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import data.ApiResult
import data.CustomUserApi
import data.CustomUserProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileDetailSheet(bid: String, wikiId: Long? = null, onDismiss: () -> Unit) {
    var profile by remember(bid, wikiId) { mutableStateOf<CustomUserProfile?>(null) }
    var profileLoaded by remember(bid, wikiId) { mutableStateOf(false) }
    var loading by remember(bid, wikiId) { mutableStateOf(true) }
    var likes by remember(bid, wikiId) { mutableStateOf<Int?>(null) }
    val accountStrings = LocalResources.current
    var profileError by remember(bid, wikiId) { mutableStateOf<ApiResult.Error?>(null) }
    var likesError by remember(bid, wikiId) { mutableStateOf<ApiResult.Error?>(null) }
    var retry by remember(bid, wikiId) { mutableIntStateOf(0) }
    LaunchedEffect(bid, wikiId, retry) {
        loading = true
        val priorLikesBid = profile?.bid ?: bid
        try {
            if (!profileLoaded || profileError != null) {
                profileError = null
                when (val result = CustomUserApi.fetchProfile(bid = bid, wikiId = wikiId)) {
                    is ApiResult.Success -> {
                        profile = result.value
                        profileLoaded = true
                    }
                    is ApiResult.Error -> profileError = result
                }
            }
            val likesBid = profile?.bid ?: bid
            if (likesBid != priorLikesBid) likes = null
            if (likes == null || likesError != null) {
                likesError = null
                when (val result = CustomUserApi.fetchLikes(bid = likesBid)) {
                    is ApiResult.Success -> likes = result.value.count
                    is ApiResult.Error -> likesError = result
                }
            }
        } finally {
            loading = false
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (loading && !profileLoaded && likes == null) {
                // 首载骨架：避免空白面板+小转圈的空洞感
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
                ShimmerBox(Modifier.width(140.dp).height(22.dp))
                ShimmerBox(Modifier.width(90.dp).height(14.dp))
                Spacer(Modifier.height(4.dp))
                ShimmerBox(Modifier.fillMaxWidth().height(14.dp))
                ShimmerBox(Modifier.width(180.dp).height(14.dp))
            } else {
                Box(
                    Modifier
                        .size(72.dp)
                        .border(2.dp, MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                        .padding(2.dp)
                ) {
                    CustomProfileAvatar(profile, bid, Modifier.fillMaxSize())
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        profile?.displayName(bid) ?: bid,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    profile?.badge?.takeIf { it.isNotBlank() }?.let {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = smoothCornerShape(8.dp)
                        ) {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                // 统计行：获赞与 WikiID 合并，替代两个孤立元素
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    likes?.let {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Outlined.Favorite,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                " $it",
                                style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    profile?.wikiUserId?.let {
                        Text(
                            "WikiID $it",
                            style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                profile?.bio?.takeIf { it.isNotBlank() }?.let {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                // 技术标识弱化到底部
                Text(
                    "BID $bid",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                if (!loading && (profileError != null || likesError != null)) {
                    val title = when {
                        profileError != null && likesError != null -> stringResource(R.string.core_ui_profile_likes_error)
                        profileError != null -> stringResource(R.string.core_ui_profile_error)
                        else -> stringResource(R.string.core_ui_likes_error)
                    }
                    WikiErrorCard(
                        title = title,
                        message = listOfNotNull(profileError, likesError).map { accountStrings.accountError(it) }.distinct().joinToString("\n"),
                        modifier = Modifier,
                        loading = false,
                        onRetry = { retry++ }
                    )
                }
            }
        }
    }
}
