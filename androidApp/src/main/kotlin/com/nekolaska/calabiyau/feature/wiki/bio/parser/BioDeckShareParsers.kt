package com.nekolaska.calabiyau.feature.wiki.bio.parser

import com.nekolaska.calabiyau.feature.wiki.bio.model.DeckCardOption
import com.nekolaska.calabiyau.feature.wiki.bio.model.PcCard
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object BioDeckShareParsers {

    private val officialCardId = Regex("[1-9][0-9]*")
    private val officialIndex = Regex("[0-9]+")

    /** The PC catalog can precede the official share index table. Add verified card IDs,
     * never infer a bit position from card order, filename or Lua table keys. */
    fun completeFromPcCatalog(
        shareCards: Map<String, List<DeckCardOption>>, pcCards: List<PcCard>
    ): Map<String, List<DeckCardOption>> {
        val allKnownIds = buildSet {
            for (options in shareCards.values) {
                options.mapTo(this) { it.cardId }
                if (options is OfficialFactionCards) addAll(options.reservedIds)
            }
        }
        return shareCards.mapValues { (faction, options) ->
            val missing = pcCards.filter {
                it.faction == faction && it.cardId.isNotBlank() && it.cardId !in allKnownIds &&
                    it.rarity in 2..4 && !it.category.contains("天赋") && it.name.isNotBlank() && it.name != "未知卡牌"
            }.distinctBy { it.cardId }.map {
                DeckCardOption(it.name, it.cardId, when (it.rarity) { 4 -> "完美"; 3 -> "卓越"; else -> "精致" },
                    isDefault = it.defaultTag == "默认", index = -1)
            }
            if (options is OfficialFactionCards) options.withAdditionalCards(missing) else options + missing
        }
    }

    /** Fail closed instead of publishing a different, partially resolved selection. */
    fun resolveSelectedCards(ids: List<String>, options: List<DeckCardOption>): List<DeckCardOption> {
        require(ids.isNotEmpty()) { "至少需要选择 1 张卡牌" }
        validateCardOptions(options)
        val byId = options.associateBy { it.cardId }
        return ids.distinct().map { id ->
            requireNotNull(byId[id]) { "卡牌数据不完整：未知卡牌 $id，请刷新卡牌数据" }
        }
    }

    /** Empty code is allowed only with explicit consent to publish a card-list-only deck. */
    fun publicationShareCode(cards: List<DeckCardOption>, faction: String, allowMissingShareCode: Boolean): String {
        require(cards.isNotEmpty()) { "卡牌不能为空" }
        require(faction in BioDeckShareCodecs.factions) { "无效阵营" }
        validateCardOptions(cards)
        if (cards.any { it.index == -1 }) {
            require(allowMissingShareCode) { "所选卡牌尚无 Wiki 分享码索引，请选择仅发布卡牌列表或等待卡表更新" }
            return ""
        }
        return BioDeckShareCodecs.encodeShareCode(cards.map { it.index }, faction)
    }

    internal fun validateCardOptions(cards: List<DeckCardOption>) {
        val ids = mutableSetOf<String>()
        val indexes = mutableSetOf<Int>()
        for (card in cards) {
            require(card.cardId.isNotBlank() && ids.add(card.cardId)) { "卡牌 ID 无效或冲突，请刷新卡牌数据" }
            require(card.index in -1 until BioDeckShareCodecs.MAX_CARD_BITS) { "卡牌索引无效，请刷新卡牌数据" }
            require(card.index < 0 || indexes.add(card.index)) { "卡牌索引冲突，请刷新卡牌数据" }
        }
    }

    internal fun parseOfficialTable(table: JsonObject): Map<String, List<DeckCardOption>> {
        val factions = BioDeckShareCodecs.factions.associateWith { faction ->
            parseOfficialRows(requireNotNull(table[faction] as? JsonArray))
        }
        val ids = factions.values.flatten().map { it.cardId }
        require(ids.toSet().size == ids.size) { "卡牌 ID 在不同阵营重复" }
        return factions.mapValues { (_, rows) -> OfficialFactionCards(rows).also { require(it.isNotEmpty()) } }
    }

    fun parseFactionCards(arr: JsonArray): List<DeckCardOption> =
        OfficialFactionCards(parseOfficialRows(arr))

    // Preserve the named-only List API while retaining reserved IDs for PC completion.
    private class OfficialFactionCards private constructor(
        private val named: List<DeckCardOption>, val reservedIds: Set<String>
    ) : AbstractList<DeckCardOption>() {
        constructor(rows: List<DeckCardOption>) : this(
            rows.filter { it.name.isNotBlank() }, rows.filter { it.name.isBlank() }.map { it.cardId }.toSet()
        )

        override val size: Int get() = named.size
        override fun get(index: Int): DeckCardOption = named[index]

        fun withAdditionalCards(cards: List<DeckCardOption>): OfficialFactionCards =
            if (cards.isEmpty()) this else OfficialFactionCards(named + cards, reservedIds)
    }

    private fun parseOfficialRows(arr: JsonArray): List<DeckCardOption> = arr.map { element ->
        val row = requireNotNull(element as? JsonObject)
        // The official table can explicitly leave a reserved slot unnamed (e.g. revision 119471).
        // Its ID and bit still participate in validation before it is omitted from the selectable cards.
        val name = requireNotNull((row["name"] as? JsonPrimitive)?.takeIf { it.isString }).content
        require(name.isEmpty() || name.isNotBlank())
        val cardId = requireNotNull(row.field("cardid")).also { require(officialCardId.matches(it)) }
        val index = requireNotNull(row.field("index")?.takeIf(officialIndex::matches)?.toIntOrNull())
        require(index in 0 until BioDeckShareCodecs.MAX_CARD_BITS)
        DeckCardOption(name.trim(), cardId, row.field("quality").orEmpty(),
            isDefault = row.field("default").equals("true", ignoreCase = true), index = index)
    }.also(::validateCardOptions)

    private fun JsonObject.field(key: String): String? {
        val value = this[key] ?: return null
        require(value is JsonPrimitive && value != JsonNull) { "无效卡牌字段：$key" }
        return value.content.trim()
    }
}
