package pro

import android.app.AlertDialog
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import java.nio.ByteBuffer
import android.widget.ScrollView
import android.widget.ImageView
import android.widget.HorizontalScrollView
import android.widget.FrameLayout
import android.widget.EditText
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.text.InputType
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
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
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    fun setRatio(ratio: Float) {
        val sourceRatio = if (rotationDegrees % 180f == 90f) 1f / ratio else ratio
        crop = VideoEditRules.cropForAspect(bitmap.width, bitmap.height, sourceRatio)
        invalidate()
    }

    fun displayedAspectRatio(): Float {
        val widthInSource = (crop.right - crop.left) * bitmap.width
        val heightInSource = (crop.bottom - crop.top) * bitmap.height
        val ratio = widthInSource / heightInSource
        return if (rotationDegrees % 180f == 90f) 1f / ratio else ratio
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
            for (y in listOf(selected.top, selected.bottom)) {
                canvas.drawRect(x - radius, y - radius, x + radius, y + radius, handle)
            }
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

private class VideoTimelineView(
    context: android.content.Context,
    private val durationMs: Int,
    initialStart: Int,
    initialLength: Int,
    private val changed: (Int, Int, Int, Boolean) -> Unit
) : View(context) {
    private var thumbnails: List<Bitmap> = emptyList()
    private var startMs = initialStart.coerceIn(0, durationMs - 100)
    private var clipLength = initialLength.coerceIn(100, minOf(StickerRules.MAX_CLIP_MS, durationMs - startMs))
    private var playheadMs = startMs
    private var gesture = 0
    private var downStart = startMs
    private var downLength = clipLength
    private var downTime = 0
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xb8000000.toInt() }
    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff2b1b43.toInt() }
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x336500d8 }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xffffbe2e.toInt()
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xffffbe2e.toInt() }
    private val playheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = dp(2f)
    }

    fun setThumbnails(next: List<Bitmap>) {
        thumbnails.forEach { if (!it.isRecycled) it.recycle() }
        thumbnails = next
        invalidate()
    }

    fun updateRange(start: Int, length: Int, playhead: Int = start) {
        startMs = VideoEditRules.trimStart(durationMs, length, start)
        clipLength = VideoEditRules.trimLength(durationMs, startMs, length)
        playheadMs = playhead.coerceIn(0, durationMs - 1)
        invalidate()
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density
    private fun xAt(time: Int) = width.toFloat() * time.coerceIn(0, durationMs) / durationMs
    private fun timeAt(x: Float) = VideoEditRules.timelineTimeAt(x, width.toFloat(), durationMs)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.drawRoundRect(RectF(0f, 0f, w, h), dp(10f), dp(10f), panelPaint)

        if (thumbnails.isNotEmpty()) {
            val cellWidth = w / thumbnails.size
            thumbnails.forEachIndexed { index, bitmap ->
                val cell = RectF(index * cellWidth, dp(5f), (index + 1) * cellWidth + 1f, h - dp(5f))
                canvas.drawBitmap(bitmap, null, cell, bitmapPaint)
            }
        } else {
            canvas.drawRoundRect(RectF(dp(4f), dp(8f), w - dp(4f), h - dp(8f)),
                dp(6f), dp(6f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff49345f.toInt() })
        }

        val left = xAt(startMs)
        val right = xAt(startMs + clipLength)
        if (left > 0f) canvas.drawRect(0f, 0f, left, h, shadePaint)
        if (right < w) canvas.drawRect(right, 0f, w, h, shadePaint)
        canvas.drawRoundRect(RectF(left, 1f, right, h - 1f), dp(7f), dp(7f), selectionPaint)
        canvas.drawRoundRect(RectF(left, 1f, right, h - 1f), dp(7f), dp(7f), borderPaint)

        val gripWidth = dp(9f)
        val gripHeight = dp(42f)
        val centerY = h / 2f
        canvas.drawRoundRect(RectF(left - gripWidth / 2f, centerY - gripHeight / 2f,
            left + gripWidth / 2f, centerY + gripHeight / 2f), dp(4f), dp(4f), handlePaint)
        canvas.drawRoundRect(RectF(right - gripWidth / 2f, centerY - gripHeight / 2f,
            right + gripWidth / 2f, centerY + gripHeight / 2f), dp(4f), dp(4f), handlePaint)

        val playX = xAt(playheadMs)
        canvas.drawLine(playX, dp(2f), playX, h - dp(2f), playheadPaint)
        canvas.drawCircle(playX, dp(5f), dp(4f), playheadPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val left = xAt(startMs)
                val right = xAt(startMs + clipLength)
                val hit = dp(22f)
                gesture = when {
                    abs(event.x - left) <= hit -> 1
                    abs(event.x - right) <= hit -> 2
                    event.x in left..right -> 3
                    else -> 4
                }
                downStart = startMs
                downLength = clipLength
                downTime = timeAt(event.x)
                if (gesture == 4) playheadMs = downTime.coerceIn(0, durationMs - 1)
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                changed(startMs, clipLength, playheadMs, false)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val time = timeAt(event.x)
                when (gesture) {
                    1 -> {
                        val fixedEnd = downStart + downLength
                        val earliest = (fixedEnd - StickerRules.MAX_CLIP_MS).coerceAtLeast(0)
                        startMs = time.coerceIn(earliest, fixedEnd - 100)
                        clipLength = fixedEnd - startMs
                        playheadMs = startMs
                    }
                    2 -> {
                        clipLength = VideoEditRules.trimLength(
                            durationMs, startMs, (time - startMs).coerceAtLeast(100)
                        )
                        playheadMs = startMs
                    }
                    3 -> {
                        startMs = VideoEditRules.moveTrimWindow(durationMs, downStart, downLength, time - downTime)
                        playheadMs = startMs
                    }
                    4 -> playheadMs = time.coerceIn(0, durationMs - 1)
                }
                invalidate()
                changed(startMs, clipLength, playheadMs, false)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                changed(startMs, clipLength, playheadMs, true)
                gesture = 0
                performClick()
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
        thumbnails.forEach { if (!it.isRecycled) it.recycle() }
        thumbnails = emptyList()
        super.onDetachedFromWindow()
    }
}

