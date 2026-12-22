package pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StickerMetadataTest {
    @Test fun savesAndReadsCustomEmojiAndDescription() {
        val dir = createTempDir(prefix = "sticker-metadata")
        try {
            val sticker = File(dir, "123.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val expected = StickerMetadata("🔥🎉", "A celebration sticker")
            StickerMetadataStore.write(sticker, expected)
            assertEquals(expected, StickerMetadataStore.read(sticker))
            assertTrue(StickerMetadataStore.delete(sticker))
            assertEquals(StickerMetadata(), StickerMetadataStore.read(sticker))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun rejectsEmptyOrOversizedMetadata() {
        val dir = createTempDir(prefix = "sticker-metadata-invalid")
        try {
            val sticker = File(dir, "123.webp").apply { writeBytes(byteArrayOf(1)) }
            try {
                StickerMetadataStore.write(sticker, StickerMetadata("", "Description"))
                throw AssertionError("Expected empty emoji rejection")
            } catch (_: IllegalArgumentException) {}
            try {
                StickerMetadataStore.write(sticker, StickerMetadata("😊", "x".repeat(81)))
                throw AssertionError("Expected long description rejection")
            } catch (_: IllegalArgumentException) {}
            assertEquals(StickerMetadata(), StickerMetadataStore.read(sticker))
        } finally {
            dir.deleteRecursively()
        }
    }
}
