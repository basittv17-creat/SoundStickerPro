package pro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