private fun timelineClock(milliseconds: Int): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return String.format(java.util.Locale.getDefault(), "%02d:%02d", seconds / 60, seconds % 60)
}

fun Studio.videoEditor(id: String) {
    work({
        val project = checkNotNull(repo.load(id))
        val layer = checkNotNull(project.layers.firstOrNull { it.kind == LayerKind.VIDEO_FRAME && it.motion })
        val duration = Video(File(layer.source)).use { it.duration }
        val safeStart = layer.start.coerceIn(0, duration - 100)
        val safeLength = VideoEditRules.trimLength(
            duration, safeStart, layer.length.takeIf { it > 0 } ?: 3000
        )
        val frame = Video(File(layer.source)).use { it.frame(safeStart) }
        VideoEditLoad(project, layer.copy(start = safeStart, length = safeLength), duration, frame)
    }) { draft ->
        clear("video-editor")
        projectId = id
        selected = draft.layer.id
        body.setPadding(0, 0, 0, dp(14))

        var start = draft.layer.start
        var length = draft.layer.length
        var playhead = start
        var timeline: VideoTimelineView? = null
        var modeText: TextView? = null

        val cropView = VideoCropView(
            this,
            draft.frame,
            CropBounds(draft.layer.cropLeft, draft.layer.cropTop, draft.layer.cropRight, draft.layer.cropBottom),
            draft.layer.rotation
        )

        fun commitChanges() {
            val crop = cropView.crop
            val changedLayer = draft.layer.copy(
                start = start,
                length = length,
                rotation = cropView.rotationDegrees,
                cropLeft = crop.left,
                cropTop = crop.top,
                cropRight = crop.right,
                cropBottom = crop.bottom
            )
            work({ repo.updateLayers(id, Layers.replace(draft.project.layers, changedLayer)) }) {
                val index = videoQueue.indexOf(id)
                val remaining = if (index >= 0) videoQueue.drop(index + 1) else emptyList()
                videoQueue = remaining
                if (remaining.isNotEmpty()) videoEditor(remaining.first())
                else {
                    videoQueue = emptyList()
                    videoStickerPreview(id)
                }
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(4), 0)
            setBackgroundColor(0xff190a2d.toInt())
        }
        val back = TextView(this).apply {
            text = "‹"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = s(S.back)
            setOnClickListener {
                videoQueue = emptyList()
                openProject(id)
            }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(46), dp(54)))
        val title = TextView(this).apply {
            text = s(S.video_editor_title)
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            isAccessibilityHeading = true
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(54), 1f))
        val done = TextView(this).apply {
            text = "✓  " + s(S.video_done)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = GradientDrawable().apply {
                setColor(0xff6500d8.toInt())
                cornerRadius = dp(14).toFloat()
            }
            contentDescription = s(S.video_done)
            setOnClickListener { safe { commitChanges() } }
        }
        header.addView(done, LinearLayout.LayoutParams(-2, dp(42)))
        body.addView(header, LinearLayout.LayoutParams(-1, dp(56)))
        body.addView(cropView, LinearLayout.LayoutParams(-1, dp(248)).apply { topMargin = dp(8) })

        fun darkText(value: String, size: Float, color: Int = 0xfff4edff.toInt(), bold: Boolean = false): TextView {
            return TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(null, Typeface.BOLD)
                setPadding(dp(2), dp(4), dp(2), dp(4))
                body.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
        }

        darkText(s(S.video_crop_help), 12f, 0xffc9b9df.toInt())
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val toolCards = mutableListOf<LinearLayout>()
        fun selectTool(index: Int) {
            toolCards.forEachIndexed { position, view ->
                view.background = GradientDrawable().apply {
                    setColor(if (position == index) 0xff6500d8.toInt() else 0xff2d1b47.toInt())
                    cornerRadius = dp(11).toFloat()
                    if (position == index) setStroke(dp(1), 0xffffbe2e.toInt())
                }
            }
        }
        fun addTool(icon: String, labelId: Int, action: () -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                contentDescription = s(labelId)
                setPadding(dp(2), dp(5), dp(2), dp(5))
                background = GradientDrawable().apply {
                    setColor(0xff2d1b47.toInt())
                    cornerRadius = dp(11).toFloat()
                }
                addView(TextView(this@videoEditor).apply {
                    text = icon
                    textSize = 22f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                }, LinearLayout.LayoutParams(-1, dp(27)))
                addView(TextView(this@videoEditor).apply {
                    text = s(labelId)
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                }, LinearLayout.LayoutParams(-1, dp(20)))
                setOnClickListener { action() }
            }
            toolCards += card
            toolsRow.addView(card, LinearLayout.LayoutParams(0, dp(62), 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
        }
        var rangeText: TextView? = null
        var lengthText: TextView? = null
        fun updateTimelineLabels() {
            rangeText?.text = getString(S.video_clip_range, timelineClock(start), timelineClock(start + length))
            lengthText?.text = getString(
                S.video_selected_length,
                String.format(java.util.Locale.getDefault(), "%.1f s", length / 1000f)
            )
        }

        addTool("▣", S.video_tool_crop) {
            cropView.isEnabled = true
            selectTool(0)
            modeText?.text = s(S.video_crop_mode)
        }
        addTool("✂", S.video_tool_trim) {
            selectTool(1)
            modeText?.text = s(S.video_trim_mode)
            timeline?.let { selected ->
                scrollContainer.post { scrollContainer.smoothScrollTo(0, selected.top) }
            }
        }
        addTool("↻", S.rotate_video) {
            cropView.rotate()
            selectTool(2)
            modeText?.text = s(S.video_crop_mode)
        }
        addTool("⟲", S.video_tool_reset) {
            cropView.reset()
            start = 0
            length = minOf(3000, draft.duration, StickerRules.MAX_CLIP_MS).coerceAtLeast(100)
            playhead = 0
            timeline?.updateRange(start, length, playhead)
            updateTimelineLabels()
            loadVideoFrame(draft.layer.source, 0, cropView)
            selectTool(3)
            modeText?.text = s(S.video_crop_mode)
        }
        body.addView(toolsRow, LinearLayout.LayoutParams(-1, dp(68)).apply { topMargin = dp(6) })
        selectTool(0)
        modeText = darkText(s(S.video_crop_mode), 12f, 0xffc9b9df.toInt())

        rangeText = darkText("", 13f, Color.WHITE, true)
        lengthText = darkText("", 12f, 0xffffd77a.toInt())
        updateTimelineLabels()
        darkText(getString(S.video_source_length, timelineClock(draft.duration)), 11f, 0xffc9b9df.toInt())
        val timelineView = VideoTimelineView(this, draft.duration, start, length) { nextStart, nextLength, nextPlayhead, settled ->
            start = nextStart
            length = nextLength
            playhead = nextPlayhead
            updateTimelineLabels()
            if (settled) loadVideoFrame(draft.layer.source, playhead, cropView)
        }
        timeline = timelineView
        body.addView(timelineView, LinearLayout.LayoutParams(-1, dp(84)).apply { topMargin = dp(2) })
        updateTimelineLabels()

        darkText(s(S.video_select_area), 13f, Color.WHITE, true)
        val ratioRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val ratioValues = listOf(1f, 4f / 5f, 9f / 16f)
        val ratioLabels = listOf(s(S.ratio_square), s(S.ratio_portrait), s(S.ratio_story))
        val ratioButtons = mutableListOf<TextView>()
        fun selectRatio(index: Int) {
            ratioButtons.forEachIndexed { position, view ->
                view.background = GradientDrawable().apply {
                    setColor(if (position == index) 0xff6500d8.toInt() else 0xff2d1b47.toInt())
                    cornerRadius = dp(10).toFloat()
                }
                view.isSelected = position == index
            }
        }
        ratioLabels.forEachIndexed { index, text ->
            val option = TextView(this).apply {
                this.text = text
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(Color.WHITE)
                setPadding(dp(7), dp(10), dp(7), dp(10))
                contentDescription = text
                setOnClickListener {
                    cropView.setRatio(ratioValues[index])
                    selectRatio(index)
                    selectTool(0)
                    modeText?.text = s(S.video_crop_mode)
                }
            }
            ratioButtons += option
            ratioRow.addView(option, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
        }
        body.addView(ratioRow, LinearLayout.LayoutParams(-1, dp(48)))
        val nearestRatio = ratioValues.indices.minByOrNull {
            kotlin.math.abs(cropView.displayedAspectRatio() - ratioValues[it])
        } ?: 0
        selectRatio(nearestRatio)

        if (draft.project.layers.none { it.kind == LayerKind.AUDIO && it.linked == draft.layer.id }) {
            darkText(s(S.no_audio_track), 11f, 0xffc9b9df.toInt())
        } else {
            darkText(s(S.video_sound_included), 11f, 0xffb8f5ce.toInt())
        }

        loadTimelineFrames(draft.layer.source, draft.duration, timelineView)
    }
}

