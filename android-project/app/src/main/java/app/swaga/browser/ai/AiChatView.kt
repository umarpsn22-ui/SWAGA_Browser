package app.swaga.browser.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.ai.motion.MotionConfig
import app.swaga.browser.ai.motion.MotionController
import app.swaga.browser.ai.motion.MotionParticleHost
import app.swaga.browser.ai.motion.rememberMotionController
import app.swaga.browser.ai.motion.MotionTextField
import app.swaga.browser.themes.LocalSwaga

private val ErrorColor = androidx.compose.ui.graphics.Color(0xFFE5766E)

/** Messages (or the empty state) plus the composer. All state lives in [session]; nothing here starts requests itself. */
@Composable
internal fun AiChatView(
    session: AiSession,
    prompt: String,
    onPromptChange: (String) -> Unit,
    pageAvailable: Boolean,
    includePage: Boolean,
    onTogglePage: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRegenerate: () -> Unit,
    suggestions: List<AiSuggestion>,
    selection: String?,
    onSuggestion: (AiSuggestion) -> Unit,
    attachment: AiAttachment?,
    onAttach: () -> Unit,
    onRemoveAttachment: () -> Unit,
    editing: Boolean,
    replyQuote: String?,
    onCancelEdit: () -> Unit,
    onCancelReply: () -> Unit,
    actions: MessageActions,
    motionConfig: MotionConfig?,
    modifier: Modifier = Modifier,
) {
    val motion = rememberMotionController(motionConfig)
    MotionParticleHost(modifier) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (session.messages.isEmpty() && !session.busy && session.error == null) {
                    EmptyState(suggestions, selection, onSuggestion)
                } else {
                    MessageList(session, onRegenerate, actions)
                }
            }
            Composer(prompt, onPromptChange, session.busy, pageAvailable, includePage, onTogglePage, onSend, onStop, motion, editing, replyQuote, onCancelEdit, onCancelReply, attachment, onAttach, onRemoveAttachment)
        }
    }
}

@Composable
private fun EmptyState(suggestions: List<AiSuggestion>, selection: String?, onSuggestion: (AiSuggestion) -> Unit) {
    val colors = LocalSwaga.current
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Swaga AI", color = colors.text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text("Чем помочь?", color = colors.dim, fontSize = 17.sp)
        if (!selection.isNullOrBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(
                "Выделено на странице: «" + selection.replace(Regex("\\s+"), " ").take(120) + "»",
                color = colors.dim, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            suggestions.forEach { suggestion ->
                Text(
                    suggestion.label,
                    color = colors.text,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .clickable { onSuggestion(suggestion) }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                )
            }
        }
    }
}

@Composable
private fun MessageList(session: AiSession, onRegenerate: () -> Unit, actions: MessageActions) {
    val messages = session.messages
    val live = session.busy
    val error = session.error
    val listState = rememberLazyListState()
    // The list is reversed (index 0 is the bottom), so the newest content stays pinned to the composer while it grows.
    LaunchedEffect(messages.size, live) { listState.animateScrollToItem(0) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (error != null && !live) {
                item(key = "error") { ErrorNote(error, messages.lastOrNull()?.role == "user", onRegenerate) }
            }
            if (live) {
                item(key = "live") { LiveAnswer(session) }
            }
            itemsIndexed(messages.asReversed(), key = { reversed, _ -> messages.size - 1 - reversed }) { reversed, message ->
                val index = messages.size - 1 - reversed
                FadeIn(enabled = reversed == 0) {
                    MessageItem(
                        index = index,
                        message = message,
                        isLast = reversed == 0,
                        busy = live,
                        onRegenerate = onRegenerate,
                        actions = actions,
                    )
                }
            }
        }
    }
}

@Composable
private fun FadeIn(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 14 },
    ) { content() }
}

/** Callbacks of the per-message menu; indices refer to the full message list of the conversation. */
internal class MessageActions(
    val onEdit: (Int) -> Unit,
    val onReply: (Int) -> Unit,
    val onBranch: (Int) -> Unit,
    val onDelete: (Int) -> Unit,
    val onContinue: () -> Unit,
)

private const val COLLAPSE_CHARS = 700
private const val COLLAPSE_LINES = 12

