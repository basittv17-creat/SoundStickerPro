package pro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.test.InstrumentationTestCase
import java.io.ByteArrayOutputStream
import java.io.File

/** Runs on an Android device/emulator; source CI compiles this suite but does not execute it. */
class BitmapRuntimeInstrumentationTest : InstrumentationTestCase() {

    fun testAndroidWebpEncoderAndDecoderRoundTripTransparentCanvas() {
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
            try {
                assertEquals(512, decoded!!.width)
                assertEquals(512, decoded.height)
                assertEquals("Transparent pixels must remain transparent", 0,
                    Color.alpha(decoded.getPixel(0, 0)))
                assertTrue("Opaque content must survive WebP encoding",
                    Color.alpha(decoded.getPixel(256, 256)) > 0)
            } finally {
                decoded?.recycle()
            }
        } finally {
            source.recycle()
        }
    }

    fun testAnimatedWebpEncoderParserAndAndroidDecoderRoundTrip() {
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

        val file = File(instrumentation.targetContext.cacheDir, "animation-" + System.nanoTime() + ".webp")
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

    fun testProjectMetadataPersistsAcrossRepositoryRecreationOnDevice() {
        val context = instrumentation.targetContext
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