private fun Studio.loadTimelineFrames(source: String, duration: Int, view: VideoTimelineView) {
    Studio.worker.execute {
        val frames = mutableListOf<Bitmap>()
        runCatching {
            Video(File(source)).use { video ->
                val count = 8
                for (index in 0 until count) {
                    val at = ((duration - 1).toLong() * index / (count - 1)).toInt()
                    val full = video.frame(at)
                    val thumb = try {
                        Bitmap.createScaledBitmap(full, 144, 88, true)
                    } finally {
                        if (!full.isRecycled) full.recycle()
                    }
                    frames += thumb
                }
            }
        }.onFailure {
            frames.forEach { if (!it.isRecycled) it.recycle() }
            frames.clear()
        }
        runOnUiThread {
            if (isDestroyed || isFinishing || view.parent == null) {
                frames.forEach { if (!it.isRecycled) it.recycle() }
            } else if (frames.isNotEmpty()) {
                view.setThumbnails(frames)
            }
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

private data class VideoStickerPreviewLoad(
    val project: EditorProject,
    val drawable: AnimatedImageDrawable,
    val sound: ByteArray?
)

private data class VideoStickerOutput(val image: ByteArray, val sound: ByteArray?)

private fun Studio.previewRaisedButton(
    icon: String,
    title: String,
    action: () -> Unit,
    compact: Boolean = false
): LinearLayout {
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        elevation = dp(if (compact) 5 else 9).toFloat()
        setPadding(dp(4), dp(if (compact) 8 else 12), dp(4), dp(if (compact) 8 else 12))
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xff8545ff.toInt(), 0xff4c12bd.toInt(), 0xff390b98.toInt())
        ).apply {
            cornerRadius = dp(17).toFloat()
            setStroke(dp(1), 0x88e7d5ff.toInt())
        }
        addView(TextView(this@previewRaisedButton).apply {
            text = icon
            textSize = if (compact) 23f else 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(-1, dp(if (compact) 28 else 34)))
        addView(TextView(this@previewRaisedButton).apply {
            text = title
            textSize = if (compact) 12f else 14f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 2
        }, LinearLayout.LayoutParams(-1, -2))
        setOnClickListener { safe(action) }
    }
    return card
}

fun Studio.videoStickerPreview(id: String) {
    work({
        val project = checkNotNull(repo.load(id)).withLegacyAnimations()
        require(project.layers.any { it.kind == LayerKind.VIDEO_FRAME && it.motion && it.visible })
        val image = exportImage(project.scene())
        require(Webp.parse(image).animated)
        val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(image)))
        require(drawable is AnimatedImageDrawable)
        drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        VideoStickerPreviewLoad(project, drawable, renderAudio(project.layers))
    }, { report(it); openProject(id) }) { result ->
        clear("video-preview")
        projectId = id
        body.setPadding(dp(12), 0, dp(12), dp(14))
        stickerAnimation = result.drawable

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(4))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xff281047.toInt(), 0xff18082f.toInt())
            ).apply { cornerRadius = dp(16).toFloat() }
        }
        val back = TextView(this).apply {
            text = "‹"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = s(S.back)
            setOnClickListener { safe { videoEditor(id) } }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(48), dp(54)))
        val heading = TextView(this).apply {
            text = s(S.video_preview_title)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            isAccessibilityHeading = true
        }
        header.addView(heading, LinearLayout.LayoutParams(0, dp(54), 1f))
        val done = TextView(this).apply {
            text = "✓  " + s(S.video_done)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            elevation = dp(7).toFloat()
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xff9957ff.toInt(), 0xff5b16d0.toInt())
            ).apply {
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0x99ffffff.toInt())
            }
            contentDescription = s(S.video_done)
            setOnClickListener { safe { saveVideoStickerToPack(id) } }
        }
        header.addView(done, LinearLayout.LayoutParams(-2, dp(42)))
        body.addView(header, LinearLayout.LayoutParams(-1, dp(62)).apply { bottomMargin = dp(12) })

        val previewFrame = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xff32134f.toInt(), 0xff10091b.toInt())
            ).apply {
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), 0xffa978ff.toInt())
            }
            elevation = dp(5).toFloat()
            setPadding(dp(7), dp(7), dp(7), dp(7))
        }
        val imageView = ImageView(this).apply {
            contentDescription = s(S.video_preview_title)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(result.drawable)
        }
        previewFrame.addView(imageView, FrameLayout.LayoutParams(-1, -1))
        val pause = TextView(this).apply {
            text = "Ⅱ"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = s(S.video_pause)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xdd390d79.toInt())
                setStroke(dp(2), Color.WHITE)
            }
            elevation = dp(12).toFloat()
        }
        previewFrame.addView(pause, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER))
        body.addView(previewFrame, LinearLayout.LayoutParams(-1, dp(360)).apply {
            bottomMargin = dp(10)
        })

        val soundLabel = TextView(this).apply {
            text = s(if (result.sound == null) S.video_preview_no_sound else S.video_preview_sound)
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(if (result.sound == null) 0xffd1c4e9.toInt() else 0xffaef3c8.toInt())
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        body.addView(soundLabel, LinearLayout.LayoutParams(-1, -2))

        var playing = true
        var audioReady = false
        fun updatePause() {
            pause.text = if (playing) "Ⅱ" else "▶"
            pause.contentDescription = s(if (playing) S.video_pause else S.video_play)
        }
        fun startPlayback() {
            if (isDestroyed || isFinishing || screen != "video-preview") return
            playing = true
            audioReady = false
            result.drawable.stop()
            if (result.sound == null) {
                result.drawable.start()
            } else {
                play(result.sound, started = {
                    audioReady = true
                    if (playing && stickerAnimation === result.drawable) result.drawable.start()
                    else runCatching { player?.pause() }
                }, looping = true)
            }
            updatePause()
        }
        pause.setOnClickListener {
            safe {
                if (playing) {
                    playing = false
                    result.drawable.stop()
                    if (audioReady) runCatching { player?.pause() }
                } else {
                    playing = true
                    if (result.sound == null) result.drawable.start()
                    else if (audioReady && player != null) {
                        runCatching { player?.start() }
                        result.drawable.start()
                    } else startPlayback()
                }
                updatePause()
            }
        }
        resumeVideoStickerPreview = ::startPlayback
        startPlayback()

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun addAction(icon: String, label: Int, action: () -> Unit) {
            val item = previewRaisedButton(icon, s(label), action, true)
            actions.addView(item, LinearLayout.LayoutParams(0, dp(82), 1f).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            })
        }
        addAction("T", S.video_add_text) { videoPreviewOverlay(id, false) }
        addAction("☺", S.video_add_emojis) { videoPreviewOverlay(id, true) }
        addAction("▣", S.video_save_pack) { saveVideoStickerToPack(id) }
        body.addView(actions, LinearLayout.LayoutParams(-1, dp(88)).apply {
            topMargin = dp(8)
        })
    }
}

