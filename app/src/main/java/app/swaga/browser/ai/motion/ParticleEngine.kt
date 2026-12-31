package app.swaga.browser.ai.motion

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Region
import java.util.Random

/** One particle (original: Particle). All five scatter styles of the plugin are kept. */
internal class Particle {
    private var absorb = 0f
    private var bounded = false
    var color = 0
    private var decay = 0f
    private var drag = 0f
    var flicker = 0f
    var flickerPhase = 0f
    private var gravity = 0f
    var life = 1f
    private var maxX = 0f
    private var maxY = 0f
    private var minX = 0f
    private var pull = 0f
    private var restitution = 0f
    var rotation = 0f
    var size = 0f
    private var spin = 0f
    private var spinDamping = 1f
    var stretch = 1f
    var style = 0
    private var targetX = 0f
    private var targetY = 0f
    var text: String? = null
    var time = 0f
    private var turbulence = 0f
    private var turbulenceFx = 0f
    private var turbulenceFy = 0f
    private var turbulencePx = 0f
    private var turbulencePy = 0f
    var vx = 0f
    var vy = 0f
    private var wait = 0f
    private var wind = 0f
    private var wobble = 0f
    private var wobblePhase = 0f
    private var wobbleSpeed = 0.08f
    var x = 0f
    var y = 0f

    fun init(random: Random, style: Int, x: Float, y: Float, color: Int, textSize: Float, text: String) {
        this.style = style
        this.x = x
        this.y = y
        this.color = color
        this.text = text
        life = 1f
        time = 0f
        rotation = random.nextFloat() * 360f
        stretch = 1f
        flicker = 0f
        flickerPhase = random.nextFloat() * TWO_PI
        wind = 0f
        spinDamping = 1f
        wobble = 0f
        wobblePhase = random.nextFloat() * TWO_PI
        wobbleSpeed = 0.08f
        turbulence = 0f
        turbulencePx = random.nextFloat() * TWO_PI
        turbulencePy = random.nextFloat() * TWO_PI
        pull = 0f
        wait = 0f
        bounded = false
        val size = maxOf(1f, textSize)
        when (style) {
            STYLE_SNOW -> snow(random, size)
            STYLE_SAKURA -> sakura(random, size)
            STYLE_LETTERS -> letters(random, size)
            STYLE_FALL -> fall(random, size)
            else -> dust(random, size)
        }
    }

    fun push(dx: Float, dy: Float) {
        vx += dx * 1.5f
        vy += dy * 0.5f
    }

    fun drift(random: Random) {
        vx = Math.abs(vx) * 0.35f + range(random, 0.5f, 1.8f)
        vy = minOf(vy, 0f) * 0.4f - range(random, 0.3f, 1.1f)
        wind = Math.abs(wind) + range(random, 0.004f, 0.012f)
        if (style == STYLE_DUST) {
            gravity = -range(random, 0.002f, 0.008f)
            decay *= 0.7f
            size *= range(random, 0.6f, 1f)
        }
    }

    fun bound(left: Float, right: Float, bottom: Float) {
        minX = left
        maxX = right
        maxY = bottom
    }

    fun attract(tx: Float, ty: Float, strength: Float, absorbRadius: Float) {
        targetX = tx
        targetY = ty
        pull = strength
        absorb = absorbRadius
        bounded = false
        gravity *= 0.3f
        decay *= 0.8f
        val dx = tx - x
        val dy = ty - y
        decay = minOf(decay, 0.5f / minOf(150f, Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat() / maxOf(1f, strength / maxOf(0.01f, drag)) + 12f))
    }

    fun hold(frames: Float) {
        wait = frames
    }

    fun alpha(): Float {
        if (wait > 0f) return if (style == STYLE_FALL) 1f else 0f
        val c = Motion.clamp(life)
        return if (style == STYLE_FALL) minOf(1f, c / 0.2f) else c * c * (3f - c * 2f)
    }

