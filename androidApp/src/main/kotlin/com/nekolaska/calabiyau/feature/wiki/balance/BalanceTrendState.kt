package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.usage.BalanceTrendLoadOutcome
import com.nekolaska.calabiyau.feature.wiki.balance.api.BalanceDataApi
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceResult
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import data.ApiResult
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val DEFAULT_TREND_SEASON_COUNT = 6
internal const val MAX_TREND_HEROES = 4

/** The catalog is sorted newest first. Only seasons in the catalog become chart points and requests. */
internal fun selectTrendSeasons(options: List<FilterOption>, range: IntRange? = null): List<FilterOption> {
    val selected = if (range == null) {
        options.take(DEFAULT_TREND_SEASON_COUNT)
    } else {
        options.filter { it.code.toInt() in range }
    }
    return selected.asReversed()
}

// The Wiki titles and the shorter names in the official role list refer to the same characters.
private val balanceTrendAliases = mapOf(
    "米雪儿·李" to "米雪儿",
    "奥黛丽·格罗夫" to "奥黛丽",
    "玛德蕾娜·利里" to "玛德蕾娜",
    "加拉蒂亚·利里" to "加拉蒂亚"
)

internal fun resolveBalanceTrendHeroId(wikiName: String, characters: List<CharacterMeta>): Int? {
    fun identity(name: String): String = name.trim().let { balanceTrendAliases[it] ?: it }

    val requested = identity(wikiName).takeIf { it.isNotEmpty() } ?: return null
    val match = characters.singleOrNull { identity(it.name) == requested } ?: return null
    val id = match.code.toIntOrNull()?.takeIf { it > 0 } ?: return null
    return id.takeIf { characters.count { it.code.toIntOrNull() == id } == 1 }
}

internal data class BalanceTrendHero(val id: Int, val name: String)

internal data class BalanceTrendSelection(val slots: List<BalanceTrendHero?> = emptyList()) {
    // Only an uninitialized selection has no slots. Clearing a selection leaves the vacant slots in place.
    fun withDefault(hero: BalanceTrendHero?): BalanceTrendSelection =
        if (slots.isEmpty() && hero != null) toggle(hero) else this

    fun candidateNames(currentNames: Map<Int, String>): Map<Int, String> =
        currentNames + slots.filterNotNull().associate { it.id to it.name }

    fun toggle(hero: BalanceTrendHero): BalanceTrendSelection {
        val activeSlots = slots.ifEmpty { List(MAX_TREND_HEROES) { null } }
        val selectedSlot = activeSlots.indexOfFirst { it?.id == hero.id }
        val slot = if (selectedSlot >= 0) selectedSlot else activeSlots.indexOf(null)
        if (slot < 0) return this

        val updated = activeSlots.toMutableList()
        updated[slot] = if (selectedSlot >= 0) null else hero
        return BalanceTrendSelection(updated)
    }

    fun savedValues(): List<Any> = slots.flatMap { listOf(it?.id ?: 0, it?.name.orEmpty()) }

    companion object {
        fun restore(values: List<Any>): BalanceTrendSelection? {
            if (values.isEmpty()) return BalanceTrendSelection()
            if (values.size != MAX_TREND_HEROES * 2) return null
            val slots = values.chunked(2).map { (savedId, savedName) ->
                val id = savedId as? Int ?: return null
                val name = savedName as? String ?: return null
                if (id == 0) null else BalanceTrendHero(id, name)
            }
            return BalanceTrendSelection(slots)
        }
    }
}

internal data class BalanceTrendSeason(val data: BalanceResult?, val error: ApiResult.Error? = null) {
    val failed: Boolean get() = error != null
}

internal fun balanceTrendLoadOutcome(
    seasons: List<FilterOption>,
    results: Map<String, BalanceTrendSeason>,
    isLoading: Boolean,
    hasChart: Boolean,
    selectionCleared: Boolean
): BalanceTrendLoadOutcome? = when {
    hasChart -> BalanceTrendLoadOutcome.READY
    isLoading || selectionCleared || seasons.any { it.code !in results } -> null
    seasons.any { results[it.code]?.failed == true } -> BalanceTrendLoadOutcome.FAILED
    else -> BalanceTrendLoadOutcome.EMPTY
}

