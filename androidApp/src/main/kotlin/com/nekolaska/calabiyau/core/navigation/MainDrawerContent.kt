package com.nekolaska.calabiyau.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BuildCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BuildCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemColors
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.LiquidGlassTuning
import com.nekolaska.calabiyau.core.ui.LocalLiquidGlassEnabled
import com.nekolaska.calabiyau.core.ui.expressivePressScale
import com.nekolaska.calabiyau.core.ui.liquidGlass
import com.nekolaska.calabiyau.core.ui.tacticalNumeric
import com.nekolaska.calabiyau.core.wiki.CookieSessionGuard
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import com.nekolaska.calabiyau.core.wiki.CustomProfileEditDialog
import com.nekolaska.calabiyau.core.wiki.WikiAccountState
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import com.nekolaska.calabiyau.core.wiki.WikiUserApi
import data.CustomUserProfile
import com.nekolaska.calabiyau.core.ui.AppShapes

private class DrawerDialogs {
    var activeSheet by mutableStateOf<Any?>(null)
    var editor by mutableStateOf<ProfileEditor?>(null)
}

private class ProfileEditor(
    val user: WikiUserApi.UserInfo,
    val profile: CustomUserProfile?,
    val session: CookieSessionGuard.Ticket,
    val accountRevision: Int
)

