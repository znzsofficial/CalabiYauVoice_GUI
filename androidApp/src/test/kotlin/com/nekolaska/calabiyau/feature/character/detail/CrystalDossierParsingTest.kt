package com.nekolaska.calabiyau.feature.character.detail

import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CrystalDossier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CrystalDossierParsingTest {
    private val lilithSource = """
        {{晶源体
        |ID=306
        |星座=双子座
        |声优=中文：[[王美心]]<br>日文：[[佐佐木未来]]
        |初始血量=2000
        |初始护甲=600
        |普攻基础伤害=300
        |重击基础伤害=600
        |5级默认血量=4000
        |5级默认护甲=1250
        |10级默认血量=5600
        |10级默认护甲=1650
        |超弦体特性=旧标签
        |晶源体特性=隐身、移速加成、范围减速
        }}
    """.trimIndent()
    private val actorPath = "/klbq/%E7%8E%8B%E7%BE%8E%E5%BF%83"
    private val liveLink = """<a href="$actorPath" title="王美心">王美心</a>"""
    private val jpRedLink = """<a class="new" href="/klbq/index.php?title=佐佐木未来&amp;action=edit&amp;redlink=1">佐佐木未来</a>"""

    @Test fun currentDossierUsesSourceValuesAndLinksTheExactLiveVoiceArticle() {
        val html = currentDossier(
            row("声优", "中文：$liveLink<br>日文：$jpRedLink") +
                row("普攻基础伤害", "9999") + row("每提升1级", "增加2%移动速度", full = true)
        )
        val detail = assertNotNull(CharacterDetailApi.parseCharacterWikitext("莉莉丝", lilithSource, html))
        val dossier = assertNotNull(detail.crystalDossier)
        assertFalse(detail.isSuperstring)
        assertEquals("隐身、移速加成、范围减速", detail.traits)
        assertEquals("306", dossier.id)
        assertEquals("双子座", dossier.zodiac)
        assertEquals(
            mapOf(
                "初始血量" to "2000", "初始护甲" to "600", "普攻基础伤害" to "300", "重击基础伤害" to "600",
                "5级默认血量" to "4000", "5级默认护甲" to "1250", "10级默认血量" to "5600", "10级默认护甲" to "1650",
                "每提升1级" to "增加2%移动速度"
            ), dossier.values()
        )
        assertEquals("王美心", detail.cnVoiceActor)
        assertEquals("佐佐木未来", detail.jpVoiceActor)
        assertEquals("https://wiki.biligame.com$actorPath", dossier.cnVoiceActorUrl)
        assertNull(dossier.jpVoiceActorUrl)
    }

    @Test fun legacyDossierUsesItsRenderedRuleWhileSourceOnlyCacheKeepsTextAndZeros() {
        val source = """
            {{晶源体|ID=0|星座=&nbsp;|初始血量=0|初始护甲=|普攻基础伤害=<br>|重击基础伤害=0
            |10级默认护甲=<!--未录入-->|其他模式血量=999|每提升1级=不应直接采用
            |声优=中文：[[王美心]]<br>日文：[[佐佐木未来]]}}
        """.trimIndent()
        val detail = assertNotNull(CharacterDetailApi.parseCharacterWikitext("莉莉丝", source))
        val cached = assertNotNull(detail.crystalDossier)
        val sourceValues = mapOf("初始血量" to "0", "重击基础伤害" to "0")
        assertEquals("0", cached.id)
        assertNull(cached.zodiac)
        assertEquals(sourceValues, cached.values())
        assertEquals("王美心", detail.cnVoiceActor)
        assertEquals("佐佐木未来", detail.jpVoiceActor)
        assertNull(cached.cnVoiceActorUrl)
        assertNull(cached.jpVoiceActorUrl)
        val withoutId = assertNotNull(CharacterDetailApi.parseCharacterWikitext(
            "爆裂魔怪", "{{晶源体|ID=&nbsp;}}"
        )?.crystalDossier)
        assertNull(withoutId.id)

        val oldHtml = """
            <h2><span class="mw-headline">晶源体设定&amp;数值</span></h2>
            <table class="klbqtable role-profile-table">
              <tr><th>声优</th><td>中文：<a class="new" href="/klbq/index.php?title=王美心&amp;redlink=1">王美心</a><br>日文：$jpRedLink</td></tr>
              <tr><th>每提升1级</th><td>增加3%移动速度</td></tr>
            </table>
        """.trimIndent()
        val oldDossier = assertNotNull(CharacterDetailApi.parseCharacterWikitext("莉莉丝", source, oldHtml)?.crystalDossier)
        assertEquals(sourceValues + ("每提升1级" to "增加3%移动速度"), oldDossier.values())
        assertNull(oldDossier.cnVoiceActorUrl)
        assertNull(oldDossier.jpVoiceActorUrl)
    }

    @Test fun ignoresForeignMismatchedAndAmbiguousLinksAndRules() {
        val invalidLinks = listOf(
            """<a href="https://example.com$actorPath">王美心</a>""",
            """<a href="https://wiki.biligame.com:8080$actorPath">王美心</a>""",
            """<a href="/other/${actorPath.substringAfterLast('/')}">王美心</a>""",
            """<a href="/klbq/另一位声优">王美心</a>""",
            """<a href="$actorPath">王美心演员</a>""",
            """<a href="$actorPath#资料">王美心</a>""",
            """<a class="new" href="$actorPath">王美心</a>""",
            liveLink + liveLink
        )
        for (link in invalidLinks) {
            val html = currentDossier(row("声优", "中文：$link") + row("身份", liveLink)) +
                """<table class="role-profile-table"><tr><th>每提升1级</th><td>干扰项</td></tr></table>"""
            val dossier = assertNotNull(CharacterDetailApi.parseCharacterWikitext("莉莉丝", lilithSource, html)?.crystalDossier)
            assertNull(dossier.cnVoiceActorUrl, link)
            assertNull(dossier.values()["每提升1级"])
        }

        val duplicated = row("声优", "中文：$liveLink") + row("每提升1级", "增加2%移动速度", full = true)
        val dossier = assertNotNull(CharacterDetailApi.parseCharacterWikitext(
            "莉莉丝", lilithSource, currentDossier(duplicated + duplicated)
        )?.crystalDossier)
        assertNull(dossier.cnVoiceActorUrl)
        assertNull(dossier.values()["每提升1级"])
    }

    @Test fun superstringDoesNotAcquireCrystalDossierFields() {
        val detail = assertNotNull(CharacterDetailApi.parseCharacterWikitext(
            "角色", "{{超弦体|ID=0|星座=双子座|初始血量=2000}}", currentDossier(row("每提升1级", "增加2%移动速度"))
        ))
        assertNull(detail.crystalDossier)
    }

    private fun CrystalDossier.values(): Map<String, String> = combatValues.associate { it.label to it.value }

    private fun currentDossier(rows: String): String = """
        <div class="klbq-zombie-dossier"><div class="klbq-zombie-block">
        <div class="klbq-zombie-info-grid">$rows</div>
        </div></div>
    """.trimIndent()

    private fun row(label: String, value: String, full: Boolean = false): String {
        val rowClasses = if (full) "klbq-zombie-info klbq-zombie-info--full" else "klbq-zombie-info"
        return """<div class="$rowClasses"><span>$label</span><strong>$value</strong></div>"""
    }
}
