package app.swaga.browser.ai.motion

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.util.SparseArray
import app.swaga.browser.BrowserPluginSettings
import java.text.BreakIterator

/*
 * Port of the "Text Animation" plugin core (text_animation.plugin, DEX com.textanimation.*) to Compose.
 * The numbers, curves and state machines below are translated 1:1 from the original classes
 * Config / Easing / Motion / Clusters; only the Android View specific plumbing was replaced.
 */

internal object MotionTables {
    val SPEEDS = intArrayOf(180, 300, 450, 650)
    val PACES = intArrayOf(12, 25, 45, 70)
    val AMOUNTS = intArrayOf(3, 5, 8, 12)
}

internal const val STYLE_DUST = 0
internal const val STYLE_SNOW = 1
internal const val STYLE_SAKURA = 2
internal const val STYLE_LETTERS = 3
internal const val STYLE_FALL = 4

internal const val SHAPE_NORMAL = 0
internal const val SHAPE_THIN = 1
internal const val SHAPE_BOLD = 2
internal const val SHAPE_BLOCK = 3
internal const val SHAPE_UNDERLINE = 4

internal const val TINT_THEME = 0
internal const val TINT_ACCENT = 1
internal const val TINT_RAINBOW = 2

internal class MotionConfig(
    val duration: Int,
    val easing: Int,
    val blur: Boolean,
    val slide: Boolean,
    val scale: Boolean,
    val rotate: Boolean,
    val ghosts: Boolean,
    val particles: Boolean,
    val style: Int,
    val amount: Int,
    val burst: Boolean,
    val caret: Boolean,
    val caretSpeed: Int,
    val blink: Boolean,
    val liquid: Boolean,
    val selection: Boolean,
    val shape: Int,
    val tint: Int,
    val trail: Boolean,
    val haptic: Boolean,
) {
    companion object {
        private fun clamp(v: Int, lo: Int, hi: Int) = maxOf(lo, minOf(hi, v))

        /** Same mapping as TextAnimationPlugin.snapshot() in the original plugin. */
        fun from(p: BrowserPluginSettings) = MotionConfig(
            duration = clamp(MotionTables.SPEEDS[clamp(p.textSpeed, 0, 3)], 80, 1200),
            easing = clamp(p.easingCurve, 0, 5),
            blur = p.blur,
            slide = p.slide,
            scale = p.scale,
            rotate = p.rotate,
            ghosts = p.deleteFade,
            particles = p.deleteScatter,
            style = clamp(p.scatterStyle, 0, 4),
            amount = clamp(MotionTables.AMOUNTS[clamp(p.scatterAmount, 0, 3)], 1, 12),
            burst = p.sendBurst,
            caret = p.cursorEnabled,
            caretSpeed = clamp(MotionTables.PACES[clamp(p.cursorSpeed, 0, 3)], 5, 100),
            blink = p.cursorBlink,
            liquid = p.liquidCursor,
            selection = p.liquidSelection,
            shape = clamp(p.cursorShape, 0, 4),
            tint = clamp(p.cursorColor, 0, 2),
            trail = p.cursorTrail,
            haptic = p.haptic,
        )
    }
}

internal object Easing {
    private const val LINEAR = 1
    private const val CUBIC = 2
    private const val BACK = 3
    private const val ELASTIC = 4
    private const val BOUNCE = 5

    private fun bounce(f: Float): Float {
        if (f < 0.36363637f) return 7.5625f * f * f
        if (f < 0.72727275f) {
            val g = f - 0.54545456f
            return 7.5625f * g * g + 0.75f
        }
        if (f < 0.90909094f) {
            val g = f - 0.8181818f
            return 7.5625f * g * g + 0.9375f
        }
        val g = f - 0.95454544f
        return 7.5625f * g * g + 0.984375f
    }

    fun apply(kind: Int, value: Float): Float {
        val t = Motion.clamp(value)
        if (kind == LINEAR) return t
        val inv: Float
        val pow: Float
        when (kind) {
            CUBIC -> {
                inv = 1f - t
                pow = inv * inv
            }
            BACK -> {
                val f = t - 1f
                return 2.70158f * f * f * f + 1f + 1.70158f * f * f
            }
            ELASTIC -> {
                if (t <= 0f || t >= 1f) return t
                val d = t.toDouble()
                return (Math.pow(2.0, -10.0 * d) * Math.sin((d * 10.0 - 0.75) * 2.0943951023931953) + 1.0).toFloat()
            }
            BOUNCE -> return bounce(t)
            else -> {
                inv = 1f - t
                pow = inv * inv * inv * inv
            }
        }
        return 1f - pow * inv
    }

