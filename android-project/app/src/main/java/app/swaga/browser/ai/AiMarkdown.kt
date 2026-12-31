package app.swaga.browser.ai

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.swaga.browser.themes.LocalSwaga
import kotlinx.coroutines.delay

internal sealed interface MdBlock {
    data class Paragraph(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Item(val marker: String, val text: String, val depth: Int) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val language: String, val code: String) : MdBlock
    data class Table(val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

private val HEADING = Regex("""^(#{1,6})\s+(.+)$""")
private val RULE = Regex("""^(-{3,}|\*{3,}|_{3,})$""")
private val BULLET = Regex("""^(\s*)[-*•]\s+(.+)$""")
private val NUMBERED = Regex("""^(\s*)(\d{1,3})[.)]\s+(.+)$""")
private val QUOTE = Regex("""^>\s?(.*)$""")
private val TABLE_SEPARATOR = Regex("""^\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?$""")

/** Small, forgiving Markdown parser. Unclosed constructs (a code fence while streaming) are rendered as they are. */
internal fun parseMarkdown(source: String): List<MdBlock> {
    val blocks = ArrayList<MdBlock>()
    val lines = source.replace("\r\n", "\n").split('\n')
    val paragraph = StringBuilder()
    fun flush() {
        if (paragraph.isNotEmpty()) {
            blocks += MdBlock.Paragraph(paragraph.toString().trimEnd())
            paragraph.clear()
        }
    }
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                flush()
                val language = trimmed.removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    code.append(lines[i]).append('\n')
                    i++
                }
                blocks += MdBlock.Code(language, code.toString().trimEnd('\n'))
            }
            trimmed.isEmpty() -> flush()
            HEADING.matches(trimmed) -> {
                flush()
                val match = HEADING.find(trimmed)!!
                blocks += MdBlock.Heading(match.groupValues[1].length, match.groupValues[2].trim())
            }
            RULE.matches(trimmed) -> {
                flush()
                blocks += MdBlock.Rule
            }
            BULLET.matches(line) -> {
                flush()
                val match = BULLET.find(line)!!
                blocks += MdBlock.Item("•", match.groupValues[2].trim(), match.groupValues[1].length / 2)
            }
            NUMBERED.matches(line) -> {
                flush()
                val match = NUMBERED.find(line)!!
                blocks += MdBlock.Item(match.groupValues[2] + ".", match.groupValues[3].trim(), match.groupValues[1].length / 2)
            }
            QUOTE.matches(trimmed) -> {
                flush()
                val quote = StringBuilder()
                while (i < lines.size && QUOTE.matches(lines[i].trim())) {
                    quote.append(QUOTE.find(lines[i].trim())!!.groupValues[1]).append('\n')
                    i++
                }
                i--
                blocks += MdBlock.Quote(quote.toString().trim())
            }
            trimmed.startsWith("|") && trimmed.count { it == '|' } >= 2 -> {
                flush()
                val rows = ArrayList<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    val row = lines[i].trim()
                    if (!TABLE_SEPARATOR.matches(row)) {
                        rows += row.trim('|').split('|').map { it.trim() }
                    }
                    i++
                }
                i--
                if (rows.isNotEmpty()) blocks += MdBlock.Table(rows)
            }
            else -> paragraph.append(line.trimEnd()).append('\n')
        }
        i++
    }
    flush()
    return blocks
}

private val INLINE = Regex(
    """(`[^`\n]+`)|(\*\*[^*\n]+?\*\*)|(\[[^\]\n]+]\(((?:https?://|swaga-search:)[^)\s]+)\))|(~~[^~\n]+?~~)|((?<![\w*])\*[^*\n]+?\*(?![\w*]))|((?<!\w)_[^_\n]+?_(?!\w))""",
)

internal fun inlineMarkdown(text: String, accent: Color, codeBackground: Color): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in INLINE.findAll(text)) {
        if (match.range.first > cursor) append(text.substring(cursor, match.range.first))
        val value = match.value
        when {
            match.groups[1] != null -> withStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.92.em, background = codeBackground),
            ) { append(value.substring(1, value.length - 1)) }
            match.groups[2] != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                append(value.substring(2, value.length - 2))
            }
            match.groups[3] != null -> {
                val label = value.substring(1, value.indexOf("]("))
                val url = match.groups[4]!!.value
                val start = length
                withStyle(SpanStyle(color = accent, textDecoration = TextDecoration.Underline)) { append(label) }
                addStringAnnotation("URL", url, start, length)
            }
            match.groups[5] != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                append(value.substring(2, value.length - 2))
            }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(value.substring(1, value.length - 1)) }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}

