package pro

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageOrientationTest {
    @Test fun mapsAllExifOrientations() {
        assertEquals(OrientationTransform(0, false), ExifOrientation.transform(1))
        assertEquals(OrientationTransform(0, true), ExifOrientation.transform(2))
        assertEquals(OrientationTransform(180, false), ExifOrientation.transform(3))
        assertEquals(OrientationTransform(180, true), ExifOrientation.transform(4))
        assertEquals(OrientationTransform(90, true), ExifOrientation.transform(5))
        assertEquals(OrientationTransform(90, false), ExifOrientation.transform(6))
        assertEquals(OrientationTransform(270, true), ExifOrientation.transform(7))
        assertEquals(OrientationTransform(270, false), ExifOrientation.transform(8))
    }

    @Test fun treatsMissingOrUnknownOrientationAsNormal() {
        assertEquals(OrientationTransform(0, false), ExifOrientation.transform(0))
        assertEquals(OrientationTransform(0, false), ExifOrientation.transform(9))
        assertEquals(OrientationTransform(0, false), ExifOrientation.transform(-1))
    }
}
