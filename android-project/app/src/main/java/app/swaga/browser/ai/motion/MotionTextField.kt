package app.swaga.browser.ai.motion

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.withFrameNanos

private class LayoutGeometry(private val result: TextLayoutResult) : TextGeometry {
    private val length = result.layoutInput.text.length
    private val baselineOffset = if (result.lineCount > 0) result.firstBaseline - result.getLineTop(0) else 0f

    override val lineCount: Int get() = result.lineCount
    override fun lineForOffset(offset: Int) = result.getLineForOffset(offset.coerceIn(0, length))
    override fun lineTop(line: Int) = result.getLineTop(line)
    override fun lineBottom(line: Int) = result.getLineBottom(line)
    override fun lineBaseline(line: Int) = result.getLineTop(line) + baselineOffset
    override fun lineLeft(line: Int) = result.getLineLeft(line)
    override fun lineRight(line: Int) = result.getLineRight(line)
    override fun primaryHorizontal(offset: Int) = result.getHorizontalPosition(offset.coerceIn(0, length), true)
    override fun isRtlAt(offset: Int) =
        length > 0 && result.getBidiRunDirection(offset.coerceIn(0, length - 1)) == ResolvedTextDirection.Rtl
    override fun paragraphRtl(line: Int) =
        result.getParagraphDirection(result.getLineStart(line)) == ResolvedTextDirection.Rtl
}

/**
 * Text field with the "Text Animation" effects. With [controller] config == null it behaves like a plain BasicTextField.
 * Effects are skipped (and the normal caret/selection are used) while the text needs vertical scrolling.
 */
@Composable
internal fun MotionTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    controller: MotionController,
    textStyle: TextStyle,
    accent: Color,
    maxLines: Int,
    keyboardOptions: KeyboardOptions,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    /** Effects only play while true (e.g. the address bar animates only while it has focus). */
    animate: Boolean = true,
    placeholder: @Composable () -> Unit = {},
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    controller.rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val config = controller.config
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var focused by remember { mutableStateOf(false) }
    val frame = remember { mutableLongStateOf(0L) }
    val kicks = remember { Channel<Unit>(Channel.CONFLATED) }
    val textColor = if (textStyle.color == Color.Unspecified) Color.White else textStyle.color
    val tint = accent.toArgb()
    val highlight = accent.copy(alpha = 0.3f).toArgb()
    controller.paints.update(with(density) { textStyle.fontSize.toPx() }, textColor.toArgb())
    controller.onHaptic = { toSend ->
        val code = if (toSend) {
            if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        } else HapticFeedbackConstants.KEYBOARD_TAP
        view.performHapticFeedback(code)
    }
    val geometry = layout?.let { LayoutGeometry(it) }
    // Vertical overflow (multi-line) or horizontal overflow (single line) makes the field scroll; overlays would drift then.
    val scrolls = geometry != null && (geometry.lineCount > maxLines || (singleLine && geometry.lineRight(0) > controller.fieldWidth - 1f))
    val active = config != null && !scrolls
    val ownsCaret = active && config!!.caret
    val ownsSelection = active && config!!.selection

    // Text changes are detected here, before the new layout exists, so the previous layout still describes the old text.
    val tracker = remember { object { var last = value.text; var focusEpoch = 0 } }
    var focusEpoch by remember { mutableIntStateOf(0) }
    SideEffect {
        if (tracker.last != value.text) {
            val before = layout?.takeIf { it.layoutInput.text.text == tracker.last }?.let { LayoutGeometry(it) }
            // A text swap that coincides with a focus change (address bar showing the URL) is not typing.
            val programmatic = tracker.focusEpoch != focusEpoch
            if (config != null && !scrolls && animate && !programmatic) {
                controller.onTextChanged(tracker.last, value.text, before, SystemClock.uptimeMillis())
            }
            tracker.last = value.text
            kicks.trySend(Unit)
        }
        tracker.focusEpoch = focusEpoch
    }

    // Frame driver: redraws only while something animates (or when the caret needs its next blink phase).
    LaunchedEffect(controller) {
        while (true) {
            val wake = controller.pendingWake
            when {
                wake == 0L -> withFrameNanos { frame.longValue = it }
                wake > 0L -> {
                    withTimeoutOrNull(wake) { kicks.receive() }
                    frame.longValue = SystemClock.uptimeMillis()
                }
                else -> {
                    kicks.receive()
                    frame.longValue = SystemClock.uptimeMillis()
                }
            }
        }
    }

    val colors = TextSelectionColors(handleColor = accent, backgroundColor = if (ownsSelection) Color.Transparent else accent.copy(alpha = 0.3f))
    CompositionLocalProvider(LocalTextSelectionColors provides colors) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.onFocusChanged {
                if (focused != it.isFocused) focusEpoch++
                focused = it.isFocused
                kicks.trySend(Unit)
            },
            singleLine = singleLine,
            keyboardActions = keyboardActions,
            textStyle = textStyle,
            cursorBrush = SolidColor(if (ownsCaret) Color.Transparent else accent),
            maxLines = if (singleLine) 1 else maxLines,
            keyboardOptions = keyboardOptions,
            onTextLayout = {
                layout = it
                kicks.trySend(Unit)
            },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .onGloballyPositioned {
                            val p = it.positionInRoot()
                            controller.fieldLeft = p.x
                            controller.fieldTop = p.y
                            controller.fieldWidth = it.size.width.toFloat()
                            controller.fieldHeight = it.size.height.toFloat()
                        }
                        .drawWithContent {
                            frame.longValue // redraw on every animation tick
                            val result = layout
                            if (!active || result == null) {
                                drawContent()
                                return@drawWithContent
                            }
                            val g = LayoutGeometry(result)
                            val canvas = drawContext.canvas.nativeCanvas
                            val now = SystemClock.uptimeMillis()
                            val text = result.layoutInput.text.text
                            val selStart = value.selection.start
                            val selEnd = value.selection.end
                            val restore = controller.before(canvas, g, text, selStart, selEnd, tint, highlight, focused, now)
                            drawContent()
                            if (restore >= 0) canvas.restoreToCount(restore)
                            controller.after(canvas, g, text, selStart, selEnd, tint, focused, windowFocused, now) { alpha ->
                                drawText(result, color = textColor, alpha = alpha / 255f)
                            }
                        },
                ) {
                    if (value.text.isEmpty()) placeholder()
                    inner()
                }
            },
        )
    }
}

