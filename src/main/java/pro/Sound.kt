package pro

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

internal fun <T> requiredCodec(create: () -> T): T = try {
    create()
} catch (_: java.io.IOException) {
    throw UnsupportedMedia()
} catch (_: IllegalArgumentException) {
    throw UnsupportedMedia()
}

object Sound {
    const val RATE = 48000
    const val MAX_SAMPLES = RATE * StickerRules.MAX_CLIP_MS / 1000
    fun pts(samples: Int) = samples * 1_000_000L / RATE

    data class Slice(val from: Int, val duration: Int, val delay: Int)

    fun slice(l: EditorLayer, layers: List<EditorLayer>): Slice {
        val linked = layers.firstOrNull { it.id == l.linked }
        val from = l.start + (linked?.start ?: 0)
        val window = linked?.length?.takeIf { it > 0 } ?: StickerRules.MAX_CLIP_MS
        val length = minOf(l.length.takeIf { it > 0 } ?: window, window - l.delay,
            StickerRules.MAX_SOURCE_MS - from)
        require(length > 0 && from < StickerRules.MAX_SOURCE_MS)
        return Slice(from, length, l.delay)
    }

    fun editableDuration(track: EditorLayer, layers: List<EditorLayer>, available: Int): Int {
        val slice = slice(track,layers)
        return minOf(slice.duration,available-track.start).also { require(it > 0) }
    }

    /** Downmix only complete interleaved frames. Negative offsets are decoder preroll. */
    fun readPcm(data: ByteBuffer, floating: Boolean, channels: Int, first: Int, output: ShortArray): Int {
        val bytesPerFrame = (if (floating) 4 else 2) * channels
        if (channels !in 1..8 || data.remaining() % bytesPerFrame != 0) throw InvalidSound()
        val count = data.remaining() / bytesPerFrame
        if (first >= output.size || first.toLong() + count <= 0) return 0
        val discard = if (first < 0) -first else 0
        data.position(data.position() + discard * bytesPerFrame)
        val end = minOf(output.size.toLong(), first.toLong()+count).toInt()
        for (i in maxOf(0,first) until end) {
            if (i % 4096 == 0) checkpoint()
            var sum = 0
            repeat(channels) {
                sum += if (floating) {
                    val value = data.float
                    if (!value.isFinite()) throw InvalidSound()
                    (value.coerceIn(-1f,1f)*32768).roundToInt().coerceIn(-32768,32767)
                } else data.short.toInt()
            }
            output[i] = (sum/channels).toShort()
        }
        return end
    }

    fun mix(output: IntArray, pcm: ShortArray, rate: Int, l: EditorLayer, slice: Slice): Int {
        require(pcm.isNotEmpty() && rate in 8000..192000 && output.size == MAX_SAMPLES)
        val step = rate.toDouble()/RATE * when (l.effect) {
            Effect.DEEP -> .8
            Effect.CHIPMUNK -> 1.3
            else -> 1.0
        }
        val offset = slice.delay*48
        val n = minOf((pcm.size/step).roundToInt(), slice.duration*48, MAX_SAMPLES-offset)
        require(n > 0)
        val fade = minOf(n/2, l.fade*48)
        for (i in 0 until n) {
            if (i%4096 == 0) checkpoint()
            val source = i*step
            val k = minOf(source.toInt(),pcm.lastIndex)
            val next = pcm[minOf(k+1,pcm.lastIndex)]
            var sample = pcm[k] + (next-pcm[k])*(source-k)
            when (l.effect) {
                Effect.ECHO -> if (k >= rate/5) sample += pcm[k-rate/5]*.45
                Effect.ROBOT -> sample *= cos(2*PI*85*i/RATE)
                else -> Unit
            }
            val envelope = if (fade == 0) 1.0 else minOf(fade,i,n-1-i).toDouble()/fade
            output[offset+i] += (sample*l.volume/100*envelope).roundToInt()
        }
        return offset+n
    }

    fun validateMp4(data: ByteArray) {
        require(data.size in 16..StickerRules.MAX_SOUND_BYTES)
        val buffer = ByteBuffer.wrap(data)
        var movie = false
        fun boxes(start: Int, end: Int, depth: Int) {
            require(depth <= 4)
            var at = start
            while (at < end) {
                require(end-at >= 8)
                val size = buffer.getInt(at)
                require(size in 8..end-at)
                val type = String(data,at+4,4,Charsets.US_ASCII)
                if (at == 0) require(type == "ftyp")
                require(type !in listOf("edts","elst"))
                if (type == "moov") movie = true
                if (type in listOf("moov","trak")) boxes(at+8,at+size,depth+1)
                at += size
            }
        }
        boxes(0,data.size,0)
        require(movie)
    }
}

/** RFC 7845. One complete packet per page. Count samples from the Opus TOC,
 * including encoder lookahead, then trim only the very last granule. */