private fun Studio.videoPreviewOverlay(id: String, emojiMode: Boolean) {
    val input = EditText(this).apply {
        hint = s(if (emojiMode) S.video_emoji_hint else S.video_text_hint)
        textSize = 20f
        minHeight = dp(68)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(8), dp(18), dp(6))
    }
    if (emojiMode) {
        val palette = listOf("😀", "😂", "😍", "🥰", "😎", "🤩", "😇", "🤗", "😜", "😭", "❤️", "💖",
            "🔥", "👍", "👏", "🎉", "✨", "💯", "🙏", "🌹", "🤝", "⭐", "🌙", "⚡")
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        palette.forEach { emoji ->
            val chip = TextView(this).apply {
                text = emoji
                textSize = 25f
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(8), dp(7), dp(8))
                setOnClickListener {
                    val start = input.selectionStart.coerceAtLeast(0)
                    input.text.insert(start, emoji)
                    input.setSelection((start + emoji.length).coerceAtMost(input.text.length))
                }
            }
            row.addView(chip, LinearLayout.LayoutParams(dp(48), dp(52)))
        }
        scroll.addView(row)
        column.addView(scroll, LinearLayout.LayoutParams(-1, dp(56)))
    }
    column.addView(input, LinearLayout.LayoutParams(-1, -2))
    val dialog = dialog(AlertDialog.Builder(this)
        .setTitle(if (emojiMode) S.video_add_emojis else S.video_add_text)
        .setView(column)
        .setNegativeButton(S.cancel, null)
        .setPositiveButton(S.add_text, null))
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    input.requestFocus()
    input.post { (getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
        ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT) }
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val value = input.text.toString().trim()
        if (value.isBlank()) {
            input.error = s(S.video_text_required)
            return@setOnClickListener
        }
        runCatching {
            work({
                val project = checkNotNull(repo.load(id))
                require(project.layers.size < 100)
                val layer = EditorLayer(
                    id = newId(),
                    kind = LayerKind.TEXT,
                    source = "",
                    text = value,
                    x = 0.5f,
                    y = 0.5f,
                    textSize = if (emojiMode) .19f else .10f,
                    textColor = Color.WHITE,
                    strokeColor = 0xff24122f.toInt(),
                    strokeWidth = if (emojiMode) 1.5f else 2f,
                    shadow = true,
                    bold = !emojiMode,
                    textAlignment = "CENTER"
                )
                repo.updateLayers(id, project.layers + layer)
            }) { videoStickerPreview(id) }
            dialog.dismiss()
            (getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(input.windowToken, 0)
        }.onFailure(::report)
    }
}