@Composable
private fun MessageItem(
    index: Int,
    message: AiChatMessage,
    isLast: Boolean,
    busy: Boolean,
    onRegenerate: () -> Unit,
    actions: MessageActions,
) {
    val colors = LocalSwaga.current
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }
    val user = message.role == "user"
    if (user) {
        var expanded by remember(index) { mutableStateOf(false) }
        val long = message.content.length > COLLAPSE_CHARS || message.content.count { it == '\n' } > COLLAPSE_LINES
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Column(
                Modifier
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp))
                    .background(colors.surfaceHigh)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            ) {
                message.replyTo?.let { ReplyQuote(it) }
                SelectionContainer {
                    Text(
                        message.content,
                        color = colors.text,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        maxLines = if (long && !expanded) 10 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (long) {
                    Text(
                        if (expanded) "Свернуть" else "Показать полностью",
                        color = colors.accent,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp).clickable { expanded = !expanded },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                QuietAction("Копировать") { clipboard.setText(AnnotatedString(message.content)) }
                if (!busy) QuietAction("Править") { actions.onEdit(index) }
                Box {
                    QuietAction("⋯") { menu = true }
                    MessageMenu(menu, { menu = false }, user = true, isLast = false, busy = busy, index = index, onRegenerate = onRegenerate, actions = actions, text = message.content)
                }
            }
        }
    } else {
        Column(Modifier.fillMaxWidth()) {
            message.replyTo?.let { ReplyQuote(it) }
            SelectionContainer { AiMarkdown(message.content) }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                QuietAction("Копировать") { clipboard.setText(AnnotatedString(message.content)) }
                if (isLast && !busy && message.interrupted) QuietAction("Продолжить", actions.onContinue)
                if (isLast && !busy) QuietAction("Повторить", onRegenerate)
                Box {
                    QuietAction("⋯") { menu = true }
                    MessageMenu(menu, { menu = false }, user = false, isLast = isLast, busy = busy, index = index, onRegenerate = onRegenerate, actions = actions, text = message.content)
                }
            }
        }
    }
}

@Composable
private fun MessageMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    user: Boolean,
    isLast: Boolean,
    busy: Boolean,
    index: Int,
    onRegenerate: () -> Unit,
    actions: MessageActions,
    text: String,
) {
    val clipboard = LocalClipboardManager.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text("Копировать") }, onClick = { clipboard.setText(AnnotatedString(text)); onDismiss() })
        DropdownMenuItem(text = { Text("Ответить на сообщение") }, onClick = { onDismiss(); actions.onReply(index) })
        if (user && !busy) DropdownMenuItem(text = { Text("Редактировать и отправить") }, onClick = { onDismiss(); actions.onEdit(index) })
        if (!user && isLast && !busy) DropdownMenuItem(text = { Text("Повторить ответ") }, onClick = { onDismiss(); onRegenerate() })
        DropdownMenuItem(text = { Text("Новая ветка отсюда") }, onClick = { onDismiss(); actions.onBranch(index) })
        if (!busy) DropdownMenuItem(text = { Text("Удалить сообщение") }, onClick = { onDismiss(); actions.onDelete(index) })
    }
}

