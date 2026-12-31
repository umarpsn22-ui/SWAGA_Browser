package app.swaga.browser.ai.motion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Animated caret (original: Caret). Returns from [draw] when the next frame is needed: 0 = next frame, -1 = idle, >0 = ms. */
internal class Caret {
    private var anchor = 0L
    private var boost = 0f
    private var diveTime = 0L
    private var focused = false
    private var frame = 0L
    private var head = 0
    private var jumpTime = 0L
    private var motion = 0f
    private var pulseTime = 0L
    private var size = 0
    private var stretchTime = 0L
    private var y = 0f
    private var cell = Float.NaN
    private var x = Float.NaN
    private var offset = -1
    private var jumpOffset = -1
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val echo = RectF()
    private val hsv = FloatArray(3)
    private val marks = FloatArray(TRAIL * 5)
    private val times = LongArray(TRAIL)
    private val colors = IntArray(TRAIL)

    fun reset() {
        x = Float.NaN
        motion = 0f
        frame = 0L
        offset = -1
        jumpOffset = -1
        jumpTime = 0L
        diveTime = 0L
        pulseTime = 0L
        stretchTime = 0L
        boost = 0f
        focused = false
        size = 0
        cell = Float.NaN
    }

    fun typed(text: CharSequence, from: Int, to: Int, now: Long) {
        var space = false
        var newline = false
        var i = from
        while (i < to) {
            if (space && newline) return
            val c = text[i]
            if (c == ' ' && !space) {
                jumpOffset = i
                jumpTime = now
                space = true
            } else if (c == '\n' && !newline) {
                diveTime = now
                newline = true
            }
            i++
        }
    }

    fun erased(now: Long) {
        pulseTime = now
    }

    fun wake(now: Long) {
        anchor = now
    }

