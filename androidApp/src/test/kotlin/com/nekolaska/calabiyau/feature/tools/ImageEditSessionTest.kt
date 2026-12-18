package com.nekolaska.calabiyau.feature.tools

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import java.io.File
import kotlin.test.*

class ImageEditSessionTest {
    private val session = ImageEditSession()
    private val first = PickedInput(file = File("first.png"))
    private val second = PickedInput(file = File("second.png"))

    private fun select(operation: ImageOperation, items: List<PickedInput> = listOf(first)): ImageSelection {
        session.acceptPick(operation, session.beginPick(operation), items, fromManager = true)
        return assertNotNull(session.selection(operation))
    }

    @Test fun cancelledPickerKeepsCropAndLateResultsCannotReplaceReselection() {
        val op = ImageOperation.Crop
        val original = select(op)
        val crop = CropPreviewState(scale = 2f)
        session.cropPreviewStates[0] = crop
        assertSame(original, select(op, emptyList()))
        assertEquals(crop, session.cropPreviewStates[0])

        val stale = session.beginPick(op)
        val replacement = select(op)
        assertTrue(session.cropPreviewStates.isEmpty())
        session.cropPreviewStates[0] = crop
        session.acceptPick(op, stale, listOf(second), fromManager = false)
        session.complete(op, original)
        assertSame(replacement, session.selection(op))
        assertEquals(crop, session.cropPreviewStates[0])
        session.complete(op, replacement)
        assertNull(session.selection(op))
        assertTrue(session.cropPreviewStates.isEmpty())
    }

    @Test fun recreationRestoresOptionsWithoutReplayingAFileSelectionOrAnEdit() {
        select(ImageOperation.Crop)
        session.setCropRatio(9, 16)
        session.gifFps = 25
        session.batchConvertQuality = 0.42f
        session.exportFormat = ExportFormat.WEBP
        val saved = session.savedOptions()
        session.setCropRatio(1, 1)
        val restored = ImageEditSession(saved)
        assertEquals("9:16", restored.cropPreset)
        assertEquals(25, restored.gifFps)
        assertEquals(0.42f, restored.batchConvertQuality)
        assertEquals(ExportFormat.WEBP, restored.exportFormat)
        assertTrue(restored.cropSources.isEmpty())
        assertNull(restored.previewSheetState)
    }

    @Test fun compressionAndFrameExtractionUseEncodingAtSubmitTime() {
        session.imageQuality = 0.75f
        session.exportFormat = ExportFormat.PNG
        val compress = ImageOperation.Compress
        val extract = ImageOperation.GifDecompose
        val request = session.snapshot(compress, select(compress)) as ImageRequest.Compress
        val frames = session.snapshot(extract, select(extract)) as ImageRequest.GifDecompose
        session.exportFormat = ExportFormat.JPG
        session.imageQuality = 0.5f
        assertEquals(ImageEncoding(ExportFormat.PNG, 75), request.encoding)
        assertEquals(request.encoding, frames.encoding)
    }

    @Test fun orderAndCropEditsAreDetachedFromSubmittedRequest() {
        val op = ImageOperation.GifCompose
        val inputs = mutableListOf(first, second)
        val selection = select(op, inputs)
        inputs.clear()
        val gif = session.snapshot(op, selection)
        session.moveInput(op, 0, 1)
        session.complete(op, selection)
        assertEquals(listOf(first, second), gif.inputs)
        assertEquals(listOf(second, first), session.gifComposeSources)

        val crop = select(ImageOperation.Crop)
        val state = CropPreviewState(scale = 2f, offset = Offset(15f, 3f))
        session.cropPreviewStates[0] = state
        val request = session.snapshot(ImageOperation.Crop, crop) as ImageRequest.Crop
        session.setCropRatio(16, 9)
        assertEquals("1:1", request.cropPreset)
        assertEquals(state, request.cropPreviewStateMap[0])
    }

    @Test fun gridGuidesExcludeLetterboxingAndOddSizesKeepEverySourcePixel() {
        val frame = fittedImageRect(IntSize(400, 400), IntSize(300, 180))
        assertEquals(80f, frame.top)
        assertEquals(320f, frame.bottom)
        val source = IntSize(301, 182)
        val covered = IntArray(source.width * source.height)
        for (row in 0..2) for (column in 0..2) {
            val cell = gridCell(source, row, column)
            for (y in cell.y until cell.y + cell.height) for (x in cell.x until cell.x + cell.width) {
                covered[y * source.width + x]++
            }
            assertEquals(CropBounds(0, 0, 1, 1), gridCell(IntSize(1, 1), row, column))
        }
        assertTrue(covered.all { it == 1 })
    }

    @Test fun cropMapsPanBackToSourceAndKeepsExtremeRatiosNonEmpty() {
        val size = IntSize(1000, 1000)
        val viewport = IntSize(100, 100)
        val state = CropPreviewState(2f, Offset(10f, 0f), viewport, size)
        val bounds = cropBounds(size, "1:1", state)
        assertEquals(CropBounds(270, 320, 360, 360), bounds)
        assertEquals(CropBounds(0, 0, 1, 1), cropBounds(IntSize(1, 1), "16:9", null))
        assertEquals(CropBounds(0, 125, 1000, 750), cropBounds(size, "4:3", null))
    }
}
