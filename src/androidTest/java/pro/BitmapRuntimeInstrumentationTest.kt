package pro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/** Runs on an Android device/emulator; source CI compiles this suite but does not execute it. */
@RunWith(AndroidJUnit4::class)
class BitmapRuntimeInstrumentationTest {

    @Test
    fun androidWebpEncoderAndDecoderRoundTripTransparentCanvas() {
        val source = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        try {
            source.eraseColor(Color.TRANSPARENT)
            source.setPixel(256, 256, Color.WHITE)
            val encoded = ByteArrayOutputStream()
            assertTrue("Android WebP encoder rejected a 512px bitmap",
                source.compress(Bitmap.CompressFormat.WEBP, 85, encoded))
            val bytes = encoded.toByteArray()
            assertTrue("WebP output should not be empty", bytes.size > 12)

            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            assertNotNull("Android BitmapFactory could not decode its WebP output", decoded)
            val result = decoded!!
            try {
                assertEquals(512, result.width)
                assertEquals(512, result.height)
                assertEquals("Transparent pixels must remain transparent", 0,
                    Color.alpha(result.getPixel(0, 0)))
                assertTrue("Opaque content must survive WebP encoding",
                    Color.alpha(result.getPixel(256, 256)) > 0)
            } finally {
                result.recycle()
            }
        } finally {
            source.recycle()
        }
    }

    @Test
    fun animatedWebpEncoderParserAndAndroidDecoderRoundTrip() {
        val durations = listOf(120, 180)
        val encoded = animateFrameSequence(durations) { index ->
            Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.TRANSPARENT)
                val color = if (index == 0) Color.RED else Color.BLUE
                for (y in 220..291) {
                    for (x in 220..291) setPixel(x, y, color)
                }
            }
        }
        assertTrue("Encoded animation did not meet sticker WebP limits",
            StickerAssetInspector.isValidStickerBytes(encoded, true))

        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "animation-" + System.nanoTime() + ".webp")
        try {
            file.writeBytes(encoded)
            val document = AnimatedWebpFrameParser.parse(file)
            assertEquals(2, document.frames.size)
            assertEquals(durations, document.frames.map { it.durationMs })

            AnimatedWebpFrameSequence(file).use { sequence ->
                val first = sequence.frameAt(0)
                try {
                    assertEquals(512, first.width)
                    assertEquals(0, Color.alpha(first.getPixel(0, 0)))
                    val center = first.getPixel(256, 256)
                    assertTrue("First frame red content was lost", Color.red(center) > Color.blue(center))
                } finally {
                    first.recycle()
                }

                val second = sequence.frameAt(120)
                try {
                    assertEquals(0, Color.alpha(second.getPixel(0, 0)))
                    val center = second.getPixel(256, 256)
                    assertTrue("Second frame blue content was lost", Color.blue(center) > Color.red(center))
                } finally {
                    second.recycle()
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun projectCompositionHonorsAnimationBackgroundBlendAndDisposal() {
        val encoded = animateFrameSequence(listOf(120, 180)) { index ->
            Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.TRANSPARENT)
                val color = if (index == 0) Color.RED else Color.BLUE
                for (y in 220..291) for (x in 220..291) setPixel(x, y, color)
            }
        }
        val bytes = encoded.clone()
        var at = 12
        var frameIndex = 0
        while (at + 8 <= bytes.size) {
            val id = String(bytes, at, 4, Charsets.US_ASCII)
            val size = (bytes[at + 4].toInt() and 255) or
                ((bytes[at + 5].toInt() and 255) shl 8) or
                ((bytes[at + 6].toInt() and 255) shl 16) or
                ((bytes[at + 7].toInt() and 255) shl 24)
            if (id == "ANIM") {
                // Opaque green BGRA background.
                bytes[at + 8] = 0
                bytes[at + 9] = 0xff.toByte()
                bytes[at + 10] = 0
                bytes[at + 11] = 0xff.toByte()
            } else if (id == "ANMF") {
                // First frame blends and disposes to background; second frame blends.
                bytes[at + 8 + 15] = if (frameIndex == 0) 1 else 0
                frameIndex++
            }
            at += 8 + size + (size and 1)
        }
        assertEquals(2, frameIndex)
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "composition-animation-" + System.nanoTime() + ".webp")
        try {
            file.writeBytes(bytes)
            val layer = EditorLayer("animated", LayerKind.STICKER, file.path, fit = Fit.FIT, length = 300)
            Composition(listOf(layer)).use { composition ->
                val first = composition.render(0)
                try {
                    assertEquals(Color.GREEN, first.getPixel(0, 0))
                    assertEquals(Color.RED, first.getPixel(256, 256))
                } finally {
                    first.recycle()
                }
                val second = composition.render(120)
                try {
                    assertEquals(Color.GREEN, second.getPixel(0, 0))
                    assertEquals(Color.BLUE, second.getPixel(256, 256))
                } finally {
                    second.recycle()
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun exifRotatedJpegIsDisplayedWithCorrectOrientation() {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "exif-" + System.nanoTime() + ".jpg")
        val source = Bitmap.createBitmap(160, 80, Bitmap.Config.ARGB_8888)
        try {
            source.eraseColor(Color.RED)
            file.outputStream().use { output ->
                assertTrue(source.compress(Bitmap.CompressFormat.JPEG, 95, output))
            }
            ExifInterface(file).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }

            val decoded = BitmapFactory.decodeFile(file.path)
            assertNotNull("Camera JPEG could not be decoded", decoded)
            val oriented = ImageOrientation.apply(file, decoded!!)
            try {
                assertEquals("EXIF rotation should swap the displayed dimensions", 80, oriented.width)
                assertEquals(160, oriented.height)
            } finally {
                oriented.recycle()
            }
        } finally {
            source.recycle()
            file.delete()
        }
    }

    @Test
    fun projectMetadataPersistsAcrossRepositoryRecreationOnDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "project-instrumentation-" + System.nanoTime())
        try {
            val repository = ProjectRepository(root)
            val created = repository.create("Device persistence test", "instrumented")
            val layer = EditorLayer("caption", LayerKind.TEXT, "", text = "Saved on device")
            repository.updateLayers(created.id, listOf(layer))

            val reopened = ProjectRepository(root).load(created.id)
            assertNotNull("Project metadata was not readable after repository recreation", reopened)
            assertEquals("Device persistence test", reopened!!.name)
            assertEquals(listOf(layer), reopened.layers)
        } finally {
            root.deleteRecursively()
        }
    }
}