    fun draw(
        canvas: Canvas,
        g: TextGeometry,
        paints: MotionPaints,
        text: CharSequence,
        selStart: Int,
        selEnd: Int,
        config: MotionConfig,
        tintColor: Int,
        active: Boolean,
        windowFocused: Boolean,
        now: Long,
    ): Long {
        if (!active) {
            if (focused) reset()
            return IDLE
        }
        if (!focused) {
            focused = true
            anchor = now
        }
        if (selStart < 0 || selStart != selEnd) return IDLE
        val at = minOf(selStart, text.length)
        if (at != offset) {
            val distance = Math.abs(at - offset)
            if (offset >= 0 && distance > 2) {
                boost = minOf(1f, distance / 18f)
                stretchTime = now
            }
            offset = at
            anchor = now
        }
        val line = g.lineForOffset(at)
        val px = g.primaryHorizontal(at)
        val lineTop = g.lineTop(line)
        val lineBottom = g.lineBottom(line)
        val cy = (lineTop + lineBottom) / 2f
        val lineH = maxOf(1f, lineBottom - lineTop)
        val dt = if (frame == 0L) 16f else minOf(50f, (now - frame).toFloat())
        frame = now
        val k = minOf(1f, (config.caretSpeed / 100f * dt) / 16f)
        if (x.isNaN()) {
            x = px
            y = cy
        } else {
            x += (px - x) * k
            y += (cy - y) * k
        }
        val dx = px - x
        val dy = cy - y
        val hyp = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        motion += (hyp - motion) * minOf(1f, (dt * 0.32f) / 16f)
        val density = paints.density
        val block = config.shape == SHAPE_BLOCK || config.shape == SHAPE_UNDERLINE
        val thickness = thickness(config.shape) * density
        val stretchMax = density * STRETCH_DP
        val dir = if (at >= text.length || !g.isRtlAt(at)) 1 else -1
        if (block) {
            var m = measure(paints, g, text, at, line)
            if (!cell.isNaN()) m = (m - cell) * k + cell
            cell = m
        }
        var cx = x
        val hop = config.liquid && config.shape == SHAPE_UNDERLINE && jumpTime != 0L &&
            jumpOffset >= 0 && jumpOffset <= text.length && g.lineForOffset(jumpOffset) == line
        var jump = 0f
        var dive = 0f
        var pulse = 0f
        var stretch = 0f
        var cyw = y
        if (config.liquid) {
            jump = if (hop || jumpOffset < 0 || jumpOffset > text.length) 0f else wave(jumpTime, JUMP_MS, now)
            dive = wave(diveTime, DIVE_MS, now)
            pulse = wave(pulseTime, PULSE_MS, now)
            stretch = wave(stretchTime, STRETCH_MS, now) * boost
            var yy = y
            if (jump > 0f) {
                val jl = g.lineForOffset(jumpOffset)
                val lb = g.lineBottom(jl)
                cx += (g.primaryHorizontal(jumpOffset) - cx) * jump
                yy = y + ((lb - (lb - g.lineTop(jl)) * 0.08f) - y) * jump
            }
            cyw = yy + lineH * 0.28f * dive
        }
        val squeeze = if (config.liquid) minOf(1f, motion / maxOf(thickness, stretchMax)) else 0f
        val tail = if (config.liquid) {
            minOf(stretchMax * (stretch * 0.7f + 1f), motion * (stretch * 0.28f + 0.46f) + (1.4f * jump + 1.8f * stretch) * thickness)
        } else 0f
        var width = (if (block) cell else thickness) *
            maxOf(0.55f, 0.22f * squeeze + 1f + 0.28f * jump + dive * 0.1f + stretch * 0.14f - 0.34f * pulse)
        val center = if (block) dir * width / 2f + cx else cx
        val sign = if (Math.abs(dx) > 0.1f) Math.signum(dx) else if (px >= cx) 1f else -1f
        val half = width / 2f
        var left = (center - half) - (if (sign < 0f) tail else 0f)
        var right = half + center + (if (sign < 0f) 0f else tail)
        val inset = (squeeze * 0.18f + 0.08f + 0.1f * jump + dive * 0.08f + 0.14f * pulse) * lineH
        val sag = (cyw - cy) * 0.12f
        var top: Float
        var bottom: Float
        var radius: Float
        if (config.shape == SHAPE_UNDERLINE) {
            radius = density * LINE_DP
            bottom = (lineBottom - lineH * 0.08f) + sag
            top = bottom - radius
        } else {
            top = lineTop + inset + sag
            val b = (lineBottom - inset) + sag
            if (block) width = minOf(width, b - top) * 0.18f
            bottom = b
            radius = width
        }
        if (hop) {
            val t = Motion.clamp((now - jumpTime).toFloat() / HOP_MS)
            val reach = minOf(Math.abs(px - g.primaryHorizontal(jumpOffset)), cell * WIDTH_DP)
            val lead = cell * 0.7f
            val a: Float
            val b: Float
            if (t < 0.3f) {
                a = -reach + lead * Easing.smooth(t / 0.3f)
                b = cell - reach
            } else {
                val spring = Easing.spring((t - 0.3f) / 0.7f)
                a = (lead - reach) * (1f - spring)
                b = (cell - reach) + reach * spring
            }
            val base = density * LINE_DP
            val thick = maxOf(0.7f, minOf(1.9f, Math.sqrt((cell / maxOf(1f, b - a)).toDouble()).toFloat())) * base
            val d = dir.toFloat()
            val p1 = a * d + px
            val p2 = px + d * b
            left = minOf(p1, p2)
            right = maxOf(p1, p2)
            bottom = (lineBottom - lineH * 0.08f) + (thick - base) / 2f
            radius = thick / 2f
            top = bottom - thick
        } else if (jump > 0f) {
            val bulb = maxOf(thickness * 2.7f, 0.36f * lineH)
            val r = bulb / 2f
            left += ((center - r) - left) * jump
            right += ((center + r) - right) * jump
            top += ((cyw - bulb) - top) * jump
            bottom += (cyw - bottom) * jump
            radius += (r - radius) * jump
        }
        rect.set(left, top, right, bottom)
        val color = if (config.tint == TINT_RAINBOW) rainbow(tintColor, now, hsv) else tintColor
        val blockAlpha = if (config.shape == SHAPE_BLOCK) BLOCK_ALPHA else 1f
        val moving = hop || hyp > 0.5f || motion > 0.35f || jump > 0.001f || dive > 0.001f || pulse > 0.001f || stretch > 0.001f
        val blinking = config.blink && windowFocused
        val visible = if (!blinking || moving) hold(now) else blink(now)
        var echoing = false
        if (config.trail) {
            echoing = echoes(canvas, blockAlpha, now)
        } else {
            size = 0
        }
        if (visible > 0.004f) {
            paint.color = color
            paint.alpha = Math.round(visible * blockAlpha * Color.alpha(color))
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
        if (config.trail && moving) {
            remember(color, radius, now)
            echoing = true
        }
        expire(now, if (hop) HOP_MS else JUMP_MS)
        val animating = Math.abs(dx) > 0.5f || Math.abs(dy) > 0.5f || motion > 0.2f || echoing ||
            jumpTime != 0L || diveTime != 0L || pulseTime != 0L || stretchTime != 0L
        if (animating) return NEXT_FRAME
        val fade = if (blinking) untilFade(now) else IDLE
        return if (config.tint == TINT_RAINBOW) {
            if (fade == IDLE) HUE_STEP else minOf(fade, HUE_STEP)
        } else fade
    }

    private fun measure(paints: MotionPaints, g: TextGeometry, text: CharSequence, at: Int, line: Int): Float {
        val o = paints.text.measureText("o")
        if (at >= text.length || text[at] == '\n') return o
        val end = minOf(text.length, at + Character.charCount(Character.codePointAt(text, at)))
        val w = if (g.lineForOffset(end) == line) Math.abs(g.primaryHorizontal(end) - g.primaryHorizontal(at))
        else paints.text.measureText(text, at, end)
        return if (w > 0f) maxOf(o * 0.5f, w) else o
    }

    private fun remember(color: Int, radius: Float, now: Long) {
        val last = (head + TRAIL - 1) % TRAIL
        if (size <= 0 || now - times[last] >= 12) {
            val i = head * 5
            marks[i] = rect.left
            marks[i + 1] = rect.top
            marks[i + 2] = rect.right
            marks[i + 3] = rect.bottom
            marks[i + 4] = radius
            times[head] = now
            colors[head] = color
            head = (head + 1) % TRAIL
            size = minOf(TRAIL, size + 1)
        }
    }

    private fun echoes(canvas: Canvas, blockAlpha: Float, now: Long): Boolean {
        var any = false
        var i = 0
        while (i < size) {
            val slot = (head + TRAIL - 1 - i) % TRAIL
            val age = now - times[slot]
            if (age >= TRAIL_MS) {
                size = i
                break
            }
            val t = 1f - age.toFloat() / 220f
            val color = colors[slot]
            val a = Math.round(t * t * TRAIL_ALPHA * blockAlpha * Color.alpha(color))
            if (a > 0) {
                val m = slot * 5
                val shrink = 1f - (1f - t) * 0.35f
                val l = marks[m]
                val r = marks[m + 2]
                val cx = (l + r) / 2f
                val tp = marks[m + 1]
                val bt = marks[m + 3]
                val cy = (tp + bt) / 2f
                val hw = (r - l) / 2f * shrink
                val hh = (bt - tp) / 2f * shrink
                val rad = marks[m + 4] * shrink
                echo.set(cx - hw, cy - hh, cx + hw, cy + hh)
                paint.color = color
                paint.alpha = a
                canvas.drawRoundRect(echo, rad, rad, paint)
            }
            i++
            any = true
        }
        return any
    }

    private fun hold(now: Long): Float {
        anchor = now
        return 1f
    }

    private fun blink(now: Long): Float {
        if (now < anchor) return hold(now)
        val phase = (now - anchor) % 1000L
        return when {
            phase < 300 -> 1f
            phase < 500 -> 1f - Easing.smooth((phase - 300).toFloat() / 200f)
            phase < 800 -> 0f
            else -> Easing.smooth(((phase - 500) - 300).toFloat() / 200f)
        }
    }

    private fun untilFade(now: Long): Long {
        val phase = maxOf(0L, now - anchor) % 500L
        return if (phase < 300) 300 - phase else NEXT_FRAME
    }

    private fun expire(now: Long, jumpSpan: Long) {
        if (jumpTime != 0L && now - jumpTime >= jumpSpan) {
            jumpTime = 0L
            jumpOffset = -1
        }
        if (diveTime != 0L && now - diveTime >= DIVE_MS) diveTime = 0L
        if (pulseTime != 0L && now - pulseTime >= PULSE_MS) pulseTime = 0L
        if (stretchTime != 0L && now - stretchTime >= STRETCH_MS) {
            stretchTime = 0L
            boost = 0f
        }
    }

    companion object {
        const val IDLE = -1L
        const val NEXT_FRAME = 0L
        const val HUE_STEP = 50L
        private const val BLOCK_ALPHA = 0.38f
        private const val BOLD_DP = 5f
        private const val DIVE_MS = 340L
        private const val HOP_MS = 480L
        private const val JUMP_MS = 260L
        private const val LINE_DP = 2.5f
        private const val PULSE_MS = 190L
        private const val RAINBOW_MS = 4000L
        private const val STRETCH_DP = 15f
        private const val STRETCH_MS = 420L
        private const val THIN_DP = 1.5f
        private const val TRAIL = 14
        private const val TRAIL_ALPHA = 0.45f
        private const val TRAIL_MS = 220L
        private const val WIDTH_DP = 3f

        private fun thickness(shape: Int) = when (shape) {
            SHAPE_THIN -> THIN_DP
            SHAPE_BOLD -> BOLD_DP
            else -> WIDTH_DP
        }

        fun rainbow(color: Int, now: Long, hsv: FloatArray): Int {
            Color.colorToHSV(color, hsv)
            hsv[0] = (now % RAINBOW_MS).toFloat() * 360f / 4000f
            hsv[1] = maxOf(0.6f, hsv[1])
            hsv[2] = maxOf(0.8f, hsv[2])
            return Color.HSVToColor(Color.alpha(color), hsv)
        }

        private fun wave(start: Long, span: Long, now: Long): Float {
            if (start == 0L) return 0f
            val t = (now - start).toFloat() / span.toFloat()
            if (t >= 1f) return 0f
            return Math.sin(maxOf(0f, t) * Math.PI).toFloat()
        }
    }
}

/** Liquid selection highlight (original: Selection). */
internal class Selection {
    private var corners: CornerPathEffect? = null
    private var frame = 0L
    private var line = 0
    private var rounding = 0f
    private var to = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val piece = Path()
    private val hsv = FloatArray(3)
    private var from = Float.NaN
    private var rest = -1