object Ogg {
    private const val POLY = 0x04c11db7
    private fun crc(data: ByteArray): Int {
        var sum = 0
        for (b in data) {
            sum = sum xor (b.toInt() shl 24)
            repeat(8) { sum = (sum shl 1) xor if (sum < 0) POLY else 0 }
        }
        return sum
    }

    private fun samples(packet: ByteArray): Int {
        require(packet.isNotEmpty())
        val toc = packet[0].toInt() and 255
        val count = when (toc and 3) {
            0 -> 1
            3 -> {
                require(packet.size >= 2)
                packet[1].toInt() and 63
            }
            else -> 2
        }
        val config = toc ushr 3
        val per = when {
            config >= 16 -> 120 shl (config and 3)
            config >= 12 -> 480 shl (config and 1)
            config and 3 == 3 -> 2880
            else -> 480 shl (config and 3)
        }
        return (count*per).also { require(it in 120..5760) }
    }

    private fun buffer(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
    fun encode(packets: List<ByteArray>, length: Int, skip: Int): ByteArray {
        require(length in 1..Sound.MAX_SAMPLES && skip in 0..65535)
        val out = ByteArrayOutputStream()
        var seq = 0
        fun page(packet: ByteArray, last: Int, flags: Int) {
            val n = packet.size/255+1
            require(n <= 255)
            val buf = buffer(27+n+packet.size)
            buf.put("OggS".toByteArray()).put(0).put(flags.toByte()).putLong(last.toLong())
                .putInt(1).putInt(seq++).putInt(0).put(n.toByte())
            repeat(n-1) { buf.put(255.toByte()) }
            buf.put((packet.size%255).toByte()).put(packet)
            buf.putInt(22,crc(buf.array()))
            out.write(buf.array())
            if (out.size() > StickerRules.MAX_SOUND_BYTES) throw TooLarge()
        }
        page(buffer(19).put("OpusHead".toByteArray()).put(1).put(1).putShort(skip.toShort())
            .putInt(Sound.RATE).putShort(0).put(0).array(),0,2)
        page(buffer(16).put("OpusTags".toByteArray()).putInt(0).putInt(0).array(),0,0)
        var granule = 0
        for (packet in packets) {
            granule += samples(packet)
            val last = granule >= length + skip
            page(packet,minOf(granule,length+skip),if (last) 4 else 0)
            if (last) return out.toByteArray()
        }
        throw InvalidSound()
    }

    /** Validate complete packets, page CRCs, sequence, continuous granules and EOS. */
    fun validate(data: ByteArray): Int {
        require(data.size in 1..StickerRules.MAX_SOUND_BYTES)
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var seq = 0
        var serial = 0
        var skip = 0
        var decoded = 0
        val packet = ByteArrayOutputStream()
        while (b.hasRemaining()) {
            val offset = b.position()
            require(b.remaining() >= 27 && b.int == 0x5367674f && b.get().toInt() == 0)
            val flags = b.get().toInt()
            require(flags in 0..7 && (flags and 2 != 0) == (seq == 0))
            require((flags and 1 != 0) == (packet.size() != 0))
            val granule = b.long
            if (seq == 0) serial = b.getInt(b.position())
            require(b.int == serial && b.int == seq)
            val checksum = b.int
            val lacing = ByteArray(b.get().toInt() and 255)
            b.get(lacing)
            val before = decoded
            for (v in lacing) {
                val n = v.toInt() and 255
                require(n <= b.remaining())
                packet.write(data,b.position(),n)
                b.position(b.position()+n)
                if (n < 255) {
                    val bytes = packet.toByteArray()
                    when (seq) {
                        0 -> {
                            require(bytes.size >= 19 && String(bytes,0,8) == "OpusHead")
                            require((bytes[8].toInt() and 255) in 1..15)
                            require((bytes[9].toInt() and 255) in 1..2 && bytes[18].toInt() == 0)
                            skip = (bytes[10].toInt() and 255) + ((bytes[11].toInt() and 255) shl 8)
                        }
                        1 -> require(bytes.size >= 16 && String(bytes,0,8) == "OpusTags")
                        else -> decoded += samples(bytes)
                    }
                    packet.reset()
                }
            }
            val page = data.copyOfRange(offset,b.position())
            page.fill(0,22,26)
            require(crc(page) == checksum)
            if (flags and 4 != 0) {
                require(seq >= 2 && !b.hasRemaining() && packet.size() == 0)
                require(granule in (before+1L)..decoded.toLong())
                val length = granule - skip
                require(length in 1..Sound.MAX_SAMPLES)
                return length.toInt()
            }
            require(granule == decoded.toLong() || (before == decoded && granule == -1L))
            seq++
        }
        throw InvalidSound()
    }
}
