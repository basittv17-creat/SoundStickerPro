package pro

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoEditRulesTest {
    @Test fun squareCropForLandscapeUsesCenteredWidth() {
        val crop = VideoEditRules.cropForAspect(1920, 1080, 1f)
        assertEquals(0.21875f, crop.left, 0.001f)
        assertEquals(0.78125f, crop.right, 0.001f)
        assertEquals(0f, crop.top, 0.001f)
        assertEquals(1f, crop.bottom, 0.001f)
    }

    @Test fun squareCropForPortraitUsesCenteredHeight() {
        val crop = VideoEditRules.cropForAspect(1080, 1920, 1f)
        assertEquals(0f, crop.left, 0.001f)
        assertEquals(1f, crop.right, 0.001f)
        assertEquals(0.21875f, crop.top, 0.001f)
        assertEquals(0.78125f, crop.bottom, 0.001f)
    }

    @Test fun movingCropKeepsItInsideSource() {
        val moved = VideoEditRules.moveCrop(CropBounds(0.2f, 0.2f, 0.8f, 0.8f), 0.8f, -0.5f)
        assertEquals(0.4f, moved.left, 0.001f)
        assertEquals(0f, moved.top, 0.001f)
        assertEquals(1f, moved.right, 0.001f)
        assertEquals(0.6f, moved.bottom, 0.001f)
    }

    @Test fun trimWindowNeverExceedsTenSecondStickerLimit() {
        assertEquals(90000, VideoEditRules.trimStart(120000, 10000, 90000))
        assertEquals(10000, VideoEditRules.trimLength(120000, 90000, 12000))
        assertEquals(0, VideoEditRules.trimStart(12000, 10000, -100))
    }

    @Test fun longVideoTrimWindowCanMoveWithoutChangingItsLength() {
        assertEquals(90000, VideoEditRules.moveTrimWindow(120000, 5000, 10000, 85000))
        assertEquals(110000, VideoEditRules.moveTrimWindow(120000, 90000, 10000, 50000))
    }

    @Test fun timelineCoordinatesMapAcrossTheEntireSourceVideo() {
        assertEquals(0, VideoEditRules.timelineTimeAt(0f, 400f, 120000))
        assertEquals(60000, VideoEditRules.timelineTimeAt(200f, 400f, 120000))
        assertEquals(120000, VideoEditRules.timelineTimeAt(400f, 400f, 120000))
        assertEquals(0, VideoEditRules.timelineTimeAt(-10f, 400f, 120000))
    }
}