    /** Advances the simulation by [f] frames (1 frame = 16 ms); returns false when the particle is gone. */
    fun step(f: Float): Boolean {
        if (wait > 0f) {
            wait -= f
            return true
        }
        time += f
        wobblePhase += wobbleSpeed * f
        vx += wind * f
        if (turbulence != 0f) {
            vx += Math.sin((time * turbulenceFx + turbulencePx).toDouble()).toFloat() * turbulence * f
            vy += Math.cos((time * turbulenceFy + turbulencePy).toDouble()).toFloat() * turbulence * 0.6f * f
        }
        if (pull > 0f) {
            val dx = targetX - x
            val dy = targetY - y
            val dist = Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
            if (dist > 1f) {
                vx += dx / dist * pull * f
                vy += dy / dist * pull * f
            }
            if (dist < absorb) life -= 0.12f * f
        }
        x += (vx + (if (wobble == 0f) 0f else Math.sin(wobblePhase.toDouble()).toFloat() * wobble)) * f
        y += vy * f
        if (style == STYLE_SAKURA && wobble != 0f) {
            y += Math.cos((wobblePhase * 2f).toDouble()).toFloat() * wobble * 0.18f * f
            rotation += Math.cos(wobblePhase.toDouble()).toFloat() * 1.9f * f
        }
        vy += gravity * f
        val pow = Math.pow((1f - minOf(0.5f, drag)).toDouble(), f.toDouble()).toFloat()
        vx *= pow
        vy *= 1f - (1f - pow) * 0.55f
        rotation += spin * f
        if (spinDamping < 1f) spin *= Math.pow(spinDamping.toDouble(), f.toDouble()).toFloat()
        if (bounded && maxX > minX) collide(f)
        life -= decay * f
        return life > 0f
    }

    private fun collide(f: Float) {
        val r = size * 0.32f
        if (x - r < minX) {
            x = minX + r
            if (vx < 0f) vx = -vx * restitution
        } else if (x + r > maxX) {
            x = maxX - r
            if (vx > 0f) vx = -vx * restitution
        }
        if (y + r <= maxY) return
        y = maxY - r
        if (vy > 0f) vy = if (vy >= gravity * 2.5f) -vy * restitution else 0f
        vx *= Math.pow(0.9649999737739563, f.toDouble()).toFloat()
        val degrees = Math.toDegrees((vx / maxOf(1f, r)).toDouble()).toFloat()
        spin += (degrees - spin) * minOf(1f, f * 0.25f)
    }

    private fun dust(random: Random, s: Float) {
        val angle = random.nextFloat() * TWO_PI
        val speed = range(random, 0.6f, 2.6f)
        vx = Math.cos(angle.toDouble()).toFloat() * speed * SPREAD_X
        vy = Math.sin(angle.toDouble()).toFloat() * speed * SPREAD_Y * 0.6f - range(random, 0.5f, SPREAD_X)
        size = maxOf(1.5f, range(random, s / 11f, s / 5.5f))
        decay = range(random, 0.014f, 0.032f)
        gravity = 0.012f
        drag = 0.05f
        wind = range(random, -0.01f, 0.01f)
        turbulence = 0.055f
        turbulenceFx = range(random, 0.11f, 0.23f)
        turbulenceFy = range(random, 0.09f, 0.19f)
        flicker = range(random, 0.25f, 0.5f)
        spin = range(random, -4f, 4f)
    }

    private fun snow(random: Random, s: Float) {
        vx = range(random, -0.8f, 0.8f) * SPREAD_X
        vy = range(random, -0.6f, 0.25f) * SPREAD_Y
        size = maxOf(2f, range(random, s / 9f, s / 5.5f))
        decay = range(random, 0.007f, 0.015f)
        gravity = 0.014f
        drag = 0.025f
        wind = range(random, 0.004f, 0.014f)
        wobble = range(random, 0.45f, SPREAD_X)
        wobbleSpeed = range(random, 0.05f, 0.09f)
        spin = range(random, -2.5f, 2.5f)
        spinDamping = 0.998f
        turbulence = 0.012f
        turbulenceFx = range(random, 0.06f, 0.14f)
        turbulenceFy = range(random, 0.05f, 0.12f)
    }

