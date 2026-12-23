package pro

import android.graphics.*
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.soundsticker.studio.R.string as S
import java.io.Closeable
import java.io.File
import kotlin.math.*

private data class VideoEditLoad(
    val project: EditorProject,
    val layer: EditorLayer,
    val duration: Int,
    val frame: Bitmap
) : Closeable {
    override fun close() {
        if (!frame.isRecycled) frame.recycle()
    }
}

private class VideoCropView(
    context: android.content.Context,
    initial: Bitmap,
    initialCrop: CropBounds,
    initialRotation: Float
) : View(context) {
    private var bitmap = initial
    var crop: CropBounds = initialCrop
        private set
    var rotationDegrees: Float = initialRotation
        private set
    private var scaleFactor = 1f
    private var gesture = 0
    private var downX = 0f
    private var downY = 0f
    private var startCrop = crop
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x990c0717.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xffffbe2e.toInt() }

    fun setRatio(ratio: Float) {
        crop = VideoEditRules.cropForAspect(bitmap.width, bitmap.height, ratio)
        invalidate()
    }

    fun rotate() {
        rotationDegrees = (rotationDegrees + 90f) % 360f
        invalidate()
    }

    fun reset() {
        crop = CropBounds(0f, 0f, 1f, 1f)
        rotationDegrees = 0f
        invalidate()
    }

    fun setFrame(next: Bitmap) {
        val old = bitmap
        bitmap = next
        if (old !== next && !old.isRecycled) old.recycle()
        invalidate()
    }

    private fun fitScale(): Float {
        val w = if (rotationDegrees % 180f == 90f) bitmap.height else bitmap.width
        val h = if (rotationDegrees % 180f == 90f) bitmap.width else bitmap.height
        return minOf(width.toFloat() / w, height.toFloat() / h).coerceAtLeast(0.001f)
    }

    private fun normalized(x: Float, y: Float): Pair<Float, Float> {
        val dx = (x - width / 2f) / scaleFactor
        val dy = (y - height / 2f) / scaleFactor
        val a = Math.toRadians(rotationDegrees.toDouble())
        val localX = dx * cos(a) + dy * sin(a)
        val localY = -dx * sin(a) + dy * cos(a)
        return (localX / bitmap.width + 0.5).toFloat() to (localY / bitmap.height + 0.5).toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0xff20152f.toInt())
        scaleFactor = fitScale()
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.rotate(rotationDegrees)
        canvas.scale(scaleFactor, scaleFactor)
        val image = RectF(-bitmap.width / 2f, -bitmap.height / 2f, bitmap.width / 2f, bitmap.height / 2f)
        canvas.drawBitmap(bitmap, null, image, bitmapPaint)
        val selected = RectF(
            image.left + crop.left * bitmap.width,
            image.top + crop.top * bitmap.height,
            image.left + crop.right * bitmap.width,
            image.top + crop.bottom * bitmap.height
        )
        canvas.drawRect(image.left, image.top, selected.left, image.bottom, shade)
        canvas.drawRect(selected.right, image.top, image.right, image.bottom, shade)
        canvas.drawRect(selected.left, image.top, selected.right, selected.top, shade)
        canvas.drawRect(selected.left, selected.bottom, selected.right, image.bottom, shade)
        canvas.drawRect(selected, line)
        val thirdW = selected.width() / 3f
        val thirdH = selected.height() / 3f
        for (i in 1..2) {
            canvas.drawLine(selected.left + thirdW * i, selected.top, selected.left + thirdW * i, selected.bottom, line)
            canvas.drawLine(selected.left, selected.top + thirdH * i, selected.right, selected.top + thirdH * i, line)
        }
        val radius = maxOf(8f, bitmap.width * 0.012f)
        for (x in listOf(selected.left, selected.right)) {
            for (y in listOf(selected.top, selected.bottom)) canvas.drawCircle(x, y, radius, handle)
        }
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        val (x, y) = normalized(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val corners = listOf(
                    crop.left to crop.top, crop.right to crop.top,
                    crop.left to crop.bottom, crop.right to crop.bottom
                )
                gesture = corners.indexOfFirst { (cx, cy) -> hypot(x - cx, y - cy) < 0.09f } + 1
                if (gesture == 0) {
                    if (x !in crop.left..crop.right || y !in crop.top..crop.bottom) return false
                    gesture = 5
                }
                downX = x
                downY = y
                startCrop = crop
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = x - downX
                val dy = y - downY
                crop = when (gesture) {
                    1 -> VideoEditRules.resizeCrop(startCrop, startCrop.left + dx, startCrop.top + dy, startCrop.right, startCrop.bottom)
                    2 -> VideoEditRules.resizeCrop(startCrop, startCrop.left, startCrop.top + dy, startCrop.right + dx, startCrop.bottom)
                    3 -> VideoEditRules.resizeCrop(startCrop, startCrop.left + dx, startCrop.top, startCrop.right, startCrop.bottom + dy)
                    4 -> VideoEditRules.resizeCrop(startCrop, startCrop.left, startCrop.top, startCrop.right + dx, startCrop.bottom + dy)
                    5 -> VideoEditRules.moveCrop(startCrop, dx, dy)
                    else -> startCrop
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                gesture = 0
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        if (!bitmap.isRecycled) bitmap.recycle()
        super.onDetachedFromWindow()
    }
}