    fun shown() = !from.isNaN()

    fun reset() {
        from = Float.NaN
        frame = 0L
    }

    fun draw(
        canvas: Canvas,
        g: TextGeometry,
        paints: MotionPaints,
        text: CharSequence,
        selStart: Int,
        selEnd: Int,
        config: MotionConfig,
        tintColor: Int,
        highlight: Int,
        active: Boolean,
        now: Long,
    ): Long {
        val length = text.length
        if (!active || selStart < 0 || selEnd < 0) {
            reset()
            return -1L
        }
        val lo = minOf(minOf(selStart, selEnd), length)
        val hi = minOf(maxOf(selStart, selEnd), length)
        if (from.isNaN()) {
            if (lo == hi) {
                rest = lo
                return -1L
            }
            val seed = maxOf(0f, minOf(length.toFloat(), if (rest < lo - 1 || rest > hi + 1) (lo + hi) / 2f else rest.toFloat()))
            from = seed
            to = seed
            frame = 0L
        }
        val dt = if (frame == 0L) 16f else minOf(50f, (now - frame).toFloat())
        frame = now
        val follow = 1f - Math.pow(0.7599999904632568, (dt / 16f).toDouble()).toFloat()
        val crawl = dt * CRAWL / 16f
        val len = length.toFloat()
        from = approach(minOf(from, len), lo.toFloat(), follow, crawl)
        to = approach(minOf(to, len), hi.toFloat(), follow, crawl)
        if (lo == hi && from == lo.toFloat() && to == hi.toFloat()) {
            reset()
            rest = lo
            return -1L
        }
        shape(g, paints, text)
        if (!path.isEmpty) {
            val density = paints.density
            val spread = Motion.clamp((to - from) / SPREAD)
            val color = if (config.tint == TINT_RAINBOW) Caret.rainbow(tintColor, now, hsv) else tintColor
            val base = if (highlight == 0) FALLBACK else highlight
            val a0 = Color.alpha(base).toFloat()
            val alpha = a0 + (216.75f - a0) * (1f - spread)
            val radius = density * RADIUS_DP
            if (corners == null || radius != rounding) {
                corners = CornerPathEffect(radius)
                rounding = radius
            }
            paint.color = color
            paint.alpha = maxOf(0, minOf(255, Math.round(alpha * Color.alpha(color) / 255f)))
            paint.pathEffect = corners
            canvas.drawPath(path, paint)
        }
        if (from == lo.toFloat() && to == hi.toFloat()) return if (config.tint == TINT_RAINBOW) 50L else -1L
        return 0L
    }