    private fun sakura(random: Random, s: Float) {
        color = SAKURA[random.nextInt(SAKURA.size)]
        vx = range(random, -0.9f, 1.2f) * SPREAD_X * 0.8f + range(random, 0.05f, 0.3f)
        vy = range(random, -1f, 0.15f) * SPREAD_Y * 0.55f
        size = maxOf(2.6f, range(random, s / 6.8f, s / 4.4f))
        decay = range(random, 0.006f, 0.013f)
        gravity = 0.03f
        drag = 0.03f
        wind = range(random, 0.004f, 0.014f)
        wobble = range(random, 0.8f, 1.8f)
        wobbleSpeed = range(random, 0.045f, 0.075f)
        spin = range(random, -2.2f, 2.2f)
        spinDamping = 0.985f
        stretch = range(random, 1.45f, 2f)
        turbulence = 0.008f
        turbulenceFx = range(random, 0.05f, 0.12f)
        turbulenceFy = range(random, 0.04f, 0.1f)
    }

    private fun letters(random: Random, s: Float) {
        val angle = range(random, -1.1f, 1.1f) - 1.5707964f
        val speed = range(random, 1.6f, 3.8f)
        vx = Math.cos(angle.toDouble()).toFloat() * speed * SPREAD_X
        vy = Math.sin(angle.toDouble()).toFloat() * speed * SPREAD_Y
        size = maxOf(4f, s * range(random, 0.5f, 0.72f))
        decay = range(random, 0.014f, 0.028f)
        gravity = 0.09f
        drag = 0.015f
        wind = range(random, -0.01f, 0.01f)
        spin = range(random, -14f, 14f)
        spinDamping = 0.992f
        turbulence = 0.008f
        turbulenceFx = range(random, 0.08f, 0.16f)
        turbulenceFy = range(random, 0.07f, 0.14f)
    }

    private fun fall(random: Random, s: Float) {
        vx = range(random, -0.05f, 0.05f) * s * 1.4f
        vy = -range(random, 0.09f, 0.18f) * s
        size = maxOf(6f, s)
        decay = range(random, 0.0045f, 0.0065f)
        gravity = s * 0.011f
        drag = 0.012f
        rotation = 0f
        spin = range(random, -5f, 5f)
        spinDamping = 0.995f
        restitution = range(random, 0.35f, 0.5f)
        bounded = true
    }

    companion object {
        private val SAKURA = intArrayOf(-10268, -15658, -20789, -288580)
        private const val SPREAD_X = 1.3f
        private const val SPREAD_Y = 1.25f
        private const val TWO_PI = 6.2831855f
        private fun range(random: Random, a: Float, b: Float) = a + random.nextFloat() * (b - a)
    }
}

/** Particle pool shared by all animated fields of one window; the overlay layer draws it. */
internal class ParticleHost {
    val particles = Particles()
    var onBurst: (() -> Unit)? = null
}

/** Particle pool, spawning and drawing (original: Particles). Coordinates are in the space of the overlay host. */
internal class Particles {
    private val pool = arrayOfNulls<Particle>(LIMIT)
    private val random = Random()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val petal = petalPath()
    private val outline = Path()
    private val measure = PathMeasure()
    private val points = FloatArray(72)
    private val region = Region()
    private val frame = Region()
    private val bounds = RectF()
    private val position = FloatArray(2)
    var count = 0
        private set

    val isEmpty: Boolean get() = count == 0

    fun clear() {
        for (i in 0 until count) pool[i]?.text = null
        count = 0
    }

