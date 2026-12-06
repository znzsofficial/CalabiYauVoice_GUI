package com.nekolaska.calabiyau.feature.wiki.game.model

import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock.Kind

internal data class MobileRankedSections(
    val seasons: List<MobileRankedSeason>,
    val rules: FieldGuideChapter,
    val dateSource: String?,
    val rewardsSource: String?,
    val rewardNotes: List<FieldGuideBlock>,
    val unmatchedRewards: List<MobileSeasonReward>,
)

internal data class MobileRankedSeason(val title: String, val period: String, val rewardUrl: String?)

internal data class MobileSeasonReward(val title: String, val url: String)

private const val SEASON_DATES = "历史赛季时间"
private const val SEASON_REWARDS = "赛季奖励"
private const val DATE_SOURCE_LINK = "查看${SEASON_DATES}原文"
private const val REWARDS_SOURCE_LINK = "查看${SEASON_REWARDS}原文"
private const val SEASON_REWARD_LINK = "查看本季段位奖励原文"
private val rankedChapters = setOf("弦能排位", "晶源排位")
private val seasonCode = Regex("""^(?:[0-9]{2}SP[0-9]+|S[0-9]+)\s+""")

/** Project the validated reader blocks; an unrecognized shape can still use the full chapter. */
internal fun FieldGuideChapter.mobileRankedSections(): MobileRankedSections? {
    if (title !in rankedChapters) return null
    val outline = sections()
    val topLevel = outline.filter { it.depth == 0 && blocks[it.blocks.first].headingLevel == 3 }
    val dates = topLevel.singleOrNull { it.label == SEASON_DATES } ?: return null
    val rewards = topLevel.singleOrNull { it.label == SEASON_REWARDS } ?: return null
    val rules = copy(blocks = blocks.filterIndexed { index, _ -> index !in dates.blocks && index !in rewards.blocks })
    if (rules.blocks.none { it.kind != Kind.HEADING && !it.isModeButton }) return null

    val dateBlocks = blocks.subList(dates.blocks.first + 1, dates.blocks.last + 1)
    val (dateLinks, dateRows) = dateBlocks.partition { it.originalAnchor(DATE_SOURCE_LINK) != null }
    if (dateLinks.size > 1 || dateRows.isEmpty()) return null
    val seasons = dateRows.map { it.toMobileSeason() ?: return null }

    val rewardSections = outline.filter {
        it.depth > 0 && it.blocks.first in rewards.blocks && blocks[it.blocks.first].headingLevel > 0
    }
    if (rewardSections.any { it.depth != 1 || blocks[it.blocks.first].headingLevel != 4 }) return null
    val introEnd = rewardSections.firstOrNull()?.blocks?.first ?: (rewards.blocks.last + 1)
    val (rewardsLinks, introNotes) = blocks.subList(rewards.blocks.first + 1, introEnd)
        .partition { it.originalAnchor(REWARDS_SOURCE_LINK) != null }
    if (rewardsLinks.size > 1) return null
    val rewardNotes = introNotes.toMutableList()
    val seasonRewards = mutableListOf<MobileSeasonReward>()
    for (section in rewardSections) {
        val body = blocks.subList(section.blocks.first + 1, section.blocks.last + 1)
        val links = body.mapNotNull { it.originalAnchor(SEASON_REWARD_LINK) }
        seasonRewards += links.map { MobileSeasonReward(section.label, it) }
        val notes = body.filter { it.originalAnchor(SEASON_REWARD_LINK) == null }
        if (notes.isNotEmpty() || links.isEmpty()) {
            rewardNotes += blocks[section.blocks.first]
            rewardNotes += notes
        }
    }
    if (seasonRewards.isEmpty()) return null

    // Both sides must name exactly one entry. Keep ambiguous links under their original heading labels.
    val seasonCounts = seasons.groupingBy { it.title.seasonName() }.eachCount()
    val matchedRewards = seasonRewards.groupBy { it.title.trimEnd().removeSuffix("赛季段位奖励").seasonName() }
        .filter { (name, links) -> name.isNotBlank() && seasonCounts[name] == 1 && links.size == 1 }
        .mapValues { (_, links) -> links.single() }
    val usedRewards = matchedRewards.values.toSet()
    return MobileRankedSections(
        seasons = seasons.map { it.copy(rewardUrl = matchedRewards[it.title.seasonName()]?.url) },
        rules = rules,
        dateSource = dateLinks.singleOrNull()?.originalAnchor(DATE_SOURCE_LINK),
        rewardsSource = rewardsLinks.singleOrNull()?.originalAnchor(REWARDS_SOURCE_LINK),
        rewardNotes = rewardNotes,
        unmatchedRewards = seasonRewards.filterNot { it in usedRewards },
    )
}

private fun FieldGuideBlock.toMobileSeason(): MobileRankedSeason? {
    if (kind != Kind.RECORD || content.spans.any { it.url != null }) return null
    val fields = content.text.lines()
    if (fields.size != 2) return null
    val title = fields.singleOrNull { it.startsWith("赛季名称：") }?.removePrefix("赛季名称：")?.trim()
    val period = fields.singleOrNull { it.startsWith("起止时间：") }?.removePrefix("起止时间：")?.trim()
    if (title.isNullOrBlank() || period.isNullOrBlank()) return null
    return MobileRankedSeason(title, period, rewardUrl = null)
}

private fun FieldGuideBlock.originalAnchor(label: String): String? {
    if (kind != Kind.LINK || isModeButton) return null
    val span = content.spans.singleOrNull() ?: return null
    // Keep the parser's original fragment, which need not match the heading text.
    return span.url?.takeIf { span.text == label && it.substringAfter('#', "").isNotBlank() }
}

private fun String.seasonName(): String = seasonCode.replace(collapseWikiWhitespace().trim(), "")
