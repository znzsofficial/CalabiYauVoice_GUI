package com.nekolaska.calabiyau.feature.download

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import data.WikiMetadataApiFailure
import data.WikiMetadataCooldown
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import util.HttpStatusFailure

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

internal fun Throwable.lookupIssue(): LookupIssue = when (this) {
    is WikiMetadataCooldown -> LookupIssue.Cooldown(retryAfterSeconds)
    is WikiMetadataApiFailure -> LookupIssue.Reason(R.string.lookup_api)
    is HttpStatusFailure -> if (status in 100..599) LookupIssue.Http(status)
        else LookupIssue.Unknown
    is SocketTimeoutException -> LookupIssue.Reason(R.string.download_lookup_timeout)
    is SocketException, is UnknownHostException -> LookupIssue.Reason(R.string.download_lookup_network)
    is CancellationException -> LookupIssue.ReadInterrupted
    else -> message?.let(::legacyLookupIssue) ?: LookupIssue.Unknown
}

private val wikiReadStatus = Regex("HTTP ([1-5][0-9]{2})")
private val wikiReadCooldown = Regex("Wiki (?:暂时限制访问|暂未恢复)，请稍后重试（([0-9]+) 秒）")
private val voiceScanIncomplete = Regex("有 ([0-9]+) 个角色的台词未能读取，可重试搜索。")
private val safeWikiReadReasons = mapOf(
    "部分结果来自上次查询" to R.string.ui_includes_previous_results,
    "Wiki API 返回错误" to R.string.lookup_api,
    "Wiki 返回了 HTML" to R.string.lookup_html,
    "Wiki 响应不是有效的 JSON 对象" to R.string.lookup_json,
    "Wiki 响应缺少公开查询结果" to R.string.lookup_missing,
    "Wiki 暂时无法核实文件，请稍后重试" to R.string.lookup_verify,
    "Wiki 文件查询返回了无效的分页标记" to R.string.lookup_token,
    "Wiki 分页结果的新旧状态不一致，部分文件未查完" to R.string.lookup_stale,
    "Wiki 未返回有效的文件列表" to R.string.lookup_files,
    "Wiki 返回的角色目录不完整" to R.string.lookup_agents,
    "Wiki 未找到此角色的语音页" to R.string.lookup_page,
    "Wiki 未返回语音页" to R.string.lookup_page,
    "Wiki 未返回有效的语音 JSON" to R.string.lookup_json,
    "Wiki 返回了无效的语音页标题" to R.string.download_lookup_voice_invalid,
    "Wiki 返回了其他角色的语音页" to R.string.download_lookup_voice_invalid,
    "Wiki 未返回语音台词结构" to R.string.download_lookup_voice_invalid,
    "Wiki 未返回有效的语音页查询结果" to R.string.download_lookup_voice_invalid,
    "语音页的 XML 无效" to R.string.download_lookup_voice_invalid,
    "Wiki 语音响应过大" to R.string.download_lookup_voice_invalid,
    "语音页未解析到台词" to R.string.lookup_lines,
    "无效的语音文件名" to R.string.lookup_name,
    "Wiki 未找到此语音文件" to R.string.lookup_file,
    "无法取得语音文件地址" to R.string.lookup_address,
    "Wiki 正在冷却，已保留部分搜索结果。请稍后重试。" to R.string.lookup_limited,
    "Wiki 暂时不可用，已停止继续查询。请稍后重试。" to R.string.lookup_paused,
    "查询已中断，请重试" to R.string.lookup_lookup,
    "搜索已中断，请重试" to R.string.lookup_search,
    "读取已中断，请重试" to R.string.lookup_load
)

/** Shared lookup results and older exceptions still carry text. Never forward arbitrary details. */
internal fun legacyLookupIssue(message: String): LookupIssue {
    val reason = message.removePrefix("搜索失败: ").removePrefix("分类扫描失败：").substringBefore('；').trim()
    safeWikiReadReasons[reason]?.let { return LookupIssue.Reason(it) }
    fun digits(pattern: Regex) = pattern.matchEntire(reason)?.groupValues?.get(1)
    digits(wikiReadStatus)?.toIntOrNull()?.let { return LookupIssue.Http(it) }
    digits(wikiReadCooldown)?.toLongOrNull()?.let { return LookupIssue.Cooldown(it) }
    digits(voiceScanIncomplete)?.toIntOrNull()?.let { return LookupIssue.Incomplete(it) }
    return LookupIssue.Unknown
}