    /**
     * Spawns particles for deleted characters. [fieldLeft]/[fieldTop]/[fieldWidth]/[fieldHeight] describe the text
     * field in the overlay's coordinate space; [target] is the send-button centre when the message was sent.
     */
    fun burst(
        paints: MotionPaints,
        fieldLeft: Float,
        fieldTop: Float,
        fieldWidth: Float,
        fieldHeight: Float,
        config: MotionConfig,
        list: List<Ghost>,
        target: FloatArray?,
    ): Boolean {
        if (list.isEmpty() || count >= LIMIT) return false
        val paint = paints.text
        letter.typeface = paint.typeface
        val density = paints.density
        val right = fieldLeft + fieldWidth
        val bottom = fieldTop + fieldHeight - density
        val absorbRadius = density * ABSORB_DP
        val textSize = paint.textSize
        val color = paint.color
        val fall = config.style == STYLE_FALL
        val sweep = list[0].wipe > 0
        val budget = if (target != null) BUDGET else LIMIT - count
        var amount = config.amount
        if (sweep) amount *= DENSE
        val perGlyph = if (fall) 1 else maxOf(1, minOf(amount, budget / list.size))
        val startCount = count
        for (ghost in list) {
            if (count >= LIMIT) break
            val n = minOf(perGlyph, LIMIT - count)
            val width = maxOf(1f, ghost.width)
            val top = ghost.baseline - 0.78f * textSize
            val height = maxOf(1f, textSize * 0.82f)
            val cx = ghost.x + width * 0.5f
            val cy = top + 0.55f * height
            val sampled = when {
                fall -> 0
                sweep -> inside(paint, ghost, n)
                else -> sample(paint, ghost, n)
            }
            for (i in 0 until n) {
                val px: Float
                val py: Float
                if (fall) {
                    px = cx
                    py = ghost.baseline - 0.35f * textSize
                } else if (i < sampled) {
                    px = points[i * 2]
                    py = points[i * 2 + 1]
                } else {
                    px = (random.nextFloat() - 0.5f) * width * 0.6f + (ghost.x + (i + 0.5f) * width / n)
                    py = random.nextFloat() * height + top
                }
                val particle = acquire()
                particle.init(random, config.style, px + fieldLeft, py + fieldTop, color, textSize, ghost.text)
                if (fall) particle.bound(fieldLeft, right, bottom)
                else if (sweep) particle.drift(random)
                else particle.push((px - cx) / maxOf(1f, width * 0.5f), (py - cy) / maxOf(1f, height * 0.5f))
                if (sweep) {
                    particle.hold((ghost.delay + ghost.wipe * Motion.clamp((px - ghost.x) / width)) / FRAME_MS + random.nextFloat() * JITTER)
                }
                if (target != null) particle.attract(target[0], target[1], PULL, absorbRadius)
            }
        }
        return count > startCount
    }

    fun step(elapsedMs: Long) {
        if (elapsedMs <= 0) return
        val frames = maxOf(0.25f, minOf(3f, elapsedMs / FRAME_MS))
        for (i in count - 1 downTo 0) {
            if (!pool[i]!!.step(frames)) release(i)
        }
    }

    fun draw(canvas: Canvas) {
        for (i in 0 until count) {
            val p = pool[i]!!
            val a = Math.round(p.alpha() * 255f)
            if (a <= 0) continue
            when (p.style) {
                STYLE_SNOW -> snow(canvas, p, a)
                STYLE_SAKURA -> sakura(canvas, p, a)
                STYLE_LETTERS, STYLE_FALL -> letter(canvas, p, a)
                else -> dust(canvas, p, a)
            }
        }
    }

    private fun acquire(): Particle {
        val p = pool[count] ?: Particle().also { pool[count] = it }
        count++
        return p
    }

    private fun release(i: Int) {
        val p = pool[i]!!
        p.text = null
        count--
        pool[i] = pool[count]
        pool[count] = p
    }