    fun pop(kind: Int, value: Float): Float {
        val k = if (kind != ELASTIC && kind != BOUNCE) BACK else kind
        return maxOf(0f, apply(k, value))
    }

    fun spring(value: Float): Float {
        val t = Motion.clamp(value)
        val d = t.toDouble()
        return (1f - (Math.exp(d * -4.5) * Math.cos(d * 5.4)).toFloat()) +
            (Math.exp(-4.5) * Math.cos(5.4)).toFloat() * t
    }

    fun smooth(value: Float): Float {
        val t = Motion.clamp(value)
        return t * t * (3f - t * 2f)
    }
}

internal object Motion {
    const val BLUR_DP = 3.5f
    const val SLIDE_DP = 20f
    const val ROTATE_FROM = -15f
    private const val SHARP_FROM = 0.2f
    private val filters = SparseArray<BlurMaskFilter>()

    fun clamp(f: Float): Float = if (f < 0f) 0f else minOf(f, 1f)

    fun sharp(f: Float): Float = if (f <= SHARP_FROM) 0f else (f - SHARP_FROM) / 0.8f

    fun transform(canvas: Canvas, config: MotionConfig, px: Float, py: Float, progress: Float) {
        if (config.scale || config.rotate) {
            canvas.translate(px, py)
            if (config.scale) canvas.scale(progress, progress)
            if (config.rotate) canvas.rotate((1f - progress) * ROTATE_FROM)
            canvas.translate(-px, -py)
        }
    }

    fun pop(canvas: Canvas, config: MotionConfig, px: Float, py: Float, scale: Float, progress: Float) {
        canvas.translate(px, py)
        canvas.scale(scale, scale)
        if (config.rotate) canvas.rotate((1f - progress) * ROTATE_FROM)
        canvas.translate(-px, -py)
    }

    fun blur(radius: Float): BlurMaskFilter {
        val key = maxOf(1, Math.round(radius * 2f))
        filters.get(key)?.let { return it }
        return BlurMaskFilter(key / 2f, BlurMaskFilter.Blur.NORMAL).also { filters.put(key, it) }
    }
}

/** Grapheme-cluster helper (original: Clusters). Emoji spans do not exist in Compose, so only code points are checked. */
internal class Clusters {
    private val iterator: BreakIterator = BreakIterator.getCharacterInstance()
    private var text = ""

    fun reset(value: String) {
        text = value
        iterator.setText(value)
    }

    fun floor(i: Int): Int {
        if (i <= 0) return 0
        if (i >= text.length) return text.length
        if (iterator.isBoundary(i)) return i
        val preceding = iterator.preceding(i)
        return if (preceding == BreakIterator.DONE) i else preceding
    }

    fun ceil(i: Int): Int {
        if (i <= 0) return 0
        if (i >= text.length) return text.length
        if (iterator.isBoundary(i)) return i
        val following = iterator.following(i)
        return if (following == BreakIterator.DONE) i else following
    }

    fun next(i: Int, limit: Int): Int {
        val following = iterator.following(i)
        return if (following == BreakIterator.DONE || following > limit) limit else following
    }

    companion object {
        fun blank(s: CharSequence, from: Int, to: Int): Boolean {
            for (i in from until to) {
                val c = s[i]
                if (!Character.isWhitespace(c) && !Character.isSpaceChar(c)) return false
            }
            return true
        }

        fun emoji(s: CharSequence, from: Int, to: Int): Boolean {
            var i = from
            while (i < to) {
                val cp = Character.codePointAt(s, i)
                if (cp in 126976..129791 || cp in 9728..10175 || cp in 11008..11263 || cp in 917536..917631 ||
                    cp == 8205 || cp == 65039 || cp == 8419
                ) return true
                i += Character.charCount(cp)
            }
            return false
        }
    }
}
