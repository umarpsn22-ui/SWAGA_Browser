package app.swaga.browser.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.themes.LocalSwaga
import app.swaga.browser.ui.AppDialog

/**
 * Quick model switcher. Shows the recently used models first and the list the provider offers (free models for
 * OpenRouter). The list is loaded when the dialog opens; an unavailable list is reported, never invented.
 */
@Composable
internal fun AiModelPicker(
    config: AiConfig,
    recent: List<String>,
    loadModels: suspend () -> List<String>,
    onPick: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalSwaga.current
    var models by remember { mutableStateOf<List<String>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(attempt) {
        models = null
        failure = null
        runCatching { loadModels() }
            .onSuccess { models = it }
            .onFailure { failure = it.message ?: "Не удалось загрузить список моделей." }
    }
    val q = query.trim().lowercase()
    val shownRecent = recent.filter { q.isEmpty() || it.lowercase().contains(q) }
    val shownAll = models.orEmpty().filter { it !in recent && (q.isEmpty() || it.lowercase().contains(q)) }.take(80)

    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Модель") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surfaceHigh).padding(horizontal = 12.dp, vertical = 9.dp)) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = c.text, fontSize = 14.sp),
                        cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner -> Box { if (query.isEmpty()) Text("Поиск модели", color = c.dim, fontSize = 14.sp); inner() } },
                    )
                }
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    if (shownRecent.isNotEmpty()) {
                        Section("Недавние")
                        shownRecent.forEach { ModelRow(it, it == config.model) { onPick(it) } }
                    }
                    Section(if (config.providerId == "openrouter") "Бесплатные модели" else "Модели провайдера")
                    when {
                        failure != null -> {
                            Text(failure!!, color = c.dim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 6.dp))
                            TextButton(onClick = { attempt++ }) { Text("Повторить", color = c.accent) }
                        }
                        models == null -> Text("Загрузка списка…", color = c.dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                        shownAll.isEmpty() -> Text("Ничего не найдено.", color = c.dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                        else -> shownAll.forEach { ModelRow(it, it == config.model) { onPick(it) } }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onOpenSettings) { Text("Настройки ИИ", color = c.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = c.dim) } },
    )
}

@Composable
private fun Section(title: String) {
    val c = LocalSwaga.current
    Text(title.uppercase(), color = c.dim, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
}

@Composable
private fun ModelRow(model: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalSwaga.current
    Text(
        model,
        color = if (selected) c.accent else c.text,
        fontSize = 14.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp),
    )
}
