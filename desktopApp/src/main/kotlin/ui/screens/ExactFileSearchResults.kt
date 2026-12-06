package ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.ExactFileStatus
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Button
import io.github.composefluent.component.CheckBox
import io.github.composefluent.component.ProgressRing
import io.github.composefluent.component.Text
import viewmodel.ExactFileSearchState

@Composable
internal fun ExactFileSearchResults(
    state: ExactFileSearchState,
    isSearching: Boolean,
    onSelectedChange: (String, Boolean) -> Unit,
    onSelectAll: (Boolean) -> Unit
) {
    val entries = remember(state.result) {
        state.result?.entries.orEmpty().distinctBy { it.status to it.name }
    }
    val matchCount = state.foundFiles.size

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("按文件名查找结果", fontWeight = FontWeight.Bold, fontSize = 20.sp)

        if (isSearching) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProgressRing(size = 18.dp)
                Text("正在查找文件…")
            }
        } else if (state.result == null) {
            Text("在左侧粘贴完整文件名，再点击「查找」。")
        } else {
            val error = state.refreshError ?: state.result.error
            if (error != null) {
                val prefix = when {
                    state.refreshError != null && matchCount > 0 -> "本次查找失败，显示上次结果"
                    state.refreshError != null -> "查找失败"
                    entries.isEmpty() -> "查找失败"
                    else -> "查询未全部确认"
                }
                Text("$prefix：$error", color = FluentTheme.colors.system.attention)
            }
            if (entries.isEmpty() && error == null) Text("没有可查询的文件名。")

            if (entries.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("已选 ${state.selectedNames.size} / $matchCount 个可下载文件", Modifier.weight(1f))
                    Button(onClick = { onSelectAll(true) }, disabled = matchCount == 0) { Text("全选") }
                    Button(onClick = { onSelectAll(false) }, disabled = state.selectedNames.isEmpty()) { Text("清空") }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(entries, key = { "${it.status}:${it.name}" }) { entry ->
                        val found = entry.status == ExactFileStatus.FOUND && !entry.url.isNullOrBlank()
                        val checked = entry.name in state.selectedNames
                        val status = when (entry.status) {
                            ExactFileStatus.FOUND -> when {
                                !found -> "链接缺失"
                                entry.stale -> "上次找到"
                                else -> "已找到"
                            }
                            ExactFileStatus.MISSING -> "未找到"
                            ExactFileStatus.INVALID -> "文件名无效"
                            ExactFileStatus.UNRESOLVED -> "未完成查询"
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = found) { onSelectedChange(entry.name, !checked) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (found) {
                                CheckBox(checked = checked, onCheckStateChange = { onSelectedChange(entry.name, it) })
                            }
                            Text(entry.name.ifBlank { "（空文件名）" }, Modifier.weight(1f))
                            Text(status, color = FluentTheme.colors.text.text.secondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
