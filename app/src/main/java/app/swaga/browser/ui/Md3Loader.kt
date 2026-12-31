package app.swaga.browser.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun Md3DownloadIndicator(
    progress: Float,
    indeterminate: Boolean,
    wave: Boolean,
    showTrack: Boolean,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    amplitude: Float = 1f,
    speedMs: Int = 1450,
    thickness: Float = 3.2f,
) {
    val transition = rememberInfiniteTransition(label = "md3-loader")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * PI.toFloat(),
        animationSpec = infiniteRepeatable(tween(speedMs.coerceIn(350, 4000), easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "md3-phase",
    )
    Canvas(modifier) {
        val stroke = thickness.coerceIn(1.5f, 6f).dp.toPx()
        val radius = (size.minDimension - stroke) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        if (showTrack) drawCircle(trackColor.copy(alpha = .62f), radius, center, style = Stroke(stroke))
        if (!indeterminate && progress <= 0f) return@Canvas
        val sweep = if (indeterminate) 245f else progress.coerceIn(0f, 1f) * 360f
        val start = if (indeterminate) phase * 57.2958f - 90f else -90f
        if (!wave) {
            drawArc(color, start, sweep, false, Offset(center.x-radius, center.y-radius), androidx.compose.ui.geometry.Size(radius*2, radius*2), style = Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        } else {
            val path = Path()
            val steps = (sweep / 3f).toInt().coerceAtLeast(10)
            for (i in 0..steps) {
                val angle = (start + sweep * i / steps) * PI.toFloat() / 180f
                val wobble = sin(angle * 8f + phase) * amplitude.coerceIn(.2f, 2f) * 1.25f.dp.toPx()
                val r = radius + wobble
                val point = Offset(center.x + cos(angle) * r, center.y + sin(angle) * r)
                if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            drawPath(path, color, style = Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}