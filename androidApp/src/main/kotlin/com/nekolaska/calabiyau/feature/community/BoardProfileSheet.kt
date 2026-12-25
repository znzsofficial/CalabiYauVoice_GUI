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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import data.ApiResult
import data.CustomUserApi
import data.CustomUserProfile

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
    WikiSheetFrame(onDismiss = onDismiss) {
        Column(
            Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (loading && !profileLoaded && likes == null) {
                    val loadingLabel = stringResource(R.string.core_ui_loading)
                    ShimmerGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = loadingLabel },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ShimmerBox(Modifier.size(76.dp), shape = CircleShape)
                            ShimmerBox(Modifier.width(140.dp).height(22.dp))
                            ShimmerBox(Modifier.width(96.dp).height(28.dp), shape = AppShapes.capsule)
                            Spacer(Modifier.height(2.dp))
                            ShimmerBox(Modifier.fillMaxWidth().height(48.dp), shape = AppShapes.compactCard)
                        }
                    }
                } else {
                    Box(
                        Modifier
                            .size(76.dp)
                            .border(2.dp, MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                            .padding(3.dp)
                    ) {
                        CustomProfileAvatar(profile, bid, Modifier.fillMaxSize())
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            profile?.displayName(bid) ?: bid,
                            modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        profile?.badge?.takeIf { it.isNotBlank() }?.let {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shape = AppShapes.capsule
                            ) {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    likes?.let {
                        Surface(
                            shape = AppShapes.capsule,
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Favorite,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    stringResource(R.string.community_profile_likes, it),
                                    style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    profile?.bio?.takeIf { it.isNotBlank() }?.let {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = AppShapes.compactCard,
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                    val idNote = listOfNotNull(
                        profile?.wikiUserId?.let { "WikiID $it" },
                        bid.takeIf { it.isNotBlank() && it != profile?.displayName(bid) }?.let { "BID $it" }
                    ).joinToString("  ")
                    if (idNote.isNotEmpty()) {
                        Text(
                            idNote,
                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f))
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                OutlinedButton(onClick = onDismiss, shape = AppShapes.capsule) {
                    Text(stringResource(R.string.core_ui_close))
                }
            }
        }
    }
}