    private fun sample(paint: Paint, ghost: Ghost, n: Int): Int {
        outline.reset()
        paint.getTextPath(ghost.text, 0, ghost.text.length, ghost.x, ghost.baseline, outline)
        if (outline.isEmpty) return 0
        measure.setPath(outline, false)
        var total = 0f
        var contours = 0
        do {
            total += measure.length
            contours++
        } while (contours < CONTOURS && measure.nextContour())
        if (total < 1f) return 0
        measure.setPath(outline, false)
        var done = 0
        var made = 0
        do {
            val length = measure.length
            val share = Math.round(n * length / total)
            var k = 0
            while (k < share && made < n) {
                put(made, random.nextFloat() * length)
                k++
                made++
            }
            done++
        } while (made < n && done < CONTOURS && measure.nextContour())
        if (made == 0) return 0
        if (made < n) {
            measure.setPath(outline, false)
            val length = measure.length
            while (made < n) {
                put(made, random.nextFloat() * length)
                made++
            }
        }
        return made
    }

    private fun inside(paint: Paint, ghost: Ghost, n: Int): Int {
        outline.reset()
        paint.getTextPath(ghost.text, 0, ghost.text.length, ghost.x, ghost.baseline, outline)
        if (outline.isEmpty) return 0
        outline.computeBounds(bounds, true)
        frame.set(Math.floor(bounds.left.toDouble()).toInt(), Math.floor(bounds.top.toDouble()).toInt(), Math.ceil(bounds.right.toDouble()).toInt(), Math.ceil(bounds.bottom.toDouble()).toInt())
        if (frame.isEmpty) return 0
        if (!region.setPath(outline, frame)) return 0
        var found = 0
        var tries = 0
        while (found < n && tries < n * TRIES) {
            val x = bounds.left + random.nextFloat() * bounds.width()
            val y = bounds.top + random.nextFloat() * bounds.height()
            if (region.contains(x.toInt(), y.toInt())) {
                points[found * 2] = x
                points[found * 2 + 1] = y
                found++
            }
            tries++
        }
        return found
    }

    private fun put(index: Int, distance: Float) {
        measure.getPosTan(distance, position, null)
        points[index * 2] = position[0]
        points[index * 2 + 1] = position[1]
    }

    private fun dust(canvas: Canvas, p: Particle, a: Int) {
        val shimmer = Math.round(a * flicker(p))
        val r = maxOf(0.8f, p.size * ((1f - p.life) * 0.4f + 0.5f) * 0.5f)
        val f = shimmer.toFloat()
        tint(fill, lighten(p.color, 0.3f), 0.32f * f)
        canvas.drawCircle(p.x, p.y, 2f * r, fill)
        tint(fill, p.color, 0.88f * f)
        canvas.drawCircle(p.x, p.y, r, fill)
        if (p.life > 0.5f) {
            tint(fill, lighten(p.color, 0.7f), f * (p.life - 0.5f) * 1.7f)
            canvas.drawCircle(p.x, p.y, r * PULL, fill)
        }
    }

    private fun snow(canvas: Canvas, p: Particle, a: Int) {
        val r = maxOf(2f, p.size * (p.life * PULL + 0.55f))
        val light = lighten(p.color, 0.6f)
        val f = a.toFloat()
        tint(fill, light, 0.16f * f)
        canvas.drawCircle(p.x, p.y, r * 0.85f, fill)
        tint(stroke, light, maxOf(32, a).toFloat())
        stroke.strokeWidth = maxOf(1f, 0.13f * r)
        val arm = maxOf(2f, 0.5f * r)
        val barb = arm * 0.35f
        val barbAt = arm * 0.38f
        val save = canvas.save()
        canvas.translate(p.x, p.y)
        canvas.rotate(p.rotation)
        for (k in 0 until DENSE) {
            canvas.rotate(60f)
            canvas.drawLine(-arm, 0f, arm, 0f, stroke)
            val tip = barbAt - barb
            canvas.drawLine(barbAt, 0f, tip, -barb, stroke)
            canvas.drawLine(barbAt, 0f, tip, barb, stroke)
        }
        canvas.restoreToCount(save)
        tint(fill, lighten(p.color, 0.85f), f * 0.9f)
        canvas.drawCircle(p.x, p.y, maxOf(1f, r * 0.1f), fill)
    }

