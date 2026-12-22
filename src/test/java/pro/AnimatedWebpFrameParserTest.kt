package pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class AnimatedWebpFrameParserTest {
    private fun le(value: Long, size: Int) = ByteArray(size) { i -> (value ushr (8 * i)).toByte() }
    private fun chunk(id: String, data: ByteArray) = ByteArrayOutputStream().apply {
        write(id.toByteArray()); write(le(data.size.toLong(), 4)); write(data)
        if (data.size and 1 != 0) write(0)
    }.toByteArray()
    private fun header(flags: Int) = ByteArray(10).apply {
        this[0] = flags.toByte(); this[4] = 0xff.toByte(); this[5] = 1
        this[7] = 0xff.toByte(); this[8] = 1
    }
    private fun frame(x: Int, y: Int, w: Int, h: Int, ms: Int, flags: Int, withAlpha: Boolean = false): ByteArray {
        val head = ByteArray(16).apply {
            le((x / 2).toLong(), 3).copyInto(this, 0)
            le((y / 2).toLong(), 3).copyInto(this, 3)
            le((w - 1).toLong(), 3).copyInto(this, 6)
            le((h - 1).toLong(), 3).copyInto(this, 9)
            le(ms.toLong(), 3).copyInto(this, 12)
            this[15] = flags.toByte()
        }
        val losslessHeader = byteArrayOf(0x2f, 0xff.toByte(), 0xc1.toByte(), 0x7f, if (withAlpha) 0x10 else 0)
        return head + chunk("VP8L", losslessHeader)
    }
    private fun sample(): ByteArray {
        val body = ByteArrayOutputStream().apply {
            write("WEBP".toByteArray())
            write(chunk("VP8X", header(0x12)))
            write(chunk("ANIM", ByteArray(6)))
            write(chunk("ANMF", frame(0, 0, 512, 512, 120, 2)))
            write(chunk("ANMF", frame(20, 10, 64, 32, 180, 1, true)))
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("RIFF".toByteArray()); write(le(body.size.toLong(), 4)); write(body)
        }.toByteArray()
    }

    @Test fun readsFrameGeometryTimingAndCompositingFlags() {
        val file = File.createTempFile("animated-frames", ".webp")
        try {
            file.writeBytes(sample())
            val parsed = AnimatedWebpFrameParser.parse(file)
            assertEquals(512, parsed.width)
            assertEquals(512, parsed.height)
            assertEquals(300, parsed.durationMs)
            assertEquals(2, parsed.frames.size)
            assertEquals(120, parsed.frames[0].durationMs)
            assertTrue(parsed.frames[0].noBlend)
            assertFalse(parsed.frames[0].disposeToBackground)
            assertEquals(40, parsed.frames[1].x)
            assertEquals(20, parsed.frames[1].y)
            assertEquals(64, parsed.frames[1].width)
            assertEquals(32, parsed.frames[1].height)
            assertEquals(180, parsed.frames[1].durationMs)
            assertFalse(parsed.frames[1].noBlend)
            assertTrue(parsed.frames[1].disposeToBackground)
            assertTrue(String(parsed.frames[0].standaloneWebp, 0, 4) == "RIFF")
            assertEquals(0x10.toByte(), parsed.frames[1].standaloneWebp[20])
        } finally { file.delete() }
    }

    @Test fun rejectsMalformedInputWithoutReturningPartialFrames() {
        val file = File.createTempFile("bad-animated-frames", ".webp")
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            try {
                AnimatedWebpFrameParser.parse(file)
                throw AssertionError("Invalid animation should be rejected")
            } catch (_: IllegalStateException) {
                // Expected.
            }
        } finally { file.delete() }
    }
}