    private fun shape(g: TextGeometry, paints: MotionPaints, text: CharSequence) {
        path.reset()
        val a = spot(g, paints, text, from)
        val firstLine = line
        val b = spot(g, paints, text, to)
        val lastLine = line
        val stem = paints.density * STEM_DP
        val space = paints.text.measureText(" ")
        val spread = Motion.clamp((to - from) / SPREAD)
        var l = firstLine
        while (l <= lastLine) {
            val top = g.lineTop(l)
            val bottom = g.lineBottom(l)
            val inset = (bottom - top) * INSET * (1f - spread)
            val rtl = g.paragraphRtl(l)
            var left = g.lineLeft(l)
            var right = g.lineRight(l)
            if (firstLine == lastLine) {
                left = minOf(a, b)
                right = maxOf(a, b)
            } else if (l == firstLine) {
                if (!rtl) left = a
                if (rtl) right = a
            } else if (l == lastLine) {
                if (rtl) left = b
                if (!rtl) right = b
            }
            if (l != lastLine && right - left < space) {
                if (rtl) left = right - space else right = left + space
            }
            if (right - left < stem) {
                val mid = (left + right) / 2f
                left = mid - stem / 2f
                right = mid + stem / 2f
            }
            piece.reset()
            val topEdge = (top + inset) - (if (l > firstLine) 0.5f else 0f)
            val bottomEdge = (bottom - inset) + (if (l < lastLine) 0.5f else 0f)
            piece.addRect(left, topEdge, right, bottomEdge, Path.Direction.CW)
            path.op(piece, Path.Op.UNION)
            l++
        }
    }

