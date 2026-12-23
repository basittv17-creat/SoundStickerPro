package pro

data class CropBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite())
        require(left in 0f..0.95f && top in 0f..0.95f)
        require(right in 0.05f..1f && bottom in 0.05f..1f)
        require(right - left >= 0.05f && bottom - top >= 0.05f)
    }
}

object VideoEditRules {
    fun cropForAspect(width: Int, height: Int, aspect: Float): CropBounds {
        require(width > 0 && height > 0 && aspect.isFinite() && aspect in 0.1f..10f)
        val sourceAspect = width.toFloat() / height
        val cropWidth: Float
        val cropHeight: Float
        if (sourceAspect > aspect) {
            cropWidth = (aspect / sourceAspect).coerceIn(0.05f, 1f)
            cropHeight = 1f
        } else {
            cropWidth = 1f
            cropHeight = (sourceAspect / aspect).coerceIn(0.05f, 1f)
        }
        val left = (1f - cropWidth) / 2f
        val top = (1f - cropHeight) / 2f
        return CropBounds(left, top, left + cropWidth, top + cropHeight)
    }

    fun trimStart(durationMs: Int, clipLengthMs: Int, requestedStartMs: Int): Int {
        require(durationMs >= 100)
        val length = clipLengthMs.coerceIn(100, minOf(StickerRules.MAX_CLIP_MS, durationMs))
        return requestedStartMs.coerceIn(0, durationMs - length)
    }

    fun trimLength(durationMs: Int, startMs: Int, requestedLengthMs: Int): Int {
        require(durationMs >= 100 && startMs in 0 until durationMs)
        val maximum = minOf(StickerRules.MAX_CLIP_MS, durationMs - startMs)
        require(maximum >= 100)
        return requestedLengthMs.coerceIn(100, maximum)
    }

    fun timelineTimeAt(x: Float, width: Float, durationMs: Int): Int {
        require(x.isFinite() && width.isFinite() && width > 0f && durationMs >= 100)
        return ((x / width).coerceIn(0f, 1f) * durationMs).toInt().coerceIn(0, durationMs)
    }

    fun moveTrimWindow(durationMs: Int, startMs: Int, lengthMs: Int, deltaMs: Int): Int =
        trimStart(durationMs, lengthMs, (startMs.toLong() + deltaMs).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())

    fun moveCrop(crop: CropBounds, dx: Float, dy: Float): CropBounds {
        val width = crop.right - crop.left
        val height = crop.bottom - crop.top
        val left = (crop.left + dx).coerceIn(0f, 1f - width)
        val top = (crop.top + dy).coerceIn(0f, 1f - height)
        return CropBounds(left, top, left + width, top + height)
    }

    fun resizeCrop(crop: CropBounds, left: Float, top: Float, right: Float, bottom: Float): CropBounds {
        val safeLeft = left.coerceIn(0f, 0.95f)
        val safeTop = top.coerceIn(0f, 0.95f)
        val safeRight = right.coerceIn(safeLeft + 0.05f, 1f)
        val safeBottom = bottom.coerceIn(safeTop + 0.05f, 1f)
        return CropBounds(safeLeft, safeTop, safeRight, safeBottom)
    }
}
