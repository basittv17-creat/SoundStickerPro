package pro

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import com.soundsticker.studio.R
import kotlin.math.*

/** Draw in sticker coordinates in both the interactive editor and the worker. */
object LayerPainter {
    private fun textPaint(l: EditorLayer) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(l.fontFamily, when {
            l.bold && l.italic -> Typeface.BOLD_ITALIC
            l.bold -> Typeface.BOLD
            l.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        })
        textAlign = Paint.Align.valueOf(l.textAlignment)
        color = l.textColor
        textSize = l.textSize*512
        if (l.shadow) setShadowLayer(4f,1f,2f,Color.BLACK)
    }

    fun bounds(l: EditorLayer, b: Bitmap?): RectF {
        if (l.kind == LayerKind.TEXT) {
            val p = textPaint(l)
            val lines = l.text.lines()
            val width = lines.maxOf { p.measureText(it) }.coerceAtLeast(32f)
            val left = when (Alignment.valueOf(l.textAlignment)) {
                Alignment.CENTER -> -width/2
                Alignment.LEFT -> 0f
                Alignment.RIGHT -> -width
            }
            return RectF(left,p.ascent(),left+width,p.descent()+p.fontSpacing*(lines.size-1))
        }
        if (b == null) return RectF()
        val sourceWidth=b.width*(l.cropRight-l.cropLeft)
        val sourceHeight=b.height*(l.cropBottom-l.cropTop)
        val ratio = when (l.fit) {
            Fit.FIT -> 512f/max(sourceWidth,sourceHeight)
            Fit.CROP -> 512f/min(sourceWidth,sourceHeight)
            Fit.LEGACY -> 512f*.72f/max(sourceWidth,sourceHeight)
        }
        val w=sourceWidth*ratio/2
        val h=sourceHeight*ratio/2
        return RectF(-w,-h,w,h)
    }

    fun draw(c: Canvas, layers: List<EditorLayer>, selected: String?, image: (EditorLayer) -> Bitmap?) {
        layers.firstOrNull { it.kind == LayerKind.BACKGROUND && it.visible }?.let { c.drawColor(it.textColor) }
        for (l in layers.filter { it.visible && it.visual }) {
            val b = if (l.kind == LayerKind.TEXT) null else image(l) ?: continue
            val box = bounds(l,b)
            c.save()
            c.translate(l.x*512,l.y*512)
            c.rotate(l.rotation)
            c.scale(l.scale,l.scale)
            if (b != null) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val matrix = ColorMatrix().apply { setSaturation(l.saturation/100f) }
                val offset = l.brightness*2.55f
                for (i in listOf(4,9,14)) matrix.array[i] += offset
                p.colorFilter = ColorMatrixColorFilter(matrix)
                val src=Rect(
                    (l.cropLeft*b.width).toInt().coerceIn(0,b.width-1),
                    (l.cropTop*b.height).toInt().coerceIn(0,b.height-1),
                    (l.cropRight*b.width).toInt().coerceIn(1,b.width),
                    (l.cropBottom*b.height).toInt().coerceIn(1,b.height)
                )
                c.drawBitmap(b,src,box,p)
            } else {
                val p = textPaint(l)
                l.text.lines().forEachIndexed { i, line ->
                    if (l.strokeWidth > 0) {
                        val stroke = Paint(p).apply {
                            color = l.strokeColor
                            strokeWidth = l.strokeWidth.toFloat()
                            strokeJoin = Paint.Join.ROUND
                            style = Paint.Style.STROKE
                        }
                        c.drawText(line,0f,i*p.fontSpacing,stroke)
                    }
                    c.drawText(line,0f,i*p.fontSpacing,p)
                }
            }
            if (selected == l.id) {
                val p = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 5f/l.scale; color = Color.WHITE }
                c.drawRect(box,p)
                p.color = Color.rgb(86,38,217)
                p.strokeWidth = 3f/l.scale
                c.drawRect(box,p)
                p.style = Paint.Style.FILL
                c.drawCircle(0f,0f,5f/l.scale,p)
            }
            c.restore()
        }
    }
}

