package pro

import android.media.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

private const val OPUS = MediaFormat.MIMETYPE_AUDIO_OPUS
private const val EOS = MediaCodec.BUFFER_FLAG_END_OF_STREAM

internal fun isAudioMimeType(mime: String?): Boolean = mime?.startsWith("audio/") == true

private fun MediaExtractor.audioTrack(): MediaFormat {
    val index = (0 until trackCount).firstOrNull {
        isAudioMimeType(getTrackFormat(it).getString(MediaFormat.KEY_MIME))
    } ?: throw InvalidSound()
    selectTrack(index)
    return getTrackFormat(index)
}

/** Inspect the actual container tracks; metadata retrievers can omit HAS_AUDIO on valid clips. */
fun hasAudioTrack(file: File): Boolean {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.path)
        return (0 until extractor.trackCount).any { index ->
            isAudioMimeType(extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME))
        }
    } finally {
        extractor.release()
    }
}

fun audioLength(file: File): Int {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.path)
        val format = extractor.audioTrack()
        val us = format.getLong(MediaFormat.KEY_DURATION)
        require(us in 1..StickerRules.MAX_SOURCE_MS*1000L)
        return ((us+999)/1000).toInt()
    } finally {
        extractor.release()
    }
}

fun validateSound(file: File) {
    require(file.isFile && StickerRules.isSupportedSoundFileName(file.name) &&
        file.length() in 1..StickerRules.MAX_SOUND_BYTES)
    val bytes = file.readBytes()
    if (file.extension == "opus") {
        val samples = Ogg.validate(bytes)
        require(StickerRules.isValidSoundFile(file,(samples+47L)/48L))
        return
    }
    require(file.extension == "m4a")
    Sound.validateMp4(bytes)
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.path)
        require(extractor.trackCount == 1)
        val format = extractor.audioTrack()
        require(format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC)
        val us = format.getLong(MediaFormat.KEY_DURATION)
        require(StickerRules.isValidSoundFile(file,(us+999)/1000) && extractor.sampleSize > 0)
        var previous = -1L
        while (extractor.sampleTime >= 0) {
            checkpoint()
            require(extractor.sampleTime > previous && extractor.sampleTime < us)
            previous = extractor.sampleTime
            if (!extractor.advance()) break
        }
    } finally {
        extractor.release()
    }
}

private inline fun <T> codec(mime: String, format: MediaFormat, encode: Boolean, block: (MediaCodec) -> T): T {
    val codec = requiredCodec {
        if (encode) MediaCodec.createEncoderByType(mime) else MediaCodec.createDecoderByType(mime)
    }
    return try {
        codec.configure(format,null,null,if (encode) MediaCodec.CONFIGURE_FLAG_ENCODE else 0)
        codec.start()
        block(codec)
    } finally {
        codec.release()
    }
}

private fun decode(file: File, slice: Sound.Slice): Pair<ShortArray,Int> {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.path)
        val format = extractor.audioTrack()
        val from = slice.from*1000L
        val stop = from + slice.duration*1000L
        extractor.seekTo(from, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        return codec(checkNotNull(format.getString(MediaFormat.KEY_MIME)), format, false) { decoder ->
            val info = MediaCodec.BufferInfo()
            var rate = 0
            var samples = ShortArray(0)
            var length = 0
            var ended = false
            var idle = 0
            var iterations = 0
            while (true) {
                checkpoint()
                if (++idle > 500 || ++iterations > 30000) throw InvalidSound()
                if (!ended) {
                    val i = decoder.dequeueInputBuffer(5000)
                    if (i >= 0) {
                        val input = checkNotNull(decoder.getInputBuffer(i)).apply { clear() }
                        val t = extractor.sampleTime
                        ended = t < 0 || t >= stop
                        val n = if (ended) 0 else {
                            require(extractor.sampleSize in 1..input.capacity().toLong())
                            extractor.readSampleData(input,0).also { require(it > 0) }
                        }
                        decoder.queueInputBuffer(i,0,n,if (ended) stop else t,if (ended) EOS else 0)
                        if (!ended) extractor.advance()
                        idle = 0
                    }
                }
                val j = decoder.dequeueOutputBuffer(info,5000)
                if (j < 0) continue
                idle = 0
                try {
                    if (info.size > 0) {
                        val f = decoder.outputFormat
                        val hz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        require(hz in 8000..192000 && channels in 1..8)
                        if (rate == 0) {
                            rate = hz
                            samples = ShortArray((hz.toLong()*slice.duration/1000).toInt())
                        }
                        val encoding = if (f.containsKey(MediaFormat.KEY_PCM_ENCODING))
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                        if (hz != rate || (encoding != AudioFormat.ENCODING_PCM_16BIT &&
                            encoding != AudioFormat.ENCODING_PCM_FLOAT)) throw UnsupportedMedia()
                        val out = checkNotNull(decoder.getOutputBuffer(j))
                        out.limit(info.offset+info.size)
                        out.position(info.offset)
                        val time = info.presentationTimeUs
                        if (time !in -1_000_000L..StickerRules.MAX_SOURCE_MS*1000L) throw InvalidSound()
                        val at = ((time-from)*rate/1_000_000.0).roundToInt()
                        length = maxOf(length, Sound.readPcm(out.order(ByteOrder.nativeOrder()),
                            encoding == AudioFormat.ENCODING_PCM_FLOAT,channels,at,samples))
                    }
                } finally {
                    decoder.releaseOutputBuffer(j,false)
                }
                if (info.flags and EOS != 0) break
            }
            if (length == 0) throw InvalidSound()
            samples.copyOf(length) to rate
        }
    } finally {
        extractor.release()
    }
}

