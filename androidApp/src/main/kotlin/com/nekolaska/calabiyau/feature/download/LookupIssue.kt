package com.nekolaska.calabiyau.feature.download

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import data.WikiLookupIssue
import data.WikiLookupIssue.Reason
import data.wikiLookupIssue
import kotlinx.coroutines.CancellationException

/** Only resource identifiers and numeric arguments may cross into lookup UI state. */
internal sealed interface LookupIssue {
    data class Reason(val label: Int) : LookupIssue
    data class Http(val status: Int) : LookupIssue
    data class Cooldown(val seconds: Long) : LookupIssue
    data class Incomplete(val agents: Int) : LookupIssue

    fun render(strings: Resources): String = when (this) {
        is Reason -> strings.getString(label)
        is Http -> strings.getString(R.string.download_lookup_http, status)
        is Cooldown -> strings.getString(R.string.lookup_cooldown, seconds.toString())
        is Incomplete -> strings.getString(R.string.lookup_incomplete, agents.toString())
    }

    companion object {
        val Unknown = Reason(R.string.download_lookup_unknown)
        val ReadInterrupted = Reason(R.string.lookup_load)
        val SearchInterrupted = Reason(R.string.lookup_search)
        val QueryInterrupted = Reason(R.string.lookup_lookup)
    }
}

internal fun Throwable.lookupIssue(): LookupIssue =
    if (this is CancellationException) LookupIssue.ReadInterrupted else wikiLookupIssue().toLookupIssue()

internal fun WikiLookupIssue.toLookupIssue(): LookupIssue = when (this) {
    is WikiLookupIssue.Http -> LookupIssue.Http(status)
    is WikiLookupIssue.Cooldown -> LookupIssue.Cooldown(seconds)
    is WikiLookupIssue.Incomplete -> LookupIssue.Incomplete(agents)
    is Reason -> LookupIssue.Reason(when (this) {
        Reason.UNKNOWN -> R.string.download_lookup_unknown
        Reason.TIMEOUT -> R.string.download_lookup_timeout
        Reason.NETWORK -> R.string.download_lookup_network
        Reason.PREVIOUS -> R.string.ui_includes_previous_results
        Reason.API -> R.string.lookup_api
        Reason.HTML -> R.string.lookup_html
        Reason.JSON -> R.string.lookup_json
        Reason.MISSING -> R.string.lookup_missing
        Reason.VERIFY -> R.string.lookup_verify
        Reason.TOKEN -> R.string.lookup_token
        Reason.STALE -> R.string.lookup_stale
        Reason.FILES -> R.string.lookup_files
        Reason.AGENTS -> R.string.lookup_agents
        Reason.PAGE -> R.string.lookup_page
        Reason.VOICE_INVALID -> R.string.download_lookup_voice_invalid
        Reason.LINES -> R.string.lookup_lines
        Reason.NAME -> R.string.lookup_name
        Reason.FILE -> R.string.lookup_file
        Reason.ADDRESS -> R.string.lookup_address
        Reason.LIMITED -> R.string.lookup_limited
        Reason.PAUSED -> R.string.lookup_paused
    })
}