/**
 * Draws the particles of a [MotionController] above the chat. The host is a transparent full-size layer that does not
 * take part in input handling. Particle coordinates are in root pixels.
 */
@Composable
internal fun MotionParticleLayer(host: ParticleHost, modifier: Modifier = Modifier) {
    var epoch by remember { mutableIntStateOf(0) }
    val tick = remember { mutableLongStateOf(0L) }
    var originX by remember { mutableStateOf(0f) }
    var originY by remember { mutableStateOf(0f) }
    host.onBurst = { epoch++ }
    LaunchedEffect(epoch) {
        var last = 0L
        while (!host.particles.isEmpty) {
            withFrameNanos { nanos ->
                val ms = nanos / 1_000_000
                if (last != 0L) host.particles.step(ms - last)
                last = ms
                tick.longValue = ms
            }
        }
        tick.longValue = -1L
    }
    Canvas(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                val p = it.positionInRoot()
                originX = p.x
                originY = p.y
            },
    ) {
        tick.longValue // subscribe to the animation clock
        if (!host.particles.isEmpty) {
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                val save = native.save()
                native.translate(-originX, -originY)
                host.particles.draw(native)
                native.restoreToCount(save)
            }
        }
    }
}

internal val LocalParticleHost = staticCompositionLocalOf<ParticleHost?> { null }

/** Provides one particle pool for the whole [content] and draws it above everything inside. */
@Composable
internal fun MotionParticleHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val host = remember { ParticleHost() }
    CompositionLocalProvider(LocalParticleHost provides host) {
        Box(modifier) {
            content()
            MotionParticleLayer(host)
        }
    }
}

/** Creates the controller of one animated field and keeps its configuration in sync with the settings. */
@Composable
internal fun rememberMotionController(config: MotionConfig?): MotionController {
    val density = LocalDensity.current.density
    val host = LocalParticleHost.current ?: remember { ParticleHost() }
    val controller = remember(density, host) { MotionController(MotionPaints(density), host) }
    controller.config = config
    DisposableEffect(controller) { onDispose { controller.release() } }
    return controller
}