private fun Studio.saveVideoStickerToPack(id: String) {
    val project = repo.load(id) ?: run { msg(S.missing); return }
    val packs = PackStore.list(filesDir).filter { it.name.startsWith("v") }
    val eligible = packs.filter { it.items().size < StickerRules.MAX_STICKERS_PER_PACK }
    val selected = eligible.firstOrNull { it.name == project.pack }
    when {
        selected != null -> renderAndSaveVideoSticker(id, selected.name)
        eligible.size == 1 -> {
            repo.setPack(id, eligible.single().name)
            renderAndSaveVideoSticker(id, eligible.single().name)
        }
        eligible.size > 1 -> choose(s(S.video_choose_pack), eligible.map {
            it.displayTitle() + " · " + it.items().size + "/" + StickerRules.MAX_STICKERS_PER_PACK
        }) { index ->
            repo.setPack(id, eligible[index].name)
            renderAndSaveVideoSticker(id, eligible[index].name)
        }
        else -> {
            val title = if (packs.isEmpty()) S.video_pack_required_title else S.pack_limit
            val message = if (packs.isEmpty()) S.video_pack_required_message else S.video_pack_full_message
            dialog(AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(S.cancel, null)
                .setPositiveButton(S.video_create_pack) { _, _ ->
                    name(title = S.pack_name) { packTitle ->
                        work({
                            var stamp = System.currentTimeMillis()
                            while (filesDir.child("v" + stamp).exists()) stamp++
                            val createdPackId = "v" + stamp
                            PackStore.edit(filesDir, createdPackId, packTitle) { it.refreshTray() }
                            repo.setPack(id, createdPackId)
                            createdPackId
                        }) { createdPackId -> renderAndSaveVideoSticker(id, createdPackId) }
                    }
                })
        }
    }
}

