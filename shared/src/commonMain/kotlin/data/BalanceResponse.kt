package data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** Validated primary rows with a separate status for the optional comparison. */
class BalanceResponse private constructor(
    val attackers: List<Hero>,
    val defenders: List<Hero>,
    val comparison: Comparison?,
    val comparisonMalformed: Boolean
) {
    data class Hero(
        val id: Int,
        val name: String,
        val winRate: Double?,
        val selectRate: Double?,
        val kd: Double?,
        val damageAve: Double?,
        val score: Double?
    ) {
        companion object {
            /** Only a complete, explicitly all-zero row is the service's no-match placeholder. */
            fun isPlaceholder(winRate: Double?, selectRate: Double?, kd: Double?, damageAve: Double?, score: Double?): Boolean =
                winRate == 0.0 && selectRate == 0.0 && kd == 0.0 && damageAve == 0.0 && score == 0.0
        }
    }

    class Comparison(val attackers: Map<Int, Hero>, val defenders: Map<Int, Hero>)

    companion object {
        /** Missing or null comparison data is valid; a broken comparison cannot invalidate the primary rows. */
        fun parse(body: String, compareRequested: Boolean? = null): BalanceResponse {
            val root = SharedJson.parseToJsonElement(body) as? JsonObject ?: malformed()
            val data = root["jData"] as? JsonObject ?: malformed()
            val code = data.primitive("iRet")?.contentOrNull?.takeIf { it.isNotBlank() } ?: malformed()
            if (code != "0") throw NoSuchElementException(data.primitive("sMsg")?.contentOrNull ?: "查询失败")

            val main = data["data1"] as? JsonObject ?: malformed()
            main.requireReportedSide()
            val attackers = parseMainSide(main["side1"])
            val defenders = parseMainSide(main["side2"])
            val compare = data["data2"].takeIf { compareRequested != false && it != JsonNull }
            val comparison = compare?.let {
                try {
                    parseComparison(it as? JsonObject ?: malformed())
                } catch (_: IllegalStateException) {
                    null
                }
            }
            return BalanceResponse(attackers, defenders, comparison, comparisonMalformed = compare != null && comparison == null)
        }

        private fun parseMainSide(side: JsonElement?): List<Hero> {
            if (side == null) return emptyList()
            return (side as? JsonArray ?: malformed()).map { parseHero(it) }.also { heroes ->
                if (heroes.distinctBy(Hero::id).size != heroes.size) malformed()
            }
        }

        private fun parseComparison(sides: JsonObject): Comparison {
            sides.requireReportedSide()
            fun parseSide(side: JsonElement?): Map<Int, Hero> {
                val heroes = when (side) {
                    null, JsonNull -> return emptyMap()
                    is JsonArray -> side.mapNotNull { value ->
                        value.takeUnless { it == JsonNull }?.let { parseHero(it, requireName = false) }
                    }
                    is JsonObject -> side.entries.mapNotNull { (key, value) ->
                        value.takeUnless { it == JsonNull }?.let { parseHero(it, key.toIntOrNull(), requireName = false) }
                    }
                    else -> malformed()
                }
                return heroes.associateBy(Hero::id).also { if (it.size != heroes.size) malformed() }
            }
            return Comparison(parseSide(sides["side1"]), parseSide(sides["side2"]))
        }

        private fun parseHero(value: JsonElement, keyId: Int? = null, requireName: Boolean = true): Hero {
            val row = value as? JsonObject ?: malformed()
            val rowId = row["id"]?.takeUnless { it == JsonNull }?.let {
                (it as? JsonPrimitive)?.intOrNull ?: malformed()
            }
            if (keyId != null && rowId != null && keyId != rowId) malformed()
            fun metric(key: String): Double? = row.primitive(key)?.doubleOrNull?.takeIf(Double::isFinite)
            return Hero(
                id = rowId ?: keyId ?: malformed(),
                name = row.primitive("heroName")?.contentOrNull ?: if (requireName) malformed() else "",
                winRate = metric("winRate"),
                selectRate = metric("selectRate"),
                kd = metric("kd"),
                damageAve = metric("damageAve"),
                score = metric("score")
            )
        }

        // One-side replies exist. A completely absent result is different from explicitly empty sides.
        private fun JsonObject.requireReportedSide() {
            if ("side1" !in this && "side2" !in this) malformed()
        }

        private fun JsonObject.primitive(key: String) = this[key] as? JsonPrimitive

        private fun malformed(): Nothing = error("返回数据格式异常")
    }
}
