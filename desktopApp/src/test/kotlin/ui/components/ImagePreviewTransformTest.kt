package ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals

class ImagePreviewTransformTest {
    @Test
    fun fitBoundsExcludeLetterboxingForPortraitAndLandscape() {
        val viewport = IntSize(800, 600)
        val portrait = IntSize(600, 1200)
        val drag = Offset(1500f, -1500f)
        assertEquals(Offset(200f, -900f), previewOffset(drag, Offset.Zero, 4f, 4f, viewport, portrait))
        assertEquals(Offset(0f, -300f), previewOffset(drag, Offset.Zero, 4f, 2f, viewport, portrait))
        assertEquals(Offset(400f, 0f), previewOffset(drag, Offset.Zero, 2f, 2f, viewport, IntSize(1600, 400)))
        assertEquals(Offset.Zero, previewOffset(Offset(200f, 0f), Offset.Zero, 4f, 4f, IntSize(1200, 600), portrait))
    }

    @Test
    fun zoomKeepsTheSameImagePointUnderTheCursorAfterPanning() {
        // At 2x the point 30px right of center is at 100px after a 40px pan.
        val offset = previewAxisOffset(40f, 100f, 2f, 3f, 400)
        assertEquals(100f, offset + 30f * 3f)
        assertEquals(40f, previewAxisOffset(offset, 100f, 3f, 2f, 400))
    }

    @Test
    fun panningStopsAtTheEdgeAndZoomingOutRecenters() {
        assertEquals(-150f, previewAxisOffset(-900f, 0f, 2f, 2f, 300))
        assertEquals(75f, previewAxisOffset(150f, -150f, 2f, 1.5f, 300))
        assertEquals(0f, previewAxisOffset(-150f, 120f, 2f, 1f, 300))
        assertEquals(0f, previewAxisOffset(0f, 120f, 1f, 0.5f, 300))
    }
}
