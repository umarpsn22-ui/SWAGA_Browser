package app.swaga.browser.ai.motion

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.text.TextPaint

/** Layout metrics the engine needs. Implemented on top of Compose's TextLayoutResult. */
internal interface TextGeometry {
    val lineCount: Int
    fun lineForOffset(offset: Int): Int
    fun lineTop(line: Int): Float
    fun lineBottom(line: Int): Float
    fun lineBaseline(line: Int): Float
    fun lineLeft(line: Int): Float
    fun lineRight(line: Int): Float
    fun primaryHorizontal(offset: Int): Float
    fun isRtlAt(offset: Int): Boolean
    fun paragraphRtl(line: Int): Boolean
}

/** The text paint of the field (size/colour/typeface of the input style) plus the pixel density. */
internal class MotionPaints(val density: Float) {
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    fun update(sizePx: Float, argb: Int) {
        text.textSize = sizePx
        text.color = argb
    }
}

internal class Glyph(var start: Int, var end: Int, val text: String, val emoji: Boolean, val time: Long) {
    var left = 0f
    var right = 0f
    var top = 0f
    var bottom = 0f
    var baseline = 0f
}

/** A removed character that is still visible while it plays its exit animation (original: Ghost). */
internal class Ghost(
    val offset: Int,
    val text: String,
    val x: Float,
    val baseline: Float,
    val width: Float,
    val top: Float,
    val bottom: Float,
    val emoji: Boolean,
) {
    var delay = 0L
    var wipe = 0L
    var still = false
    var time = 0L
}

/** Entering glyphs (original: Glyphs). Drawing of the sharp glyph is delegated to the host. */
internal class Glyphs {
    private val items = ArrayList<Glyph>()
    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun clear() = items.clear()
    val isEmpty: Boolean get() = items.isEmpty()
    val rects: List<Glyph> get() = items

    fun add(text: String, clusters: Clusters, from: Int, to: Int, time: Long) {
        var i = from
        while (i < to && items.size < LIMIT) {
            val next = clusters.next(i, to)
            if (!Clusters.blank(text, i, next)) {
                items.add(Glyph(i, next, text.substring(i, next), Clusters.emoji(text, i, next), time))
            }
            i = next
        }
    }

    fun shift(index: Int, removed: Int, inserted: Int) {
        val oldEnd = index + removed
        val delta = inserted - removed
        for (i in items.indices.reversed()) {
            val g = items[i]
            if (g.end > index) {
                if (g.start >= oldEnd) {
                    g.start += delta
                    g.end += delta
                } else {
                    items.removeAt(i)
                }
            }
        }
    }

    /** Updates the rectangles of all glyphs; returns true while at least one is still animating. */
    fun measure(geometry: TextGeometry?, paints: MotionPaints, text: CharSequence, config: MotionConfig, now: Long): Boolean {
        if (items.isEmpty()) return false
        if (geometry == null) {
            items.clear()
            return false
        }
        val length = text.length
        for (i in items.indices.reversed()) {
            val g = items[i]
            if (now - g.time >= config.duration || g.end > length) {
                items.removeAt(i)
                continue
            }
            val line = geometry.lineForOffset(g.start)
            val x1 = geometry.primaryHorizontal(g.start)
            var x2 = if (geometry.lineForOffset(g.end) == line) geometry.primaryHorizontal(g.end) else x1
            if (x1 == x2) {
                val w = paints.text.measureText(text, g.start, g.end)
                x2 = if (geometry.isRtlAt(g.start)) x1 - w else x1 + w
            }
            g.left = minOf(x1, x2)
            g.right = maxOf(x1, x2)
            g.top = geometry.lineTop(line)
            g.bottom = geometry.lineBottom(line)
            g.baseline = geometry.lineBaseline(line)
        }
        return items.isNotEmpty()
    }

    /**
     * Draws the animated glyphs. [drawSharp] must draw the whole text layout with the given alpha (0..255)
     * on the already clipped and transformed canvas.
     */
    fun draw(canvas: Canvas, paints: MotionPaints, config: MotionConfig, now: Long, drawSharp: (Int) -> Unit): Boolean {
        if (items.isEmpty()) return false
        val base = paints.text
        val baseAlpha = base.alpha
        val density = paints.density
        val slide = if (config.slide) Motion.SLIDE_DP * density else 0f
        val blur = if (config.blur) density * Motion.BLUR_DP else 0f
        val lift = base.textSize / 3f
        if (blur > 0f) blurPaint.set(base)
        try {
            for (g in items) {
                val p = Motion.clamp((now - g.time).toFloat() / config.duration)
                val save = canvas.save()
                if (!g.emoji) {
                    val eased = Easing.apply(config.easing, p)
                    val c = Motion.clamp(eased)
                    canvas.translate(0f, -slide * (1f - eased))
                    Motion.transform(canvas, config, (g.left + g.right) / 2f, g.baseline - lift, eased)
                    if (blur > 0f && c < 1f) {
                        val inverse = 1f - c
                        val alpha = (baseAlpha * inverse).toInt()
                        if (alpha > 4) {
                            blurPaint.alpha = alpha
                            blurPaint.maskFilter = Motion.blur(inverse * blur)
                            canvas.drawText(g.text, g.left, g.baseline, blurPaint)
                        }
                    }
                    val sharpAlpha = (Motion.sharp(c) * baseAlpha).toInt()
                    if (sharpAlpha > 0) {
                        canvas.clipRect(g.left, g.top, g.right, g.bottom)
                        drawSharp(sharpAlpha)
                    }
                } else {
                    Motion.pop(canvas, config, (g.left + g.right) / 2f, (g.top + g.bottom) / 2f, Easing.pop(config.easing, p), p)
                    val alpha = (Motion.clamp(p * 3f) * baseAlpha).toInt()
                    canvas.clipRect(g.left, g.top, g.right, g.bottom)
                    drawSharp(alpha)
                }
                canvas.restoreToCount(save)
            }
        } finally {
            blurPaint.maskFilter = null
        }
        return true
    }

