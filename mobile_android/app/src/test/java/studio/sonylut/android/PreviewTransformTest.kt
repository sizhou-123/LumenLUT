package studio.sonylut.android

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewTransformTest {
    private val bounds = PreviewBounds(300f, 300f, 600f, 400f)

    @Test fun fitDoesNotAllowDraggingThePhotoAway() {
        assertEquals(PreviewTransform(), PreviewTransform().adjusted(bounds, panX = 900f, panY = -900f))
    }

    @Test fun zoomKeepsTheTappedImagePointInPlace() {
        val value = PreviewTransform().adjusted(bounds, zoomFactor = 2f, centroidX = 225f, centroidY = 150f)
        assertEquals(2f, value.scale, 0f)
        assertEquals(-75f, value.x, 0.001f)
        assertEquals(0f, value.y, 0f)
    }

    @Test fun panStopsAtTheActualImageEdges() {
        val value = PreviewTransform(2f).adjusted(bounds, panX = 900f, panY = -900f)
        assertEquals(150f, value.x, 0f)
        assertEquals(-50f, value.y, 0f)
    }

    @Test fun letterboxedImageCannotPanIntoEmptySpace() {
        val wide = PreviewBounds(300f, 300f, 600f, 200f)
        val value = PreviewTransform(2f).adjusted(wide, panX = 900f, panY = 900f)
        assertEquals(150f, value.x, 0f)
        assertEquals(0f, value.y, 0f)
    }

    @Test fun repeatedZoomStaysWithinOneAndEightTimes() {
        var value = PreviewTransform()
        repeat(100) { value = value.adjusted(bounds, zoomFactor = 1.25f, panX = 15f) }
        assertEquals(8f, value.scale, 0f)
        repeat(100) { value = value.adjusted(bounds, zoomFactor = 0.8f) }
        assertEquals(PreviewTransform(), value)
    }

    @Test fun viewportResizeReclampsTheImage() {
        val value = PreviewTransform(2f, 500f, 500f).adjusted(bounds)
        assertEquals(PreviewTransform(2f, 150f, 50f), value)
    }

    @Test fun buttonsWorkBeforeTheFirstLayoutWithoutInvalidCoordinates() {
        assertEquals(PreviewTransform(2f), PreviewTransform().adjusted(PreviewBounds(0f, 0f, 0f, 0f), 2f))
    }
}