    private fun sakura(canvas: Canvas, p: Particle, a: Int) {
        val r = maxOf(2f, p.size * (p.life * PULL + 0.55f))
        val w = maxOf(2f, 0.62f * r)
        val h = maxOf(3f, p.stretch * r)
        val save = canvas.save()
        canvas.translate(p.x, p.y)
        canvas.rotate(p.rotation)
        val f = a.toFloat()
        tint(fill, lighten(p.color, PULL), 0.22f * f)
        drawPetal(canvas, 1.3f * w, 1.24f * h, 0f)
        tint(fill, p.color, maxOf(24, a).toFloat())
        drawPetal(canvas, w, h, 0f)
        tint(fill, lighten(p.color, 0.35f), PULL * f)
        val negH = -h
        drawPetal(canvas, w * 0.55f, h * 0.55f, 0.055f * negH)
        tint(stroke, mix(p.color, RIB, 0.55f), minOf(160f, maxOf(28f, f * 0.55f)))
        stroke.strokeWidth = maxOf(1f, r * 0.08f)
        canvas.drawLine(0f, negH * 0.28f, 0f, h * 0.38f, stroke)
        canvas.restoreToCount(save)
    }

    private fun drawPetal(canvas: Canvas, sx: Float, sy: Float, dy: Float) {
        val save = canvas.save()
        canvas.translate(0f, dy)
        canvas.scale(sx, sy)
        canvas.drawPath(petal, fill)
        canvas.restoreToCount(save)
    }

    private fun letter(canvas: Canvas, p: Particle, a: Int) {
        val size = maxOf(6f, p.size)
        val scale = if (p.style == STYLE_FALL) 1f else 0.55f + p.life * PULL
        tint(letter, p.color, a.toFloat())
        letter.textSize = size
        val save = canvas.save()
        canvas.translate(p.x, p.y)
        canvas.rotate(p.rotation)
        canvas.scale(scale, scale)
        canvas.drawText(p.text ?: "", 0f, size * 0.35f, letter)
        canvas.restoreToCount(save)
    }

    private fun flicker(p: Particle): Float =
        if (p.flicker <= 0f) 1f else Math.sin((p.time * p.flicker + p.flickerPhase).toDouble()).toFloat() * 0.2f + 0.8f

    private fun tint(paint: Paint, color: Int, alpha: Float) {
        paint.color = color
        paint.alpha = maxOf(0, minOf(255, Math.round(alpha)))
    }

    private fun lighten(color: Int, f: Float) = mix(color, -1, f)

    private fun mix(a: Int, b: Int, f: Float): Int {
        val ar = (a shr 16) and 255
        val ag = (a shr 8) and 255
        val ab = a and 255
        val r = ar + Math.round((((b shr 16) and 255) - ar) * f)
        val g = ag + Math.round((((b shr 8) and 255) - ag) * f)
        val bl = ab + Math.round(((b and 255) - ab) * f)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }

    private fun petalPath() = Path().apply {
        moveTo(0f, -0.5f)
        cubicTo(0.95f, -0.58f, 1.03f, 0.02f, 0.22f, 0.42f)
        cubicTo(0.1f, 0.49f, 0.04f, 0.52f, 0f, 0.56f)
        cubicTo(-0.04f, 0.52f, -0.1f, 0.49f, -0.22f, 0.42f)
        cubicTo(-1.03f, 0.02f, -0.95f, -0.58f, 0f, -0.5f)
        close()
    }

    companion object {
        private const val ABSORB_DP = 14f
        private const val BUDGET = 260
        private const val CONTOURS = 16
        private const val DENSE = 3
        private const val FRAME_MS = 16f
        private const val JITTER = 1.5f
        private const val LIMIT = 1200
        private const val PULL = 0.45f
        private const val RIB = -2070630
        private const val TRIES = 12
    }
}
