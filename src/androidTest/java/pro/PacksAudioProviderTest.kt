package pro

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

/**
 * Exercises the same URI/cursor/asset-descriptor path that WhatsApp uses.
 * This test runs on an Android device/emulator, not in JVM-only source CI.
 */
@RunWith(AndroidJUnit4::class)
class PacksAudioProviderTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun createWave(file: File) {
        val samples = 48_000
        val bytes = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + samples * 2)
            .put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(48_000).putInt(96_000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(samples * 2)
        repeat(samples) { index ->
            bytes.putShort((9_000 * sin(index * .05)).toInt().toShort())
        }
        file.writeBytes(bytes.array())
    }

    private fun readVersion(uri: Uri): String {
        val cursor = checkNotNull(context.contentResolver.query(uri,null,null,null,null))
        return cursor.use {
            assertTrue(it.moveToFirst())
            it.getString(it.getColumnIndexOrThrow("image_data_version"))
        }
    }

    private fun readAsset(uri: Uri, expectedLength: Long): ByteArray {
        assertEquals("audio/ogg",context.contentResolver.getType(uri))
        val descriptor = checkNotNull(context.contentResolver.openAssetFileDescriptor(uri,"r"))
        return descriptor.use {
            assertEquals(expectedLength,it.length)
            it.createInputStream().use { stream -> stream.readBytes() }
        }
    }

    @Test
    fun soundCursorAndAssetRoundTripSurviveReplacementAndBumpPackVersion() {
        val packId = "a" + System.currentTimeMillis()
        val packDir = File(context.filesDir,packId)
        val wav = File.createTempFile("provider-audio-",".wav",context.cacheDir)
        try {
            createWave(wav)
            val firstSound = checkNotNull(renderAudio(listOf(
                EditorLayer("audio",LayerKind.AUDIO,wav.path,length=900)
            )))
            val replacementSound = checkNotNull(renderAudio(listOf(
                EditorLayer("audio",LayerKind.AUDIO,wav.path,length=450)
            )))
            assertTrue(firstSound.isNotEmpty() && replacementSound.isNotEmpty())
            assertNotEquals(firstSound.size,replacementSound.size)

            val imageBytes = Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.BLUE)
            }.consumed { it.staticSticker() }

            PackStore.edit(context.filesDir,packId,"Audio provider contract test") { stage ->
                repeat(3) { index ->
                    val sticker = stage.child("${index+1}.webp")
                    sticker.writeBytes(imageBytes)
                    StickerMetadataStore.write(sticker,StickerMetadata(accessibilityText="Audio test sticker"))
                    if (index == 0) sticker.sound().writeBytes(firstSound)
                }
                stage.refreshTray()
            }

            val authority = context.packageName + ".packs"
            val stickersUri = Uri.parse("content://$authority/stickers/$packId")
            val metadataUri = Uri.parse("content://$authority/metadata/$packId")
            val cursor = checkNotNull(context.contentResolver.query(stickersUri,null,null,null,null))
            cursor.use {
                assertEquals(3,it.count)
                val imageColumn = it.getColumnIndexOrThrow("sticker_file_name")
                val soundColumn = it.getColumnIndexOrThrow("sticker_sound_file_name")
                val values = linkedMapOf<String,String>()
                while (it.moveToNext()) values[it.getString(imageColumn)] = it.getString(soundColumn)
                assertEquals("1.opus",values["1.webp"])
                assertEquals("",values["2.webp"])
                assertEquals("",values["3.webp"])
            }

            val soundUri = Uri.parse("content://$authority/stickers_asset/$packId/1.opus")
            val versionBefore = readVersion(metadataUri)
            assertArrayEquals(firstSound,readAsset(soundUri,firstSound.size.toLong()))

            PackStore.edit(context.filesDir,packId) { stage ->
                stage.child("1.webp").sound().writeBytes(replacementSound)
            }

            val versionAfter = readVersion(metadataUri)
            assertNotEquals("Replacing a sound must bump image_data_version",versionBefore,versionAfter)
            assertArrayEquals(replacementSound,readAsset(soundUri,replacementSound.size.toLong()))
        } finally {
            if (packDir.exists()) runCatching { PackStore.delete(packDir) }
            wav.delete()
        }
    }
}
