package com.nekolaska.calabiyau.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.layoutBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.nekolaska.calabiyau.BuildConfig
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.tacticalNumeric

internal data class AboutVersionInfo(
    val name: String,
    val code: Long
) {
    val label: String
        get() = if (code > 0L) "Version $name ($code)" else "Version $name"
}

@Composable
internal fun rememberAppVersion(): AboutVersionInfo {
    val context = LocalContext.current
    return remember(context) {
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                info.versionCode.toLong()
            }
            AboutVersionInfo(
                name = info.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME,
                code = code
            )
        } catch (_: Exception) {
            AboutVersionInfo(name = BuildConfig.VERSION_NAME, code = 0L)
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val strings = LocalResources.current
    val context = LocalContext.current
    val showSnack = rememberSnackbarLauncher()
    val version = rememberAppVersion()
    val scheme = MaterialTheme.colorScheme
    val pageBackground = scheme.background
    val topBarProtection = aboutTextProtection(pageBackground, scheme.onSurface)
    val backBtnProtection = aboutTextProtection(scheme.surfaceContainerHigh, scheme.onSurface)
    val cardProtection = aboutTextProtection(scheme.surfaceContainerLow, scheme.onSurface)
    val subtitleProtection = aboutTextProtection(scheme.surfaceContainerLow, scheme.onSurfaceVariant)
    val versionProtection = aboutTextProtection(scheme.secondaryContainer, scheme.onSecondaryContainer)
    val tagProtection = aboutTextProtection(scheme.surfaceContainerHigh, scheme.onSurfaceVariant)
    val iconProtection = aboutTextProtection(scheme.primary, Color.White)
    val footerProtection = aboutTextProtection(pageBackground, scheme.onSurfaceVariant)

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.medium),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onBack,
                    modifier = Modifier.size(AppSizes.iconButton),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = backBtnProtection.background,
                        contentColor = backBtnProtection.foreground
                    )
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, strings.getString(R.string.go_back), modifier = Modifier.size(AppSizes.iconMedium))
                }
                Spacer(Modifier.width(AppSpacing.iconGap))
                Text(
                    SettingsPage.ABOUT.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = topBarProtection.foreground
                )
            }
        },
        containerColor = pageBackground
    ) { innerPadding ->
        val scrollViewport = remember { LayoutBoundsHolder() }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .layoutBounds(scrollViewport)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = AppSpacing.screen)
                .padding(top = AppSpacing.small, bottom = AppSpacing.xxxLarge),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (SHOW_SETTINGS_DEBUG_ITEM) {
                    SettingsCard(insetHorizontal = false) {
                        SettingsDebugItem(currentVersion = version.name, showSnack = showSnack)
                    }
                    Spacer(Modifier.height(AppSpacing.sectionGap))
                }
                // Hero 卡片：网格渐变仅烘托顶部图标区并平滑淡入卡片底色，与设置页统一 B 语域卡片容器。
                SettingsCard(insetHorizontal = false) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(cardProtection.background),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(168.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AboutMeshBackdrop(
                                viewport = scrollViewport,
                                modifier = Modifier.fillMaxSize(),
                                fadeColor = cardProtection.background
                            )
                            Surface(
                                modifier = Modifier.size(104.dp),
                                shape = CircleShape,
                                color = cardProtection.background.copy(alpha = 0.74f),
                                border = BorderStroke(1.dp, scheme.surface.copy(alpha = 0.9f))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Surface(
                                        modifier = Modifier.size(84.dp),
                                        shape = CircleShape,
                                        color = iconProtection.background
                                    ) {
                                        Image(
                                            painter = painterResource(R.drawable.ic_launcher_foreground),
                                            contentDescription = strings.getString(R.string.ui_app_icon),
                                            colorFilter = ColorFilter.tint(iconProtection.foreground),
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(8.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = AppSpacing.cardContent,
                                    end = AppSpacing.cardContent,
                                    bottom = AppSpacing.cardContent
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = strings.getString(R.string.ui_strinova_wiki_helper),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = cardProtection.foreground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(AppSpacing.medium))
                            Surface(
                                shape = AppShapes.capsule,
                                color = versionProtection.background
                            ) {
                                Text(
                                    text = version.label,
                                    style = MaterialTheme.typography.labelMedium.tacticalNumeric(),
                                    fontWeight = FontWeight.Medium,
                                    color = versionProtection.foreground,
                                    modifier = Modifier.padding(
                                        horizontal = AppSpacing.chipHorizontal,
                                        vertical = AppSpacing.xSmall
                                    )
                                )
                            }
                            Spacer(Modifier.height(AppSpacing.xLarge))
                            Text(
                                text = strings.getString(R.string.ui_an_open_source_community_app_for_browsing),
                                style = MaterialTheme.typography.bodyMedium,
                                color = subtitleProtection.foreground,
                                lineHeight = MaterialTheme.typography.bodyMedium.lineHeight,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(AppSpacing.large))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
                            ) {
                                TechTag(label = "Kotlin Multiplatform", protection = tagProtection)
                                TechTag(label = "Material 3", protection = tagProtection)
                                TechTag(label = "Apache-2.0", protection = tagProtection)
                            }
                        }
                    }
                }

                SettingsGroupHeader(
                    title = strings.getString(R.string.ui_links),
                    modifier = Modifier.fillMaxWidth(),
                    insetHorizontal = false
                )

                SettingsCard(insetHorizontal = false) {
                    LinkItem(
                        title = strings.getString(R.string.ui_releases),
                        subtitle = strings.getString(R.string.ui_release_domain),
                        icon = Icons.Outlined.Language,
                        onClick = {
                            openExternalUri(
                                context = context,
                                uri = "https://wiki.nekolaska.vip/".toUri(),
                                onError = { showSnack(strings.getString(R.string.ui_no_browser_available)) }
                            )
                        }
                    )
                    SettingsDivider()
                    LinkItem(
                        title = strings.getString(R.string.ui_source_code),
                        subtitle = "github.com",
                        icon = Icons.Outlined.Code,
                        onClick = {
                            openExternalUri(
                                context = context,
                                uri = "https://github.com/znzsofficial/CalabiYauVoice_GUI".toUri(),
                                onError = { showSnack(strings.getString(R.string.ui_no_browser_available)) }
                            )
                        }
                    )
                    SettingsDivider()
                    LinkItem(
                        title = strings.getString(R.string.ui_report_an_issue),
                        subtitle = "GitHub Issues",
                        icon = Icons.Outlined.BugReport,
                        onClick = {
                            openExternalUri(
                                context = context,
                                uri = "https://github.com/znzsofficial/CalabiYauVoice_GUI/issues".toUri(),
                                onError = { showSnack(strings.getString(R.string.ui_no_browser_available)) }
                            )
                        }
                    )
                    SettingsDivider()
                    LinkItem(
                        title = strings.getString(R.string.ui_developer_on_bilibili),
                        subtitle = "NekoLaska",
                        icon = Icons.Outlined.Person,
                        onClick = {
                            // 优先尝试 bilibili 客户端 URI，打不开再用网页
                            val openedClient = openExternalUri(
                                context = context,
                                uri = "bilibili://space/15544900".toUri(),
                                newTask = true
                            )
                            if (!openedClient) {
                                openExternalUri(
                                    context = context,
                                    uri = "https://space.bilibili.com/15544900".toUri(),
                                    onError = { showSnack(strings.getString(R.string.ui_no_browser_available)) }
                                )
                            }
                        }
                    )
                }

                Spacer(Modifier.height(AppSpacing.xxLarge))

                Text(
                    text = strings.getString(R.string.ui_unofficial_community_app_data_from_bwiki_n),
                    style = MaterialTheme.typography.bodySmall,
                    color = footerProtection.foreground,
                    textAlign = TextAlign.Center,
                    lineHeight = MaterialTheme.typography.bodySmall.lineHeight,
                    modifier = Modifier.padding(horizontal = AppSpacing.medium)
                )
            }
        }
    }
}