private fun Studio.renderAndSaveVideoSticker(id: String, packId: String) {
    work({
        val project = checkNotNull(repo.load(id)).withLegacyAnimations()
        val image = exportImage(project.scene())
        require(Webp.parse(image).animated)
        val sound = renderAudio(project.layers)
        if (sound != null) {
            val checkFile = File.createTempFile("preview-sound", ".opus", cacheDir)
            try {
                checkFile.writeBytes(sound)
                validateSound(checkFile)
            } finally {
                checkFile.delete()
            }
        }
        project to VideoStickerOutput(image, sound)
    }) { (project, output) ->
        stickerAnimation?.stop()
        stopAudio()
        work({
            PackStore.edit(filesDir, packId) { stage ->
                require(stage.items().size < StickerRules.MAX_STICKERS_PER_PACK)
                var stamp = System.currentTimeMillis()
                while (stage.child(stamp.toString() + ".webp").exists()) stamp++
                val sticker = stage.child(stamp.toString() + ".webp")
                sticker.atomic { it.write(output.image) }
                output.sound?.let { bytes ->
                    val voice = sticker.sound()
                    voice.atomic { it.write(bytes) }
                }
                StickerMetadataStore.write(sticker, project.metadata.checked())
                validateSticker(sticker, true)
                stage.refreshTray()
            }
        }) { dir ->
            repo.setPack(id, packId)
            pack(dir)
        }
    }
}
