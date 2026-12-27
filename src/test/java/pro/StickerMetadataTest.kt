package pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StickerMetadataTest {
    @Test fun savesAndReadsCustomEmojiDescriptionAndName() {
        val dir = createTempDir(prefix = "sticker-metadata")
        try {
            val sticker = File(dir, "123.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val expected = StickerMetadata("🔥🎉", "A celebration sticker", "Celebration")
            StickerMetadataStore.write(sticker, expected)
            assertEquals(expected, StickerMetadataStore.read(sticker))
            assertTrue(StickerMetadataStore.delete(sticker))
            assertEquals(StickerMetadata(), StickerMetadataStore.read(sticker))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun readsLegacyMetadataWithoutAName() {
        val dir = createTempDir(prefix = "sticker-metadata-legacy")
        try {
            val sticker = File(dir, "124.webp").apply { writeBytes(byteArrayOf(1)) }
            val legacy = java.util.Properties().apply {
                setProperty("emoji","😊")
                setProperty("accessibilityText","Old description")
            }
            File(dir, "124.meta").outputStream().use { legacy.store(it,null) }
            assertEquals(StickerMetadata("😊", "Old description", ""), StickerMetadataStore.read(sticker))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun rejectsEmptyOrOversizedMetadataAndNames() {
        val dir = createTempDir(prefix = "sticker-metadata-invalid")
        try {
            val sticker = File(dir, "125.webp").apply { writeBytes(byteArrayOf(1)) }
            try {
                StickerMetadataStore.write(sticker, StickerMetadata("", "Description"))
                throw AssertionError("Expected empty emoji rejection")
            } catch (_: IllegalArgumentException) {}
            try {
                StickerMetadataStore.write(sticker, StickerMetadata("😊", "x".repeat(81)))
                throw AssertionError("Expected long description rejection")
            } catch (_: IllegalArgumentException) {}
            try {
                StickerMetadataStore.write(sticker, StickerMetadata("😊", "Description", "x".repeat(81)))
                throw AssertionError("Expected long name rejection")
            } catch (_: IllegalArgumentException) {}
            assertEquals(StickerMetadata(), StickerMetadataStore.read(sticker))
        } finally {
            dir.deleteRecursively()
        }
    }
}
