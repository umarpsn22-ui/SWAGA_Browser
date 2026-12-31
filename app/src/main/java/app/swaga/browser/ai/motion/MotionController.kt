package app.swaga.browser.ai.motion

import android.graphics.Canvas

/**
 * Orchestrates the text animation of one input field (original: Input). It watches text changes, creates glyph,
 * ghost and particle effects and draws them around the field's normal text. Everything here is UI-thread only.
 */
internal class MotionController(val paints: MotionPaints, val host: ParticleHost = ParticleHost()) {
    var config: MotionConfig? = null
        set(value) {
            field = value
            if (value == null || !value.ghosts) ghosts.clear()
            if (value == null || !value.particles) host.particles.clear()
            if (value == null) {
                glyphs.clear()
                caret.reset()
                selection.reset()
            } else if (!value.selection) selection.reset()
            if (value != null && !value.caret) caret.reset()
        }

    val particles: Particles get() = host.particles
    private val glyphs = Glyphs()
    private val ghosts = Ghosts()
    private val caret = Caret()
    private val selection = Selection()
    private val clusters = Clusters()
    private val pending = ArrayList<Ghost>()
    private var sendTime = 0L
    private var sendTarget: FloatArray? = null

    /** Field bounds and overlay origin in root coordinates (set by the host through onGloballyPositioned). */
    var fieldLeft = 0f
    var fieldTop = 0f
    var fieldWidth = 0f
    var fieldHeight = 0f
    var rtl = false

    var onHaptic: ((toSend: Boolean) -> Unit)? = null

    /** Milliseconds until the next redraw is needed: 0 = next frame, -1 = nothing to animate. */
    var pendingWake = -1L

    val hasWork: Boolean get() = !glyphs.isEmpty

    fun release() {
        glyphs.clear()
        ghosts.clear()
        caret.reset()
        selection.reset()
        pending.clear()
    }

    /** The send button was pressed: the next clearing of the field turns into a burst towards [target] (root px). */
    fun armSend(now: Long, target: FloatArray?) {
        sendTime = now
        sendTarget = target
    }

    // ---- text changes (original: beforeTextChanged / onTextChanged / commit) ----------------------------