internal class BalanceTrendState private constructor(
    private val fetchSeason: suspend (BalanceDataQuery, Boolean) -> ApiResult<BalanceResult>
) {
    constructor() : this(BalanceDataApi::fetchQuery)

    constructor(fetchSeason: suspend (BalanceDataQuery) -> ApiResult<BalanceResult>) :
        this({ query, _ -> fetchSeason(query) })

    companion object {
        fun withSeasonLoader(fetchSeason: suspend (BalanceDataQuery, Boolean) -> ApiResult<BalanceResult>) =
            BalanceTrendState(fetchSeason)
    }

    private enum class Load { MISSING, REFRESH, RETRY_FAILED }

    private val seasons = mutableStateMapOf<String, BalanceTrendSeason>()
    private var loadedScope by mutableStateOf<BalanceDataQuery?>(null)
    private var loadedWindow = emptyList<String>()
    // Preserve interrupted work and whether it must bypass the result cache.
    private val pending = mutableMapOf<String, Boolean>()
    private var nextLoad = Load.MISSING
    private var loadVersion = 0L

    var loadTrigger by mutableIntStateOf(0)
        private set
    var isLoading by mutableStateOf(false)
        private set

    fun seasonsFor(scope: BalanceDataQuery?): Map<String, BalanceTrendSeason> =
        if (scope == loadedScope) seasons.toMap() else emptyMap()

    /** Update an already requested window without starting another season request. */
    fun acceptRankingResult(query: BalanceDataQuery, data: BalanceResult, refreshed: Boolean) {
        if (query.compareSeason != "0" || query.trendScope() != loadedScope || query.season !in loadedWindow) return
        val previousError = seasons[query.season]?.error
        seasons[query.season] = BalanceTrendSeason(data, error = previousError.takeUnless { refreshed })
        if (refreshed || pending[query.season] == false) pending.remove(query.season)
    }

    fun requestRefresh() {
        nextLoad = Load.REFRESH
        loadTrigger++
    }

    fun requestFailedRetry() {
        if (nextLoad == Load.REFRESH) return
        nextLoad = Load.RETRY_FAILED
        loadTrigger++
    }

    suspend fun load(
        scope: BalanceDataQuery,
        options: List<FilterOption>,
        onSeasonLoaded: ((BalanceDataQuery, BalanceResult, Boolean) -> Unit)? = null,
        isCurrent: () -> Boolean = { true }
    ) {
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) return
        val ticket = ++loadVersion
        val scopeChanged = loadedScope != scope
        if (scopeChanged) {
            seasons.clear()
            pending.clear()
            loadedScope = scope
        }
        // Load newest first and keep the overlapping points visible while revalidating them.
        val codes = options.asReversed().map(FilterOption::code)
        val sameWindow = codes == loadedWindow
        loadedWindow = codes
        val visibleCodes = codes.toSet()
        seasons.keys.retainAll(visibleCodes)
        pending.keys.retainAll(visibleCodes)
        val load = nextLoad.takeUnless { it == Load.RETRY_FAILED && (scopeChanged || !sameWindow) } ?: Load.MISSING
        val requested = when (load) {
            Load.REFRESH -> codes
            Load.RETRY_FAILED -> codes.filter { seasons[it]?.failed == true }
            Load.MISSING -> codes.filter { it !in seasons || it in pending }
        }
        nextLoad = Load.MISSING
        requested.forEach { code -> pending[code] = load != Load.MISSING || pending[code] == true }
        isLoading = requested.isNotEmpty()
        try {
            for (code in requested) {
                val query = scope.copy(season = code, compareSeason = "0")
                val refresh = pending[code] ?: continue
                val result = fetchSeason(query, refresh)
                currentCoroutineContext().ensureActive()
                if (ticket != loadVersion || !isCurrent()) return
                if (code !in pending) continue
                when (result) {
                    is ApiResult.Success -> {
                        seasons[code] = BalanceTrendSeason(result.value)
                        onSeasonLoaded?.invoke(query, result.value, refresh)
                    }
                    is ApiResult.Error -> seasons[code] = BalanceTrendSeason(seasons[code]?.data, error = result)
                }
                pending.remove(code)
            }
        } finally {
            if (ticket == loadVersion) isLoading = false
        }
    }
}