private fun encode(mix: IntArray, length: Int): ByteArray {
    val format = MediaFormat.createAudioFormat(OPUS,Sound.RATE,1).apply {
        setInteger(MediaFormat.KEY_BIT_RATE,32000)
    }
    return codec(OPUS,format,true) { encoder ->
        val packets = mutableListOf<ByteArray>()
        val info = MediaCodec.BufferInfo()
        var at = 0
        var skip = 312
        var idle = 0
        var ended = false
        var bytes = 0
        var iterations = 0
        // Feed a short tail of silence so encoder delay can be removed sample-accurately.
        val padded = ((length+960+959)/960)*960
        while (true) {
            checkpoint()
            if (++idle > 500 || ++iterations > 30000) throw InvalidSound()
            if (!ended) {
                val i = encoder.dequeueInputBuffer(5000)
                if (i >= 0) {
                    val buffer = checkNotNull(encoder.getInputBuffer(i)).apply { clear() }.order(ByteOrder.nativeOrder())
                    require(buffer.remaining() >= 2)
                    val n = minOf(960,padded-at,buffer.remaining()/2)
                    repeat(n) {
                        val value = if (at+it < length) mix[at+it] else 0
                        buffer.putShort(value.coerceIn(-32768,32767).toShort())
                    }
                    ended = n == 0
                    encoder.queueInputBuffer(i,0,n*2,Sound.pts(at),if (ended) EOS else 0)
                    at += n
                    idle = 0
                }
            }
            val j = encoder.dequeueOutputBuffer(info,5000)
            if (j == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                encoder.outputFormat.getByteBuffer("csd-0")?.duplicate()?.let { head ->
                    if (head.remaining() >= 19) skip = head.order(ByteOrder.LITTLE_ENDIAN).getShort(head.position()+10).toInt() and 65535
                }
            }
            if (j < 0) continue
            idle = 0
            try {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    bytes += info.size
                    if (bytes > StickerRules.MAX_SOUND_BYTES || packets.size > 4200) throw TooLarge()
                    val buffer = checkNotNull(encoder.getOutputBuffer(j))
                    buffer.position(info.offset)
                    packets += ByteArray(info.size).also { buffer.get(it) }
                }
            } finally {
                encoder.releaseOutputBuffer(j,false)
            }
            if (info.flags and EOS != 0) break
        }
        // The WhatsApp validator subtracts pre-skip from the final granule.
        Ogg.encode(packets,length,skip).also { require(Ogg.validate(it) == length) }
    }
}

fun renderAudio(layers: List<EditorLayer>): ByteArray? {
    val tracks = layers.filter { it.kind == LayerKind.AUDIO && it.visible && it.volume > 0 }
    if (tracks.isEmpty()) return null
    require(tracks.size <= 8)
    val output = IntArray(Sound.MAX_SAMPLES)
    var length = 0
    for (track in tracks) {
        val slice = Sound.slice(track,layers)
        val (pcm,rate) = decode(File(track.source),slice)
        length = maxOf(length,Sound.mix(output,pcm,rate,track,slice))
    }
    return encode(output,length)
}