@Composable
private fun ReplyQuote(quote: String) {
    val colors = LocalSwaga.current
    Row(Modifier.padding(bottom = 6.dp).height(IntrinsicSize.Min)) {
        Box(Modifier.width(2.dp).fillMaxHeight().clip(RoundedCornerShape(1.dp)).background(colors.dim.copy(alpha = 0.6f)))
        Text(
            quote,
            color = colors.dim,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun QuietAction(label: String, onClick: () -> Unit) {
    val colors = LocalSwaga.current
    Text(
        label,
        color = colors.dim,
        fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun LiveAnswer(session: AiSession) {
    val colors = LocalSwaga.current
    if (session.partial.isEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TypingDots()
            session.status?.let { Text(it, color = colors.dim, fontSize = 13.sp) }
        }
    } else {
        AiMarkdown(session.partial)
    }
}

@Composable
private fun TypingDots() {
    val colors = LocalSwaga.current
    val transition = rememberInfiniteTransition(label = "typing")
    Row(Modifier.height(24.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val level by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 0.25f,
                animationSpec = infiniteRepeatable(
                    animation = keyframes<Float> {
                        durationMillis = 1200
                        0.25f at (index * 160)
                        1f at (index * 160 + 260)
                        0.25f at (index * 160 + 560)
                    },
                    repeatMode = RepeatMode.Restart,
                ),
                label = "dot$index",
            )
            Box(Modifier.size(7.dp).alpha(level).clip(CircleShape).background(colors.dim))
        }
    }
}

@Composable
private fun ErrorNote(message: String, canRetry: Boolean, onRetry: () -> Unit) {
    val colors = LocalSwaga.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(message, color = ErrorColor, fontSize = 14.sp, lineHeight = 20.sp)
        if (canRetry) {
            Text(
                "Повторить",
                color = colors.accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onRetry).padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun Composer(
    prompt: String,
    onPromptChange: (String) -> Unit,
    busy: Boolean,
    pageAvailable: Boolean,
    includePage: Boolean,
    onTogglePage: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    motion: MotionController,
    editing: Boolean,
    replyQuote: String?,
    onCancelEdit: () -> Unit,
    onCancelReply: () -> Unit,
    attachment: AiAttachment?,
    onAttach: () -> Unit,
    onRemoveAttachment: () -> Unit,
) {
    val colors = LocalSwaga.current
    val tooLong = prompt.length > AiLimits.MAX_MESSAGE
    var field by remember { mutableStateOf(TextFieldValue(prompt)) }
    // The prompt can also change from outside (cleared after sending, filled from a suggestion).
    if (field.text != prompt) field = TextFieldValue(prompt, TextRange(prompt.length))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(colors.surfaceHigh)
                .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
        ) {
            if (attachment != null) {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Файл: ${attachment.name} · ${AiAttachments.sizeLabel(attachment.bytes)}" + if (attachment.truncated) " · обрезан" else "",
                        color = colors.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text(
                        "Убрать", color = colors.accent, fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onRemoveAttachment).padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            if (editing || replyQuote != null) {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (editing) "Редактирование: следующие сообщения будут заменены" else "Ответ: $replyQuote",
                        color = colors.dim,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "Отмена",
                        color = colors.accent,
                        fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = if (editing) onCancelEdit else onCancelReply).padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            MotionTextField(
                value = field,
                onValueChange = {
                    field = it
                    if (it.text != prompt) onPromptChange(it.text)
                },
                controller = motion,
                textStyle = TextStyle(color = colors.text, fontSize = 16.sp, lineHeight = 23.sp),
                accent = colors.accent,
                maxLines = 6,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp, end = 10.dp),
                placeholder = { Text("Спросите Swaga AI", color = colors.dim, fontSize = 16.sp) },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Файл",
                    color = if (attachment != null) colors.accent else colors.dim,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (attachment != null) colors.accent.copy(alpha = 0.16f) else colors.surface)
                        .clickable(onClick = onAttach)
                        .semantics { contentDescription = "Прикрепить текстовый файл" }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
                if (pageAvailable) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Страница",
                        color = if (includePage) colors.accent else colors.dim,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (includePage) colors.accent.copy(alpha = 0.16f) else colors.surface)
                            .clickable(onClick = onTogglePage)
                            .semantics { contentDescription = if (includePage) "Контекст страницы включён" else "Контекст страницы выключен" }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (prompt.length > AiLimits.WARN_FROM) {
                    Text(
                        "${prompt.length} / ${AiLimits.MAX_MESSAGE}",
                        color = if (tooLong) ErrorColor else colors.dim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                }
                SendButton(busy = busy, canSend = (prompt.isNotBlank() || attachment != null) && !tooLong, onSend = onSend, onStop = onStop, motion = motion)
            }
        }
    }
}

@Composable
private fun SendButton(busy: Boolean, canSend: Boolean, onSend: () -> Unit, onStop: () -> Unit, motion: MotionController) {
    val colors = LocalSwaga.current
    var target by remember { mutableStateOf<FloatArray?>(null) }
    val active = busy || canSend
    val tint = if (active) colors.onAccent else colors.dim
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (active) colors.accent else colors.surface)
            .onGloballyPositioned {
                val p = it.positionInRoot()
                target = floatArrayOf(p.x + it.size.width / 2f, p.y + it.size.height / 2f)
            }
            .clickable(enabled = active) {
                if (busy) {
                    onStop()
                } else {
                    // The emptied field turns into a burst of particles that flies to this button.
                    motion.armSend(android.os.SystemClock.uptimeMillis(), target)
                    onSend()
                }
            }
            .semantics { contentDescription = if (busy) "Остановить" else "Отправить" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(18.dp)) {
            if (busy) {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.2f, size.height * 0.2f),
                    size = Size(size.width * 0.6f, size.height * 0.6f),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            } else {
                val stroke = 2.2.dp.toPx()
                val cx = size.width / 2f
                drawLine(tint, Offset(cx, size.height * 0.88f), Offset(cx, size.height * 0.14f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(cx, size.height * 0.14f), Offset(size.width * 0.18f, size.height * 0.48f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(cx, size.height * 0.14f), Offset(size.width * 0.82f, size.height * 0.48f), stroke, StrokeCap.Round)
            }
        }
    }
}

/** Limits of one chat message. */
internal object AiLimits {
    const val MAX_MESSAGE = 12_000
    const val WARN_FROM = 10_000
}
