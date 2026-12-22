package pro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StickerRulesTest {

    private fun validOpusBytes(durationMs: Long = 1_000L): ByteArray {
        fun le(value: Long, count: Int) = ByteArray(count) { i -> (value ushr (8*i)).toByte() }
        fun pageCrc(bytes: ByteArray): Long {
            var crc = 0
            bytes.indices.forEach { index ->
                val value = if (index in 22..25) 0 else bytes[index].toInt() and 255
                crc = crc xor (value shl 24)
                repeat(8) { crc = if ((crc and Int.MIN_VALUE) != 0) (crc shl 1) xor 0x04c11db7 else crc shl 1 }
            }
            return crc.toLong() and 0xffffffffL
        }
        fun page(sequence: Int, flags: Int, granule: Long, body: ByteArray): ByteArray {
            val bytes = java.io.ByteArrayOutputStream().apply {
                write("OggS".toByteArray());write(0);write(flags);write(le(granule,8));write(le(1,4));write(le(sequence.toLong(),4));write(le(0,4));write(1);write(body.size);write(body)
            }.toByteArray()
            val crc = pageCrc(bytes)
            repeat(4) { bytes[22 + it] = (crc ushr (8 * it)).toByte() }
            return bytes
        }
        val head=ByteArray(19).apply { "OpusHead".toByteArray().copyInto(this);this[8]=1;this[9]=1;this[10]=0x38;this[11]=1;this[12]=0x80.toByte();this[13]=0xbb.toByte() }
        return page(0,2,-1L,head)+page(1,4,312L+durationMs*48L,byteArrayOf(0))
    }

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
            file.writeBytes(validOpusBytes(10_000))
            assertTrue(StickerRules.isValidSoundFile(file, 10_000))
            assertFalse(StickerRules.isValidSoundFile(file, 10_001))
            assertFalse(StickerRules.isValidSoundFile(file, 0))
            file.writeBytes(ByteArray((StickerRules.MAX_SOUND_BYTES + 1).toInt()))
            assertFalse(StickerRules.isValidSoundFile(file, 5_000))
        } finally {
            file.delete()
        }
    }

    @Test fun rejectsEmptyAndUnsupportedSoundFiles() {
        val file = File.createTempFile("sound", ".mp3")
        assertFalse(StickerRules.isValidSoundFile(file, 1_000))
        val opus = File(file.parentFile, file.nameWithoutExtension + ".opus")
        check(file.renameTo(opus))
        assertFalse(StickerRules.isValidSoundFile(opus, 1_000))
        opus.delete()
    }

}
