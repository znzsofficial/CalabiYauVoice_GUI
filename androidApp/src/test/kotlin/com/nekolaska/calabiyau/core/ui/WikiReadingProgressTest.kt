package com.nekolaska.calabiyau.core.ui

import androidx.compose.runtime.mutableStateOf
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikiReadingProgressTest {
    @Test fun refreshDuringPreviewWaitsForReplacementAndFailedReadSettlesOnDiskChapters() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val disk = listOf("概览")
            val response = CompletableDeferred<ApiResult<List<String>>>()
            val state = LoadState(
                emptyList<String>(), scope,
                mutableStateOf<suspend (Boolean) -> ApiResult<List<String>>>({ response.await() }),
                mutableStateOf<suspend () -> ApiResult<List<String>>>({ ApiResult.Success(disk, true) })
            )
            val selection = SectionSelectionState("攻略")
            state.reload()
            assertTrue(state.isShowingCachedPrefetch)
            assertNull(state.settledReadingData)
            state.reload(forceRefresh = true)
            assertEquals(disk, state.data)
            selection.reconcile(state.settledReadingData.orEmpty())
            assertEquals("攻略", selection.selectedKey)
            response.complete(ApiResult.Error("timeout", ErrorKind.TIMEOUT))
            assertTrue(state.isOffline && state.error != null)
            selection.reconcile(state.settledReadingData.orEmpty())
            assertEquals("概览", selection.selectedKey)
        } finally {
            scope.cancel()
        }
    }

    @Test fun previewAndUpdatedArticleDoNotReuseAnIncompatibleSavedList() {
        val selection = SectionSelectionState("旧章节")
        selection.reconcile(emptyList())
        assertEquals("旧章节", selection.selectedKey)
        selection.reconcile(listOf("概览", "更新记录"))
        assertEquals("概览", selection.selectedKey)
        assertNotEquals(readingStateKey("概览", 8), readingStateKey("概览", 7))
        assertNotEquals(readingStateKey("概览", 8), readingStateKey("更新记录", 8))
    }

    @Test fun reorderedChaptersRestoreByNameButNeverReuseAnotherChaptersOffset() {
        val section = reconcileSectionKey("攻略", listOf("概览", "攻略"))!!
        assertEquals(ReadingPosition(3, 84), restoreReadingPosition("攻略", section, 8, 8, 3, 84))
        val replacement = reconcileSectionKey(section, listOf("概览"))!!
        assertEquals(ReadingPosition(), restoreReadingPosition(section, replacement, 8, 8, 3, 84))
    }

    @Test fun revisedOrEmptyChaptersAndInvalidOffsetsStartAtTop() {
        for ((count, index, offset) in listOf(Triple(6, 2, 50), Triple(0, 0, 0), Triple(8, 8, 2),
            Triple(8, 3, -1), Triple(8, 3, Int.MAX_VALUE))) {
            assertEquals(ReadingPosition(), restoreReadingPosition("A", "A", 8, count, index, offset))
        }
    }
}
