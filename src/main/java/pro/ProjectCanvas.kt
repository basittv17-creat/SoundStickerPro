package pro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.PorterDuff
import android.media.MediaMetadataRetriever
import android.view.MotionEvent
import android.view.View
import kotlin.math.min
import kotlin.math.atan2
import kotlin.math.hypot

/** Lightweight native canvas for composing project image, video-frame and text layers. */
class ProjectCanvasView(
    context: Context,
    initialLayers: List<EditorLayer>,
    private val onLayerChanged: (List<EditorLayer>) -> Unit
) : View(context) {
    private var layers = initialLayers.toList()
    private val bitmaps = mutableMapOf<String, Bitmap>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(91, 54, 210)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private var selectedId: String? = null
    private var downX = 0f
    private var downY = 0f
    private var originalX = 0f
    private var originalY = 0f
    private var changed = false
    private var transparentRender = false
    private var pinching = false
    private var pinchStartDistance = 1f
    private var pinchStartAngle = 0f
    private var pinchStartScale = 1f
    private var pinchStartRotation = 0f

    init {
        setBackgroundColor(Color.rgb(247, 245, 253))
        isFocusable = true
        contentDescription = "Sticker project canvas. Drag to move a layer; use two fingers to scale and rotate."
    }

    fun updateLayers(next: List<EditorLayer>) {
        layers = next.toList()
        bitmaps.keys.filterNot { id -> layers.any { it.id == id } }.forEach { id ->
            bitmaps.remove(id)?.recycle()
        }
        invalidate()
    }

    private fun bitmap(layer: EditorLayer): Bitmap? {
        bitmaps[layer.id]?.let { if (!it.isRecycled) return it }
        val file = java.io.File(layer.source)
        if (!file.isFile) return null
        val decoded = runCatching {
            if (layer.kind == LayerKind.VIDEO_FRAME || file.extension.equals("mp4", true) || file.extension.equals("mov", true)) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.path)
                    retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 768, 768)
                } finally {
                    retriever.release()
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid project image" }
                var sample = 1
                while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 768) sample *= 2
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeFile(file.path, options)
            }
        }.getOrNull() ?: return null
        bitmaps[layer.id] = decoded
        return decoded
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (transparentRender) canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        else canvas.drawColor(Color.rgb(247, 245, 253))
        val side = min(width, height).toFloat().coerceAtLeast(1f) * 0.92f
        val left = (width - side) / 2f
        val top = (height - side) / 2f
        val board = RectF(left, top, left + side, top + side)
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL
        if (!transparentRender) canvas.drawRoundRect(board, 18f, 18f, paint)
        canvas.save()
        canvas.clipRect(board)
        layers.filter { it.visible }.forEach { layer ->
            when (layer.kind) {
                LayerKind.IMAGE, LayerKind.STICKER, LayerKind.VIDEO_FRAME -> {
                    val image = bitmap(layer) ?: return@forEach
                    val centerX = board.left + layer.x * board.width()
                    val centerY = board.top + layer.y * board.height()
                    val scale = (side * 0.72f / maxOf(image.width, image.height)) * layer.scale
                    canvas.save()
                    canvas.rotate(layer.rotation, centerX, centerY)
                    val dst = RectF(
                        centerX - image.width * scale / 2f,
                        centerY - image.height * scale / 2f,
                        centerX + image.width * scale / 2f,
                        centerY + image.height * scale / 2f
                    )
                    canvas.drawBitmap(image, null, dst, paint)
                    if (!transparentRender && selectedId == layer.id) canvas.drawRoundRect(dst, 6f, 6f, selectedPaint)
                    canvas.restore()
                }
                LayerKind.TEXT -> {
                    val centerX = board.left + layer.x * board.width()
                    val centerY = board.top + layer.y * board.height()
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = Paint.Align.CENTER
                        textSize = (side * 0.085f * layer.scale).coerceIn(12f, 96f)
                        color = Color.WHITE
                        setShadowLayer(4f, 1f, 2f, Color.BLACK)
                        style = Paint.Style.FILL
                    }
                    canvas.save()
                    canvas.rotate(layer.rotation, centerX, centerY)
                    canvas.drawText(layer.text, centerX, centerY, textPaint)
                    if (!transparentRender && selectedId == layer.id) {
                        val bounds = RectF(centerX - side * .4f, centerY - textPaint.textSize, centerX + side * .4f, centerY + textPaint.textSize * .3f)
                        canvas.drawRoundRect(bounds, 6f, 6f, selectedPaint)
                    }
                    canvas.restore()
                }
                LayerKind.AUDIO -> Unit
            }
        }
        canvas.restore()
        if (!transparentRender) {
            paint.color = Color.rgb(91, 54, 210)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            canvas.drawRoundRect(board, 18f, 18f, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun pointerDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 1f
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        return hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
    }

    private fun pointerAngle(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        return Math.toDegrees(atan2((event.getY(1)-event.getY(0)).toDouble(), (event.getX(1)-event.getX(0)).toDouble())).toFloat()
    }

    private fun angleDelta(current: Float, initial: Float): Float {
        var delta=current-initial
        if(delta>180f)delta-=360f
        if(delta < -180f)delta+=360f
        return delta
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val side = min(width, height).toFloat() * 0.92f
        val left = (width - side) / 2f
        val top = (height - side) / 2f
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX=event.x;downY=event.y
                val hit=layers.asReversed().firstOrNull { layer ->
                    if(!layer.visible||layer.locked||layer.kind==LayerKind.AUDIO)return@firstOrNull false
                    val cx=left+layer.x*side;val cy=top+layer.y*side
                    val radius=side*(if(layer.kind==LayerKind.TEXT).22f else .38f*layer.scale.coerceIn(.2f,2f))
                    kotlin.math.abs(event.x-cx)<=radius&&kotlin.math.abs(event.y-cy)<=radius
                }
                selectedId=hit?.id;originalX=hit?.x?:0f;originalY=hit?.y?:0f
                changed=false;pinching=false;invalidate()
                return hit!=null
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val selected=layers.firstOrNull{it.id==selectedId}?:return false
                if(event.pointerCount>=2&&!selected.locked){
                    pinching=true;pinchStartDistance=pointerDistance(event);pinchStartAngle=pointerAngle(event)
                    pinchStartScale=selected.scale;pinchStartRotation=selected.rotation
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val id=selectedId?:return false
                val selected=layers.firstOrNull{it.id==id}?:return false
                if(pinching&&event.pointerCount>=2){
                    val changedLayer=LayerTransforms.pinch(selected.copy(scale=pinchStartScale,rotation=pinchStartRotation),pointerDistance(event)/pinchStartDistance,angleDelta(pointerAngle(event),pinchStartAngle))
                    layers=layers.map{if(it.id==id)changedLayer else it}
                }else{
                    val moved=LayerTransforms.move(selected,originalX+(event.x-downX)/side,originalY+(event.y-downY)/side)
                    layers=layers.map{if(it.id==id)moved else it}
                }
                changed=true;invalidate();return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if(pinching&&event.pointerCount>=2){
                    val remain=if(event.actionIndex==0)1 else 0
                    downX=event.getX(remain);downY=event.getY(remain)
                    val selected=layers.firstOrNull{it.id==selectedId}
                    originalX=selected?.x?:originalX;originalY=selected?.y?:originalY
                    pinching=false;return true
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                if(changed)onLayerChanged(layers)
                pinching=false;performClick();return selectedId!=null
            }
        }
        return selectedId!=null
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    fun renderToBitmap(size: Int = 512, transparent: Boolean = true): Bitmap {
        require(size in 128..2048)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        transparentRender = transparent
        try {
            if (width > 0 && height > 0) {
                canvas.scale(size.toFloat() / width, size.toFloat() / height)
                draw(canvas)
            } else if (!transparent) {
                canvas.drawColor(Color.WHITE)
            }
        } finally {
            transparentRender = false
            invalidate()
        }
        return output
    }

    override fun onDetachedFromWindow() {
        bitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        bitmaps.clear()
        super.onDetachedFromWindow()
    }
}
