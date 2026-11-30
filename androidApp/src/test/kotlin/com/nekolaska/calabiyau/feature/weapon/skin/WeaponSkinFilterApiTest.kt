package com.nekolaska.calabiyau.feature.weapon.skin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WeaponSkinFilterApiTest {

    @Test fun emptyModernShellDoesNotPublishOrBlockACompleteLegacyCatalog() {
        val shell = """<div class="klbq-skin-card" data-param1="独舞"></div>"""
        val modern = """<div class="klbq-skin-card" data-param1="独舞"><div class="klbq-skin-card__name">独舞：现代外观</div></div>"""
        val legacy = """
            |- class="divsort" data-param1="独舞" data-param2="4" data-param3="限时商城" data-param4="480" data-param5="无"
            | <br /><a>独舞</a>：回味时光
        """.trimIndent()
        assertTrue(WeaponSkinFilterApi.parseWeaponSkinHtml(shell).isEmpty())
        assertTrue(WeaponSkinFilterApi.parseWeaponSkinHtml(modern + shell).isEmpty())
        assertEquals("独舞：回味时光", WeaponSkinFilterApi.parseWeaponSkinHtml("$shell\n$legacy").single().name)
        assertEquals("独舞：回味时光", WeaponSkinFilterApi.parseWeaponSkinHtml("$modern$shell\n$legacy").single().name)
        assertEquals("独舞：现代外观", WeaponSkinFilterApi.parseWeaponSkinHtml("$modern\n$legacy").single().name)
        val invalidLegacy = """|- class="divsort" data-param1="独舞" data-param2="4"""
        assertTrue(WeaponSkinFilterApi.parseWeaponSkinHtml("$modern$shell\n$legacy\n$invalidLegacy").isEmpty())
    }

    @Test fun galleryWrapperAndCardAreOneEntryAndWrapperMetadataIsAvailable() {
        val html = """
            <div class="gallerygrid-item" data-param1="小蜜蜂" data-param2="8">
              <div class="klbq-skin-card"><div class="klbq-skin-card__name">小蜜蜂：凝香鸣音</div></div>
            </div>
            <div class="gallerygrid-item" data-param1="独舞">
              <div class="klbq-skin-card" data-param1="独舞" data-param2="4">
                <div class="klbq-skin-card__name">独舞：回味时光</div>
              </div>
            </div>
        """.trimIndent()
        val skins = WeaponSkinFilterApi.parseWeaponSkinHtml(html)
        assertEquals(listOf("小蜜蜂：凝香鸣音", "独舞：回味时光"), skins.map { it.name })
        assertEquals(listOf(WeaponSkinFilterApi.Quality.COLLECTION, WeaponSkinFilterApi.Quality.PERFECT), skins.map { it.quality })
    }

    @Test fun nestedMetadataInheritsMissingFieldsAndKeepsExplicitEmptyFields() {
        val html = """
            <div class="gallerygrid-item" data-param1="独舞" data-param2="8" data-param3="限时商城" data-param4="480" data-param5="100">
              <div class="klbq-skin-card" data-param1="独舞" data-param3="" data-param5="无">
                <div class="klbq-skin-card__name">独舞：回味时光</div>
              </div>
            </div>
            <div class="gallerygrid-item" data-param1="小蜜蜂" data-param2="8" data-param3="限时商城" data-param4="480" data-param5="100">
              <div class="klbq-skin-card" data-param1="" data-param2="" data-param4="">
                <div class="klbq-skin-card__name">凝香鸣音</div>
              </div>
            </div>
        """.trimIndent()

        val (first, second) = WeaponSkinFilterApi.parseWeaponSkinHtml(html).also { assertEquals(2, it.size) }
        assertEquals("独舞：回味时光", first.name)
        assertEquals(WeaponSkinFilterApi.Quality.COLLECTION, first.quality)
        assertEquals(emptyList(), first.sources)
        assertEquals("480", first.crystalCost)
        assertEquals("", first.baseCost)
        assertEquals("小蜜蜂：凝香鸣音", second.name)
        assertEquals("小蜜蜂", second.weapon)
        assertEquals(null, second.quality)
        assertEquals(listOf("限时商城"), second.sources)
        assertEquals("", second.crystalCost)
        assertEquals("100", second.baseCost)
    }

    @Test fun wrapperWithOnlyOptionalFieldsStillRequiresACardIdentity() {
        val html = """
            <div class="gallerygrid-item" data-param2="8">
              <div class="klbq-skin-card" data-param1="独舞">
                <div class="klbq-skin-card__name">独舞：回味时光</div>
              </div>
            </div>
        """.trimIndent()

        assertEquals(WeaponSkinFilterApi.Quality.COLLECTION, WeaponSkinFilterApi.parseWeaponSkinHtml(html).single().quality)
        assertTrue(WeaponSkinFilterApi.parseWeaponSkinHtml(html.replace(" data-param1=\"独舞\"", "")).isEmpty())
        assertTrue(WeaponSkinFilterApi.parseWeaponSkinHtml(html.replace("独舞：回味时光", "独舞：")).isEmpty())
    }

    @Test fun modernCardKeepsBlankLineBeforeQuoteButNotHtmlIndentation() {
        val html = """<div class="gallerygrid-item klbq-skin-card" data-param1="小蜜蜂">
            <div class="klbq-skin-card__name">小蜜蜂：凝香鸣音</div>
            <div class="klbq-skin-card__desc"><span class="klbq-skin-card__label">简介：</span>
            <span class="klbq-skin-card__value">伴随着花香的清越鸣音。<br />
            <br />【“仲春惊蛰时节，你可有听到天地的鸣动？”】</span></div></div>"""
        assertEquals("伴随着花香的清越鸣音。\n\n【“仲春惊蛰时节，你可有听到天地的鸣动？”】",
            WeaponSkinFilterApi.parseWeaponSkinHtml(html).single().description)
    }

    @Test fun onlyFirstColonSeparatesWeaponFromSkinName() {
        val names = listOf("独舞：终章:", "独舞:终章：")
        val html = names.joinToString("") { name ->
            """<div class="klbq-skin-card" data-param1="独舞"><div class="klbq-skin-card__name">$name</div></div>"""
        }
        assertEquals(names, WeaponSkinFilterApi.parseWeaponSkinHtml(html).map { it.name })
    }

    @Test
    fun parsesLegacyDivsortRows() {
        val skins = WeaponSkinFilterApi.parseWeaponSkinHtml(
            html = """
            |- class="divsort" data-param1="独舞" data-param2="4" data-param3="限时商城" data-param4="480" data-param5="无"
            | <img alt="武器外观 1.png" src="https://patchwiki.biligame.com/images/klbq/thumb/a/ab/a.png/70px-a.png" srcset="https://patchwiki.biligame.com/images/klbq/a/ab/a.png 1.5x"/><br /><a>独舞</a>：回味时光
            | 这是一段足够长的武器外观介绍文字用于解析
            | 这是特别收录在武器皮肤套装中的获取信息
            """.trimIndent(),
            weaponMeta = mapOf("独舞" to WeaponSkinFilterApi.WeaponMeta("主武器", "微型冲锋枪"))
        )

        val skin = skins.single()
        assertEquals("独舞：回味时光", skin.name)
        assertEquals("独舞", skin.weapon)
        assertEquals("主武器", skin.weaponCategory)
        assertEquals("微型冲锋枪", skin.weaponType)
        assertEquals(WeaponSkinFilterApi.Quality.PERFECT, skin.quality)
        assertEquals(listOf("限时商城"), skin.sources)
        assertEquals("480", skin.crystalCost)
        assertEquals("", skin.baseCost)
        assertEquals("https://patchwiki.biligame.com/images/klbq/a/ab/a.png", skin.fullImageUrl)
        assertTrue(skin.description.contains("武器外观介绍"))
    }
}