    private fun spot(g: TextGeometry, paints: MotionPaints, text: CharSequence, value: Float): Float {
        val length = text.length
        var at = maxOf(0, minOf(length, value.toInt()))
        if (at > 0 && at < length && Character.isLowSurrogate(text[at])) at--
        line = g.lineForOffset(at)
        val h = g.primaryHorizontal(at)
        val frac = value - at
        if (frac <= 0f || at >= length) return h
        val end = minOf(length, at + Character.charCount(Character.codePointAt(text, at)))
        val h2 = if (g.lineForOffset(end) == line) g.primaryHorizontal(end) else {
            val w = paints.text.measureText(text, at, end)
            if (g.isRtlAt(at)) h - w else h + w
        }
        return h + (h2 - h) * minOf(1f, frac / (end - at))
    }

    private fun approach(current: Float, target: Float, follow: Float, crawl: Float): Float {
        val delta = target - current
        val step = maxOf(Math.abs(delta) * follow, crawl)
        return if (Math.abs(delta) <= maxOf(step, SETTLE)) target else current + Math.signum(delta) * step
    }

    companion object {
        private const val CRAWL = 0.35f
        private const val FALLBACK = 1297392091
        private const val INSET = 0.1f
        private const val RADIUS_DP = 6f
        private const val SETTLE = 0.01f
        private const val SPREAD = 1.5f
        private const val STEM_DP = 3f
    }
}
