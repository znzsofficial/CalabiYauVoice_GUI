package com.nekolaska.calabiyau.feature.weapon.detail.parser

import com.nekolaska.calabiyau.core.wiki.wikiTemplates
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDataValue
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponExtractionGrade
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponExtractionProfile
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponExtractionSlot
import util.wikiPathEncode

internal object WeaponExtractionParser {
    private const val dataTemplate = "弦溯战线武器"
    private const val previewWidget = "#widget:弦溯战线武器改装预览"
    private val qualityOrder = listOf(1 to "优秀", 2 to "精致", 3 to "卓越", 4 to "完美", 8 to "臻藏", 5 to "传说")
    private val slotOrder = listOf("枪口", "枪管", "瞄具", "枪栓", "枪械增幅器", "导轨", "握把", "弹匣", "枪托")
    private val decimal = Regex("[0-9]+(?:\\.[0-9]+)?")

    fun parse(
        weaponName: String,
        source: WeaponSourceSections,
        html: WeaponArticleSections,
        hasOnlyWikitext: Boolean
    ): WeaponExtractionProfile? {
        val arguments = source.extractionSection("武器数据").wikiTemplates(dataTemplate)
            .singleOrNull()?.namedParameters().orEmpty()

        fun number(key: String) = arguments[key].publishedNumber()
        val attributes = buildList {
            fun addStat(label: String, value: String?) {
                if (value != null) add(WeaponDataValue(label, value))
            }
            addStat("弹种", arguments["弹种"].publishedText())
            addStat("弹匣", number("弹匣")?.let { "$it 发" })
            addStat("耐久消耗", number("耐久消耗")?.let { "$it / 发" })
            addStat("射速", number("射速")?.let { "$it 发/分" })
            addStat("枪口初速", number("枪口初速")?.let { "$it m/s" })
            for (label in listOf("散射控制", "后坐力控制", "操控速度")) addStat(label, number(label))
            addStat("弦化伤害倍率", number("弦化伤害倍率")?.let { "$it%" })
            addStat("枪声传播距离", number("枪声传播距离")?.let { "$it m" })
            addStat("重量", number("重量")?.let { "$it g" })
            addStat("搜刮耗时", arguments["搜索时间"]?.removeSuffix("s")?.trim().publishedNumber()?.let { "$it s" })
        }
        val grades = qualityOrder.mapNotNull { (code, name) ->
            fun price(key: String) = (arguments["$key$name"] ?: arguments[key].takeIf { code == 1 }).publishedNumber()
            val damage = number("伤害$name")
            val reference = price("价值")
            val sale = price("售价")
            if (damage == null && reference == null && sale == null) null
            else WeaponExtractionGrade(code, name, damage, reference, sale)
        }
        // The published total includes slots that unlock after the 优秀 grade.
        val attachmentSlotCount = number("槽位")
        val attachments = slotOrder.mapNotNull { slot ->
            val options = arguments["${slot}配件"].orEmpty().split('、')
                .mapNotNull { it.trim().publishedText() }.distinct()
            options.takeIf { it.isNotEmpty() }?.let { WeaponExtractionSlot(slot, it) }
        }
        val previewPage = source.extractionSection(EXTRACTION_PREVIEW_HEADING).wikiTemplates()
            .singleOrNull { it.name.equals(previewWidget, ignoreCase = true) }?.namedParameters()?.get("page")
        val anchor = when {
            previewPage != "{{PAGENAME}}" && previewPage != weaponName -> null
            hasOnlyWikitext -> EXTRACTION_PREVIEW_ROOT
            else -> html.extractionPreviewAnchor(weaponName)
        }
        val previewUrl = anchor?.let {
            "https://wiki.biligame.com/klbq/${weaponName.wikiPathEncode()}#${it.wikiPathEncode()}"
        }

        val hasData = grades.isNotEmpty() || attributes.isNotEmpty() || attachmentSlotCount != null || attachments.isNotEmpty()
        if (!hasData && previewUrl == null) return null
        return WeaponExtractionProfile(attributes, grades, attachmentSlotCount, attachments, previewUrl)
    }

    // The source currently publishes literal values. Leave absent or unrecognized fields unavailable.
    private fun String?.publishedNumber() = this?.takeIf { it.length <= 24 && decimal.matches(it) }

    private fun String?.publishedText() = this?.takeIf { value ->
        value.isNotBlank() && value.length <= 100 && value.none { it in "[]{}<>\r\n" }
    }
}
