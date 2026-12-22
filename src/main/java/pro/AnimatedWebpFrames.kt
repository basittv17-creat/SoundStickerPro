package pro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

data class AnimatedWebpFrameData(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val durationMs: Int,
    val disposeToBackground: Boolean,
    val noBlend: Boolean,
    val standaloneWebp: ByteArray
)

data class AnimatedWebpDocument(
    val width: Int,
    val height: Int,
    val backgroundColor: Int,
    val frames: List<AnimatedWebpFrameData>
) {
    val durationMs: Int get() = frames.sumOf { it.durationMs }
}

object AnimatedWebpFrameParser {
    private fun u8(b: ByteArray, p: Int) = b[p].toInt() and 0xff
    private fun u24(b: ByteArray, p: Int) =
        u8(b, p) or (u8(b, p + 1) shl 8) or (u8(b, p + 2) shl 16)
    private fun u32(b: ByteArray, p: Int) =
        u8(b, p).toLong() or (u8(b, p + 1).toLong() shl 8) or
            (u8(b, p + 2).toLong() shl 16) or (u8(b, p + 3).toLong() shl 24)
    private fun ascii(b: ByteArray, p: Int, n: Int) = String(b, p, n, StandardCharsets.US_ASCII)

    private fun writeU24(b: ByteArray, p: Int, value: Int) {
        require(value in 0..0xffffff)
        b[p] = value.toByte()
        b[p + 1] = (value ushr 8).toByte()
        b[p + 2] = (value ushr 16).toByte()
    }

    private fun chunk(id: String, payload: ByteArray) = ByteArrayOutputStream().apply {
        write(id.toByteArray(StandardCharsets.US_ASCII))
        write(byteArrayOf(payload.size.toByte(), (payload.size ushr 8).toByte(),
            (payload.size ushr 16).toByte(), (payload.size ushr 24).toByte()))
        write(payload)
        if (payload.size and 1 != 0) write(0)
    }.toByteArray()

    private fun standaloneWebp(width: Int, height: Int, chunks: ByteArray, alpha: Boolean): ByteArray {
        val header = ByteArray(10)
        header[0] = if (alpha) 0x10 else 0
        writeU24(header, 4, width - 1)
        writeU24(header, 7, height - 1)
        val body = ByteArrayOutputStream().apply {
            write("WEBP".toByteArray(StandardCharsets.US_ASCII))
            write(chunk("VP8X", header))
            write(chunks)
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("RIFF".toByteArray(StandardCharsets.US_ASCII))
            write(byteArrayOf(body.size.toByte(), (body.size ushr 8).toByte(),
                (body.size ushr 16).toByte(), (body.size ushr 24).toByte()))
            write(body)
        }.toByteArray()
    }

