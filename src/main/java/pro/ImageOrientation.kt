package pro

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File

/** Reads EXIF orientation and applies it before a bitmap is shown or composed. */
object ImageOrientation {
    fun apply(file: File, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(file).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val transform = ExifOrientation.transform(orientation)
        if (transform.rotationDegrees == 0 && !transform.flipHorizontal) return bitmap

        val matrix = Matrix().apply {
            setRotate(transform.rotationDegrees.toFloat())
            if (transform.flipHorizontal) postScale(-1f, 1f)
        }
        val oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (oriented !== bitmap && !bitmap.isRecycled) bitmap.recycle()
        return oriented
    }
}

/** Pure EXIF orientation mapping, kept separate so all eight cases can be unit-tested. */
data class OrientationTransform(val rotationDegrees: Int, val flipHorizontal: Boolean)

object ExifOrientation {
    fun transform(orientation: Int): OrientationTransform = when (orientation) {
        2 -> OrientationTransform(0, true)
        3 -> OrientationTransform(180, false)
        4 -> OrientationTransform(180, true)
        5 -> OrientationTransform(90, true)
        6 -> OrientationTransform(90, false)
        7 -> OrientationTransform(270, true)
        8 -> OrientationTransform(270, false)
        else -> OrientationTransform(0, false)
    }
}
