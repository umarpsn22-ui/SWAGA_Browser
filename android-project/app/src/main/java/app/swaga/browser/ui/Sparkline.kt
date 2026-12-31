package app.swaga.browser.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Pixel positions of a value series inside a [width]x[height] box (largest value on top, [pad] inset on all sides). */
internal fun sparklinePoints(values: List<Long>, width: Float, height: Float, pad: Float): List<Offset> {
    if (values.size < 2) return emptyList()
    val lo = 0L // rates start at zero: a flat low line must not look like a spike
    val hi = maxOf(values.max(), 1L)
    val innerW = (width - pad * 2).coerceAtLeast(1f)
    val innerH = (height - pad * 2).coerceAtLeast(1f)
    return values.mapIndexed { i, v ->
        Offset(
            x = pad + innerW * i / (values.size - 1),
            y = pad + innerH * (1f - (v - lo).toFloat() / (hi - lo).toFloat()),
        )
    }
}

/**
 * Minimal single-colour chart for a rolling series (monochrome style: a smooth line, a faint flat area and a softly
 * pulsing last point). Used for the VPN speed history.
 */
@Composable
fun Sparkline(values: List<Long>, color: Color, modifier: Modifier = Modifier, height: Dp = 36.dp) {
    val pulse by rememberInfiniteTransition(label = "spark-pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse",
    )
    Canvas(modifier.fillMaxWidth().height(height)) {
        val pad = 4.dp.toPx()
        val points = sparklinePoints(values, size.width, size.height, pad)
        if (points.isEmpty()) return@Canvas
        val line = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val cur = points[i]
                val mid = prev.x + (cur.x - prev.x) / 2f
                cubicTo(mid, prev.y, mid, cur.y, cur.x, cur.y)
            }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(points.last().x, size.height)
            lineTo(points.first().x, size.height)
            close()
        }
        drawPath(area, color.copy(alpha = 0.12f))
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val last = points.last()
        drawCircle(color.copy(alpha = 0.35f * (1f - pulse)), radius = 3.dp.toPx() + 7.dp.toPx() * pulse, center = last)
        drawCircle(color, radius = 3.dp.toPx(), center = last)
    }
}
