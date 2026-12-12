package com.nekolaska.calabiyau.feature.wiki.gallery.api

import com.nekolaska.calabiyau.feature.wiki.gallery.parser.RawGalleryImage
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class GalleryPageTest {
    private val raw = listOf(
        "角色表情" to listOf(RawGalleryImage("移动端_1.png", "冲浪预备", null, "说明", "活动兑换")),
        "其他" to listOf(RawGalleryImage("2.png", "旧图", null), RawGalleryImage("3.png", "原图", "https://example.com/3.png"))
    )

    @Test fun textAndCachedOriginalsArriveBeforePartialImageRefresh() = runBlocking {
        val calls = mutableListOf<Boolean>()
        val page = prepareGallery(raw, offline = false) { files, disk ->
            assertEquals(listOf("移动端_1.png", "2.png"), files)
            calls += disk
            if (disk) mapOf("2.png" to "https://example.com/2.png") else mapOf("移动端 1.png" to "https://example.com/1.png")
        }
        assertEquals(listOf(true), calls)
        val first = page.sections.first().images.single()
        assertEquals("活动兑换", first.obtainMethod)
        assertEquals("", first.imageUrl)
        val refreshed = assertNotNull(page.refreshImages).invoke()
        assertEquals(listOf(true, false), calls)
        assertEquals(first.copy(imageUrl = "https://example.com/1.png"), refreshed.first().images.single())
        assertEquals(listOf("https://example.com/2.png", "https://example.com/3.png"), refreshed.last().images.map { it.imageUrl })
    }

    @Test fun offlineAndTimeoutKeepEveryCaptionAndCancellationPropagates() = runBlocking {
        val offline = prepareGallery(raw, offline = true) { _, disk -> check(disk); emptyMap() }
        assertNull(offline.refreshImages)
        val timeout = prepareGallery(raw, offline = false) { _, _ -> throw SocketTimeoutException() }
        assertEquals(offline.sections, assertNotNull(timeout.refreshImages).invoke())
        assertEquals(listOf("冲浪预备", "旧图", "原图"), offline.sections.flatMap { it.images }.map { it.caption })
        val cancelled = prepareGallery(raw, offline = false) { _, disk -> if (disk) emptyMap() else throw CancellationException() }
        assertFailsWith<CancellationException> { assertNotNull(cancelled.refreshImages).invoke() }
        Unit
    }
}