    fun parse(file: File): AnimatedWebpDocument {
        val inspection = StickerAssetInspector.inspectWebp(file)
            ?: error("The selected animated WebP is invalid or exceeds the supported limit")
        require(inspection.animated) { "The selected WebP does not contain an animation" }
        val bytes = file.readBytes()
        require(bytes.size >= 12 && ascii(bytes, 0, 4) == "RIFF" && ascii(bytes, 8, 4) == "WEBP")
        require(u32(bytes, 4) == bytes.size.toLong() - 8L)

        var width = 0
        var height = 0
        var background = 0
        var hasAnim = false
        val frames = mutableListOf<AnimatedWebpFrameData>()
        var p = 12
        while (p < bytes.size) {
            require(p + 8 <= bytes.size) { "Truncated WebP chunk header" }
            val id = ascii(bytes, p, 4)
            val length = u32(bytes, p + 4)
            require(length <= Int.MAX_VALUE)
            val start = p + 8
            val endLong = start.toLong() + length
            require(endLong <= bytes.size.toLong()) { "WebP chunk exceeds its container" }
            val end = endLong.toInt()
            val size = length.toInt()

            when (id) {
                "VP8X" -> {
                    require(size == 10)
                    width = 1 + u24(bytes, start + 4)
                    height = 1 + u24(bytes, start + 7)
                }
                "ANIM" -> {
                    require(size == 6)
                    background = android.graphics.Color.argb(
                        u8(bytes, start + 3), u8(bytes, start + 2),
                        u8(bytes, start + 1), u8(bytes, start)
                    )
                    hasAnim = true
                }
                "ANMF" -> {
                    require(size >= 24 && width > 0 && height > 0)
                    val x = u24(bytes, start) * 2
                    val y = u24(bytes, start + 3) * 2
                    val frameWidth = 1 + u24(bytes, start + 6)
                    val frameHeight = 1 + u24(bytes, start + 9)
                    val duration = u24(bytes, start + 12)
                    val flags = u8(bytes, start + 15)
                    require(x + frameWidth <= width && y + frameHeight <= height)
                    require(duration >= StickerRules.MIN_ANIMATION_FRAME_DURATION_MS)

                    val chunks = ByteArrayOutputStream()
                    var q = start + 16
                    var images = 0
                    var alpha = false
                    while (q < end) {
                        require(q + 8 <= end) { "Truncated animation frame chunk" }
                        val childId = ascii(bytes, q, 4)
                        val childLength = u32(bytes, q + 4)
                        require(childLength <= Int.MAX_VALUE)
                        val childStart = q + 8
                        val childEndLong = childStart.toLong() + childLength
                        require(childEndLong <= end.toLong()) { "Frame chunk exceeds its boundary" }
                        val childEnd = childEndLong.toInt()
                        val childSize = childLength.toInt()
                        when (childId) {
                            "ALPH", "VP8 " -> {
                                if (childId == "ALPH") alpha = true else images++
                                chunks.write(bytes, q, childEnd + (childSize and 1) - q)
                            }
                            "VP8L" -> {
                                images++
                                if (childSize >= 5 && (u32(bytes, childStart + 1) and (1L shl 28)) != 0L) alpha = true
                                chunks.write(bytes, q, childEnd + (childSize and 1) - q)
                            }
                            else -> error("Unsupported animation frame chunk: $childId")
                        }
                        q = childEnd + (childSize and 1)
                    }
                    require(q == end && images == 1) { "A frame must contain exactly one VP8 image chunk" }
                    frames += AnimatedWebpFrameData(
                        x, y, frameWidth, frameHeight, duration,
                        flags and 1 != 0, flags and 2 != 0,
                        standaloneWebp(frameWidth, frameHeight, chunks.toByteArray(), alpha)
                    )
                    require(frames.size <= 1250) { "The animation contains too many frames" }
                }
            }
            p = end + (size and 1)
            require(p <= bytes.size) { "Invalid WebP chunk padding" }
        }
        require(hasAnim && frames.isNotEmpty()) { "The animated WebP has no frame data" }
        require(frames.sumOf { it.durationMs.toLong() } == inspection.durationMs)
        return AnimatedWebpDocument(width, height, background, frames.toList())
    }
}

class AnimatedWebpFrameSequence(val document: AnimatedWebpDocument) : AutoCloseable {
    constructor(file: File) : this(checkNotNull(animation(file)))
    constructor(info: Webp.Info) : this(AnimatedWebpDocument(
        info.width, info.height, info.backgroundColor, info.frames.map { frame ->
            AnimatedWebpFrameData(frame.x, frame.y, frame.width, frame.height, frame.ms,
                frame.flags and 1 != 0, frame.flags and 2 != 0, Webp.still(frame))
        }
    ))
    private val canvasBitmap = Bitmap.createBitmap(document.width, document.height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(canvasBitmap)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val backgroundPaint = Paint().apply {
        color = document.backgroundColor
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
    }
    private var next = 0
    private var displayed: AnimatedWebpFrameData? = null
    private var frameEnd = 0L
    private var lastTime = -1L
    private var closed = false

    init { canvas.drawColor(document.backgroundColor) }

    private fun reset() {
        canvas.drawColor(document.backgroundColor, PorterDuff.Mode.SRC)
        next = 0
        displayed = null
        frameEnd = 0L
        lastTime = -1L
    }

    fun frameAt(timeMs: Int): Bitmap {
        check(!closed) { "Animation sequence is closed" }
        val target = timeMs.toLong().coerceIn(0L, (document.durationMs - 1).coerceAtLeast(0).toLong())
        if (target < lastTime) reset()
        lastTime = target

        while (next < document.frames.size && (displayed == null || target >= frameEnd)) {
            checkpoint()
            displayed?.takeIf { it.disposeToBackground }?.let { old ->
                canvas.drawRect(RectF(old.x.toFloat(), old.y.toFloat(),
                    (old.x + old.width).toFloat(), (old.y + old.height).toFloat()), backgroundPaint)
            }
            val frame = document.frames[next++]
            val decoded = BitmapFactory.decodeByteArray(frame.standaloneWebp, 0, frame.standaloneWebp.size)
                ?: error("Could not decode animation frame " + next)
            try {
                require(decoded.width == frame.width && decoded.height == frame.height)
                paint.xfermode = PorterDuffXfermode(if (frame.noBlend) PorterDuff.Mode.SRC else PorterDuff.Mode.SRC_OVER)
                canvas.drawBitmap(decoded, frame.x.toFloat(), frame.y.toFloat(), paint)
            } finally {
                paint.xfermode = null
                decoded.recycle()
            }
            displayed = frame
            frameEnd += frame.durationMs
        }
        return Bitmap.createBitmap(canvasBitmap)
    }

    override fun close() {
        if (closed) return
        closed = true
        if (!canvasBitmap.isRecycled) canvasBitmap.recycle()
    }
}
