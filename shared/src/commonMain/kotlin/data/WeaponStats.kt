package data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

/** TTK is stored as integer milliseconds. Null denotes a source cell marked 无. */
@Serializable
data class WeaponStats(
    val schema: Int, val stateCount: Int, val sampleCount: Int,
    val version: String, val seasons: String, val author: String,
    val source: String, val revision: Int, val images: List<String>, val notes: Map<String, String>,
    val rows: List<WeaponStat>,
    val ranking: Ranking = legacy
) {
    @Serializable
    data class Binding(val zh: String, val en: String, val target: String?)

    @Serializable
    data class Ranking(val weaponCount: Int, val weapons: List<Binding>, val ranges: Map<String, Coverage>)

    @Serializable
    enum class Coverage { STANDARD, HIP_FIRE_ONLY, ADS_AND_SLUGS }

    val hasRanking get() = ranking !== legacy

    companion object {
        // Only an omitted extension is legacy. Explicit null or an unknown coverage code is invalid.
        private val legacy = Ranking(0, emptyList(), emptyMap())
        private val json = Json(SharedJson) { coerceInputValues = false }
        fun parse(text: String): WeaponStats = json.decodeFromString(serializer(), text).also { table ->
            require(table.schema == 1 && table.revision > 0 && table.version.isNotBlank() && table.seasons.isNotBlank())
            require(table.stateCount > 0 && table.stateCount == table.rows.size)
            require(table.sampleCount == table.rows.sumOf { it.meters.size })
            require(table.rows.groupBy { it.name }.values.all { variants -> variants.count { it.isBase } == 1 })
            require(table.rows.distinctBy { it.key }.size == table.rows.size)
            if (table.hasRanking) table.validateRanking()
            for (r in table.rows) {
                require(r.name.isNotBlank() && r.state.isNotBlank() && r.ammo > 0 && r.rpm > 0)
                require(r.meters.firstOrNull() == 10 && r.meters.zipWithNext().all { (a,b) -> a < b })
                require(listOf(r.damage, r.dps, r.ttk210, r.ttk230).all { values ->
                    values.size == r.meters.size && values.all { it >= 0 }
                })
                require(r.head >= 0 && (r.bonus == null || r.bonus >= 0))
                require(listOf(r.head210, r.head230).all { it.size == 2 && it.all { n -> n == null || n >= 0 } })
                require(listOf(r.btk210, r.btk230).all { it.size == 3 && it.all { n -> n == null || n > 0 } })
            }
        }
    }

    private fun validateRanking() {
        val names = rows.map { it.name }.toSet()
        val rowKeys = names.associateBy(::weaponKey)
        require(rowKeys.size == names.size)
        val keys = mutableSetOf<String>()
        val targets = mutableSetOf<String>()
        require(ranking.weaponCount > 0 && ranking.weaponCount == ranking.weapons.size)
        for (weapon in ranking.weapons) {
            for (name in listOf(weapon.zh, weapon.en)) {
                val key = weaponKey(name)
                require(name == name.trim() && key.isNotEmpty() && keys.add(key))
                rowKeys[key]?.let { require(it == weapon.target) }
            }
            weapon.target?.let { require(it in names && targets.add(it)) }
        }
        require(ranking.ranges.keys == rows.flatMap { it.meters }.map { it.toString() }.toSet())
    }

    private fun weaponKey(name: String) = name.lowercase().filterNot { it.isWhitespace() || it in "-_" }

    fun weapon(input: String): Binding? {
        val key = weaponKey(input)
        val name = input.trim()
        return ranking.weapons.firstOrNull { it.zh == name || weaponKey(it.en) == key }
    }

    private fun matcher(query: String): (WeaponStat) -> Boolean {
        val binding = weapon(query) ?: return { it.matches(query) }
        return { it.name == binding.target }
    }

    fun statesFor(name: String) = rows.filter { it.name == name }

    /** Prefer the current distance. Prefer the shorter of two equally near distances. */
    fun alternative(distance: Int, baseOnly: Boolean, query: String): WeaponFilter? =
        alternative(distance, baseOnly, matcher(query))

    fun alternative(distance: Int, baseOnly: Boolean, include: (WeaponStat) -> Boolean): WeaponFilter? {
        val matches = rows.filter(include)
        val nearest = matches.flatMap { it.meters }.distinct()
            .minWithOrNull(compareBy<Int> { abs(it - distance) }.thenBy { it }) ?: return null
        val keepBase = baseOnly && matches.any { it.isBase && nearest in it.meters }
        return WeaponFilter(nearest, keepBase).takeUnless { nearest == distance && keepBase == baseOnly }
    }

    enum class RangeNotice { HIP_FIRE_ONLY, NO_HIP_FIRE, ADS_AND_SLUGS }

    fun distanceNotice(distance: Int, baseOnly: Boolean): RangeNotice? = when (ranking.ranges[distance.toString()]) {
        Coverage.HIP_FIRE_ONLY -> RangeNotice.HIP_FIRE_ONLY
        Coverage.ADS_AND_SLUGS -> if (baseOnly) RangeNotice.NO_HIP_FIRE else RangeNotice.ADS_AND_SLUGS
        else -> null
    }

    fun ranking(metric: WeaponMetric, distance: Int, baseOnly: Boolean, query: String = ""): List<WeaponSample> =
        ranking(metric, distance, baseOnly, matcher(query))

    fun ranking(metric: WeaponMetric, distance: Int, baseOnly: Boolean, include: (WeaponStat) -> Boolean): List<WeaponSample> {
        val sorted = rows.asSequence()
            .filter { (!baseOnly || it.isBase) && include(it) }
            .mapNotNull { it.sampleAt(distance) }
            .toList()
            .sortedBy { if (metric == WeaponMetric.DPS) -it.value(metric) else it.value(metric) }
        var rank = 0
        return sorted.mapIndexed { index, sample ->
            if (index == 0 || sorted[index - 1].value(metric) != sample.value(metric)) rank = index + 1
            sample.copy(rank = rank)
        }
    }
}