@Composable
internal fun AppDrawerContent(
    account: WikiAccountState,
    currentDestination: DrawerDestination,
    onDestinationSelected: (DrawerDestination) -> Unit,
    onLoginRequested: () -> Unit,
    backdrop: Backdrop = emptyBackdrop(),
    liquidGlassEnabled: Boolean = LocalLiquidGlassEnabled.current.value,
    highReadabilityDrawer: Boolean = AppPrefs.highReadabilityDrawer,
    onDrawerWidthChanged: (Int) -> Unit = {}
) {
    val wikiUserInfo = account.userInfo
    val accountRevision = account.revision
    val dialogs = remember(accountRevision) { DrawerDialogs() }
    val drawerContentShape = AppShapes.sheet
    val useHighReadability = liquidGlassEnabled && highReadabilityDrawer
    val drawerItemColors = if (useHighReadability) {
        NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            unselectedContainerColor = Color.Transparent,
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedBadgeColor = MaterialTheme.colorScheme.onPrimaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurface,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface,
            unselectedBadgeColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        NavigationDrawerItemDefaults.colors()
    }
    val drawerSectionContainerColor = when {
        useHighReadability -> MaterialTheme.colorScheme.surface.copy(alpha = 0.35f)
        else -> Color.Transparent
    }

    ModalDrawerSheet(
        drawerShape = drawerContentShape,
        drawerContainerColor = if (liquidGlassEnabled) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(300.dp)
            .onSizeChanged { onDrawerWidthChanged(it.width) }
            .liquidGlass(
                backdrop = backdrop,
                shape = { drawerContentShape },
                blurRadius = if (useHighReadability) 8.dp else 5.dp,
                surfaceAlpha = if (useHighReadability) 0.42f else 0.26f,
                tuning = LiquidGlassTuning(
                    brightness = if (useHighReadability) 0.02f else -0.06f,
                    contrast = if (useHighReadability) 1.14f else 1.08f,
                    saturation = if (useHighReadability) 1.04f else 1.10f
                ),
                enabled = liquidGlassEnabled
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
        Spacer(Modifier.height(16.dp))

        // 标题 + 图标
        Row(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = AppShapes.chip,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(6.dp)
                )
            }
            Text(
                text = stringResource(R.string.drawer_brand),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (wikiUserInfo != null) {
            WikiUserInfoCard(
                userInfo = wikiUserInfo,
                customProfile = account.profile,
                onClick = { if (dialogs.activeSheet == null) dialogs.activeSheet = Any() },
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
            )
        } else if (!account.loading) {
            WikiLoginPromptCard(
                onClick = onLoginRequested,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
            )
        } else {
            Row(
                modifier = Modifier
                    .padding(horizontal = 28.dp, vertical = 8.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Text(
                    text = stringResource(R.string.drawer_profile),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        DrawerSection(title = stringResource(R.string.drawer_discover), containerColor = drawerSectionContainerColor) {
            DrawerNavItem(
                icon = Icons.Outlined.Home,
                selectedIcon = Icons.Filled.Home,
                label = stringResource(R.string.drawer_home),
                selected = currentDestination == DrawerDestination.WIKI_HUB,
                onClick = { onDestinationSelected(DrawerDestination.WIKI_HUB) },
                colors = drawerItemColors
            )
            DrawerNavItem(
                icon = Icons.Outlined.Language,
                selectedIcon = Icons.Filled.Language,
                label = "Wiki",
                selected = currentDestination == DrawerDestination.WIKI,
                onClick = { onDestinationSelected(DrawerDestination.WIKI) },
                colors = drawerItemColors,
                badge = if (wikiUserInfo == null) {
                    {
                        Text(
                            text = stringResource(R.string.drawer_signed_out),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else null
            )
            DrawerNavItem(
                icon = Icons.Outlined.Forum,
                selectedIcon = Icons.Filled.Forum,
                label = stringResource(R.string.community_title),
                selected = currentDestination == DrawerDestination.MESSAGE_BOARD,
                onClick = { onDestinationSelected(DrawerDestination.MESSAGE_BOARD) },
                colors = drawerItemColors
            )
        }

        DrawerSection(title = stringResource(R.string.drawer_tools), containerColor = drawerSectionContainerColor) {
            DrawerNavItem(
                icon = Icons.Outlined.Download,
                selectedIcon = Icons.Filled.Download,
                label = stringResource(R.string.drawer_download),
                selected = currentDestination == DrawerDestination.DOWNLOADER,
                onClick = { onDestinationSelected(DrawerDestination.DOWNLOADER) },
                colors = drawerItemColors
            )
            DrawerNavItem(
                icon = Icons.Outlined.FolderOpen,
                selectedIcon = Icons.Filled.Folder,
                label = stringResource(R.string.drawer_files),
                selected = currentDestination == DrawerDestination.FILE_MANAGER,
                onClick = { onDestinationSelected(DrawerDestination.FILE_MANAGER) },
                colors = drawerItemColors
            )
            DrawerNavItem(
                icon = Icons.Outlined.BuildCircle,
                selectedIcon = Icons.Filled.BuildCircle,
                label = stringResource(R.string.drawer_media),
                selected = currentDestination == DrawerDestination.TOOLS,
                onClick = { onDestinationSelected(DrawerDestination.TOOLS) },
                colors = drawerItemColors
            )
        }

        DrawerSection(title = stringResource(R.string.drawer_system), containerColor = drawerSectionContainerColor) {
            DrawerNavItem(
                icon = Icons.Outlined.Settings,
                selectedIcon = Icons.Filled.Settings,
                label = stringResource(R.string.settings_home),
                selected = currentDestination == DrawerDestination.SETTINGS,
                onClick = { onDestinationSelected(DrawerDestination.SETTINGS) },
                colors = drawerItemColors
            )
        }

        Spacer(Modifier.height(16.dp))
        } // Column
    }

    dialogs.Content(account, accountRevision)
}

// 弹窗开关和已登录时的资料刷新只在此处订阅，避免牵动侧栏外层。
@Composable
private fun DrawerDialogs.Content(account: WikiAccountState, accountRevision: Int) {
    val wikiUserInfo = account.userInfo
    val sheet = activeSheet
    if (sheet != null && wikiUserInfo != null) {
        key(sheet) {
            LaunchedEffect(sheet) {
                // 身份核验拿到用户名后可能仍在拉取同一份资料。
                if (account.loading) account.syncAccount() else account.refreshProfile()
            }
            val isCurrent = {
                account.syncAccount()
                activeSheet === sheet && account.revision == accountRevision
            }
            WikiUserInfoBottomSheet(
                userInfo = wikiUserInfo,
                isCurrent = isCurrent,
                customProfile = account.profile,
                onDismiss = { if (activeSheet === sheet) activeSheet = null },
                profileReady = account.profileLoaded,
                profileLoading = account.loading,
                onEditProfile = {
                    if (isCurrent() && editor == null) {
                        if (account.profileLoaded && !account.loading) {
                            val session = WikiAuthHelper.getWikiCookies()?.let(WikiAuthHelper::beginCookieRequest)
                            if (session != null && WikiAuthHelper.isCurrentRequest(session)) {
                                editor = ProfileEditor(wikiUserInfo, account.profile, session, accountRevision)
                            }
                        } else account.refreshProfile()
                    }
                }
            )
        }
    }

    editor?.takeIf { it.accountRevision == accountRevision }?.let { dialog ->
        key(dialog) {
            val isOpen = { editor === dialog && account.revision == dialog.accountRevision }
            CustomProfileEditDialog(
                currentProfile = dialog.profile,
                bid = dialog.user.name,
                wikiUserId = dialog.user.id,
                editorSession = dialog.session,
                isOpen = isOpen,
                onDismiss = { if (isOpen()) editor = null },
                onConflict = { account.refreshProfile(discardStale = true) },
                onSaved = { saved ->
                    if (isOpen()) {
                        account.acceptSavedProfile(saved)
                        editor = null
                    }
                }
            )
        }
    }
}

@Composable
private fun DrawerSection(
    title: String,
    containerColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 28.dp, top = 14.dp, bottom = 8.dp)
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = AppShapes.card,
        color = containerColor
    ) {
        Column(
            modifier = Modifier.padding(vertical = 4.dp),
            content = content
        )
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun DrawerNavItem(
    icon: ImageVector,
    selectedIcon: ImageVector = icon,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    colors: NavigationDrawerItemColors,
    badge: (@Composable () -> Unit)? = null
) {
    NavigationDrawerItem(
        icon = { Icon(if (selected) selectedIcon else icon, contentDescription = null) },
        label = {
            Text(
                label,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        },
        badge = badge,
        selected = selected,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        shape = AppShapes.capsule,
        colors = colors
    )
}

// ─────────────────────── Wiki 用户信息卡片（侧栏摘要） ───────────────────────

@Composable
private fun WikiLoginPromptCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        modifier = modifier.expressivePressScale(interactionSource),
        shape = AppShapes.mediaCard,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        interactionSource = interactionSource,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.PersonOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.drawer_signed_out),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.drawer_sign_in),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.drawer_login),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun WikiUserInfoCard(
    userInfo: WikiUserApi.UserInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    customProfile: data.CustomUserProfile? = null
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier.expressivePressScale(interactionSource),
        shape = AppShapes.mediaCard,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            colors.primaryContainer,
                            colors.secondaryContainer.copy(alpha = 0.88f)
                        )
                    )
                )
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            // 头像圆圈（带柔光描边环，自定义头像优先）
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .border(2.dp, colors.surfaceContainerLow, CircleShape)
                    .padding(2.dp)
            ) {
                CustomProfileAvatar(
                    profile = customProfile,
                    fallbackText = userInfo.name,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    val displayName = customProfile?.customName?.takeIf { it.isNotBlank() } ?: userInfo.name
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val cardBadge = customProfile?.badge
                    if (!cardBadge.isNullOrBlank()) {
                        Surface(
                            color = colors.surfaceContainerLow,
                            shape = AppShapes.capsule
                        ) {
                            Text(
                                text = cardBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (customProfile?.customName?.isNotBlank() == true) {
                        Text(
                            text = userInfo.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onPrimaryContainer.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Text(
                        text = strings.getString(R.string.ui_edit_count, userInfo.editCount),
                        style = MaterialTheme.typography.bodySmall.tacticalNumeric(),
                        color = colors.onPrimaryContainer.copy(alpha = 0.82f),
                        maxLines = 1
                    )
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = strings.getString(R.string.page_details),
                tint = colors.onPrimaryContainer.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