    companion object {
        const val LIMIT = 160
    }
}

/** Exit animation of deleted characters (original: Ghosts). */
internal class Ghosts {
    private val items = ArrayList<Ghost>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private var gradient: LinearGradient? = null
    private var shade = 0

    fun add(ghost: Ghost, still: Boolean, time: Long) {
        if (items.size < LIMIT) {
            ghost.time = time + ghost.delay
            ghost.still = still
            items.add(ghost)
        }
    }

    fun clear() = items.clear()

    fun draw(canvas: Canvas, paints: MotionPaints, config: MotionConfig, now: Long): Boolean {
        if (items.isEmpty()) return false
        val base = paints.text
        paint.set(base)
        val alpha = base.alpha
        val density = paints.density
        val slide = if (config.slide) Motion.SLIDE_DP * density else 0f
        val blur = if (config.blur) density * Motion.BLUR_DP else 0f
        val lift = base.textSize / 3f
        val soft = base.textSize * SOFT
        for (index in items.indices.reversed()) {
            val ghost = items[index]
            if (ghost.wipe > 0) {
                val t = (now - ghost.time).toFloat() / ghost.wipe.toFloat()
                if (t >= 1f) {
                    items.removeAt(index)
                } else {
                    val save = canvas.save()
                    erode(canvas, ghost, base.color, alpha, maxOf(0f, t), soft)
                    canvas.restoreToCount(save)
                }
            } else {
                val t = (now - ghost.time).toFloat() / config.duration
                if (t >= 1f) {
                    items.removeAt(index)
                } else {
                    val progress = maxOf(0f, t)
                    val save = canvas.save()
                    if (ghost.emoji) emoji(canvas, config, ghost, alpha, progress)
                    else text(canvas, config, ghost, alpha, if (ghost.still) 0f else slide, blur, lift, progress)
                    canvas.restoreToCount(save)
                }
            }
        }
        return items.isNotEmpty()
    }

    private fun text(canvas: Canvas, config: MotionConfig, ghost: Ghost, alpha: Int, slide: Float, blur: Float, lift: Float, progress: Float) {
        var remaining = 1f - progress
        val eased = Easing.apply(config.easing, remaining)
        val c = Motion.clamp(eased)
        canvas.translate(0f, -slide * (1f - eased))
        if (!ghost.still) Motion.transform(canvas, config, ghost.x + ghost.width / 2f, ghost.baseline - lift, eased)
        val inverse = 1f - c
        val radius = blur * inverse
        if (radius >= 0.5f) {
            val a = (minOf(1f, inverse * 2f) * remaining * alpha).toInt()
            if (a > 4) {
                paint.alpha = a
                paint.maskFilter = Motion.blur(radius)
                canvas.drawText(ghost.text, ghost.x, ghost.baseline, paint)
                paint.maskFilter = null
            }
            remaining *= c
        }
        val a = (remaining * alpha).toInt()
        if (a > 0) {
            paint.alpha = a
            canvas.drawText(ghost.text, ghost.x, ghost.baseline, paint)
        }
    }

    private fun erode(canvas: Canvas, ghost: Ghost, color: Int, alpha: Int, t: Float, soft: Float) {
        val width2 = 2f * soft
        val left = (ghost.x - soft) + (ghost.width + width2) * t
        val right = ghost.x + ghost.width + soft
        paint.alpha = alpha
        if (ghost.emoji) {
            canvas.clipRect(left, ghost.top, right, ghost.bottom)
            canvas.drawText(ghost.text, ghost.x, ghost.baseline, paint)
            return
        }
        val opaque = color or (0xFF shl 24)
        var shader = gradient
        if (shader == null || shade != opaque) {
            shader = LinearGradient(0f, 0f, 1f, 0f, opaque and 0xFFFFFF, opaque, Shader.TileMode.CLAMP)
            gradient = shader
            shade = opaque
        }
        matrix.setScale(width2, 1f)
        val start = left - soft
        matrix.postTranslate(start, 0f)
        shader.setLocalMatrix(matrix)
        canvas.clipRect(start, ghost.top, right, ghost.bottom)
        paint.shader = shader
        canvas.drawText(ghost.text, ghost.x, ghost.baseline, paint)
        paint.shader = null
    }

    private fun emoji(canvas: Canvas, config: MotionConfig, ghost: Ghost, alpha: Int, progress: Float) {
        val remaining = 1f - progress
        val a = (Motion.clamp(remaining * 2f) * alpha).toInt()
        if (a <= 0) return
        if (!ghost.still) {
            Motion.pop(canvas, config, ghost.x + ghost.width / 2f, (ghost.top + ghost.bottom) / 2f, Easing.pop(config.easing, remaining), remaining)
        }
        paint.alpha = a
        canvas.drawText(ghost.text, ghost.x, ghost.baseline, paint)
    }

    companion object {
        const val LIMIT = 160
        private const val SOFT = 0.22f
    }
}