data class WeaponFilter(val distance: Int, val baseOnly: Boolean)

@Serializable
data class WeaponStat(
    val name: String, val state: String, val meters: List<Int>, val damage: List<Int>,
    val ammo: Int, val rpm: Int, val dps: List<Int>, val head: Int, val bonus: Int?,
    val ttk210: List<Int>, val ttk230: List<Int>, val head210: List<Int?>, val head230: List<Int?>,
    val btk210: List<Int?>, val btk230: List<Int?>
) {
    val key: String get() = "${name.length}:$name$state"
    val isBase: Boolean get() = state == "无" || state == "无/多重射击"
    val shotIntervalSec: Double get() = 60.0 / rpm
    val magEmptySec: Double get() = 60.0 * (ammo - 1) / rpm

    fun matches(query: String): Boolean {
        val term = query.trim().replace("珐格兰丝", "珐格兰斯")
        if (term.isEmpty() || name.contains(term, ignoreCase = true) || state.contains(term, ignoreCase = true)) return true
        val display = formatWeaponState(state)
        return if ('+' in term) display.filterNot { it.isWhitespace() }.contains(term.filterNot { it.isWhitespace() }, ignoreCase = true)
        else display.contains(term, ignoreCase = true)
    }

    fun sampleAt(distance: Int): WeaponSample? =
        meters.indexOf(distance).takeIf { it >= 0 }?.let { WeaponSample(this, it) }

    // Distances are strictly ascending. Equal gaps resolve to the shorter distance.
    fun nearestDistance(distance: Int) = meters.minBy { abs(it - distance) }
}

fun formatWeaponState(state: String): String = when (state) {
    "无" -> "基础"
    "无/多重射击" -> "多重射击"
    else -> state.removePrefix("无-").replace("-", " + ")
}

fun unionMeters(a: WeaponStat, b: WeaponStat) = (a.meters + b.meters).distinct().sorted()

enum class WeaponMetric(val label: String) { DPS("DPS"), BODY210("210 血 TTK"), BODY230("230 血 TTK") }

data class WeaponSample(val row: WeaponStat, val index: Int, val rank: Int? = null) {
    /** Raw difference. Negative milliseconds mean a quicker kill. */
    fun deltaFrom(baseline: Int, metric: WeaponMetric): Int = value(metric) - baseline

    fun value(metric: WeaponMetric) = when (metric) {
        WeaponMetric.DPS -> row.dps[index]
        WeaponMetric.BODY210 -> row.ttk210[index]
        WeaponMetric.BODY230 -> row.ttk230[index]
    }
}
