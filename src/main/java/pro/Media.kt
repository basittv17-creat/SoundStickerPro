package pro

import android.graphics.*
import android.media.MediaMetadataRetriever
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File

inline fun <T> Bitmap.consumed(block: (Bitmap) -> T): T = try { block(this) } finally { recycle() }

fun Bitmap.webp(quality: Int) = ByteArrayOutputStream().also {
    check(compress(Bitmap.CompressFormat.WEBP, quality, it))
}.toByteArray()

fun Bitmap.staticSticker(): ByteArray {
    for (quality in 94 downTo 4 step 10) {
        checkpoint()
        val bytes = webp(quality)
        if (bytes.size <= StickerRules.MAX_STATIC_WEBP_BYTES) {
            Webp.validate(bytes, false)
            return bytes
        }
    }
    throw TooLarge()
}

fun image(file: File, maxSide: Int = 1024, allowAnimation: Boolean = false): Bitmap {
    require(file.length() in 1..StickerRules.MAX_IMAGE_BYTES)
    // ImageDecoder applies EXIF orientation before target sizing.
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val w = info.size.width
        val h = info.size.height
        require(w in 1..24000 && h in 1..24000 && w.toLong()*h <= 120_000_000)
        if (info.isAnimated && !allowAnimation) throw UnsupportedMedia()
        val ratio = minOf(1.0, maxSide.toDouble()/maxOf(w,h))
        decoder.setTargetSize(maxOf(1,(w*ratio).toInt()), maxOf(1,(h*ratio).toInt()))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}

fun animation(file: File): Webp.Info? {
    if (file.length() !in 20L..(8L * 1024 * 1024)) return null
    val header = file.inputStream().use { it.readNBytesCompat(16) }
    if (String(header, 0, 4) != "RIFF" || String(header, 8, 4) != "WEBP") return null
    return Webp.parse(file.readBytes()).takeIf { it.animated }
}

private fun java.io.InputStream.readNBytesCompat(n: Int) =
    ByteArray(n).also { java.io.DataInputStream(this).readFully(it) }

class Video(file: File) : Closeable {
    private val reader = MediaMetadataRetriever()
    val duration: Int
    val hasAudio: Boolean
    init {
        try {
            require(file.length() in 1..StickerRules.MAX_VIDEO_BYTES)
            reader.setDataSource(file.path)
            fun key(k: Int) = reader.extractMetadata(k)
            duration = checkNotNull(key(MediaMetadataRetriever.METADATA_KEY_DURATION)).toInt()
            require(duration in 100..StickerRules.MAX_SOURCE_MS)
            val width = checkNotNull(key(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)).toInt()
            val height = checkNotNull(key(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)).toInt()
            require(width in 1..8192 && height in 1..8192 && width.toLong()*height <= 34_000_000)
            hasAudio = key(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
        } catch (failure: Throwable) {
            close()
            throw failure
        }
    }
    fun frame(ms: Int): Bitmap {
        require(ms in 0 until duration)
        return reader.getScaledFrameAtTime(ms*1000L, MediaMetadataRetriever.OPTION_CLOSEST, 1024, 1024)
            ?: throw UnsupportedMedia()
    }
    override fun close() = reader.release()
}

/** Sequentially composite WebP subframes, honoring disposal and replacement flags. */
class Animation(private val info: Webp.Info) : Closeable {
    private val bitmap = Bitmap.createBitmap(info.width, info.height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private var index = -1
    private var end = 0

    fun frame(ms: Int): Bitmap {
        while (ms >= end && index < info.frames.lastIndex) {
            checkpoint()
            if (index >= 0 && info.frames[index].flags and 1 != 0) clear(info.frames[index])
            val current = info.frames[++index]
            if (current.flags and 2 != 0) clear(current)
            val bytes = Webp.still(current)
            val part = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw UnsupportedMedia()
            part.consumed {
                require(it.width == current.width && it.height == current.height)
                canvas.drawBitmap(it, current.x.toFloat(), current.y.toFloat(), null)
            }
            end += current.ms
        }
        return bitmap
    }

    private fun clear(frame: Webp.Frame) {
        canvas.save()
        canvas.clipRect(frame.x,frame.y,frame.x+frame.width,frame.y+frame.height)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.restore()
    }
    override fun close() = bitmap.recycle()
}

/** Resources belong to one render attempt, including every early size-limit exit. */
class Composition(private val layers: List<EditorLayer>) : Closeable {
    private val stills = mutableMapOf<Pair<String,Int>, Bitmap>()
    private val videos = mutableMapOf<String, Video>()
    private val animations = mutableMapOf<String, Animation>()
    private val sources = mutableMapOf<String, Webp.Info>()
    private var memory = 0L
    private val visible = layers.filter { it.visible && it.kind != LayerKind.AUDIO }

    private fun source(layer: EditorLayer) = sources.getOrPut(layer.source) {
        checkNotNull(animation(File(layer.source)))
    }

