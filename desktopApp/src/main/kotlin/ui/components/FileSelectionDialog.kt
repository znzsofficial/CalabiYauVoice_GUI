package ui.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import io.github.composefluent.ExperimentalFluentApi
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.*
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Search
import viewmodel.FileDialogContent
import viewmodel.FileDialogState

@OptIn(ExperimentalFluentApi::class)
@Composable
internal fun FileSelectionDialog(
    dialog: FileDialogState,
    onRefresh: (Long) -> Unit,
    onFilterChange: (Long, String) -> Unit,
    onClose: (Long) -> Unit,
    onConfirm: (Long, Set<String>) -> Unit
) {
    val requestId = dialog.requestId
    val title = dialog.category
    val ready = dialog.content as? FileDialogContent.Ready
    val files = ready?.files.orEmpty()
    val selectedUrls = remember(requestId, ready) { ready?.initialUrls.orEmpty().toMutableStateList() }
    val selectedSet by remember(requestId, ready) { derivedStateOf { selectedUrls.toSet() } }
    var previewImageUrl by remember(requestId) { mutableStateOf<String?>(null) }
    var previewImageName by remember(requestId) { mutableStateOf("") }
    val previewOwner = rememberAudioPreviewOwner(requestId)
    val preview by previewOwner.state.collectAsState()

    fun closeDialog() {
        previewOwner.close()
        onClose(requestId)
    }

    fun confirmSelection() {
        if (ready == null) return
        previewOwner.close()
        onConfirm(requestId, selectedSet)
    }

    fun refreshDialog() {
        previewOwner.close()
        onRefresh(requestId)
    }

    val filteredFiles = remember(files, dialog.filter) {
        if (dialog.filter.isBlank()) files
        else files.filter { (name, _) -> name.contains(dialog.filter, ignoreCase = true) }
    }

    if (previewImageUrl != null) {
        ImagePreviewDialog(
            url = previewImageUrl!!,
            name = previewImageName,
            onClose = { previewImageUrl = null }
        )
    }

    val windowState = rememberWindowState(
        width = 720.dp,
        height = 680.dp,
        position = WindowPosition(Alignment.Center)
    )

    StyledWindow(
        title = "文件列表: $title",
        onCloseRequest = ::closeDialog,
        state = windowState,
        onKeyEvent = { keyEvent ->
            if (keyEvent.type != KeyEventType.KeyDown) return@StyledWindow false
            when (keyEvent.key) {
                Key.Escape -> {
                    closeDialog()
                    true
                }

                Key.Enter if ready != null -> {
                    confirmSelection()
                    true
                }

                Key.F5 -> {
                    refreshDialog()
                    true
                }

                else -> false
            }
        }
    ) { _ ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp)
                .onKeyEvent { keyEvent ->
                    if (ready == null || !keyEvent.isDownloadSelectAll()) return@onKeyEvent false
                    if (keyEvent.isShiftPressed) {
                        selectedUrls.clear()
                    } else {
                        filteredFiles.map { it.second }
                            .forEach { if (it !in selectedSet) selectedUrls.add(it) }
                    }
                    true
                }
        ) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))

            // 工具栏
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Button(disabled = ready == null, onClick = {
                    filteredFiles.map { it.second }
                        .forEach { if (it !in selectedSet) selectedUrls.add(it) }
                }) { Text("全选可见") }
                Spacer(Modifier.width(8.dp))
                Button(disabled = ready == null, onClick = { selectedUrls.clear() }) { Text("清空") }
                Spacer(Modifier.width(16.dp))
                Text("选择后缀:", fontSize = 12.sp, color = Color.Gray)
                Spacer(Modifier.width(4.dp))
                listOf("CN", "JP", "EN").forEach { lang ->
                    val targets = files
                        .filter { (n, _) -> n.uppercase().let { it.endsWith(lang) || it.contains("$lang.") } }
                        .map { it.second }
                    val isSelected = targets.isNotEmpty() && targets.all { it in selectedSet }
                    PillButton(
                        selected = isSelected,
                        onSelectedChanged = {
                            if (!isSelected) {
                                val toAdd = targets.filterNot { it in selectedSet }
                                selectedUrls.addAll(toAdd)
                            } else {
                                selectedUrls.removeAll(targets.toSet())
                            }
                        },
                        content = { Text(lang) }
                    )
                    Spacer(Modifier.width(4.dp))
                }
            }

            Spacer(Modifier.height(8.dp))

            // 搜索框
            TextField(
                value = dialog.filter,
                onValueChange = { onFilterChange(requestId, it) },
                placeholder = { Text("搜索文件名...") },
                modifier = Modifier.fillMaxWidth().keepSelectAllInTextField(),
                singleLine = true,
                leadingIcon = {
                    Image(
                        painter = rememberVectorPainter(Icons.Regular.Search),
                        contentDescription = "Search",
                        colorFilter = ColorFilter.tint(FluentTheme.colors.text.text.secondary),
                        modifier = Modifier.size(16.dp)
                    )
                }
            )

            Spacer(Modifier.height(12.dp))
            AudioPreviewStatus(preview, previewOwner::clear)

            // 文件列表
            SubtleBox(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    dialog.content == FileDialogContent.Loading -> Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ProgressRing(size = 48.dp)
                        Spacer(Modifier.height(8.dp))
                        Text("正在加载列表...")
                    }

                    dialog.content is FileDialogContent.Failed -> Column(
                        Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("文件列表加载失败：${dialog.content.message}")
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = ::refreshDialog) { Text("重试") }
                    }

                    filteredFiles.isEmpty() -> Text(
                        if (files.isEmpty()) "无文件" else "无搜索结果",
                        modifier = Modifier.align(Alignment.Center),
                        color = Color.Gray
                    )

                    else -> {
                        val listState = rememberLazyListState()
                        ScrollbarContainer(
                            adapter = rememberScrollbarAdapter(listState),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(4.dp)
                            ) {
                                items(filteredFiles, key = { it.second }) { (name, url) ->
                                    FileListItem(
                                        name = name,
                                        url = url,
                                        isSelected = url in selectedSet,
                                        onToggle = {
                                            if (url in selectedSet) selectedUrls.remove(url)
                                            else selectedUrls.add(url)
                                        },
                                        playingUrl = preview.key,
                                        loadingUrl = preview.key.takeIf { preview.isLoading },
                                        onPlayToggle = { previewOwner.toggle(url, name) { url } },
                                        onImageClick = { u, n ->
                                            previewImageUrl = u
                                            previewImageName = n
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // 底部操作栏
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (ready != null) Text(
                    "已选 ${selectedUrls.size} / ${files.size}",
                    modifier = Modifier.align(Alignment.CenterVertically).padding(end = 16.dp),
                    color = Color.Gray,
                    fontSize = 12.sp
                )
                Button(onClick = ::closeDialog) { Text("取消") }
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = ::confirmSelection,
                    disabled = ready == null
                ) { Text("确认选择", fontWeight = FontWeight.Bold) }
            }
        }
    }
}