/** Opens links of AI answers inside Swaga (a new tab); the default opens the system chooser. */
internal val LocalAiLinkHandler = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }

@Composable
internal fun AiMarkdown(text: String, modifier: Modifier = Modifier) {
    val colors = LocalSwaga.current
    val blocks = remember(text) { parseMarkdown(text) }
    val body = TextStyle(color = colors.text, fontSize = 15.sp, lineHeight = 24.sp)
    val codeBackground = colors.surfaceHigh
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Paragraph -> MdText(inlineMarkdown(block.text, colors.accent, codeBackground), body)
                is MdBlock.Heading -> MdText(
                    inlineMarkdown(block.text, colors.accent, codeBackground),
                    body.copy(
                        fontSize = when (block.level) { 1 -> 22.sp; 2 -> 19.sp; 3 -> 17.sp; else -> 16.sp },
                        lineHeight = when (block.level) { 1 -> 28.sp; 2 -> 25.sp; else -> 23.sp },
                        fontWeight = FontWeight.SemiBold,
                    ),
                    Modifier.padding(top = 4.dp),
                )
                is MdBlock.Item -> Row(Modifier.padding(start = (block.depth * 16).dp)) {
                    Text(block.marker, color = colors.dim, style = body, modifier = Modifier.width(24.dp))
                    MdText(inlineMarkdown(block.text, colors.accent, codeBackground), body, Modifier.weight(1f))
                }
                is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(colors.dim.copy(alpha = 0.45f)))
                    MdText(
                        inlineMarkdown(block.text, colors.accent, codeBackground),
                        body.copy(color = colors.dim),
                        Modifier.padding(start = 12.dp),
                    )
                }
                is MdBlock.Code -> CodeBlock(block.language, block.code)
                is MdBlock.Table -> TableBlock(block.rows, body, colors.accent, codeBackground)
                MdBlock.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(colors.surfaceHigh))
            }
        }
    }
}

@Composable
private fun MdText(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val handler = LocalAiLinkHandler.current
    if (text.getStringAnnotations("URL", 0, text.length).isEmpty()) {
        Text(text = text, style = style, modifier = modifier)
    } else {
        ClickableText(text = text, style = style, modifier = modifier) { offset ->
            text.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { link ->
                if (handler != null) handler(link.item)
                else runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.item)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(language: String, code: String) {
    val colors = LocalSwaga.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surface)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(language.ifBlank { "код" }, color = colors.dim, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { clipboard.setText(AnnotatedString(code)); copied = true }) {
                Text(if (copied) "Скопировано" else "Копировать", color = colors.dim, fontSize = 12.sp)
            }
        }
        val highlighted = remember(code, language, colors.dim) { highlightedCode(code, language, colors.dim) }
        Box(Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
            Text(
                highlighted,
                color = colors.text,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun TableBlock(rows: List<List<String>>, body: TextStyle, accent: Color, codeBackground: Color) {
    val colors = LocalSwaga.current
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).background(colors.surface).horizontalScroll(rememberScrollState()),
    ) {
        rows.forEachIndexed { index, row ->
            Row {
                row.forEach { cell ->
                    Text(
                        text = inlineMarkdown(cell, accent, codeBackground),
                        style = body.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal),
                        modifier = Modifier.width(132.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

private val KEYWORD = Color(0xFFC792EA)
private val TYPE = Color(0xFF82AAFF)
private val LITERAL = Color(0xFFF78C6C)
private val STRING = Color(0xFFC3E88D)
private val TAG = Color(0xFFF07178)

private fun highlightedCode(code: String, language: String, comment: Color): AnnotatedString = buildAnnotatedString {
    append(code)
    for (span in CodeHighlighter.highlight(code, language)) {
        val color = when (span.kind) {
            CodeToken.Keyword -> KEYWORD
            CodeToken.Type -> TYPE
            CodeToken.Literal, CodeToken.Number -> LITERAL
            CodeToken.Str -> STRING
            CodeToken.Comment -> comment
            CodeToken.Tag -> TAG
        }
        addStyle(SpanStyle(color = color, fontStyle = if (span.kind == CodeToken.Comment) FontStyle.Italic else null), span.start, span.end)
    }
}