private const val SHOW_SETTINGS_DEBUG_ITEM = false

@Composable
private fun TechTag(label: String, protection: AboutTextProtection) {
    Surface(
        shape = AppShapes.chip,
        color = protection.background
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = protection.foreground,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun LinkItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val titleProtection = aboutTextProtection(scheme.surfaceContainerLow, scheme.onSurface)
    val subtitleProtection = aboutTextProtection(scheme.surfaceContainerLow, scheme.onSurfaceVariant)
    val iconProtection = aboutTextProtection(scheme.surfaceContainerHigh, scheme.primary)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = SettingsRowHorizontalPadding, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsFramedIcon(
            icon = icon,
            containerColor = iconProtection.background,
            iconTint = iconProtection.foreground
        )
        Spacer(Modifier.width(SettingsRowIconGap))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = AppTextStyles.settingsItemTitle,
                    color = titleProtection.foreground
                )
                Spacer(Modifier.width(AppSpacing.medium))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    tint = subtitleProtection.foreground,
                    modifier = Modifier.size(AppSizes.iconSmall)
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = subtitleProtection.foreground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun openExternalUri(
    context: Context,
    uri: Uri,
    newTask: Boolean = false,
    onError: (() -> Unit)? = null
): Boolean = try {
    context.startActivity(
        Intent(Intent.ACTION_VIEW, uri).apply {
            if (newTask) flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    )
    true
} catch (_: Exception) {
    onError?.invoke()
    false
}

internal data class AboutTextProtection(val background: Color, val foreground: Color)

/** Preserve the theme's surface, including AMOLED, but never let mesh colors bleed under text. */
internal fun aboutTextProtection(background: Color, foreground: Color): AboutTextProtection {
    val opaqueBackground = background.copy(alpha = 1f)
    val opaqueForeground = foreground.copy(alpha = 1f)
    val backgroundLuminance = opaqueBackground.luminance()
    val foregroundLuminance = opaqueForeground.luminance()
    val contrast = (maxOf(backgroundLuminance, foregroundLuminance) + 0.05f) /
        (minOf(backgroundLuminance, foregroundLuminance) + 0.05f)
    // Custom/reduced-contrast palettes (also mid-theme transitions) may not supply an AA pair.
    val readableForeground = if (contrast >= 4.5f) opaqueForeground else {
        if ((backgroundLuminance + 0.05f) / 0.05f >= 1.05f / (backgroundLuminance + 0.05f)) {
            Color.Black
        } else {
            Color.White
        }
    }
    return AboutTextProtection(opaqueBackground, readableForeground)
}
