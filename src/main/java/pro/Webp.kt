package pro

import java.io.ByteArrayOutputStream

/** RIFF parsing is independent of the platform decoder. Offsets always refer to
 * validated chunks. ANMF image payloads are wrapped for Android's still decoder. */
object Webp {
    data class Frame(val x: Int, val y: Int, val width: Int, val height: Int, val ms: Int,
                     val flags: Int, val payload: ByteArray)
    data class Info(
        val width: Int,
        val height: Int,
        val frames: List<Frame>,
        val loop: Int = 0,
        /** ANIM background color encoded as Android ARGB. */
        val backgroundColor: Int = 0
    ) {
        val animated get() = frames.isNotEmpty()
        val duration get() = frames.sumOf { it.ms }
    }
    private data class Chunk(val name: String, val start: Int, val size: Int)
    private fun ByteArray.num(at: Int, length: Int): Int {
        require(at >= 0 && at <= size - length)
        var n = 0
        repeat(length) { i -> n = n or ((this[at + i].toInt() and 255) shl (8 * i)) }
        return n
    }
    private fun ByteArray.id(at: Int) = String(this, at, 4, Charsets.US_ASCII)
    private fun ByteArray.chunks(start: Int, end: Int): List<Chunk> {
        val result = mutableListOf<Chunk>()
        var at = start
        while (at < end) {
            require(end - at >= 8 && result.size < StickerRules.MAX_FRAMES + 16)
            val n = num(at + 4, 4)
            require(n in 0..(end - at - 8))
            result += Chunk(id(at), at + 8, n)
            at += 8 + n
            if (n % 2 != 0) {
                require(at < end && this[at].toInt() == 0)
                at++
            }
        }
        require(at == end)
        return result
    }

    private fun dimensions(data: ByteArray, chunks: List<Chunk>): Pair<Int, Int> {
        val c = chunks.single { it.name == "VP8 " || it.name == "VP8L" }
        val a = c.start
        return if (c.name == "VP8L") {
            require(c.size >= 5 && data.num(a, 1) == 47 && data.num(a+4, 1) < 32)
            val bits = data.num(a + 1, 4)
            (1 + (bits and 16383)) to (1 + ((bits ushr 14) and 16383))
        } else {
            require(c.size >= 10 && data.num(a + 3, 3) == 0x2a019d)
            (data.num(a + 6, 2) and 16383) to (data.num(a + 8, 2) and 16383)
        }
    }

    fun parse(data: ByteArray): Info = with(data) {
        require(size >= 20 && id(0) == "RIFF" && id(8) == "WEBP" && num(4,4) == size - 8)
        val chunks = chunks(12, size)
        val extended = chunks.firstOrNull { it.name == "VP8X" }
        if (extended != null) require(extended == chunks.first() && extended.size == 10)
        val animated = extended != null && num(extended.start,1) and 2 != 0
        val canvas = extended?.let { num(it.start+4,3)+1 to num(it.start+7,3)+1 }
        if (!animated) {
            require(chunks.none { it.name == "ANMF" || it.name == "ANIM" })
            val size = dimensions(data, chunks)
            require(canvas == null || canvas == size)
            require(size.first > 0 && size.second > 0)
            return Info(size.first, size.second, emptyList())
        }
        val (w,h) = checkNotNull(canvas)
        require(w in 1..1024 && h in 1..1024)
        val anim = chunks.single { it.name == "ANIM" }
        require(anim.size == 6 && chunks.none { it.name == "VP8 " || it.name == "VP8L" })
        val frames = chunks.filter { it.name == "ANMF" }.map { chunk ->
            val p = chunk.start
            require(p > anim.start && chunk.size > 16)
            val x = num(p,3)*2
            val y = num(p+3,3)*2
            val width = num(p+6,3)+1
            val height = num(p+9,3)+1
            val duration = num(p+12,3)
            val flags = num(p+15,1)
            require(flags in 0..3 && x + width <= w && y + height <= h)
            require(duration in StickerRules.MIN_FRAME_MS..StickerRules.MAX_CLIP_MS)
            val sub = data.chunks(p+16, p+chunk.size)
            require(sub.map { it.name } in listOf(listOf("VP8 "), listOf("VP8L"), listOf("ALPH","VP8 ")))
            require(dimensions(data, sub) == width to height)
            Frame(x,y,width,height,duration,flags,copyOfRange(p+16,p+chunk.size))
        }
        require(frames.size in 2..StickerRules.MAX_FRAMES)
        val backgroundColor = (num(anim.start+3,1) shl 24) or
            (num(anim.start+2,1) shl 16) or (num(anim.start+1,1) shl 8) or num(anim.start,1)
        Info(w,h,frames,num(anim.start+4,2),backgroundColor)
            .also { require(it.duration <= StickerRules.MAX_CLIP_MS) }
    }

