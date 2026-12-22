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