    /**
     * [geometryBefore] must describe [old]; pass null when the layout is not available (then only entering glyphs
     * are animated).
     */
    fun onTextChanged(old: String, new: String, geometryBefore: TextGeometry?, now: Long) {
        val cfg = config ?: return
        if (old == new) return
        var prefix = 0
        val common = minOf(old.length, new.length)
        while (prefix < common && old[prefix] == new[prefix]) prefix++
        var suffix = 0
        while (suffix < common - prefix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
        val removed = old.substring(prefix, old.length - suffix)
        val inserted = new.length - prefix - suffix
        pending.clear()
        if (removed.isNotEmpty() && (cfg.ghosts || cfg.particles) && geometryBefore != null) {
            capture(old, geometryBefore, prefix, prefix + removed.length)
        }
        commit(cfg, new, prefix, removed, inserted, now)
        pending.clear()
    }

    private fun capture(text: String, g: TextGeometry, from: Int, to: Int) {
        clusters.reset(text)
        var i = clusters.floor(from)
        val end = minOf(to, text.length)
        val base = paints.text
        while (i < end && pending.size < Ghosts.LIMIT) {
            val next = clusters.next(i, end)
            if (!Clusters.blank(text, i, next)) {
                val width = base.measureText(text, i, next)
                var x = g.primaryHorizontal(i)
                if (g.isRtlAt(i)) x -= width
                val line = g.lineForOffset(i)
                pending.add(
                    Ghost(i, text.substring(i, next), x, g.lineBaseline(line), width, g.lineTop(line), g.lineBottom(line), Clusters.emoji(text, i, next)),
                )
            }
            i = next
        }
    }

    private fun commit(cfg: MotionConfig, text: String, start: Int, removed: String, inserted: Int, now: Long) {
        clusters.reset(text)
        val shared = minOf(removed.length, inserted)
        var head = 0
        while (head < shared && removed[head] == text[start + head]) head++
        var tailMatch = 0
        while (tailMatch < shared - head && removed[removed.length - 1 - tailMatch] == text[start + inserted - 1 - tailMatch]) tailMatch++
        val floor = clusters.floor(start + head)
        val ceil = clusters.ceil(start + inserted - tailMatch)
        val oldEnd = (ceil - inserted) + removed.length
        val removedLen = oldEnd - floor
        val insertedLen = ceil - floor
        if (removedLen == 0 && insertedLen == 0) return
        glyphs.shift(floor, removedLen, insertedLen)
        if (removedLen > 0) vanish(cfg, floor, oldEnd, text.isEmpty() && sent(now), insertedLen > 0, now)
        if (insertedLen > 0) {
            glyphs.add(text, clusters, floor, ceil, now)
            caret.typed(text, floor, ceil, now)
        } else {
            caret.erased(now)
        }
        caret.wake(now)
    }

    private fun vanish(cfg: MotionConfig, from: Int, to: Int, sentNow: Boolean, replacing: Boolean, now: Long) {
        for (i in pending.indices.reversed()) {
            val offset = pending[i].offset
            if (offset < from || offset >= to) pending.removeAt(i)
        }
        if (pending.isEmpty()) return
        val fall = cfg.particles && cfg.style == STYLE_FALL
        val sweep = cfg.particles && !sentNow && !replacing && pending.size >= SWEEP_FROM
        if (sweep) stagger(pending)
        if ((cfg.ghosts || sweep) && !sentNow && !fall) {
            for (ghost in pending) ghosts.add(ghost, replacing || sweep, now)
        }
        if (cfg.particles) {
            val target = if (sentNow && cfg.burst) sendTarget ?: edge() else null
            if (particles.burst(paints, fieldLeft, fieldTop, fieldWidth, fieldHeight, cfg, pending, target)) {
                host.onBurst?.invoke()
                if (cfg.haptic) onHaptic?.invoke(target != null)
            }
        }
    }

    private fun stagger(list: ArrayList<Ghost>) {
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        for (g in list) {
            min = minOf(min, g.x)
            max = maxOf(max, g.x + g.width)
        }
        val span = maxOf(1f, max - min)
        val total = minOf(SWEEP_MAX, list.size * SWEEP_STEP + SWEEP_BASE).toFloat()
        for (g in list) {
            g.delay = Math.round((g.x - min) * total / span).toLong()
            g.wipe = maxOf(1L, Math.round(total * maxOf(1f, g.width) / span).toLong())
        }
    }

    private fun sent(now: Long): Boolean {
        val armed = sendTime != 0L && now - sendTime < SEND_WINDOW_MS
        sendTime = 0L
        return armed
    }

    private fun edge(): FloatArray {
        val d = paints.density
        return floatArrayOf(
            if (rtl) fieldLeft - EDGE_DP * d else fieldLeft + fieldWidth + EDGE_DP * d,
            fieldTop + fieldHeight - SINK_DP * d,
        )
    }

    // ---- drawing (original: before / after) -------------------------------------------------------------

    /** Draws the selection and prepares the clip that hides the real text of entering glyphs. Returns the restore count or -1. */
    fun before(
        canvas: Canvas,
        g: TextGeometry,
        text: CharSequence,
        selStart: Int,
        selEnd: Int,
        tintColor: Int,
        highlight: Int,
        focused: Boolean,
        now: Long,
    ): Int {
        val cfg = config ?: return -1
        shaped = -1L
        if (cfg.selection) {
            shaped = selection.draw(canvas, g, paints, text, selStart, selEnd, cfg, tintColor, highlight, focused, now)
        }
        if (glyphs.measure(g, paints, text, cfg, now)) {
            val save = canvas.save()
            for (glyph in glyphs.rects) canvas.clipOutRect(glyph.left, glyph.top, glyph.right, glyph.bottom)
            return save
        }
        return -1
    }

    private var shaped = -1L

    /** Draws ghosts, entering glyphs and the caret over the field's text; updates [pendingWake]. */
    fun after(
        canvas: Canvas,
        g: TextGeometry,
        text: CharSequence,
        selStart: Int,
        selEnd: Int,
        tintColor: Int,
        focused: Boolean,
        windowFocused: Boolean,
        now: Long,
        drawSharp: (Int) -> Unit,
    ) {
        val cfg = config ?: return
        val save = canvas.save()
        val drawn: Boolean
        var wake: Long
        try {
            drawn = ghosts.draw(canvas, paints, cfg, now) or glyphs.draw(canvas, paints, cfg, now, drawSharp)
            wake = if (cfg.caret) {
                caret.draw(canvas, g, paints, text, selStart, selEnd, cfg, tintColor, focused && !selection.shown(), windowFocused, now)
            } else -1L
        } finally {
            canvas.restoreToCount(save)
        }
        if (shaped == 0L) wake = 0L
        else if (shaped > 0L) wake = if (wake > 0L) minOf(wake, shaped) else shaped
        pendingWake = if (drawn || wake == 0L) 0L else wake
    }

    companion object {
        private const val EDGE_DP = 36f
        private const val SEND_WINDOW_MS = 1500L
        private const val SINK_DP = 2f
        private const val SWEEP_BASE = 260L
        private const val SWEEP_FROM = 5
        private const val SWEEP_MAX = 900L
        private const val SWEEP_STEP = 14L
    }
}
