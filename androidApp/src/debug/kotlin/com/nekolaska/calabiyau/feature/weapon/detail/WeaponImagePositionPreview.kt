package com.nekolaska.calabiyau.feature.weapon.detail

import android.content.res.Configuration
import android.graphics.BitmapFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.tooling.preview.Preview
import java.io.File

@Preview(name = "默认字号", widthDp = 640, heightDp = 430, locale = "zh-rCN")
@Preview(name = "窄屏大字号 · 深色", widthDp = 640, heightDp = 430, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun WeaponImagePositionPreview() {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        val artwork = rememberPreviewArtwork()
        Surface {
            Row {
                WeaponDetailSkeleton(Modifier.weight(1f), weaponName = detail.name, loadedArtwork = artwork)
                Surface(Modifier.weight(1f)) { WeaponDetailContent(detail, onOpenWikiUrl = {}, loadedArtwork = artwork) }
            }
        }
    }
}

@Preview(name = "主图更新失败 · 保留已显示的图", widthDp = 360, heightDp = 340, locale = "zh-rCN")
@Preview(name = "原图失败 · 窄屏大字号", widthDp = 320, heightDp = 340, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun WeaponRetainedArtworkPreview() {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        val artwork = rememberPreviewArtwork()
        Surface {
            WeaponDetailContent(
                detail.copy(name = "焚焰者", type = "副武器", imageUrl = "file:///missing-weapon-preview.png"),
                onOpenWikiUrl = {},
                loadedArtwork = artwork
            )
        }
    }
}

@Composable
private fun rememberPreviewArtwork() = with(MaterialTheme.colorScheme) {
    val sampleColor = secondaryContainer
    remember(sampleColor) {
        val source = runCatching {
            System.getenv("WIKI_WEAPON_PREVIEW_ART")?.let { path -> File(path).inputStream().use(BitmapFactory::decodeStream) }
        }.getOrNull()
        mutableStateOf<Painter?>(source?.let { BitmapPainter(it.asImageBitmap()) } ?: ColorPainter(sampleColor))
    }
}

private val detail = WeaponDetailApi.WeaponDetail(
    name = "静风", user = "", type = "狙击枪", obtainMethod = "", description = "",
    fireRate = "", mobileFireRate = "", aimSpeed = "", spreadControl = "", recoilControl = "",
    reloadSpeed = "", moveSpeedChange = "", stringDamage = "", maxAmmo = "", magCapacity = "",
    mobileMagCapacity = "", secondaryAttack = "", fireMode = "", magnification = "", damageTable = emptyList(),
    baseDamage = "100", headMultiplier = "", upperMultiplier = "", lowerMultiplier = "",
    imageUrl = null,
    subPages = emptyList()
)