    fun timeline(fps: Int): Pair<List<Int>, Int> {
        val points = sortedSetOf(0)
        val motions = visible.filter { it.motion }
        require(motions.map { it.source }.distinct().size <= 4)
        var loop: Int? = null
        for (layer in motions) {
            val times = if (layer.kind == LayerKind.STICKER) {
                val info = source(layer)
                require(loop == null || loop == info.loop)
                loop = info.loop
                info.frames.map { it.ms }
            } else Webp.timings(layer.length, fps)
            var t = 0
            times.forEach { t += it; points += t }
        }
        val times = points.zipWithNext { a,b -> b-a }
        if (times.size > StickerRules.MAX_FRAMES || times.any { it < StickerRules.MIN_FRAME_MS }) throw TooLarge()
        return times to (loop ?: 0)
    }

    private fun video(layer: EditorLayer) = videos.getOrPut(layer.source) {
        require(videos.size < 4)
        Video(File(layer.source))
    }

    private fun still(layer: EditorLayer): Bitmap = stills.getOrPut(layer.source to layer.start) {
        checkpoint()
        val bitmap = if (layer.kind == LayerKind.VIDEO_FRAME) Video(File(layer.source)).use { it.frame(layer.start) }
            else image(File(layer.source), 768)
        memory += bitmap.allocationByteCount
        if (memory > 40L * 1024 * 1024) {
            bitmap.recycle()
            throw TooLarge()
        }
        bitmap
    }

    fun first(): Map<String,Bitmap> {
        val result = mutableMapOf<String, Bitmap>()
        try {
            for (layer in visible.filter { it.visual && it.kind != LayerKind.TEXT }) {
                checkpoint()
                val b = when {
                    layer.kind == LayerKind.STICKER && layer.motion ->
                        animations.getOrPut(layer.source) { Animation(source(layer)) }.frame(0)
                    else -> still(layer)
                }
                val copy = b.copy(Bitmap.Config.ARGB_8888,false) ?: throw OutOfMemoryError()
                result[layer.id] = copy
                if (result.values.sumOf { it.allocationByteCount.toLong() } > 40L * 1024 * 1024) throw TooLarge()
            }
            return result
        } catch (failure: Throwable) {
            result.values.forEach { it.recycle() }
            throw failure
        }
    }

    fun render(ms: Int = 0, size: Int = StickerRules.SIDE): Bitmap {
        val bitmap = Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
        val temporary = mutableListOf<Bitmap>()
        try {
            val canvas = Canvas(bitmap)
            canvas.scale(size/512f,size/512f)
            LayerPainter.draw(canvas,visible,null) { layer ->
                when {
                    layer.kind == LayerKind.STICKER && layer.motion ->
                        animations.getOrPut(layer.source) { Animation(source(layer)) }.frame(ms)
                    layer.kind == LayerKind.VIDEO_FRAME && layer.motion ->
                        video(layer).frame(layer.start + minOf(ms,layer.length-1)).also(temporary::add)
                    else -> still(layer)
                }
            }
            return bitmap
        } catch (failure: Throwable) {
            bitmap.recycle()
            throw failure
        } finally {
            temporary.forEach { it.recycle() }
        }
    }

    override fun close() {
        stills.values.forEach(Bitmap::recycle)
        videos.values.forEach { runCatching { it.close() } }
        animations.values.forEach(Animation::close)
    }
}

fun exportImage(layers: List<EditorLayer>): ByteArray {
    require(layers.any { it.visible && it.visual })
    val motion = layers.filter { it.visible && it.motion }
    if (motion.isEmpty()) return Composition(layers).use { it.render().consumed(Bitmap::staticSticker) }
    val rates = if (motion.any { it.kind == LayerKind.VIDEO_FRAME }) listOf(12,8,5,3,2) else listOf(12,12,12,12,12)
    for ((i, fps) in rates.withIndex()) {
        try {
            Composition(layers).use { scene ->
                val (times, loop) = scene.timeline(fps)
                var at = 0
                return Webp.encode(times, loop) { index ->
                    scene.render(at).consumed { it.webp(listOf(82,62,42,22,5)[i]) }.also { at += times[index] }
                }
            }
        } catch (_: TooLarge) {
            // Retry from a clean decoder state. Imported frame times never change.
        }
    }
    throw TooLarge()
}

fun animateFrameSequence(durationsMs: List<Int>, frame: (Int) -> Bitmap): ByteArray =
    Webp.encode(durationsMs,0) { index -> frame(index).consumed { it.webp(80) } }

fun EditorProject.scene() = if (canvasColor == 0) layers else
    listOf(EditorLayer("background",LayerKind.BACKGROUND,"",textColor=canvasColor)) + layers

/** Older rendered projects used IMAGE for both static and animated WebP. */
fun EditorProject.withLegacyAnimations(): EditorProject = copy(layers = layers.map { layer ->
    if (layer.kind == LayerKind.IMAGE && layer.fit == Fit.LEGACY) {
        val file = File(layer.source)
        val info = if (file.isFile) runCatching { animation(file) }.getOrNull() else null
        if (info == null) layer else layer.copy(kind=LayerKind.STICKER,length=info.duration)
    } else layer
})
