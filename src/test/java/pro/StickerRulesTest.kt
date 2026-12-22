package pro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StickerRulesTest {
    @Test fun acceptsOnlyGeneratedPackIdentifiers() {
        assertTrue(StickerRules.isValidPackIdentifier("a1735000000000"))
        assertTrue(StickerRules.isValidPackIdentifier("v1735000000000"))
        assertFalse(StickerRules.isValidPackIdentifier("../private"))
        assertFalse(StickerRules.isValidPackIdentifier("pack one"))
    }

    @Test fun enforcesPackStickerCount() {
        assertTrue(StickerRules.isValidPackSize(3))
        assertTrue(StickerRules.isValidPackSize(30))
        assertFalse(StickerRules.isValidPackSize(2))
        assertFalse(StickerRules.isValidPackSize(31))
    }

    @Test fun validatesSoundFileNames() {
        assertTrue(StickerRules.isSupportedSoundFileName("voice.opus"))
        assertTrue(StickerRules.isSupportedSoundFileName("voice.m4a"))
        assertFalse(StickerRules.isSupportedSoundFileName("../voice.opus"))
        assertFalse(StickerRules.isSupportedSoundFileName("voice.mp3"))
        assertFalse(StickerRules.isSupportedSoundFileName("a".repeat(124) + ".opus"))
    }

    @Test fun validatesStickerFileNames() {
        assertTrue(StickerRules.isValidStickerFileName("1735000000000.webp"))
        assertFalse(StickerRules.isValidStickerFileName("../../image.webp"))
        assertFalse(StickerRules.isValidStickerFileName("image.png"))
    }
    @Test fun enforcesSoundFileSizeAndDuration() {
        val file = File.createTempFile("sound", ".opus")
        try {
            file.writeBytes(ByteArray(256_000))
            assertTrue(StickerRules.isValidSoundFile(file, 10_000))
            assertFalse(StickerRules.isValidSoundFile(file, 10_001))
            assertFalse(StickerRules.isValidSoundFile(file, 0))
            file.writeBytes(ByteArray(256_001))
            assertFalse(StickerRules.isValidSoundFile(file, 5_000))
        } finally {
            file.delete()
        }
    }

    @Test fun rejectsEmptyAndUnsupportedSoundFiles() {
        val file = File.createTempFile("sound", ".mp3")
        try {
            assertFalse(StickerRules.isValidSoundFile(file, 1_000))
            file.renameTo(File(file.parentFile, file.nameWithoutExtension + ".opus"))
            val opus = File(file.parentFile, file.nameWithoutExtension + ".opus")
            assertFalse(StickerRules.isValidSoundFile(opus, 1_000))
            opus.delete()
        }
    }

}
