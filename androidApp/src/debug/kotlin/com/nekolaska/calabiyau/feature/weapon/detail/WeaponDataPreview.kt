package com.nekolaska.calabiyau.feature.weapon.detail

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.DamageRow
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients

@Preview(name = "常规数据 · 浅色", widthDp = 390, heightDp = 820, locale = "zh-rCN")
@Preview(name = "常规数据 · 窄屏大字号 AMOLED", widthDp = 320, heightDp = 1260, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WeaponDataPreview() {
    val dark = isSystemInDarkTheme()
    val detail = remember {
        checkNotNull(WeaponDetailApi.parseWeaponWikitext(
            "双端数据样例", "{{武器|类型=狙击步枪|射速=75|弹匣容量=5|后坐力控制移动端=0|蓄力速度移动端=60}}"
        )).copy(
            damageTable = listOf(
                DamageRow("10米", "150", "100", "75"),
                DamageRow("10米·蓄力", "180.5", "120", "90"),
                DamageRow("50米", "130", "-", "0"),
                DamageRow("移动端·10米", "145", "99", "68")
            ),
            baseDamage = "100",
            headMultiplier = "1.5",
            upperMultiplier = "1",
            lowerMultiplier = "0.75",
            mobileDamageCoefficients = WeaponDamageCoefficients("99", "1.46", "1", "0.69")
        )
    }
    DynamicMaterialExpressiveTheme(
        seedColor = Color(0xFF5378BA),
        motionScheme = MotionScheme.expressive(),
        isDark = dark,
        isAmoled = dark,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            WeaponDetailContent(detail, onOpenWikiUrl = {}, initialSection = WeaponSection.DATA)
        }
    }
}