class ProjectCanvasView(
    context: Context,
    initialLayers: List<EditorLayer>,
    private val bitmaps: Map<String, Bitmap>,
    var selectedId: String?,
    private val onSelect: (EditorLayer) -> Unit,
    private val onLayerChanged: (List<EditorLayer>) -> Unit
) : View(context) {
    constructor(context: Context) : this(context, emptyList(), emptyMap(), null, {}, {})

    private var layers = initialLayers
    private var before = layers
    private var lastX = 0f
    private var lastY = 0f
    private var distance = 0f
    private var angle = 0f
    private val side get() = min(width,height).toFloat().coerceAtLeast(1f)
    private val leftEdge get() = (width-side)/2
    private val topEdge get() = (height-side)/2
    private val grid = Paint()

    init {
        isFocusable = true
        contentDescription = context.getString(R.string.canvas)
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.translate(leftEdge,topEdge)
        canvas.scale(side/512,side/512)
        canvas.clipRect(0,0,512,512)
        for (x in 0..15) for (y in 0..15) {
            grid.color = if ((x+y)%2 == 0) Color.WHITE else Color.rgb(223,221,234)
            canvas.drawRect(x*32f,y*32f,x*32f+32,y*32f+32,grid)
        }
        LayerPainter.draw(canvas,layers,selectedId) { bitmaps[it.id] }
        canvas.restore()
    }

    private fun hit(layer: EditorLayer, event: MotionEvent): Boolean {
        if (!layer.visible || layer.locked || !layer.visual) return false
        val x = ((event.x-leftEdge)/side-layer.x)*512/layer.scale
        val y = ((event.y-topEdge)/side-layer.y)*512/layer.scale
        val a = Math.toRadians(-layer.rotation.toDouble()).toFloat()
        val localX = x*cos(a)-y*sin(a)
        val localY = x*sin(a)+y*cos(a)
        val bitmap = bitmaps[layer.id]
        val box = LayerPainter.bounds(layer,bitmap)
        if (!box.contains(localX,localY)) return false
        if (bitmap == null || !bitmap.hasAlpha() || bitmap.config == Bitmap.Config.HARDWARE) return true
        val px=(layer.cropLeft*bitmap.width+(localX-box.left)*bitmap.width*(layer.cropRight-layer.cropLeft)/box.width()).toInt().coerceIn(0,bitmap.width-1)
        val py=(layer.cropTop*bitmap.height+(localY-box.top)*bitmap.height*(layer.cropBottom-layer.cropTop)/box.height()).toInt().coerceIn(0,bitmap.height-1)
        return Color.alpha(bitmap.getPixel(px,py)) != 0
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        // Ignore touches outside the actual sticker on initial selection.
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            (event.x < leftEdge || event.x > leftEdge + side ||
                event.y < topEdge || event.y > topEdge + side)) return false
        val two = event.pointerCount >= 2 && event.actionMasked != MotionEvent.ACTION_POINTER_UP
        val dx = if (two) event.getX(1)-event.x else 0f
        val dy = if (two) event.getY(1)-event.y else 0f
        val x = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == 0)
            event.getX(1) else event.x + dx/2
        val y = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == 0)
            event.getY(1) else event.y + dy/2
        val span = hypot(dx,dy)
        val degrees = Math.toDegrees(atan2(dy,dx).toDouble()).toFloat()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = layers.asReversed().firstOrNull { hit(it,event) } ?: return false
                before = layers
                selectedId = hit.id
                onSelect(hit)
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> layers = layers.map { l ->
                if (l.id != selectedId || l.locked) l else {
                    val pinch = two && distance > 4f && span > 4f
                    l.copy(x = (l.x+(x-lastX)/side).coerceIn(-.5f,1.5f),
                        y = (l.y+(y-lastY)/side).coerceIn(-.5f,1.5f),
                        scale = if (pinch) (l.scale*span/distance).coerceIn(.05f,10f) else l.scale,
                        rotation = if (pinch) (l.rotation + ((degrees-angle+540f)%360f-180f))%360f else l.rotation)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                layers = before
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (layers != before) onLayerChanged(layers)
                performClick()
            }
        }
        lastX = x; lastY = y; distance = span; angle = degrees
        invalidate()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        bitmaps.values.distinct().forEach { if (!it.isRecycled) it.recycle() }
        super.onDetachedFromWindow()
    }
}
