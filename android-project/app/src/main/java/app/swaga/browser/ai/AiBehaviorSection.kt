package app.swaga.browser.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.themes.LocalSwaga

/** Answer style, language and creativity of Swaga AI; every change is saved at once and used by the next request. */
@Composable
internal fun AiBehaviorSection() {
    val context = LocalContext.current
    val c = LocalSwaga.current
    var behavior by remember { mutableStateOf(AiBehavior.load(context)) }
    fun change(next: AiBehavior) {
        behavior = next
        AiBehavior.save(context, next)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("ПОВЕДЕНИЕ ИИ", color = c.dim, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Choice("Ответы", listOf("Кратко", "Обычно", "Подробно"), behavior.style) { change(behavior.copy(style = it)) }
        Choice("Язык", listOf("Как вопрос", "Русский", "English"), behavior.language) { change(behavior.copy(language = it)) }
        Choice("Подход", listOf("Точнее", "Баланс", "Свободнее"), behavior.creativity) { change(behavior.copy(creativity = it)) }
    }
}

@Composable
private fun Choice(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = LocalSwaga.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = c.text, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { index, label ->
                val on = index == selected
                Text(
                    label,
                    color = if (on) c.onAccent else c.text,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (on) c.accent else c.surfaceHigh)
                        .clickable { onSelect(index) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }
}