    fun validate(bytes: ByteArray, animated: Boolean): Info {
        val limit = if (animated) StickerRules.MAX_ANIMATED_WEBP_BYTES else StickerRules.MAX_STATIC_WEBP_BYTES
        require(bytes.size in 1..limit)
        return parse(bytes).also {
            require(it.width == StickerRules.SIDE && it.height == StickerRules.SIDE && it.animated == animated)
        }
    }

    private fun ByteArrayOutputStream.num(value: Int, n: Int) {
        repeat(n) { write(value ushr (8*it)) }
    }

    private fun ByteArrayOutputStream.chunk(id: String, data: ByteArray) {
        write(id.toByteArray())
        num(data.size,4)
        write(data)
        if (data.size % 2 == 1) write(0)
    }

    private fun riff(body: ByteArray) = ByteArrayOutputStream().apply { chunk("RIFF", body) }.toByteArray()
    private fun header(w: Int, h: Int, flags: Int) = ByteArrayOutputStream().apply {
        num(flags,4); num(w-1,3); num(h-1,3)
    }.toByteArray()

    fun still(frame: Frame): ByteArray = riff(ByteArrayOutputStream().apply {
        write("WEBP".toByteArray())
        if (frame.payload.id(0) == "ALPH") chunk("VP8X", header(frame.width,frame.height,16))
        write(frame.payload)
    }.toByteArray())

    /** Full-canvas, no-blend frames prevent translucent pixels accumulating between frames. */
    fun encode(durations: List<Int>, loop: Int, frame: (Int) -> ByteArray): ByteArray {
        require(loop in 0..65535 && durations.size in 2..StickerRules.MAX_FRAMES)
        require(durations.all { it in StickerRules.MIN_FRAME_MS..StickerRules.MAX_CLIP_MS })
        require(durations.sum() <= StickerRules.MAX_CLIP_MS)
        val side = StickerRules.SIDE
        val out = ByteArrayOutputStream()
        out.write("WEBP".toByteArray())
        out.chunk("VP8X",header(side,side,18))
        out.chunk("ANIM",ByteArrayOutputStream().apply { num(0,4); num(loop,2) }.toByteArray())
        durations.forEachIndexed { i, ms ->
            checkpoint()
            val data = frame(i)
            require(parse(data) == Info(side, side, emptyList()))
            val body = ByteArrayOutputStream()
            body.num(0,6); body.num(side-1,3); body.num(side-1,3)
            body.num(ms,3); body.write(2)
            data.chunks(12,data.size).filter { it.name in listOf("ALPH","VP8 ","VP8L") }.forEach {
                body.write(data,it.start-8,8+it.size+it.size%2)
            }
            out.chunk("ANMF",body.toByteArray())
            if (out.size()+8 > StickerRules.MAX_ANIMATED_WEBP_BYTES) throw TooLarge()
        }
        return riff(out.toByteArray()).also { validate(it,true) }
    }

    fun timings(ms: Int, fps: Int): List<Int> {
        require(ms in 100..StickerRules.MAX_CLIP_MS && fps in 2..24)
        val count = maxOf(2, ms*fps/1000)
        return List(count) { (it+1)*ms/count - it*ms/count }
    }
}