fun Studio.videoEditor(id: String) {
    work({
        val project = checkNotNull(repo.load(id))
        val layer = checkNotNull(project.layers.firstOrNull { it.kind == LayerKind.VIDEO_FRAME && it.motion })
        val duration = Video(File(layer.source)).use { it.duration }
        val frame = Video(File(layer.source)).use { it.frame(layer.start.coerceIn(0, duration - 1)) }
        VideoEditLoad(project, layer, duration, frame)
    }) { draft ->
        clear("video-editor")
        projectId = id
        selected = draft.layer.id
        label(s(S.video_editor_title), 22f)
        label(draft.project.name, 15f)
        val cropView = VideoCropView(
            this,
            draft.frame,
            CropBounds(draft.layer.cropLeft, draft.layer.cropTop, draft.layer.cropRight, draft.layer.cropBottom),
            draft.layer.rotation
        )
        body.addView(cropView, LinearLayout.LayoutParams(-1, dp(250)).apply { topMargin = dp(8) })
        label(s(S.video_crop_help), 13f)

        val ratioRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun ratio(text: String, aspect: Float) {
            val option = TextView(this).apply {
                this.text = text
                gravity = Gravity.CENTER
                textSize = 14f
                setTextColor(Color.WHITE)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xff6500d8.toInt())
                    cornerRadius = dp(12).toFloat()
                }
                setPadding(dp(10), dp(10), dp(10), dp(10))
                setOnClickListener { cropView.setRatio(aspect) }
            }
            ratioRow.addView(option, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            })
        }
        ratio(s(S.ratio_square), 1f)
        ratio(s(S.ratio_portrait), 4f / 5f)
        ratio(s(S.ratio_story), 9f / 16f)
        body.addView(ratioRow)

        val rotate = TextView(this).apply {
            text = s(S.rotate_video)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
            setOnClickListener { cropView.rotate() }
        }
        body.addView(rotate)

        var start = draft.layer.start.coerceIn(0, draft.duration - 100)
        var length = VideoEditRules.trimLength(
            draft.duration, start, draft.layer.length.takeIf { it > 0 } ?: 3000
        )
        val startText = label(s(S.trim_start_ms) + ": " + start + " ms", 14f)
        val startBar = SeekBar(this).apply {
            max = (draft.duration - length).coerceAtLeast(0)
            progress = start
        }
        body.addView(startBar)
        val lengthText = label(s(S.trim_length_ms) + ": " + length + " ms · " + s(S.max_duration_hint), 14f)
        val lengthBar = SeekBar(this).apply {
            max = (minOf(StickerRules.MAX_CLIP_MS, draft.duration - start) - 100).coerceAtLeast(0)
            progress = length - 100
        }
        body.addView(lengthBar)
        val playheadText = label(s(S.trim_start_ms) + ": " + start + " ms", 13f)
        val playhead = SeekBar(this).apply {
            max = (draft.duration - 1).coerceAtLeast(0)
            progress = start
        }
        body.addView(playhead)

        fun refreshLength() {
            length = length.coerceIn(100, minOf(StickerRules.MAX_CLIP_MS, draft.duration - start))
            lengthBar.max = (minOf(StickerRules.MAX_CLIP_MS, draft.duration - start) - 100).coerceAtLeast(0)
            lengthBar.progress = length - 100
            startBar.max = (draft.duration - length).coerceAtLeast(0)
            lengthText.text = s(S.trim_length_ms) + ": " + length + " ms · " + s(S.max_duration_hint)
        }
        startBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (!fromUser) return
                start = VideoEditRules.trimStart(draft.duration, length, value)
                startText.text = s(S.trim_start_ms) + ": " + start + " ms"
                refreshLength()
                playhead.progress = start
                playheadText.text = s(S.trim_start_ms) + ": " + start + " ms"
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) { loadVideoFrame(draft.layer.source, start, cropView) }
        })
        lengthBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (!fromUser) return
                length = VideoEditRules.trimLength(draft.duration, start, value + 100)
                lengthText.text = s(S.trim_length_ms) + ": " + length + " ms · " + s(S.max_duration_hint)
                startBar.max = (draft.duration - length).coerceAtLeast(0)
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        playhead.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser) playheadText.text = s(S.trim_start_ms) + ": " + value + " ms"
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) {
                loadVideoFrame(draft.layer.source, bar.progress, cropView)
            }
        })

        button(S.reset_video_edit) {
            cropView.reset()
            start = 0
            length = minOf(3000, draft.duration, StickerRules.MAX_CLIP_MS).coerceAtLeast(100)
            startBar.progress = start
            refreshLength()
            playhead.progress = 0
            loadVideoFrame(draft.layer.source, 0, cropView)
        }
        if (draft.project.layers.none { it.kind == LayerKind.AUDIO && it.linked == draft.layer.id }) {
            label(s(S.no_audio_track), 14f)
        }
        button(S.preview) {
            val crop = cropView.crop
            val changed = draft.layer.copy(
                start = start,
                length = length,
                rotation = cropView.rotationDegrees,
                cropLeft = crop.left,
                cropTop = crop.top,
                cropRight = crop.right,
                cropBottom = crop.bottom
            )
            export(draft.project.copy(layers = Layers.replace(draft.project.layers, changed)), Export.PREVIEW)
        }
        button(S.save_changes_next) {
            val crop = cropView.crop
            val changed = draft.layer.copy(
                start = start,
                length = length,
                rotation = cropView.rotationDegrees,
                cropLeft = crop.left,
                cropTop = crop.top,
                cropRight = crop.right,
                cropBottom = crop.bottom
            )
            work({ repo.updateLayers(id, Layers.replace(draft.project.layers, changed)) }) {
                val index = videoQueue.indexOf(id)
                val remaining = if (index >= 0) videoQueue.drop(index + 1) else emptyList()
                videoQueue = remaining
                if (remaining.isNotEmpty()) {
                    videoEditor(remaining.first())
                } else {
                    videoQueue = emptyList()
                    openProject(id)
                }
            }
        }
        button(S.my_stickers_card) {
            videoQueue = emptyList()
            projectGallery()
        }
        button(S.home) {
            videoQueue = emptyList()
            home()
        }
    }
}

private fun Studio.loadVideoFrame(source: String, timeMs: Int, view: VideoCropView) {
    Studio.worker.execute {
        val frame = runCatching {
            Video(File(source)).use { it.frame(timeMs.coerceIn(0, StickerRules.MAX_SOURCE_MS - 1)) }
        }.getOrNull()
        runOnUiThread {
            if (isDestroyed || isFinishing || view.parent == null) frame?.recycle()
            else if (frame != null) view.setFrame(frame)
            else msg(S.unsupported)
        }
    }
}
